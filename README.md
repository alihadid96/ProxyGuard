# ProxyGuard Auditor

Tests the VPN or proxy a phone is already connected to, and gives a 0 to 100% score with evidence and fixes.
It never asks for a login or a config. Android 8.0 or later, no root, Arabic and English.

## What it tests
| Connection | Tested | Not tested |
|---|---|---|
| VPN app | IPv4, IPv6, DNS, WebRTC and UDP leaks, going around the VPN, interception, changed pages, HTTPS downgrade, added headers | Encryption, login and server access, because Android hides them |
| Wi-Fi proxy | The same where it applies, plus encryption, login type, open access and version | Anything behind the login, if the proxy asks for one |
| Proxy inside one app, or a PAC script | Nothing. The app says why | |

## Build
Push to `main`. GitHub Actions tests the engine, builds the APK and publishes it under Releases.
One APK fits every phone. Its only native library comes with AndroidX and supports 16 KB pages.

### Signing key
Create it once on your computer and keep a backup. Without it, updates will not install over older versions.

    keytool -genkeypair -v -keystore proxyguard.jks -alias proxyguard -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 proxyguard.jks

In the repository, open Settings > Secrets and variables > Actions, and add `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
Never commit the `.jks` file.

## Code
- `core`: plain Kotlin. Checks, scoring, wording, redaction, reports. Weights and limits are in `scoring_rules.json`.
- `app`: Android. Reads the connection, runs WebRTC in a WebView, and holds the screens, history and export.
- `docs/THREAT-MODEL.md`: risks, what is sent, and what cannot be known.

GitHub also installs the release APK on an emulator and runs a full test through a real Squid proxy (`tools/e2e.py`).

## Test on a real phone
The automatic tests do not cover a real VPN, so check these by hand:
1. No VPN: the app asks you to connect. Tap "Record my normal address".
2. A full-tunnel VPN: IPv4 and DNS pass.
3. WireGuard with `AllowedIPs = 0.0.0.0/0` on a network that has IPv6: check IPv6 against a site such as test-ipv6.com.
4. Split tunnelling that leaves out ProxyGuard: the app says it cannot test.
5. A Wi-Fi proxy with and without a login.
6. Switch between Wi-Fi and mobile data during a test: it stops and says why.
7. Rotate the phone during a test: it keeps going.
8. Arabic, dark theme, and a PDF export.

## Licences
AndroidX, Hilt, Room, Kotlin and its libraries: Apache 2.0. IBM Plex fonts: SIL OFL 1.1, see `licenses/`.
