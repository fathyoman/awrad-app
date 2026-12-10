#!/usr/bin/env bash
# Emulator proof for 1.388 (update button one-tap flow, equal home buttons,
# visible content-only override):
#   leg4: library shelf (126 books) + book download without DownloadManager
#   leg5: home buttons on default and small screens (screenshots)
#   leg6: star fan -> update bead single tap -> full-APK branch (bar + installer)
#   leg7: files/content override visibly changes the library page (AWC logcat + shot)
set -u
PKG=com.fathyoman.awrad
RES=results
mkdir -p "$RES"
FIXED_APK="${FIXED_APK:-build/fixed.apk}"

# leg0 runs first and on its own: it answers "does a password the app says it
# saved survive a real process kill?", which is the bug Fathy keeps hitting.
# Its verdict decides the exit status of this whole script (see the end).
echo "=== leg0: save after kill (learnings batch) ==="
bash tools/save_after_kill.sh
SAVEKILL=$?
echo "=== leg0 done: save-kill=$SAVEKILL ==="

adb root >/dev/null 2>&1 || true
adb wait-for-device
sleep 3

shot() {  # shot <name>
  adb exec-out screencap -p > "$RES/$1.png" 2>/dev/null || true
  echo "shot $1 $(stat -c%s "$RES/$1.png" 2>/dev/null)"
}

dump() {  # refresh /tmp/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
}

tap_text() {  # tap_text <substring> -> 0 if tapped
  dump
  local xy
  xy=$(python3 tools/emu_tap.py "$1")
  if [ -n "$xy" ]; then
    adb shell input tap $xy
    return 0
  fi
  echo "NOT-FOUND: $1"
  return 1
}

provider_off() {
  adb shell pm disable-user --user 0 com.android.providers.downloads 2>&1 | tail -1
  adb shell pm disable-user --user 0 com.android.providers.downloads.ui 2>&1 | tail -1
}

provider_on() {
  adb shell pm enable com.android.providers.downloads 2>&1 | tail -1
  adb shell pm enable com.android.providers.downloads.ui 2>&1 | tail -1
}

launch_menu() {
  adb shell am start -n "$PKG/.MenuActivity" >/dev/null 2>&1
}

app_focused() {  # app_focused -> 0 when our app holds the current focus
  adb shell dumpsys window 2>/dev/null | grep -i 'mCurrentFocus' | grep -q "$PKG"
}

dismiss_crash() {  # close a "keeps stopping" dialog if it is up
  dump
  if grep -q 'keeps stopping' /tmp/ui.xml 2>/dev/null; then
    tap_text 'Close app' || true
    sleep 1
    return 0
  fi
  return 1
}

launch_menu_retry() {  # cold start dies sometimes (native WebView death): retry up to 4x
  for i in 1 2 3 4; do
    launch_menu
    sleep 20
    if app_focused; then
      echo "menu focused on attempt $i"
      return 0
    fi
    dismiss_crash || true
    echo "menu launch attempt $i failed; retrying"
  done
  return 1
}

launch_lib_retry() {
  for i in 1 2 3 4; do
    adb shell am start -n "$PKG/.LibraryActivity" >/dev/null 2>&1
    sleep 16
    if app_focused; then
      echo "library focused on attempt $i"
      return 0
    fi
    dismiss_crash || true
    echo "library launch attempt $i failed; retrying"
  done
  return 1
}

wait_installer() {  # wait_installer <timeout_sec> -> 0 when package installer visible
  local n=$(( $1 / 5 ))
  for i in $(seq 1 "$n"); do
    dump
    if grep -q 'packageinstaller' /tmp/ui.xml 2>/dev/null; then
      return 0
    fi
    sleep 5
  done
  return 1
}

install_apk() {
  adb install -r "$1" 2>&1 | tee "$RES/install-$(basename "$1").txt" | tail -1
  if ! adb shell pm list packages 2>/dev/null | grep -q "$PKG"; then
    echo "INSTALL FAILED: $1"
    shot "install-failed"
    exit 1
  fi
}

install_apk "$FIXED_APK"

echo "=== leg5: home buttons, default and small screens ==="
provider_on
adb shell pm clear "$PKG" >/dev/null 2>&1
launch_menu_retry || shot 50-menu-never-started
sleep 8
tap_text 'لاحقًا' || true
sleep 2
shot 50-home-buttons-default
adb shell wm size 720x1280
adb shell wm density 320
sleep 2
launch_menu_retry || true
sleep 6
shot 51-home-buttons-small
adb shell wm size reset
adb shell wm density reset
sleep 2

echo "=== leg6: update bead single tap -> full APK branch ==="
adb shell pm clear "$PKG" >/dev/null 2>&1
adb logcat -c
launch_menu_retry || shot 60-menu-never-started
sleep 8
tap_text 'لاحقًا' || true
sleep 2
shot 60-home-before-fan
# open the star fan (the FAB's content-desc is Menu)
if tap_text 'Menu'; then
  sleep 3
  shot 61-fan-open
  if tap_text 'تحديث التطبيق'; then
    sleep 4
    shot 62-tap-toast
    # mobile-data confirm may appear on some emulators
    if tap_text 'تنزيل'; then
      echo "leg6 data confirm tapped"
    fi
    sleep 15
    shot 63-download-bar
    for i in $(seq 1 60); do
      adb logcat -d -s AwradUpd:I > "$RES/logcat-leg6.txt" 2>/dev/null
      if grep -q 'legacy done' "$RES/logcat-leg6.txt" 2>/dev/null; then
        break
      fi
      if wait_installer 5; then
        echo "leg6 installer visible"
        break
      fi
      if [ $((i % 6)) -eq 0 ]; then shot "63-download-bar-$i"; fi
    done
    wait_installer 60 && echo "leg6 installer visible" || echo "leg6 installer NOT visible"
    shot 64-installer
    adb pull /data/data/$PKG/cache/awrad-update.apk "$RES/leg6-update.apk" >/dev/null 2>&1 && sha256sum "$RES/leg6-update.apk" > "$RES/leg6-sha.txt" || echo "no pulled apk" > "$RES/leg6-sha.txt"
  else
    shot 62-bead-missing
  fi
else
  shot 61-star-missing
fi
adb logcat -d > "$RES/logcat-leg6-full.txt" 2>/dev/null
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1

echo "=== leg7: files/content override visibly changes the library page ==="
adb shell pm clear "$PKG" >/dev/null 2>&1
adb logcat -c
adb shell mkdir -p /data/data/$PKG/files/content/library 2>/dev/null
adb push /tmp/override/warraq.html /sdcard/warraq-override.html >/dev/null 2>&1
adb shell cp /sdcard/warraq-override.html /data/data/$PKG/files/content/library/warraq.html
adb shell ls -l /data/data/$PKG/files/content/library/ > "$RES/leg7-seed.txt" 2>/dev/null
launch_lib_retry || shot 70-library-never-started
sleep 6
shot 70-library-override
adb logcat -d -s AWC:I > "$RES/logcat-leg7-awc.txt" 2>/dev/null
grep -c 'override' "$RES/logcat-leg7-awc.txt" > "$RES/leg7-awc-count.txt" 2>/dev/null || true
adb shell rm -rf /data/data/$PKG/files/content 2>/dev/null

echo "=== leg4: library shelf + book download without DownloadManager ==="
provider_off
sleep 2
adb shell pm clear "$PKG" >/dev/null 2>&1
adb logcat -c
launch_lib_retry || shot 40-library-never-started
sleep 8
shot 40-library-shelf
dump
cp /tmp/ui.xml "$RES/ui-leg4-shelf.xml"
if tap_text 'إغاثة اللهفان'; then
  sleep 12
  shot 41-library-progress
  for i in $(seq 1 24); do
    F=$(adb shell dumpsys window 2>/dev/null | grep -i 'mCurrentFocus' | tail -1)
    echo "$F" >> "$RES/library-focus.txt"
    case "$F" in *BookReaderActivity*) break;; esac
    sleep 5
  done
  shot 42-library-open
else
  shot 42-library-book-not-found
fi
adb logcat -d -s AwradUpd:I > "$RES/logcat-leg4.txt" 2>/dev/null


echo "=== leg8: 1.389 fallback — DM provider broken -> internal download delivers the APK ==="
provider_off
sleep 2
adb shell pm clear "$PKG" >/dev/null 2>&1
adb logcat -c
launch_menu_retry || shot 80-menu-never-started
sleep 8
tap_text 'لاحقًا' || true
sleep 2
if tap_text 'Menu'; then
  sleep 3
  if tap_text 'تحديث التطبيق'; then
    sleep 4
    if tap_text 'تنزيل'; then echo "leg8 data confirm tapped"; fi
    sleep 20
    shot 81-legacy-progress
    for i in $(seq 1 60); do
      adb logcat -d -s AwradUpd:I > "$RES/logcat-leg8.txt" 2>/dev/null
      if grep -q 'legacy done' "$RES/logcat-leg8.txt" 2>/dev/null; then echo "leg8 legacy done"; break; fi
      sleep 5
    done
    shot 82-legacy-end
    adb pull /data/data/$PKG/cache/awrad-update.apk "$RES/leg8-update.apk" >/dev/null 2>&1 && sha256sum "$RES/leg8-update.apk" > "$RES/leg8-sha.txt" || echo "no pulled apk" > "$RES/leg8-sha.txt"
  else
    shot 81-bead-missing
  fi
else
  shot 81-star-missing
fi
adb logcat -d > "$RES/logcat-leg8-full.txt" 2>/dev/null
provider_on

provider_on

echo "=== leg9: awliya card redesign (batch1 g80 + batch2 g81) ==="
adb root >/dev/null 2>&1
sleep 2
adb shell 'echo "_ --disable-gpu-rasterization --disable-gpu" > /data/local/tmp/webview-command-line' >/dev/null 2>&1
adb shell chmod 644 /data/local/tmp/webview-command-line >/dev/null 2>&1
adb shell am force-stop $PKG >/dev/null 2>&1
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1
sleep 1
adb logcat -c
adb shell am start -n $PKG/com.fathyoman.awrad.AwliyaActivity --es id nb_q12522672 --es js "document.querySelectorAll(\".dc.cards .f\").length+\" fcards | dh-chips \"+document.querySelectorAll(\".dh .chip\").length+\" | AWL \"+(typeof AWL!==\"undefined\"?\"ok\":\"none\")+\" | AWCJ \"+(typeof AWCJ!==\"undefined\"?Object.keys(AWCJ).length:\"none\")" >/dev/null 2>&1
sleep 13
shot 90-awliya-card-needsreview
adb logcat -d -s AWLDBG:I > "$RES/logcat-leg9a.txt" 2>/dev/null
tail -3 "$RES/logcat-leg9a.txt" 2>/dev/null
adb shell am force-stop $PKG >/dev/null 2>&1
sleep 1
adb logcat -c
adb shell am start -n $PKG/com.fathyoman.awrad.AwliyaActivity --es id nb_q1382249 --es js "document.querySelectorAll(\".dc.cards .f\").length+\" fcards | dh-chips \"+document.querySelectorAll(\".dh .chip\").length+\" | AWL \"+(typeof AWL!==\"undefined\"?\"ok\":\"none\")+\" | AWCJ \"+(typeof AWCJ!==\"undefined\"?Object.keys(AWCJ).length:\"none\")" >/dev/null 2>&1
sleep 13
shot 91-awliya-card-batch2
adb logcat -d -s AWLDBG:I > "$RES/logcat-leg9b.txt" 2>/dev/null
tail -3 "$RES/logcat-leg9b.txt" 2>/dev/null

echo "=== done ==="
ls -l "$RES"

# The other legs are the repo's own proof that nothing else broke; leg0 is the
# new gate, so its failure has to fail the run.
if [ "$SAVEKILL" -ne 0 ]; then
  echo "SAVE-KILL: leg0 failed, this run is red on purpose"
  exit 1
fi
