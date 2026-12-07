#!/usr/bin/env bash
# Runs on a Wear OS emulator: shows sample Fakarni reminders (English and Arabic) and
# saves screenshots of how they look on the watch to android/screenshots/watch/.
# The reminder is posted by the app on the watch itself; a paired phone's reminder is
# mirrored to the watch and drawn by the same watch screens.
set -u
OUT=screenshots/watch; mkdir -p "$OUT"
APK=app/build/outputs/apk/debug/app-debug.apk
WEAR_APK=wear/build/outputs/apk/debug/wear-debug.apk
PKG=com.fakarni.app

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1; echo "saved $1"; }
demo() { adb shell am broadcast -f 0x20 -n $PKG/.debug.DemoNotificationReceiver -a com.fakarni.app.DEMO_NOTIFICATION --es kind "$1" --es lang "${LOC:-en}"; }
read W H < <(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')
face() {   # back to the (awake) watch face
  # (the Back button on a watch face opens the app list, so turn the screen off and on instead)
  adb shell input keyevent KEYCODE_SLEEP; sleep 2
  adb shell input keyevent KEYCODE_WAKEUP; sleep 3
  adb shell input tap $((W/2)) $((H/2)); sleep 3   # a tap leaves the dim "ambient" face
}
open_list() {   # swipe up from the watch face until the notification list shows
  for i in 1 2 3 4; do
    adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/4)) 300; sleep 3
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml | grep -q 'content-desc="Notifications"' && return 0
    face
  done
  echo "notification list did not open"
}
swipe_up() { adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/4)) 300; }

tap_text() {   # tap the first element whose text or description contains $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
want = sys.argv[1]
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if want in (n.get('text') or '') or want in (n.get('content-desc') or ''):
        x1,y1,x2,y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)])
        print('tapped', want); break
else:
    print('NOT FOUND', want)
PY
}

set_locale() {   # whole watch + app language
  adb shell am broadcast -a com.android.intent.action.SET_LOCALE --es com.android.intent.extra.LOCALE "$1" com.android.customlocale2 || true
  adb shell cmd locale set-app-locales $PKG --locales "$1" || true
  sleep 5
}

echo "screen ${W}x${H}"
adb root >/dev/null 2>&1 || true
adb install -g "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell settings put global ambient_enabled 0 || true
adb shell settings put global ambient_tilt_to_wake 0 || true
adb shell input keyevent KEYCODE_WAKEUP
sleep 30   # let the watch finish its first-boot screens
face
shot 0-watch-face 1

for LOC in en ar; do
  set_locale "$LOC"
  adb shell getprop persist.sys.locale
  face
  demo clear; sleep 1

  # A place with several notes (Supermarket: bread, milk, eggs).
  demo list
  shot "$LOC-1-arrives" 1
  shot "$LOC-2-arrives-later" 4
  case "$LOC" in ar) T="السوبرماركت";; *) T="Supermarket";; esac
  face; open_list; shot "$LOC-2b-in-list" 1
  tap_text "$T"
  shot "$LOC-3-open" 3
  swipe_up; shot "$LOC-4-scrolled" 2
  swipe_up; shot "$LOC-5-buttons" 2
  face

  # A place with one note.
  demo clear; sleep 1
  demo single
  shot "$LOC-7-single-arrives" 2
  case "$LOC" in ar) T="الصيدلية";; *) T="Pharmacy";; esac
  face; open_list
  tap_text "$T"
  shot "$LOC-8-single-open" 3
  swipe_up; shot "$LOC-9-single-buttons" 2
  face

  # An urgent reminder ringing like an alarm, with Dismiss / Snooze.
  demo clear; sleep 1
  demo alarm
  shot "$LOC-11-alarm-arrives" 3
  case "$LOC" in ar) T="السوبرماركت";; *) T="Supermarket";; esac
  face; open_list
  tap_text "$T"
  shot "$LOC-12-alarm-open" 3
  swipe_up; shot "$LOC-13-alarm-buttons" 2
  demo clear; face

  # The notification list (swipe up from the watch face).
  demo list; sleep 6
  face
  open_list; shot "$LOC-10-list" 1
  adb shell dumpsys notification --noredact | grep -A3 "pkg=com.fakarni" | head -20
  face
done

# The Fakarni watch app (android/wear) ringing an urgent reminder as a real alarm.
# It has the same package name, so it replaces the phone app used above.
adb install -r -g "$WEAR_APK"; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
for LOC in en ar; do
  set_locale "$LOC"
  # Like a real watch on the wrist: the screen is off (or dim) when the alarm comes in.
  adb shell input keyevent KEYCODE_SLEEP; sleep 3
  adb shell am broadcast -f 0x20 -n $PKG/com.fakarni.app.wear.DemoAlarmReceiver -a com.fakarni.app.DEMO_ALARM --es lang "$LOC"
  sleep 6
  shot "$LOC-14-watch-alarm" 1
  echo "--- diagnostics ($LOC)"
  adb shell dumpsys notification --noredact | grep -B2 -A12 "pkg=com.fakarni" | grep -E "NotificationRecord|fullscreen|fullScreen|flags|importance|channel" | head -12
  adb shell appops get $PKG | grep -iE "FULL_SCREEN|POST_NOTIFICATION" || true
  adb logcat -d -t 400 | grep -iE "fakarni|full.?screen|Background activity|BAL_|Abort background" | tail -25
  echo "---"
  adb shell input keyevent KEYCODE_WAKEUP; shot "$LOC-14b-watch-alarm-awake" 3
  if ! adb shell dumpsys activity activities | grep -q "ResumedActivity.*WatchAlarmActivity"; then
    echo "alarm page not opened by itself; tapping the alarm notification"
    tap_text "$( [ "$LOC" = ar ] && echo الصيدلية || echo Pharmacy )"; sleep 3
  fi
  shot "$LOC-14c-watch-alarm-page" 1
  swipe_up; shot "$LOC-15-watch-alarm-buttons" 2
  adb shell dumpsys activity activities | grep -m3 "WatchAlarmActivity" || echo "alarm page not on screen"
  adb shell am broadcast -f 0x20 -n $PKG/com.fakarni.app.wear.DemoAlarmReceiver -a com.fakarni.app.DEMO_ALARM --es kind stop
  face
done

adb logcat -d -s Fakarni:V AndroidRuntime:E > "$OUT/log.txt" || true
