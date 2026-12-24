#!/usr/bin/env bash
# Installs the app on the virtual Pixel, uses it, and collects the screenshots.
set -ux
PKG=com.doomless.launcher
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system time_12_24 24
adb shell pm list packages | grep youtube
adb shell dpm set-device-owner $PKG/.AdminReceiver
adb logcat -c
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/tests.txt
adb pull /sdcard/Android/data/$PKG/files/shots out/ || true
adb logcat -d -s AndroidRuntime:E > out/crashes.txt
grep -q "^OK (" out/tests.txt
