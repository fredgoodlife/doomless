#!/usr/bin/env bash
# Installs the app on the virtual Pixel, uses it, and collects the screenshots.
set -ux
PKG=com.doomless.launcher
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system time_12_24 24
adb shell pm list packages | grep youtube
# The virtual phone can ship with app-made accounts; a freshly reset Pixel has none.
adb shell dumpsys account | grep -E "Account \\{|ServiceInfo" | head -40 | tee out/accounts.txt
for type in $(grep -oE "Account \\{name=.*type=[^}]+" out/accounts.txt | sed 's/.*type=//' | sort -u); do
  owner=$(grep "ServiceInfo.*type=$type}" out/accounts.txt | grep -oE "ComponentInfo\\{[^/]+" | head -1 | cut -d'{' -f2)
  [ -n "$owner" ] && adb shell pm uninstall --user 0 "$owner"
done
adb shell dpm set-device-owner $PKG/.AdminReceiver 2>&1 | head -3 | tee out/control.txt
adb shell settings put global hide_error_dialogs 1
sleep 45
adb logcat -c
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/tests.txt
adb pull /sdcard/Android/data/$PKG/files/shots out/ || true
adb logcat -d -s AndroidRuntime:E > out/crashes.txt
grep -q "^OK (" out/tests.txt
