#!/usr/bin/env bash
# Installs the app on the virtual Pixel, uses it, and collects the screenshots.
set -ux
PKG=com.doomless.launcher
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system time_12_24 24
adb shell pm list packages | grep youtube
# Google's services can hold a temporary account just after start-up, so try for a few minutes.
for _ in $(seq 1 15); do
  adb shell dpm set-device-owner $PKG/.AdminReceiver 2>&1 | head -3 | tee out/control.txt
  grep -q "^Success" out/control.txt && break
  sleep 15
done
adb shell settings put global hide_error_dialogs 1
sleep 45
adb logcat -c
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/tests.txt
adb pull /sdcard/Android/data/$PKG/files/shots out/ || true
adb logcat -d -s AndroidRuntime:E > out/crashes.txt
grep -q "^OK (" out/tests.txt
