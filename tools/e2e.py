"""Installs the release APK on a running emulator, tests a real proxy through the screens, and saves pictures."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

apk, out = sys.argv[1], sys.argv[2]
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


def shot(name):
    open(f"{out}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", raw=True))


adb("uninstall", PKG)
print(adb("install", apk))
adb("logcat", "-c")
start = lambda: (adb("shell", "am", "force-stop", PKG), adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity"), time.sleep(3))
start(); find("Connect first, then come back"); shot("1-not-connected")
try:
    # 10.0.2.2 is the computer the emulator runs on, where Squid listens.
    adb("shell", "settings", "put", "global", "http_proxy", "10.0.2.2:3128"); time.sleep(3)
    start(); find("Your proxy is connected"); shot("2-home")
    tap("Test my connection"); shot("3-review")
    swipe(2); tap("I own this proxy"); shot("4-review-end")
    tap("Start the test"); time.sleep(3); shot("5-running")
    find("How this was calculated", 180); shot("6-results")
    texts = [n.get("text") for n in nodes() if n.get("text")]; print("RESULT", texts)
    tap("How this was calculated"); shot("7-calculation")
    adb("shell", "input", "keyevent", "BACK"); time.sleep(1)
    swipe(1); shot("8-findings"); print("FINDINGS", [n.get("text") for n in nodes() if n.get("text")])
    tap("Traffic to the proxy is not encrypted"); shot("9-detail")
    start(); tap("Settings"); shot("10-settings"); tap("العربية"); tap("الفحص"); shot("11-arabic-home")
    tap("آخر فحص"); shot("12-arabic-results"); swipe(1); shot("13-arabic-findings")
finally:
    adb("shell", "settings", "put", "global", "http_proxy", ":0")
crash = adb("logcat", "-d", "-b", "crash")
if PKG in crash:
    sys.exit(crash[-3000:])
print("END TO END OK")
