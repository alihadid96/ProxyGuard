adb logcat -G 16M
date; adb shell date
gradle :app:connectedDebugAndroidTest --no-daemon -q > /tmp/g.txt 2>&1; echo "LOOP gradle exit $?"
grep -aE "FAILED|crashed" /tmp/g.txt | head -5 | sed 's/^/LOOP /'
adb logcat -d -b main,system,events | grep -aE "proxyguard" | grep -aE "Killing|am_kill|am_proc_died|am_crash|Force stopping|has died|FATAL|signal|Abort|am_proc_start" | tail -40 | sed 's/^/LOG /'
adb logcat -d -b main,system | grep -aiE "WebViewUpdate|webview.*(install|updat|replac)|chromium: \\[(FATAL|ERROR)|trichrome.*(install|updat|kill)" | tail -25 | sed 's/^/LOG2 /'
exit 0
