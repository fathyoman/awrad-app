#!/usr/bin/env bash
# Supervisor screens on the already-published review APK (no rebuild):
#   admin-1-row-menu    long-press a drawer row -> «غيّر صورة الصف»
#   admin-2-row-changed the same row after a picture was picked from the phone
#   admin-3-pending     «اللي هيتنشر ومقارنة بالمنشور»
#   admin-4-preview     «معاينة على مقاسات شاشات»
#   admin-5-block-style «شكل البلوك» menu
# Everything lands in results/ so the workflow artifact carries it.
set -u
P=com.fathyoman.awrad
RES=results
mkdir -p "$RES"
TAG="${TAG:-review-1489}"
LOG="$RES/admin-steps.txt"
: > "$LOG"

say() { echo "$*" | tee -a "$LOG"; }

shot() {  # shot <name>
  adb exec-out screencap -p > "$RES/$1.png" 2>/dev/null || true
  say "shot $1 $(stat -c%s "$RES/$1.png" 2>/dev/null)"
}

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
}

xy() {  # xy <substring> -> "x y" of the first matching text node
  dump
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
try:
    t = open('/tmp/ui.xml', encoding='utf-8').read()
except Exception:
    sys.exit(0)
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', t):
    if want in m.group(1):
        a = list(map(int, m.groups()[1:]))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
PY
}

tap_text() {  # tap_text <substring>
  local c
  c=$(xy "$1")
  if [ -n "$c" ]; then
    adb shell input tap $c
    say "tap '$1' -> $c"
  else
    say "MISS '$1'"
  fi
  sleep 3
}

first_row() {  # first big clickable picture (drawer rows are images, no text)
  dump
  python3 - <<'PY'
import re
try:
    t = open('/tmp/ui.xml', encoding='utf-8').read()
except Exception:
    raise SystemExit(0)
best = None
for m in re.finditer(r'<node[^>]*>', t):
    n = m.group(0)
    if 'clickable="true"' not in n:
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not b:
        continue
    a = list(map(int, b.groups()))
    w, h = a[2] - a[0], a[3] - a[1]
    if w > 500 and 90 < h < 400 and a[1] > 150:
        if best is None or a[1] < best[1]:
            best = ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
if best:
    print(best[0], best[1])
PY
}

say "=== admin shots from release $TAG ==="
curl -sSL --retry 3 -o /tmp/review.apk \
  "https://github.com/fathyoman/awrad-updates/releases/download/${TAG}/awrad.apk" || true
ls -l /tmp/review.apk >> "$LOG" 2>&1
adb uninstall $P >/dev/null 2>&1 || true
adb install -r -g /tmp/review.apk 2>&1 | tee -a "$LOG"
adb root >/dev/null 2>&1 || true
sleep 3
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1
adb shell wm size >> "$LOG" 2>&1
adb logcat -c >/dev/null 2>&1

# a picture to pick, so the row really gets a new image
python3 - <<'PY'
import zlib, struct
W, H = 900, 500
rows = []
for y in range(H):
    row = bytearray([0])
    for x in range(W):
        row += bytes((20 + (x * 180) // W, 90 + (y * 120) // H, 60))
    rows.append(bytes(row))
raw = b''.join(rows)
def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)
png = (b'\x89PNG\r\n\x1a\n'
       + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 2, 0, 0, 0))
       + chunk(b'IDAT', zlib.compress(raw, 6)) + chunk(b'IEND', b''))
open('/tmp/row.png', 'wb').write(png)
print('test picture bytes', len(png))
PY
adb push /tmp/row.png /sdcard/Pictures/row.png >/dev/null 2>&1
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE \
  -d file:///sdcard/Pictures/row.png >/dev/null 2>&1

# supervisor session without a PIN: the app's own prefs key
adb shell am start -n $P/.MenuActivity >/dev/null 2>&1
sleep 15
adb shell am force-stop $P
sleep 2
UID_APP=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
FUT=$(python3 -c "import time;print(int(time.time()*1000)+86400000)")
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><long name="adminUntil" value="%s" /></map>\n' "$FUT" > /tmp/awrad.xml
adb shell mkdir -p /data/data/$P/shared_prefs
adb push /tmp/awrad.xml /data/data/$P/shared_prefs/awrad.xml >/dev/null 2>&1
adb shell chown $UID_APP:$UID_APP /data/data/$P/shared_prefs/awrad.xml
adb shell chmod 660 /data/data/$P/shared_prefs/awrad.xml
adb shell restorecon /data/data/$P/shared_prefs/awrad.xml >/dev/null 2>&1
say "admin session prefs written (uid $UID_APP)"

# ---- 1 + 2) row picture
adb shell am start -n $P/.MenuActivity >/dev/null 2>&1
sleep 15
adb shell input swipe 5 1200 800 1200 300
sleep 4
shot admin-0-drawer
R=$(first_row)
say "row at '$R'"
if [ -n "$R" ]; then
  adb shell input swipe $R $R 900
  sleep 4
fi
shot admin-1-row-menu
tap_text "غيّر صورة الصف"
shot admin-1b-picker
tap_text "row.png"
sleep 6
shot admin-2-row-changed
adb shell input keyevent 4 >/dev/null 2>&1
sleep 2

# ---- 3 + 4) what will be published, and the size preview
adb shell am start -n $P/.AdminAuditActivity >/dev/null 2>&1
sleep 10
shot admin-2b-audit
if [ -z "$(xy 'اللي هيتنشر')" ]; then
  say "audit screen not reachable directly; going through settings"
  adb shell am start -n $P/.SettingsActivity >/dev/null 2>&1
  sleep 8
  tap_text "مركز المشرف"
  sleep 5
  tap_text "بحث وفحص ومعاينة"
  sleep 6
fi
tap_text "اللي هيتنشر"
sleep 6
shot admin-3-pending
adb shell input keyevent 4 >/dev/null 2>&1
sleep 4
tap_text "معاينة على مقاسات شاشات"
sleep 4
R2=$(xy "الجزء")
if [ -z "$R2" ]; then R2=$(first_row); fi
if [ -n "$R2" ]; then adb shell input tap $R2; say "preview page -> $R2"; fi
sleep 8
shot admin-4-preview

# ---- 5) block look
adb shell am start -n $P/.PageActivity --es page drs2x >/dev/null 2>&1
sleep 10
tap_text "✦"
shot admin-4b-page-menu
tap_text "شكل البلوك"
sleep 4
shot admin-5a-block-pick
tap_text "الجزء 1"
sleep 4
shot admin-5-block-style

adb logcat -d -b crash | tail -40 > "$RES/admin-crash.txt" 2>&1
adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E 'mResumedActivity' >> "$LOG" 2>&1
say "=== admin shots done ==="
ls -l "$RES" | tail -20
