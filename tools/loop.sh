T=com.proxyguard.auditor.SmokeTest#connectionReaderAndWebRtcWork; ok=0; bad=0
adb logcat -G 8M; adb logcat -c
for i in $(seq 1 40); do
  if adb shell am instrument -w -e class $T com.proxyguard.auditor.test/androidx.test.runner.AndroidJUnitRunner | grep -q "^OK"; then ok=$((ok+1)); else bad=$((bad+1)); echo "LOOP fail at $i"; fi
done
echo "LOOP ok=$ok bad=$bad"
adb logcat -d -b crash | tail -60 | sed 's/^/CRASH /'
adb logcat -d | grep -iE "render process|chromium.*(FATAL|crash)|lowmemorykiller|Fatal signal|am_kill|has died" | tail -30 | sed 's/^/LOG /'
