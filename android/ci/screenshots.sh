#!/usr/bin/env bash
# Drives the app in an emulator and saves screenshots of each screen to android/screenshots/.
set -u
OUT=screenshots; mkdir -p "$OUT"
APK=app/build/outputs/apk/release/app-release.apk

dismiss_anr() {  # the emulator has no GPU and can be slow; press "Wait" if Android asks
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "responding" /tmp/ui.xml; then echo "ANR dialog seen, pressing Wait"; tap_text_raw "Wait"; sleep 3; fi
}

tap_text() { dismiss_anr; tap_text_raw "$@"; }

tap_text_raw() {   # tap the center of the first UI element whose text or description matches $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" "${2:-0}" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
want, dx = sys.argv[1], int(sys.argv[2])
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if want in (n.get('text') or '') or want in (n.get('content-desc') or ''):
        x1,y1,x2,y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        x = (x1+x2)//2 if dx == 0 else dx
        subprocess.run(['adb','shell','input','tap',str(x),str((y1+y2)//2)])
        print('tapped', want); break
else:
    print('NOT FOUND', want)
PY
}
tap_exact() {   # tap the first element whose text is exactly $1 (e.g. an empty field's placeholder)
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if (n.get('text') or '').strip() == sys.argv[1]:
        x1,y1,x2,y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)]); print('tapped', sys.argv[1]); break
else:
    print('NOT FOUND', sys.argv[1])
PY
}
hide_kb() {   # Back hides the keyboard (ESC would close the whole editor sheet)
  if adb shell dumpsys input_method | grep -q "mInputShown=true"; then adb shell input keyevent 4; sleep 1; fi
}
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "saved $1"; }

adb emu geo fix 10.1815 36.8065
adb install -g "$APK"
adb shell pm grant com.fakarni.app android.permission.ACCESS_BACKGROUND_LOCATION || true
adb shell settings put system screen_off_timeout 600000
if [ "${THEME:-}" = "dark" ]; then adb shell cmd uimode night yes; sleep 3; fi
adb shell am start -n com.fakarni.app/.MainActivity
sleep 20
for i in 1 2 3; do dismiss_anr; sleep 2; done   # the slow emulator often shows "isn't responding" at boot
if [ -n "${LOCALE:-}" ] && [ "$LOCALE" != "en" ]; then
  # Use the app's own language menu, like a person would.
  case "$LOCALE" in ar) LABEL="العربية";; fr) LABEL="Français";; esac
  tap_text "Settings"; sleep 2; tap_text "$LABEL"; sleep 8
fi
shot 1-map 5

read W H < <(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')
dismiss_anr
adb shell input tap $((W/2)) $((H/2))   # map center = the phone's GPS position (Tunis)
shot 2-circle 6

if { [ -n "${LOCALE:-}" ] && [ "$LOCALE" != "en" ]; } || [ -n "${THEME:-}" ]; then
  # Quick run (other language or a theme check): just show the main screens.
  case "${LOCALE:-en}" in
    ar) NEXT="الوقت والتكرار"; LIST="التذكيرات"; URGENT="عاجل: يرنّ"; TRY="جرّبه"; DISMISS="إيقاف"
        WHAT="بماذا أذكّرك"; NOTE="ملاحظة (اختياري)"; ADD="أضف ملاحظة أخرى"; ITEM="ملاحظة";;
    fr) NEXT="Horaires et répétition"; LIST="Rappels"; URGENT="Urgent : sonner"; TRY="Essayer"; DISMISS="Arrêter"
        WHAT="De quoi dois-je"; NOTE="Note (facultatif)"; ADD="Ajouter une note"; ITEM="Note";;
    *) NEXT="Time & repeat options"; LIST="Reminders"; URGENT="Urgent: ring"; TRY="Try it"; DISMISS="Dismiss"
       WHAT="What should I remind you"; NOTE="Note (optional)"; ADD="Add another note"; ITEM="Note";;
  esac
  tap_text "$NEXT"; shot 3-editor 4
  # Fill in a name, a note and two more notes, so the alarm shows real content.
  # (adb can only type Latin letters, so the sample text is the same in every language.)
  tap_text "$WHAT"; adb shell input text "Pharmacy"; sleep 1
  tap_text "$NOTE"; adb shell input text "Pick%sup%sthe%sprescription"; sleep 1
  for w in Vitamins Plasters; do
    hide_kb; tap_text "$ADD"; sleep 1; tap_exact "$ITEM"; adb shell input text "$w"; sleep 1
  done
  hide_kb
  # Urgent reminders: switch it on, try the alarm, then see it over the lock screen.
  tap_text "$URGENT"; shot 3b-urgent-on 3
  tap_text "$TRY"; shot 9-alarm 5
  adb shell input keyevent 26; sleep 4          # screen off (locks the phone)
  adb shell input keyevent 224; sleep 1         # wake up: the alarm page is shown over the lock screen
  shot 9b-alarm-locked 4
  adb shell cmd statusbar expand-notifications 2>/dev/null; shot 9c-alarm-notification 3
  adb shell cmd statusbar collapse 2>/dev/null; sleep 2
  tap_text "$DISMISS"; sleep 3
  adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
  tap_text "$LIST"; shot 5-list 4
  adb logcat -d -s Fakarni:V > "$OUT/fakarni-log.txt" || true
  exit 0
fi

tap_text "What should I remind you"
for w in Buy %sbread; do adb shell input text "$w"; sleep 2; dismiss_anr; done
adb shell input keyevent 111   # hide keyboard (ESC)
sleep 1
shot 2b-quick-card 1
tap_text "Time & repeat options"
sleep 3
tap_text "Only between certain hours" $((W - 120))
tap_text "Remind me only once" $((W - 120))   # off, so the test can fire twice
shot 3-editor 2

# Walk away before saving, so we start outside the circle.
adb emu geo fix 10.2300 36.8400; sleep 6
tap_text "Save"
shot 4-saved 3

tap_text "Reminders"
shot 5-list 3
adb shell input keyevent 4   # close the list

# Search: type a place and show the suggestions (or the error).
tap_text "Search"; sleep 3
adb shell input text "Tunis"; sleep 6
shot 8-search 2
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2

# Test 1, app open: walk back into the circle.
for i in $(seq 1 6); do adb emu geo fix 10.1815 36.8065; sleep 2; done
adb shell cmd statusbar expand-notifications
shot 6-notification-app-open 3
adb shell cmd statusbar collapse

# Test 2, app closed: go home, leave, come back, wait for Android's geofencing.
adb shell input keyevent 3   # HOME
adb shell svc power stayon true
for i in $(seq 1 26); do adb emu geo fix 10.2300 36.8400; sleep 5; done   # > 2 min, past the repeat guard
for i in $(seq 1 24); do adb emu geo fix 10.1815 36.8065; sleep 5; done
adb shell cmd statusbar expand-notifications
shot 7-notification-app-closed 3

# Keep the Google Maps messages, to diagnose a blank map (bad key, API not enabled, etc.)
adb logcat -d -s Fakarni:V AndroidRuntime:E ActivityManager:E > "$OUT/fakarni-log.txt" || true
adb logcat -d | grep -iE "Google Maps|Authorization|API key|API_KEY|maps_api|MapsInitializer|gmm|Ensure that the" > "$OUT/maps-log.txt" || true
