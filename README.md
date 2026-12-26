# ProxyGuard Auditor

Tests the VPN or proxy a phone is already connected to, and gives a 0 to 100% score with evidence and fixes.
It never asks for a login or a config. Android 8.0 or later, no root, Arabic and English.

## Two tests
A VPN should carry everything. A proxy carries only what is sent to it. So each has its own checks, wording and weights (`scoring_rules.json`), and their scores are never compared with each other.

| Weights | Encryption | Authentication | Leaks | Exposure | Integrity | Privacy |
|---|---|---|---|---|---|---|
| VPN | 30 | 20 | 25 | 5 | 10 | 10 |
| Proxy | 25 | 25 | 20 | 15 | 10 | 5 |

Android shows proxy apps such as v2rayNG as a VPN, so the customer picks VPN or Proxy once. A proxy set in Wi-Fi settings goes straight to the proxy test.
Not faults for a proxy: no UDP through an HTTP proxy, apps that connect directly, split routes, and what happens when it drops.

## What it tests
| Connection | Tested | Not tested |
|---|---|---|
| VPN app | IPv4, IPv6, DNS, WebRTC and UDP leaks, going around the VPN, interception, changed pages, HTTPS downgrade, added headers, open proxy ports on the phone | Encryption and login, unless the user picks the connection type, because Android hides them |
| Wi-Fi proxy | The same where it applies, plus encryption, login type, open access and version | Anything behind the login, if the proxy asks for one |
| Proxy inside one app, or a PAC script | Nothing. The app says why | |

## Encryption, authentication and exposure on a VPN
The user picks the connection type from a list. For TLS, HTTPS, SOCKS5 and HTTP they can add the server address and port, and the app then tests the server itself: TLS version, cipher, certificate, or access without a login. There is no field for a password.
Results that rest on the user's choice say so in their evidence.

## What websites see
Nine checks for the signs that sites such as detectme.pro and whoer.net look for: provider, host name, blacklists, time zone, language, DNS country, delay pattern, HTTP/3 and packet size. They never change the score, because being recognised as a VPN is not a leak.
Not possible inside an app: reading the TCP fingerprint of our own packets, which needs a server that watches the connection. The results screen links to both sites for that.
Location comes from ipapi.is, which allows 30 lookups a day per address without a key. When it does not answer, the time zone and DNS country checks show Not tested.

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

GitHub also installs the release APK on an emulator and runs a full test through a real Squid proxy and through a small test VPN with known faults (`tools/e2e.py`).

## Test on a real phone
The automatic tests do not cover a real VPN server, so check these by hand:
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
