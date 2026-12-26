"""Installs the release APK on a running emulator, tests a real proxy through the screens, and saves pictures."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

apk, out, helper = sys.argv[1], sys.argv[2], sys.argv[3]
PKG = "com.proxyguard.auditor"
os.makedirs(out, exist_ok=True)


def adb(*a, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if raw else r.stdout.decode(errors="replace")


def nodes():
    for _ in range(5):
        x = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        m = re.search(r"<\?xml.*</hierarchy>", x, re.S)
        if m:
            return list(ET.fromstring(m[0]).iter("node"))
        time.sleep(1)
    return []


def find(text, wait=20):
    end = time.time() + wait
    while time.time() < end:
        for n in nodes():
            if n.get("text", "") == "Wait":  # a frozen system app covers the screen
                a, b, c, d = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
                adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
            if text in n.get("text", ""):
                return [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
        time.sleep(1)
    shot("missing")
    sys.exit(f"'{text}' never appeared. On screen: {[n.get('text') for n in nodes() if n.get('text')]}\n"
             + adb("logcat", "-d", "-b", "crash")[-3000:])


def tap(text, wait=20):
    a, b, c, d = find(text, wait)
    adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
    time.sleep(1.5)


def swipe(n=1):
    w, h = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
    for _ in range(n):
        adb("shell", "input", "swipe", str(w // 2), str(int(h * .7)), str(w // 2), str(int(h * .3)), "500")
        time.sleep(1)


def read_all(pages=9):
    """Everything on a scrolling screen."""
    seen = []
    for _ in range(pages):
        seen += [t for t in (n.get("text") for n in nodes()) if t and t not in seen]
        swipe()
    return seen


def expect(seen, *wanted):
    missing = [w for w in wanted if not any(w in s for s in seen)]
    if missing:
        shot("missing"); sys.exit(f"Missing: {missing}\nSeen: {seen}")


def shot(name):
    open(f"{out}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", raw=True))


adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")  # a slow emulator launcher must not cover the app
adb("shell", "input", "keyevent", "BACK")
adb("uninstall", PKG)
print(adb("install", apk))
adb("logcat", "-c")
start = lambda: (adb("shell", "am", "force-stop", PKG), adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity"), time.sleep(3))
start(); find("Connect first, then come back", 90); shot("1-not-connected")
try:
    # 10.0.2.2 is the computer the emulator runs on, where Squid listens.
    adb("shell", "settings", "put", "global", "http_proxy", "10.0.2.2:3128"); time.sleep(3)
    start(); find("Your proxy is connected"); shot("2-home")
    tap("Test my proxy"); shot("3-review")
    swipe(2); tap("I own this proxy"); shot("4-review-end")
    tap("Start the test"); time.sleep(3); shot("5-running")
    find("How this was calculated", 300); shot("6-results")
    texts = [n.get("text") for n in nodes() if n.get("text")]; print("RESULT", texts)
    tap("How this was calculated"); shot("7-calculation")
    adb("shell", "input", "keyevent", "BACK"); time.sleep(1)
    swipe(2); shot("8-findings"); print("FINDINGS", [n.get("text") for n in nodes() if n.get("text")])
    
    start(); tap("Settings"); shot("10-settings"); tap("العربية"); tap("الفحص"); shot("11-arabic-home")
    tap("آخر فحص"); shot("12-arabic-results"); swipe(1); shot("13-arabic-findings")
finally:
    adb("shell", "settings", "put", "global", "http_proxy", ":0")
time.sleep(3)

# A real Android VPN, with three faults built in.
TEST = PKG + ".test"
print(adb("install", "-r", "-t", helper))
adb("shell", "appops", "set", TEST, "ACTIVATE_VPN", "allow")
adb("shell", "am", "start", "-W", "-n", f"{TEST}/{PKG}.TestVpnActivity"); time.sleep(5)
start(); tap("الإعدادات"); tap("English"); tap("Test")
find("What are you connected with?"); shot("19-choose"); tap("WireGuard, OpenVPN, IKEv2")
find("Your VPN is connected"); shot("20-vpn-home")
tap("Test my VPN"); shot("21-vpn-review"); swipe(1)
tap("Choose the type"); shot("22-vpn-types"); tap("WireGuard"); shot("23-vpn-chosen")
tap("Start the test"); find("How this was calculated", 300); shot("24-vpn-results")
swipe(2); shot("25-vpn-findings"); swipe(3); shot("26-vpn-websites")
start(); tap("Last test"); find("How this was calculated"); seen = read_all(); print("VPN", seen)
expect(seen, "Any app on this phone can use your proxy", "Others on your Wi-Fi can use your proxy", "Only part of your traffic uses the VPN",
       "Apps can go around the VPN", "This connection type encrypts your traffic", "The login uses keys", "The encryption is modern",
       "What websites see", "Packets are smaller than usual")
# The same connection tested as a proxy app: VPN-only faults must be gone, real ones must stay.
start(); tap("v2rayNG and similar"); find("Your proxy is connected"); shot("30-proxy-home")
tap("Test my proxy"); shot("31-proxy-review"); swipe(1); tap("Choose the type"); shot("32-proxy-types"); tap("VLESS + REALITY")
tap("Start the test"); find("How this was calculated", 300); shot("33-proxy-results"); swipe(1); shot("34-proxy-more")
start(); tap("Last test"); find("How this was calculated"); seen = read_all(); print("PROXYAPP", seen)
expect(seen, "Any app on this phone can use your proxy", "The login is protected", "This connection type encrypts your traffic", "A proxy carries only what is sent to it", "What websites see")
wrong = [t for t in seen if t in ("Apps can go around the VPN", "Only part of your traffic uses the VPN", "When the VPN drops", "Packets are smaller than usual", "The VPN sets its own DNS server")]
if wrong:
    sys.exit(f"VPN checks in a proxy test: {wrong}")
start(); tap("History"); time.sleep(1); shot("35-history")
crash = adb("logcat", "-d", "-b", "crash")
if PKG in crash:
    sys.exit(crash[-3000:])
print("END TO END OK")
