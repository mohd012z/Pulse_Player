# Pulse Player V6.3 staging candidate

Baseline: ec892179696b465314bb8fed3b432a5c24576a7b (verified Actions build 52100334538).
Staging branch only. One grouped push to avoid unnecessary CI runs.

- Native audio retains the existing MediaSessionService and transport controls, checkpointing, and power preferences. Terminal HTTPS network failures get up to three bounded retries; explicit pause or media change cancels retry.
- StoryHub migrates local and authorized direct episode playback to Media3. Default autoplay and auto-next, vertical swipe, fullscreen, orientation layout, resume state, bounded local thumbnails and a separate video player preserve the audio queue.
- Optional public HTTPS M3U episode feed: configured by the user, validates direct playable URLs, caches the last successful catalog, refreshes on opening Stories after six hours, never changes the active episode queue. No automatic subscription unlock, stream extraction or third-party protected episode redistribution.
- YouTube Music has a deliberate official-app route for provider-supported background play; embedded playback remains subject to provider limits.
- Native Media3 HTTP media uses app-scoped AdGuard DNS-over-HTTPS by default, with System DNS selection. This is not device-wide DNS, a VPN, WebView DNS or a guarantee of ad-free playback.
- Dark page-specific offline gradient wallpapers, actual local episode stills on supported Android versions and lower-allocation power-aware FFT. Category cards remain original vector-style graphics.
- Debug APK naming and staging version updated to 6.3.0-staging (60300).

Verification: run scripts/verify_source.py, unit tests in GitHub Actions, APK signature and checksum. Real-device playback, permissions, Bluetooth, network compatibility, battery and performance require hands-on QA. No production deployment.
