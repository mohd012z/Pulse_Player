# Pulse Player preview releases

Staging only: review/infinity-v51. Each push runs source assertions, signing configuration unit tests, Android tests, and debug/release builds. The publish job signs and verifies the APK before publishing a prerelease.

## One-time setup (V2)
Use the offline Pulse Key Generator V2 or reuse your existing V1 signing backup. Create ONE repository secret named PULSE_SIGNING_BUNDLE in Settings > Secrets and variables > Actions. Paste the generator's JSON bundle, which contains the keystore Base64, store/key passwords, alias and expected certificate SHA-256 digest. The release workflow reads the bundle without requiring any PAT or separate variable. Never put the JSON backup or private key in repository files, public artifacts, or chat.

Existing four secrets and PULSE_CERT_SHA256 variable still work. If both bundle and legacy values exist, all nonempty legacy values must agree with the bundle. This avoids accidental signing key replacement. Keep the same key permanently. The generator can import the old private TXT backup. If the installed APK uses a different signing certificate, Android will reject an in-place update. Do not uninstall without a backup.

After saving the bundle, rerun the latest preview workflow (all jobs if the unsigned artifact expired), or push the next staging change. Failed signing never publishes an APK. No credentials are printed; temporary keystore is removed. The release includes APK and checksum. No server or paid dependency.

Version code is 100000 + preview workflow run number; preserve workflow identity. Update checks are daily on app launch, configurable in Settings > App updates. Android installation requires user approval. No main merge or stable release is authorized.
