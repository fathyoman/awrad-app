#!/usr/bin/env bash
# leg0 (learnings batch): does a password the app says it saved survive a real
# process kill?
#
# The bug Fathy reported: "كلمة سر المشرف والمطور بتقول تم الحفظ وهي مش بتتحفظ".
# This leg drives the two screens he uses, kills the process with am force-stop
# (a real kill, not a screen reopen), starts the app again, and checks whether
# the gate accepts the password it said it saved.
#
# Written to FAIL on the code as it stands today and to PASS after the fix, so a
# green run later means something. Every line it prints is also written to
# results/save-kill.txt, and the screenshots go to results/.
set -u
PKG=com.fathyoman.awrad
RES=results
mkdir -p "$RES"
OUT="$RES/save-kill.txt"
: > "$OUT"
FAIL=0
ADMIN_PW="${ADMIN_PW:-4317}"
DEV_PW="${DEV_PW:-awrad123}"

log() { echo "$*" | tee -a "$OUT"; }
ok() { log "SAVE-KILL ok   — $*"; }
bad() { log "SAVE-KILL FAIL — $*"; FAIL=1; }

shot() { adb exec-out screencap -p > "$RES/$1.png" 2>/dev/null || true; }

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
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

field_tap() {  # field_tap <index>
  dump
  local xy
  xy=$(python3 tools/emu_field.py "$1")
  if [ -n "$xy" ]; then
    adb shell input tap $xy
    return 0
  fi
  return 1
}

ui_has() {  # ui_has <substring> -> 0 when the current screen (or an open dialog) shows it
  dump
  grep -q -- "$1" /tmp/ui.xml
}

tap_button() {  # tap_button <text>; closes the keyboard first when the button is not reachable
  if tap_text "$1"; then return 0; fi
  adb shell input keyevent 4 >/dev/null 2>&1   # BACK closes the keyboard, not the dialog
  sleep 1
  tap_text "$1"
}

screen_size() {  # screen_size -> "W H" from the device, never hardcoded
  adb shell wm size 2>/dev/null | tr -d "\r" | awk -F": " '/Override|Physical/ {split($2,a,"x"); w=a[1]; h=a[2]} END {print w+0, h+0}'
}

scroll_to() {  # scroll_to <substring>; swipes the list until the row is on screen
  local i W H X Y1 Y2
  set -- "$1" $(screen_size)
  W="${2:-320}"; H="${3:-640}"; X=$(( W / 2 )); Y1=$(( H * 85 / 100 )); Y2=$(( H * 25 / 100 ))
  for i in 1 2 3 4 5 6 7 8 9 10; do
    if ui_has "$1"; then return 0; fi
    adb shell input swipe "$X" "$Y1" "$X" "$Y2" 300 >/dev/null 2>&1
    sleep 1
  done
  ui_has "$1"
}

focused() { adb shell dumpsys window 2>/dev/null | grep -i 'mCurrentFocus' | tail -1; }

launch() {  # launch <Activity> [seconds]; a cold start after pm clear can die (native WebView death)
  local A="$1" WAIT="${2:-8}" i
  for i in 1 2 3 4; do
    local SO
    SO=$(adb shell am start -n "$PKG/.$A" 2>&1 | tr -d '\r' | head -2 | tr '\n' ' ')
    log "   am start $A: $SO"
    sleep "$WAIT"
    if focused | grep -q "$PKG"; then
      log "   $A focused on attempt $i"
      return 0
    fi
    dump
    if grep -q 'keeps stopping\|has stopped' /tmp/ui.xml 2>/dev/null; then
      tap_text 'Close app' || true
      sleep 1
    fi
    log "   $A not focused on attempt $i (focus: $(focused | tr -d '\r'))"
  done
  return 1
}

keep_evidence() {  # keep_evidence <tag>: the dump and the last logcat lines, for a failure we cannot see
  cp /tmp/ui.xml "$RES/ui-$1.xml" 2>/dev/null || true
  adb logcat -d -t 300 > "$RES/logcat-$1.txt" 2>/dev/null || true
}

# ---------------------------------------------------------------- apk facts
# The build facts Main asked for, measured on the artifact this job built.
APK="${FIXED_APK:-build/fixed.apk}"
BT="${BT:-$ANDROID_HOME/build-tools/33.0.2}"
log "== apk facts ($APK)"
{
  echo "apk: $APK"
  if [ -f "$APK" ]; then
    echo "size: $(stat -c %s "$APK") bytes"
    sha256sum "$APK"
    if [ -x "$BT/aapt2" ]; then
      "$BT/aapt2" dump badging "$APK" | grep -E '^package:'
    elif command -v aapt2 >/dev/null 2>&1; then
      aapt2 dump badging "$APK" | grep -E '^package:'
    else
      echo "aapt2: not found, package line skipped"
    fi
    if [ -x "$BT/apksigner" ]; then
      "$BT/apksigner" verify --print-certs "$APK" | grep -E 'Signer #1 certificate (SHA-256 digest|DN)'
    elif command -v apksigner >/dev/null 2>&1; then
      apksigner verify --print-certs "$APK" | grep -E 'Signer #1 certificate (SHA-256 digest|DN)'
    else
      echo "apksigner: not found, cert skipped"
    fi
  else
    echo "MISSING: the build produced no apk at $APK"
  fi
} 2>&1 | tee -a "$OUT" | sed 's/^/   /'

adb root >/dev/null 2>&1 || true
adb wait-for-device
sleep 2
adb install -r -g "$APK" >/dev/null 2>&1 || log "note: install -r returned non-zero (already installed is fine)"

# ------------------------------------------------------------- baseline
# Opening times on this emulator, recorded once so later changes have a number
# to be compared against (docs/DECISIONS.md, docs/LESSONS.md).
log "== baseline: screen open times (am start -W, ms)"
: > "$RES/baseline.txt"
for A in MainActivity MenuActivity LibraryActivity PageActivity; do
  adb shell am force-stop $PKG >/dev/null 2>&1
  sleep 1
  if [ "$A" = "PageActivity" ]; then
    OUTL=$(adb shell am start -W -n "$PKG/.$A" -e page a444 2>&1 | tr -d '\r')
  else
    OUTL=$(adb shell am start -W -n "$PKG/.$A" 2>&1 | tr -d '\r')
  fi
  T=$(echo "$OUTL" | awk -F': ' '/TotalTime/ {print $2; exit}')
  echo "$A totalTimeMs=${T:-?}" >> "$RES/baseline.txt"
  log "   $A totalTimeMs=${T:-?}"
  adb shell am force-stop $PKG >/dev/null 2>&1
done

# ============================================ leg A: the admin password
log "== leg A: admin password (تغيير كلمة مرور المشرف) then force-stop"
adb shell pm clear $PKG >/dev/null 2>&1
if ! launch CenterActivity 8; then
  keep_evidence admin-center-not-started
  bad "admin: CenterActivity never came to the front (see results/logcat-admin-center-not-started.txt)"
fi
shot 01-admin-center
if ! tap_text 'تغيير كلمة مرور المشرف'; then
  shot 01b-admin-row-missing
  keep_evidence admin-row-missing
  bad "admin: the row 'تغيير كلمة مرور المشرف' is not on the admin center screen"
else
  sleep 3
  shot 02-admin-dialog
  if field_tap 0; then
    sleep 1
    adb shell input text "$ADMIN_PW"
    sleep 1
    shot 02b-admin-typed
    if tap_button 'حفظ'; then
      sleep 2
      shot 03-admin-saved
      log "   saved through the screen; killing the process now"
    else
      bad "admin: the save button was not found in the password dialog"
    fi
  else
    bad "admin: the password field was not found in the dialog"
  fi
fi

adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2

# storage evidence after the kill: which keys actually landed on disk
adb shell cat "/data/data/$PKG/shared_prefs/awrad_pin.xml" > "$RES/prefs-awrad_pin.xml" 2>/dev/null \
  || echo "unreadable" > "$RES/prefs-awrad_pin.xml"
adb shell cat "/data/data/$PKG/shared_prefs/awrad.xml" 2>/dev/null | grep -o 'name="password"' \
  > "$RES/prefs-awrad-password-key.txt" || true
PINKEY=$(grep -c 'pin_hash_v1' "$RES/prefs-awrad_pin.xml" 2>/dev/null || echo 0)
PWKEY=$(grep -c 'name="password"' "$RES/prefs-awrad-password-key.txt" 2>/dev/null || echo 0)
log "   after kill: awrad_pin.xml has pin_hash_v1 x$PINKEY; awrad.xml has the legacy key 'password' x$PWKEY"

adb shell am start -n "$PKG/.SettingsActivity" >/dev/null 2>&1
sleep 5
if ! tap_text 'تفعيل وضع المشرف'; then
  shot 04a-admin-gate-row-missing
  keep_evidence admin-gate-row-missing
  bad "admin: the gate row 'تفعيل وضع المشرف' was not found in settings"
else
  sleep 3
  shot 04-admin-gate
  if ui_has 'اضبط الرقم السري'; then
    bad "admin: after a real kill the gate asks to CREATE a password (اضبط الرقم السري) instead of asking for the one the app said it saved"
  elif ui_has 'الرقم السري'; then
    field_tap 0 || true
    sleep 1
    adb shell input text "$ADMIN_PW"
    sleep 1
    if tap_button 'دخول'; then
      sleep 3
      shot 05-admin-gate-entered
      if focused | grep -q 'AdminHubActivity'; then
        ok "admin: the password the app saved opens the gate after a real process kill"
      else
        bad "admin: the gate did not open after typing the saved password (focus: $(focused | tr -d '\r'))"
      fi
    else
      bad "admin: the enter button (دخول) was not found in the gate dialog"
    fi
  else
    bad "admin: tapping the gate row opened no password dialog"
  fi
fi

# ============================================ leg B: the developer password
log "== leg B: developer password (نسخة مطوّر) then force-stop"
adb shell pm clear $PKG >/dev/null 2>&1
if ! launch SettingsActivity 8; then
  keep_evidence dev-settings-not-started
  bad "dev: SettingsActivity never came to the front"
fi
if ! scroll_to 'نسخة مطوّر'; then
  shot 06a-dev-row-missing
  keep_evidence dev-row-missing
  bad "dev: the row 'نسخة مطوّر' was not reachable in settings"
else
  tap_text 'نسخة مطوّر' || true
  sleep 3
  shot 06-dev-dialog
  if ui_has 'إنشاء بصمة كلمة السر'; then
    tap_text 'إنشاء بصمة كلمة السر' || true
    sleep 3
    shot 07-dev-create
    if field_tap 0; then
      sleep 1
      adb shell input text "$DEV_PW"
      sleep 1
      field_tap 1 || true
      sleep 1
      adb shell input text "$DEV_PW"
      sleep 1
      shot 07b-dev-typed
      if tap_button 'إنشاء'; then
        sleep 3
        shot 08-dev-created
        tap_text 'إغلاق' || true
        log "   created through the screen; killing the process now"
      else
        bad "dev: the create button was not found"
      fi
    else
      bad "dev: the two password fields were not found"
    fi
  else
    log "   note: the dialog did not offer 'إنشاء بصمة كلمة السر' (already set on this install?)"
  fi
fi

adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2
adb shell cat "/data/data/$PKG/shared_prefs/awrad_dev.xml" > "$RES/prefs-awrad_dev.xml" 2>/dev/null \
  || echo "unreadable" > "$RES/prefs-awrad_dev.xml"
DEVKEY=$(grep -c 'verifier' "$RES/prefs-awrad_dev.xml" 2>/dev/null || echo 0)
log "   after kill: awrad_dev.xml has a stored verifier x$DEVKEY"

adb shell am start -n "$PKG/.SettingsActivity" >/dev/null 2>&1
sleep 5
if ! scroll_to 'نسخة مطوّر'; then
  keep_evidence dev-row-missing-after-kill
  bad "dev: the row 'نسخة مطوّر' was not reachable after the kill"
else
  tap_text 'نسخة مطوّر' || true
  sleep 3
  shot 09-dev-after-kill
  if ui_has 'لم تُضبط كلمة السر بعد'; then
    bad "dev: after creating a password and a real kill the app still says no password is set (لم تُضبط كلمة السر بعد) — nothing was stored"
  elif field_tap 0; then
    sleep 1
    adb shell input text "$DEV_PW"
    sleep 1
    if tap_button 'فتح'; then
      sleep 3
      shot 10-dev-unlocked
      # the screen recreates after unlocking and can land back at the top, so put the
      # row on screen again before reading it (the assertion itself is unchanged)
      scroll_to 'نسخة مطوّر' || true
      if ui_has 'مفعّلة'; then
        ok "dev: the password created before the kill unlocks the developer edition after it"
      elif adb shell cat "/data/data/$PKG/shared_prefs/awrad_dev.xml" 2>/dev/null | grep -q 'name="on" value="true"'; then
        ok "dev: the password created before the kill unlocks the developer edition after it (state read from awrad_dev.xml)"
      else
        bad "dev: the developer edition did not turn on after typing the saved password"
      fi
    else
      bad "dev: the open button (فتح) was not found"
    fi
  else
    bad "dev: no password field after reopening the developer row"
  fi
fi

log "== summary"
if [ "$FAIL" -eq 0 ]; then
  log "SAVE-KILL: PASS (both passwords survived a real force-stop)"
else
  log "SAVE-KILL: FAIL (see the lines above; results/ has the screenshots)"
fi
exit "$FAIL"
