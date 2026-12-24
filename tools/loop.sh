R=com.proxyguard.auditor.test/androidx.test.runner.AndroidJUnitRunner; C=com.proxyguard.auditor
adb logcat -G 8M; adb logcat -c
adb shell am instrument -w -e class $C.SmokeTest $R | grep -E "^OK|crash|Failures|Error" | sed 's/^/LOOP cold full run: /'
adb logcat -d -b crash | head -40 | sed 's/^/COLD /'
for i in 1 2 3 4 5; do echo "LOOP handled $i: $(adb shell am instrument -w -e class $C.SmokeTest#appSurvivesABrowserCrash $R | grep -E 'OK \(|crash|must count' | head -1)"; done
adb logcat -c
echo "LOOP unhandled: $(adb shell am instrument -w -e class $C.TempTest $R | grep -E 'OK \(|crash' | head -2 | tr '\n' ' ')"
adb logcat -d | grep -iE "Render process|Abort message|FATAL" | tail -4 | sed 's/^/LOG /'
exit 0
