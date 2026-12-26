#!/bin/bash
# Runs the emulator tests. A fresh emulator restarts Google Play services while it settles, and Android then closes
# every app whose browser component is reading Play services fonts at that moment. Only that cause, named in
# Android's own log, earns one retry. Any other failure fails the build.
run() { gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace; }
sleep 45
adb logcat -G 16M; adb logcat -c
run && exit 0
KILL=$(adb logcat -d -b events | grep -aE 'am_kill.*com\.proxyguard\.auditor,.*depends on provider com\.google\.android\.gms/')
if [ -n "$KILL" ]; then
  echo "Play services restarted during the test, trying once more: $KILL"
  adb logcat -c; run && exit 0
fi
adb logcat -d -b crash | grep -v CRASHPAD | grep -vE 'F crashpad' | tail -60
adb logcat -d -b main,system,events | grep -aE 'am_kill|am_crash|am_proc_died|has died|chromium. .FATAL' | tail -60
exit 1
