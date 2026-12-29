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
sleep 90
python3 ci/growth-hq/server.py & HQ=$!
adb reverse tcp:8787 tcp:8787
adb shell cmd role add-role-holder android.app.role.BROWSER $PKG
adb shell cmd notification allow_listener $PKG/$PKG.InboxService
# One calendar entry, three days from now at 10:00.
CAL="content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=check&account_type=LOCAL"
adb shell "content insert --uri '$CAL' --bind account_name:s:check --bind account_type:s:LOCAL --bind name:s:check --bind calendar_displayName:s:check --bind calendar_color:i:255 --bind calendar_access_level:i:700 --bind ownerAccount:s:check --bind visible:i:1 --bind sync_events:i:1"
CID=$(adb shell "content query --uri content://com.android.calendar/calendars --projection _id" | grep -oE "_id=[0-9]+" | tail -1 | cut -d= -f2)
AT=$(( ($(date -u +%s) / 86400 + 3) * 86400 + 36000 ))000
adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$CID --bind title:s:Lunch --bind dtstart:l:$AT --bind dtend:l:$((AT + 3600000)) --bind eventTimezone:s:UTC"
adb logcat -c
adb logcat -G 8M
home() { adb shell am instrument -w -e class $PKG.HomeTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/tests.txt; }
home
adb logcat -d -v time | grep -iE "AndroidRuntime|DEBUG  |libc  |Killing|has died|force stop|doomless.*(crash|died)|TestRunner|SIGNAL" | tail -400 > out/log.txt
# Now and then Android itself stops the app in the first seconds. That gets one more try; a failing test does not.
if ! grep -qE "^(OK|Tests run)" out/tests.txt; then cp out/tests.txt out/tests-first.txt; sleep 20; home; adb logcat -d -v time | grep -iE "AndroidRuntime|DEBUG  |Killing|has died|force stop|TestRunner" | tail -400 > out/log2.txt; fi
# The update replaces the app that is being tested, so this run is meant to be cut off.
BEFORE=$(adb shell dumpsys package $PKG | grep -m1 -oE "versionCode=[0-9]+" | cut -d= -f2)
adb shell am instrument -w -e class $PKG.UpdateTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/update.txt
sleep 45
AFTER=$(adb shell dumpsys package $PKG | grep -m1 -oE "versionCode=[0-9]+" | cut -d= -f2)
adb shell am start -W $PKG/.MainActivity; sleep 8
LOCK=$(adb shell dumpsys user | grep -c no_install_apps)
echo "before=$BEFORE after=$AFTER locked_again=$LOCK running=$(adb shell pidof $PKG)" | tee -a out/update.txt
adb exec-out screencap -p > out/after-update.png
kill $HQ
adb pull /sdcard/Android/data/$PKG/files/shots out/ || true
adb logcat -d -s AndroidRuntime:E > out/crashes.txt
grep -q "^OK (" out/tests.txt && [ "$AFTER" = "$((BEFORE + 1))" ] && [ "$LOCK" -gt 0 ]
