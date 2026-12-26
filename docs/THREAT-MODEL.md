# Threat model

## What is protected
- The user's VPN or proxy login. The app never asks for it, so it cannot leak it.
- The user's real address. It appears in results on the phone, is shortened before it is stored, and is hidden in exports by default.

## Who could attack
| Source | Risk | Defence |
|---|---|---|
| A hostile VPN, proxy or test server | Fake or huge answers, text that breaks a report | Size and time limits, one redaction layer, HTML escaping, strict parsers |
| A server that echoes a login back | A secret ends up in evidence | `Redactor` runs on every evidence value, tested with canary secrets |
| Another app on the phone | Reads results or drives the app | Private storage, no open ports, one exported screen, one-file read access when sharing |
| Someone with a backup | Reads history | Backup and device transfer are off |

## What the app sends
- Requests to the test servers listed before each test, or none when outside servers are off.
- One request that tries to go around the VPN on purpose. If the VPN allows it, the IP check server sees the real address once. The user is told first.
- For a proxy, and only after the user confirms they may test it: one random login, and four CONNECT requests that are closed at once.

- With a VPN, connections to 15 common proxy ports on the phone itself, to see whether they need a login.
- The server address, only if the user typed it: one TLS handshake or one question without a login. Ten ports, only after the user confirms they may test the server.
- The address websites see goes to a routing registry and to blacklists through 1.1.1.1, and to ipapi.is for its location.

## What the app cannot know
- How another app's VPN is encrypted or how it logs in, beyond what the user picks and what the server shows.
- Whether a provider keeps logs, is honest, or has a compromised server.
- What happens while the VPN reconnects. The app explains how to try this by hand.
- Whether an open proxy only accepts this user's address.
- Whether "Always-on VPN" is on. Android hides it.
