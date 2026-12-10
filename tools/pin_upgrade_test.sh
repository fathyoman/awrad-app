#!/usr/bin/env bash
# Review item #3, the only proof Fathy accepts for it: the real path, on the emulator.
#   1.495 installed, a PIN set through the gate, the fixed build installed over it,
#   then admin opened with the same PIN.
#
# It also asserts the other half of the same item: once a PIN is set, the shipped
# default 213193 must NOT open admin.
#
# Every failure line names #3, so a red run says which item broke without the log.
# Usage: bash tools/pin_upgrade_test.sh <old-1495.apk> <fixed.apk>
set -u
PKG=com.fathyoman.awrad
RES=results
mkdir -p "$RES"
OUT="$RES/assert-#3.txt"
: > "$OUT"
FAIL=0
PIN="${PIN:-4317}"
SHIPPED_DEFAULT=213193
OLD="${1:?the 1.495 apk is required: this item cannot be proven without it}"
NEW="${2:?the fixed apk is required}"
. tools/emu_ui.sh

log() { echo "$*" | tee -a "$OUT"; }
ok()  { log "ASSERT #3 ok   - $*"; }
bad() { log "ASSERT #3 FAIL - $*"; FAIL=1; }

install_apk() {  # install_apk <apk> <label>; prints the literal adb line on failure
  local out
  out=$(adb install -r -g "$1" 2>&1 | tr -d '\r' | tail -3)
  log "   install $2: $(echo "$out" | tr '\n' ' ')"
  echo "$out" | grep -qi 'Success' || { bad "$2 did not install ($(echo "$out" | tr '\n' ' '))"; return 1; }
  return 0
}

# ------------------------------------------------------------------ 1.495
log "== #3: install 1.495, set the PIN through the gate, update, open admin with it"
adb shell pm clear $PKG >/dev/null 2>&1
adb uninstall $PKG >/dev/null 2>&1
install_apk "$OLD" "1.495" || exit 1

if ! launch SettingsActivity 8; then
  keep_evidence pin-old-settings
  bad "1.495 settings never came to the front (focus: $(focused | tr -d '\r'))"
  exit 1
fi
shot 30-1495-settings
if ! tap_row 'تفعيل وضع المشرف'; then
  shot 31-1495-gate-row-missing
  keep_evidence pin-old-gate-row
  bad "1.495: the gate row 'تفعيل وضع المشرف' was not found in settings"
  exit 1
fi
sleep 2
shot 32-1495-set-pin-dialog
if ! ui_has 'اضبط الرقم السري'; then
  keep_evidence pin-old-not-set-dialog
  bad "1.495: a fresh install did not offer to set a PIN (expected 'اضبط الرقم السري')"
  exit 1
fi
if ! type_twice "$PIN"; then
  keep_evidence pin-old-type
  bad "1.495: the two PIN fields did not both take the PIN"
  exit 1
fi
shot 33-1495-pin-typed
if ! tap_button 'حفظ'; then bad "1.495: the save button was not found in the PIN dialog"; exit 1; fi
sleep 4
shot 34-1495-after-save
if focused | grep -q 'AdminHubActivity'; then
  ok "1.495 accepted the PIN and opened the admin centre, so the PIN is saved on that build"
else
  bad "1.495 did not open the admin centre after saving the PIN (focus: $(focused | tr -d '\r'))"
  keep_evidence pin-old-save
  exit 1
fi
adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2

# ------------------------------------------------------------- the update
install_apk "$NEW" "the fixed build" || exit 1
adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2

# ------------------------------------- after the update: the gate must ask for the PIN
if ! launch SettingsActivity 8; then
  keep_evidence pin-new-settings
  bad "the fixed build's settings never came to the front"
  exit 1
fi
shot 35-fixed-settings
# Saving the PIN on 1.495 also started an admin session, and it lasts an hour, so the fixed
# build comes up already unlocked and there is no gate to ask for anything. End the session
# the way a user does - the "إنهاء وضع المشرف" row - and the gate has to ask again.
if ! ui_has 'تفعيل وضع المشرف'; then
  if tap_row 'إنهاء وضع المشرف'; then
    echo "   ended the admin session the 1.495 save started, so the gate locks again"
    sleep 2
    # am start alone lands on the instance already on top and the screen keeps its old rows,
    # so stop the app first: the settings then rebuild in their locked form
    adb shell am force-stop $PKG >/dev/null 2>&1
    sleep 1
    launch SettingsActivity 6 || true
    shot 35b-fixed-settings-after-ending-session
  else
    echo "   note: neither the gate row nor the end-session row was found in settings"
  fi
fi
if ! tap_row 'تفعيل وضع المشرف'; then
  shot 36-fixed-gate-row-missing
  keep_evidence pin-new-gate-row
  bad "the fixed build: the gate row 'تفعيل وضع المشرف' was not found in settings"
  exit 1
fi
sleep 2
shot 37-fixed-gate
if ui_has 'اضبط الرقم السري'; then
  bad "after the update the gate asked to SET a new PIN instead of asking for the saved one: the PIN was deleted by the update"
  keep_evidence pin-new-wiped
  exit 1
fi
if ! ui_has 'الرقم السري'; then
  bad "after the update the gate showed no PIN field at all"
  keep_evidence pin-new-no-dialog
  exit 1
fi
ok "after the update the gate asks for the saved PIN instead of asking to set a new one"

# ------------------------------- the shipped default must not open it any more
type_into "$SHIPPED_DEFAULT" -1
tap_button 'دخول' || true
sleep 4
shot 38-fixed-shipped-default
if focused | grep -q 'AdminHubActivity'; then
  bad "the shipped default $SHIPPED_DEFAULT opened admin while a PIN is set"
else
  ok "the shipped default $SHIPPED_DEFAULT does not open admin while a PIN is set"
fi
adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2

# ------------------------------------------- the real path: the same PIN opens it
if ! launch SettingsActivity 8; then
  bad "settings did not come back for the last step"
  exit 1
fi
if ! tap_row 'تفعيل وضع المشرف'; then
  bad "the gate row was not found for the last step"
  exit 1
fi
sleep 2
if ui_has 'اضبط الرقم السري'; then
  bad "the gate asked to set a PIN again on the last step"
  exit 1
fi
type_into "$PIN" -1
shot 39-fixed-pin-typed
if ! tap_button 'دخول'; then bad "the enter button 'دخول' was not found"; exit 1; fi
sleep 4
shot 40-fixed-admin-opened
if focused | grep -q 'AdminHubActivity'; then
  ok "the PIN set on 1.495 opens admin on the fixed build after a real update"
else
  bad "the PIN set on 1.495 did not open admin on the fixed build (focus: $(focused | tr -d '\r'))"
  keep_evidence pin-new-pin-rejected
fi

if [ "$FAIL" -eq 0 ]; then
  log "ASSERT #3 PASS"
else
  log "ASSERT #3 FAIL"
fi

# layer 2: what the app has to show on a device (tools/ui_assert.json), on the same
# installed build. The manifest is static and cannot see the screen; these 53 checks can.
# A check that could not run is not a pass: run_ui_assert exits 2 for that, 1 for a real
# failure, and both turn this leg red with the reason in the log and results/ui-assert.txt.
if [ -f tools/ui_assert.json ] && [ -f tools/run_ui_assert.py ]; then
  log "== ui asserts: what the app has to show on the device"
  python3 tools/run_ui_assert.py --out results
  UI_RC=$?
  case "$UI_RC" in
    0) log "ASSERT ui PASS" ;;
    1) log "ASSERT ui FAIL"; bad "the ui assertions failed - see results/ui-assert.txt"; FAIL=1 ;;
    *) log "ASSERT ui HARNESS"; bad "the ui assertions could not run (rc=$UI_RC) - see results/ui-assert.txt"; FAIL=1 ;;
  esac
else
  log "ASSERT ui SKIP: tools/ui_assert.json is not here"
  bad "tools/ui_assert.json is missing, so the on-device checks did not run"
  FAIL=1
fi

# Fathy, 10 Dec 2026 (93219795): some settings buttons send the page back to the top. The rows
# are not named, so the device names them: each toggle row is pressed from a scrolled position
# and the page's position is read before and after. Diagnostic only - it prints and never
# decides the leg's result, so it cannot turn a green build red while the cause is being found.
if [ -f tools/emu_settings_scroll.py ]; then
  log "== settings scroll: does a button put the page back at the top"
  python3 tools/emu_settings_scroll.py || log "settings-scroll: the probe itself failed to run"
fi
exit "$FAIL"
