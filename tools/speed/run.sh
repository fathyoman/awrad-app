#!/bin/bash
# speed-measure: per-screen open time on the emulator. Emulator numbers only, not a real phone.
P=com.fathyoman.awrad
S=$GITHUB_WORKSPACE/shots
mkdir -p "$S"
CSV=$S/open_times.csv
echo "screen,run,total_ms,this_ms,wait_ms" > "$CSV"
adb install -r "$GITHUB_WORKSPACE/apk/awrad.apk" > "$S/install.txt" 2>&1
adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null
adb root; adb wait-for-device; sleep 3
adb shell am start -n $P/.MainActivity; sleep 12; adb shell am force-stop $P; sleep 2

# one measured start. $1 label  $2.. extra args for am start
measure(){
  label=$1; run=$2; shift 2
  out=$(adb shell am start -W "$@" 2>&1)
  t=$(echo "$out" | grep -E '^TotalTime' | grep -oE '[0-9]+'); th=$(echo "$out" | grep -E '^ThisTime' | grep -oE '[0-9]+'); w=$(echo "$out" | grep -E '^WaitTime' | grep -oE '[0-9]+')
  echo "$label,$run,${t:-NA},${th:-NA},${w:-NA}" >> "$CSV"
  echo "$out" >> "$S/raw_${label}.txt"
}
cold(){ # $1 label, rest = am start args ; 3 cold runs then 2 warm runs
  label=$1; shift
  if [ "$(adb get-state 2>&1 </dev/null)" != "device" ]; then
    echo "emulator lost before $label at $(date -u +%T)" >> "$S/emulator_lost.txt"
    adb logcat -d > "$S/logcat_all.txt" 2>&1 </dev/null
    exit 0
  fi
  for r in c1 c2 c3; do
    adb shell am force-stop $P; sleep 2
    measure "$label" $r "$@"
    sleep 4
  done
  for r in w1 w2; do
    adb shell input keyevent KEYCODE_BACK; sleep 1
    measure "$label" $r "$@"
    sleep 3
  done
  adb shell am force-stop $P
}

# every screen that needs no extras
for a in MenuActivity LibraryActivity SettingsActivity ToolsActivity TasbeehActivity CalendarActivity CenterActivity \
         IrshadActivity JihadActivity NotificationActivity NotebookActivity MyAwradActivity CollectionsActivity \
         AudioLibraryActivity AwliyaActivity QuranActivity QuranClassicActivity JawahirActivity SufiGuideActivity \
         PostPrayerActivity BackupActivity FeedbackActivity LogActivity BoardActivity; do
  cold "$a" -n $P/.$a
done

# page screens: biggest 8 pages by data size and 8 spread across the rest
python3 tools/speed/pages.py "$GITHUB_WORKSPACE/apk/awrad.apk" /tmp/pages.txt
while read -r id <&3; do
  [ -z "$id" ] && continue
  cold "Page_$id" -n $P/.PageActivity --es page "$id"
done 3< /tmp/pages.txt

# jank: scroll the heaviest screens and read gfxinfo
scroll(){ N=$1; i=1; while [ $i -le $N ]; do adb shell input swipe 540 1700 540 600 180; sleep 0.2; i=$((i+1)); done; }
for a in MenuActivity LibraryActivity SettingsActivity ToolsActivity; do
  adb shell am force-stop $P; sleep 2
  adb shell am start -W -n $P/.$a >/dev/null 2>&1; sleep 6
  adb shell dumpsys gfxinfo $P reset >/dev/null 2>&1
  scroll 12
  adb shell dumpsys gfxinfo $P > "$S/gfx_$a.txt" 2>&1
done
for id in $(head -3 /tmp/pages.txt); do
  adb shell am force-stop $P; sleep 2
  adb shell am start -W -n $P/.PageActivity --es page "$id" >/dev/null 2>&1; sleep 6
  adb exec-out screencap -p > "$S/shot_Page_$id.png" </dev/null
  adb shell dumpsys gfxinfo $P reset >/dev/null 2>&1
  scroll 12
  adb shell dumpsys gfxinfo $P > "$S/gfx_Page_$id.txt" 2>&1
done
adb logcat -d > "$S/logcat_all.txt" 2>&1
grep -E ' SPEED|SPEED ' "$S/logcat_all.txt" > "$S/speed_trace.txt"
grep -E 'Displayed|Skipped [0-9]+ frames|Choreographer' "$S/logcat_all.txt" > "$S/displayed_and_skipped.txt"
echo finished
