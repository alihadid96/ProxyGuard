P=com.proxyguard.auditor
gradle :app:assembleRelease :app:installDebug :app:installDebugAndroidTest --no-daemon -q
adb root; sleep 6; adb wait-for-device
tie() { adb shell dumpsys activity providers | grep -aA40 "fonts.provider.FontsProvider" | grep -ac "$P"; }
trial() { # name
  sleep 4; echo "LOOP $1 tied to Play services fonts: $(tie)"; A=$(adb shell pidof $P)
  adb shell "kill -9 \$(pidof com.google.android.gms.persistent)"; sleep 3
  echo "LOOP $1 before=$A after=$(adb shell pidof $P)"
}
for i in 1 2 3; do adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; trial "debug-app $i"; sleep 8; done
adb shell am instrument -w -e class $P.SmokeTest#connectionReaderAndWebRtcWork $P.test/androidx.test.runner.AndroidJUnitRunner > /tmp/r.txt & sleep 6; echo "LOOP during WebView tied: $(tie)"; wait
adb uninstall $P >/dev/null; adb install app/build/outputs/apk/release/app-release.apk >/dev/null
for i in 1 2 3; do adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; trial "release-app $i"; sleep 8; done
adb logcat -d -b events | grep -aE "am_kill.*proxyguard.*provider" | cut -c1-230 | sed 's/^/LOG /'
exit 0
