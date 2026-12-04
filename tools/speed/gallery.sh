#!/bin/bash
# gallery check on the emulator: photo order, tap to zoom, "download all", admin-session photos.
P=com.fathyoman.awrad
S=$GITHUB_WORKSPACE/shots
mkdir -p "$S"
shot(){ adb exec-out screencap -p > "$S/$1.png" </dev/null; }
adb install -r "$GITHUB_WORKSPACE/apk/awrad.apk" > "$S/install.txt" 2>&1 </dev/null
adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null </dev/null
adb root </dev/null; adb wait-for-device; sleep 3
adb shell am start -n $P/.MainActivity </dev/null; sleep 12; adb shell am force-stop $P </dev/null; sleep 2
adb shell wm size > "$S/screen.txt" </dev/null
PAGE=a2222
open(){ adb shell am force-stop $P </dev/null; sleep 2; adb shell am start -W -n $P/.PageActivity --es page "$PAGE" </dev/null >> "$S/open_raw.txt" 2>&1; }

# 1. reader: photo order while scrolling the whole page
open; sleep 8; shot g1_top
for k in 1 2 3 4 5 6 7 8; do
  adb shell input swipe 540 1900 540 700 300 </dev/null; sleep 1.5; shot g1_scroll_$k
done
for k in 1 2 3 4 5 6 7 8 9; do adb shell input swipe 540 700 540 1900 200 </dev/null; sleep 0.4; done
sleep 1; shot g1_back_top

# 2. tap first photo: zoom viewer, then next photos
adb shell input tap 540 900 </dev/null; sleep 2; shot g2_zoom_1
adb shell input swipe 900 1200 200 1200 250 </dev/null; sleep 1.5; shot g2_zoom_2
adb shell input swipe 900 1200 200 1200 250 </dev/null; sleep 1.5; shot g2_zoom_3
adb shell input swipe 200 1200 900 1200 250 </dev/null; sleep 1.5; shot g2_zoom_back_to_2
adb shell input keyevent KEYCODE_BACK </dev/null; sleep 1.5; shot g2_after_close

# 3. "download all" chip at the top of the page
adb shell rm -rf /sdcard/Pictures/Awrad </dev/null
open; sleep 8; shot g3_before_chip
adb shell input tap 540 190 </dev/null; sleep 0.7; shot g3_chip_t1
sleep 2.5; shot g3_chip_t2
adb shell ls /sdcard/Pictures/Awrad </dev/null > "$S/g3_saved_files.txt" 2>&1
adb shell ls /sdcard/Pictures/Awrad </dev/null | wc -l > "$S/g3_saved_count.txt"

# 4. admin session: photos show, tap opens the photo menu
adb shell am force-stop $P </dev/null; sleep 1
adb shell "cd /data/data/$P/shared_prefs && U=\$(stat -c %U .) && sed -i 's#</map>#<long name=\"adminUntil\" value=\"9999999999999\" /></map>#' awrad.xml && chown \$U:\$U awrad.xml && grep -c adminUntil awrad.xml" </dev/null > "$S/g4_prefs.txt" 2>&1
open; sleep 8; shot g4_admin_top
adb shell input tap 540 900 </dev/null; sleep 2; shot g4_admin_tap
adb shell input keyevent KEYCODE_BACK </dev/null; sleep 1
adb shell input swipe 540 1900 540 700 300 </dev/null; sleep 1.5; shot g4_admin_scroll_1
# 5. viewer counter: tap a photo on the page (no swipe inside the viewer), read the "n / N" chip
adb shell am force-stop $P </dev/null; sleep 1
adb shell "cd /data/data/$P/shared_prefs && U=\$(stat -c %U .) && sed -i 's#<long name=\"adminUntil\" value=\"[0-9]*\" />##' awrad.xml && chown \$U:\$U awrad.xml && grep -c adminUntil awrad.xml" </dev/null > "$S/v_admin_off.txt" 2>&1
tapstate(){
  lbl=$1; n=$2; y=$3
  open; sleep 7
  for i in $(seq 1 "$n"); do adb shell input swipe 540 1800 540 900 800 </dev/null; sleep 1.2; done
  sleep 1
  adb exec-out screencap -p > "$S/v_${lbl}_before.png" </dev/null
  adb shell input tap 540 "$y" </dev/null; sleep 2.5
  adb exec-out screencap -p > "$S/v_${lbl}_viewer.png" </dev/null
  adb shell uiautomator dump /sdcard/ui_$lbl.xml </dev/null > /dev/null 2>&1
  adb shell cat /sdcard/ui_$lbl.xml </dev/null | tr '>' '\n' | grep -o 'text="[^"]*"' > "$S/v_${lbl}_text.txt" 2>&1
}
tapstate t1 0 2050
tapstate t2 1 1700
tapstate t3 1 900
tapstate t4 2 1700
tapstate t5 2 900
tapstate t6 3 1700
tapstate t7 4 1700

adb logcat -d > "$S/logcat_all.txt" 2>&1 </dev/null
grep -E 'FATAL|AndroidRuntime|awrad.*Exception' "$S/logcat_all.txt" | head -20 > "$S/errors.txt"
echo finished
