#!/usr/bin/env bash
# Shared UI helpers for the emulator legs. One copy, sourced by every leg, so a
# label change is fixed in one place instead of three.
# Expects: PKG, RES (results dir), and adb on PATH.

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
}

ui_has() {  # ui_has <substring> -> 0 when the current screen or dialog shows it
  dump
  grep -q -- "$1" /tmp/ui.xml
}

tap_text() {  # tap_text <substring>
  dump
  local xy
  xy=$(python3 tools/emu_tap.py "$1")
  if [ -n "$xy" ]; then
    adb shell input tap $xy
    return 0
  fi
  return 1
}

field_tap() {  # field_tap <index> -> tap the Nth EditText
  dump
  local xy
  xy=$(python3 tools/emu_field.py "$1")
  if [ -n "$xy" ]; then
    adb shell input tap $xy
    return 0
  fi
  return 1
}

clear_field() {  # clear_field <index>: tap the field and delete what is in it
  local idx="${1:--1}" xy i
  xy=$(python3 tools/emu_field.py "$idx")
  if [ -z "$xy" ]; then return 1; fi
  adb shell input tap $xy
  sleep 1
  adb shell input keyevent 123 >/dev/null 2>&1   # MOVE_END
  for i in 1 2 3 4 5 6 7 8 9 10 11 12; do adb shell input keyevent 67 >/dev/null 2>&1; done
  sleep 1
}

# how many PIN fields actually hold something. The PIN dialog masks its fields, so the dump
# shows bullets (••••), never the digits: counting text="4317" always came back 0 and failed
# a step where both fields had in fact taken the PIN. A field counts when it has any text at
# all, masked or not, so an empty field still fails the check.
filled_fields() {
  python3 -c "import re; x = open('/tmp/ui.xml', encoding='utf-8').read(); nodes = re.findall(r'<node[^>]*?class=\"android.widget.EditText\"[^>]*?>', x); print(sum(1 for m in nodes if re.search(r'text=\"[^\"]+\"', m)))"
}

type_into() {  # type_into <text> [index]; index defaults to the last field (-1)
  local t="$1" idx="${2:--1}" xy
  dump
  if ! grep -q 'focused="true"[^>]*class="[^"]*EditText\|class="[^"]*EditText"[^>]*focused="true"' /tmp/ui.xml; then
    xy=$(python3 tools/emu_field.py "$idx")
    if [ -n "$xy" ]; then
      adb shell input tap $xy
      sleep 1
    fi
  fi
  adb shell input text "$t"
  sleep 1
}

type_twice() {  # type_twice <text>: the set-a-PIN dialog has two fields
  local t="$1" n
  type_into "$t" -2
  adb shell input keyevent 61   # TAB: the second field
  sleep 1
  adb shell input text "$t"
  sleep 1
  dump
  n=$(filled_fields)
  if [ "$n" -lt 2 ]; then
    # TAB did not reach the second field: clear both and type each one by hand
    clear_field -2; adb shell input text "$t"; sleep 1
    clear_field -1; adb shell input text "$t"; sleep 1
    dump
    n=$(filled_fields)
  fi
  [ "$n" -ge 2 ]
}

tap_button() {  # tap_button <text>; closes the keyboard first when the button is not reachable
  if tap_text "$1"; then return 0; fi
  adb shell input keyevent 4 >/dev/null 2>&1
  sleep 1
  tap_text "$1"
}

screen_size() {  # "W H" from the device, never hardcoded
  adb shell wm size 2>/dev/null | tr -d "\r" | awk -F": " '/Override|Physical/ {split($2,a,"x"); w=a[1]; h=a[2]} END {print w+0, h+0}'
}

scroll_to() {  # scroll_to <substring>; swipes the list until the row is on screen
  local i W H X Y1 Y2
  set -- "$1" $(screen_size)
  W="${2:-320}"; H="${3:-640}"; X=$(( W / 2 )); Y1=$(( H * 85 / 100 )); Y2=$(( H * 25 / 100 ))
  for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    if ui_has "$1"; then return 0; fi
    adb shell input swipe "$X" "$Y1" "$X" "$Y2" 300 >/dev/null 2>&1
    sleep 1
  done
  ui_has "$1"
}

tap_row() {  # tap_row <substring>: scroll to it, then tap it
  scroll_to "$1" || return 1
  tap_text "$1"
}

focused() { adb shell dumpsys window 2>/dev/null | grep -i 'mCurrentFocus' | tail -1; }

launch() {  # launch <Activity> [seconds]
  local A="$1" WAIT="${2:-8}" i SO
  for i in 1 2 3 4; do
    SO=$(adb shell am start -n "$PKG/.$A" 2>&1 | tr -d '\r' | head -2 | tr '\n' ' ')
    echo "   am start $A: $SO"
    sleep "$WAIT"
    if focused | grep -q "$PKG"; then
      echo "   $A focused on attempt $i"
      return 0
    fi
    dump
    if grep -q 'keeps stopping\|has stopped' /tmp/ui.xml 2>/dev/null; then
      tap_text 'Close app' || true
      sleep 1
    fi
    echo "   $A not focused on attempt $i (focus: $(focused | tr -d '\r'))"
  done
  return 1
}

keep_evidence() {  # keep_evidence <tag>
  cp /tmp/ui.xml "$RES/ui-$1.xml" 2>/dev/null || true
  adb logcat -d -t 400 > "$RES/logcat-$1.txt" 2>/dev/null || true
}

shot() { adb exec-out screencap -p > "$RES/$1.png" 2>/dev/null || true; }
