R=com.proxyguard.auditor.test/androidx.test.runner.AndroidJUnitRunner; C=com.proxyguard.auditor.SmokeTest
adb logcat -G 8M; adb logcat -c
adb shell am instrument -w $R | grep -E "^OK|crash|Failures|Error" | sed 's/^/LOOP cold: /'
adb logcat -d -b crash | grep -vE "^-+" | head -40 | sed 's/^/COLD /'
adb logcat -d | grep -iE "am_kill|Killing .*(proxyguard|webview)|Force stopping|has died|Render process" | tail -15 | sed 's/^/COLDLOG /'
adb root; sleep 5; adb wait-for-device
for i in 1 2 3 4 5 6; do
  adb logcat -c
  adb shell am instrument -w -e class $C#connectionReaderAndWebRtcWork $R > /tmp/r.txt &
  n=0; while [ $n -lt 60 ]; do P=$(adb shell "ps -A -o PID,NAME | grep sandboxed_process" | awk '{print $1}' | head -1); [ -n "$P" ] && break; n=$((n+1)); done
  adb shell kill -9 $P; wait
  echo "LOOP kill $i pid=$P: $(grep -E 'OK \(|crash|did not run' /tmp/r.txt | head -2 | tr '\n' ' ')"
done
adb logcat -d | grep -iE "Render process|FATAL|signal 5|Abort message" | tail -6 | sed 's/^/LOG /'
exit 0
