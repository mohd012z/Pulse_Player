"""Resolve a local signing bundle and sign a tested Android release APK.

Secrets are never echoed; external tool output is captured, and the temporary
keystore is removed even on failure. Legacy configuration is supported.
"""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

FIELDS = ("PULSE_KEYSTORE_B64", "PULSE_STORE_PASSWORD", "PULSE_KEY_PASSWORD",
          "PULSE_KEY_ALIAS", "PULSE_CERT_SHA256")
BUNDLE = "PULSE_SIGNING_BUNDLE"


def resolve(env):
    legacy = {k: env.get(k, "") for k in FIELDS}
    raw = env.get(BUNDLE, "")
    if raw:
        if len(raw.encode("utf-8")) > 48_000:
            raise ValueError("Signing bundle exceeds size limit")
        def pairs(items):
            result = {}
            for key, value in items:
                if key in result:
                    raise ValueError("Duplicate signing field")
                result[key] = value
            return result
        try:
            values = json.loads(raw, object_pairs_hook=pairs)
        except (ValueError, TypeError):
            raise ValueError("Signing bundle is not valid JSON") from None
        if not isinstance(values, dict) or set(values) != set(FIELDS):
            raise ValueError("Signing bundle fields are invalid")
        for key, old in legacy.items():
            if old and old != values[key]:
                if key == "PULSE_CERT_SHA256" and isinstance(values[key], str) and old.lower() == values[key].lower():
                    continue
                raise ValueError("Bundle conflicts with legacy signing configuration")
    else:
        values = legacy
    if not all(isinstance(values[k], str) and values[k] for k in FIELDS):
        raise ValueError("Signing configuration missing")
    for key in FIELDS[1:4]:
        if len(values[key]) > 512 or any(ord(c) < 32 or ord(c) == 127 for c in values[key]):
            raise ValueError("Invalid signing field")
    if not re.fullmatch(r"[0-9a-fA-F]{64}", values["PULSE_CERT_SHA256"]):
        raise ValueError("Invalid certificate fingerprint")
    try:
        keystore = base64.b64decode(values["PULSE_KEYSTORE_B64"], validate=True)
    except (ValueError, TypeError):
        raise ValueError("Invalid keystore encoding") from None
    if not 100 <= len(keystore) <= 36_000:
        raise ValueError("Invalid keystore size")
    return values, keystore


def run_sign():
    try:
        values, keystore = resolve(os.environ)
    except ValueError as error:
        print("::error::" + str(error))
        return 1
    # Mask derived values as well as the original JSON secret.
    for name in FIELDS[:4]:
        print("::add-mask::" + values[name], flush=True)
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"
    source = Path("app-release-unsigned.apk").resolve()
    output = Path("PulsePlayer.apk").resolve()
    code = os.environ.get("CODE", "")
    if not re.fullmatch(r"[1-9][0-9]{0,9}", code):
        print("::error::Invalid release version code")
        return 1
    # Do not forward the complete signing bundle or GitHub token to subprocesses.
    clean_env = {k: v for k, v in os.environ.items()
                 if k not in (*FIELDS, BUNDLE, "GH_TOKEN", "GITHUB_TOKEN")}
    signing_env = dict(clean_env, PULSE_SIGN_STORE_PASS=values["PULSE_STORE_PASSWORD"],
                       PULSE_SIGN_KEY_PASS=values["PULSE_KEY_PASSWORD"])
    def invoke(stage, args, env):
        try:
            result = subprocess.run([str(a) for a in args], env=env, check=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                    timeout=120, text=True)
            return result.stdout
        except (OSError, subprocess.SubprocessError):
            raise RuntimeError(stage + " failed; no release published") from None
    try:
        with tempfile.TemporaryDirectory(prefix="pulse-sign-", dir=os.environ.get("RUNNER_TEMP")) as directory:
            private = Path(directory)
            key = private / "signing.keystore"
            fd = os.open(key, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
            with os.fdopen(fd, "wb") as stream:
                stream.write(keystore)
            aligned = private / "aligned.apk"
            invoke("APK alignment", [tools / "zipalign", "-P", "16", "-f", "4", source, aligned], clean_env)
            invoke("APK signing", [tools / "apksigner", "sign", "--ks", key,
                "--ks-key-alias", values["PULSE_KEY_ALIAS"], "--ks-pass", "env:PULSE_SIGN_STORE_PASS",
                "--key-pass", "env:PULSE_SIGN_KEY_PASS", "--out", output, aligned], signing_env)
            certs = invoke("Signature verification", [tools / "apksigner", "verify", "--verbose", "--print-certs", output], clean_env)
            digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$", certs, re.M)
            if len(digests) != 1 or digests[0].lower() != values["PULSE_CERT_SHA256"].lower():
                raise RuntimeError("Signing certificate mismatch")
            badging = invoke("Manifest verification", [tools / "aapt", "dump", "badging", output], clean_env)
            if f"name='com.pulseplayer.app' versionCode='{code}'" not in badging:
                raise RuntimeError("APK package or version mismatch")
        with output.open("rb") as stream:
            checksum = hashlib.file_digest(stream, "sha256").hexdigest()
        Path("SHA256SUMS.txt").write_text(checksum + "  PulsePlayer.apk\n")
        print("PASS: APK signature, certificate, package, version and checksum")
        return 0
    except RuntimeError as error:
        output.unlink(missing_ok=True)
        Path("SHA256SUMS.txt").unlink(missing_ok=True)
        print("::error::" + str(error))
        return 1


if __name__ == "__main__":
    raise SystemExit(run_sign())
