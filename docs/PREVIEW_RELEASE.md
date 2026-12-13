# Pulse Player preview releases

Staging only: review/infinity-v51. Each push runs source assertions, Android unit tests and debug/release builds. A separate job signs and publishes a GitHub prerelease only after success. Do not expose signing credentials or publish debug signing keys.

One-time setup in repository Settings > Secrets and variables > Actions:
- Secrets: PULSE_KEYSTORE_B64 (base64 of your persistent private keystore), PULSE_STORE_PASSWORD, PULSE_KEY_PASSWORD, PULSE_KEY_ALIAS.
- Variable: PULSE_CERT_SHA256 (64 hex characters, certificate fingerprint without colons).
Keep the keystore backed up securely. Use the same existing app signing key if available. If installed debug APK was signed with a different key, Android will reject an in-place update. Back up user settings/media references before a one-time migration; never uninstall automatically.

Version code is 100000 + preview workflow run number; preserve the workflow identity or explicitly migrate the counter monotonically. Update checks are daily on app launch, configurable in Settings > App updates. The updater opens the GitHub release page, never installs silently. No PAT, paid service or polling server is required. Do not change main or publish a stable release without separate approval.
