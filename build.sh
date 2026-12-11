#!/usr/bin/env bash
# Build the APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
set -euo pipefail

cd "$(dirname "$0")"

# 2.02: --assets-only بيبني شجرة الأصول ويقف قبل aapt2. حزمة المحتوى بتحمل أصول بس، فمسار
# الحزمة ما يحتاجش SDK ولا keystore ولا Pillow ولا متصفح. الترتيب ما اتغيّرش: guard_scope
# (تحت) لسه شغال قبل توليد أي حاجة، والملفين اللي بيختلفوا في كل بناء (buildrun.txt و
# integrity.json) ما بيتكتبوش في الوضع ده خالص.
ASSETS_ONLY="${ASSETS_ONLY:-0}"
for _a in "$@"; do
  if [ "$_a" = "--assets-only" ]; then ASSETS_ONLY=1; fi
done
if [ "$ASSETS_ONLY" = "1" ]; then echo "== assets only: the apk steps are skipped"; fi

# 2.00: the names fix reaches assets/tools/index.html here. The page is 4.4 MB, the only
# write route to the branch is the web editor, so the fix travels as a script that applies
# the two hunks and refuses to continue unless the result is the reviewed page byte for byte.
python3 tools/patch_index_names.py
# كروت «مقامات الأولياء» و«الطرق الصوفية» في أعلى صفحة السلاسل: قرار فتحي، تليجرام 82232108،
# 9 ديسمبر 2026، 3:05 ص: «اه رجع الكروت». الباتش بيرجّع الكرتين زي 1.493 بعد awShowSufi،
# وبيرفض يكمّل إلا لو الناتج fc29a300 بالظبط. زرار «مقامات الأولياء» في صفحة الأدوات
# (سطر 2062) بيفضل مكانه زي ما هو.
python3 tools/patch_sufi_cards.py
# محاذاة نصوص مربعات الورد اليومي يمين: قرار فتحي، تليجرام 82271981، 9 ديسمبر 2026، 3:20 ص:
# «النصوص اللي جوه المربعات في الورد اليومي تبقى محاذاة يمين بدل النص أو الشمال». الباتش بيقلب
# إعلان واحد في قالب الورد (.card .name) من center لـright، وبيرفض يكمّل إلا لو الناتج c2655ad3.
python3 tools/patch_wird_align.py
# تعديلات الأدمن على صفحة الأدوات (awAskNum / awAskTags والست نداءات) كانت اتعملت في git في
# كوميت b082a99 على الملف الكبير نفسه. الصفحة في git بترجع لبايتات 1.498، وكل تعديل عليها
# بيسافر باتش: ده آخر واحد في السلسلة، وبيرفض يكمّل إلا لو الناتج dff35b06.
python3 tools/patch_admin_web.py
# 2.04: صفحة الورد — الشهر بقى هجري (awMonthKey / awComputeMonthProgress)، والشريط الأخضر
# اللي تحت اتشال (ارتفاع #wirdFrame بقى 100vh/100dvh بدل calc(100vh - 54px)). قرار فتحي،
# 11 ديسمبر 2026. زي كل تعديل على الصفحة الكبيرة: بيسافر باتش بعد اللي قبله، وبيرفض يكمّل
# لو النص القديم مش موجود أو لو الناتج مش فيه التعديلات. السنة والعمر ما اتلمسوش.
python3 tools/patch_wird_204.py
# 2.04: جسر النسخة الاحتياطية لبيانات صفحات الأدوات (localStorage) — قرار فتحي:
# النسخة تشيل localStorage كـJSON، والاستعادة تتطبق أول ما الصفحة تفتح.
python3 tools/patch_web_store.py
# 2.04: الستة المعتمدين في صفحة الورد (سلسلة الأيام موجودة أصلاً، سماع بالصوت، ويجت عدّاد
# النهاردة، بانر الانقطاع بعد يومين، ترتيب بالسحب + مجلدات، إحصائيات أكتر/أقل ورد ووقت
# القراءة). قرار فتحي، 11 ديسمبر 2026. زي كل تعديل على الصفحة الكبيرة: باتش بعد اللي قبله.
python3 tools/patch_wird_206.py
# 2.04: عدّاد «الشهر» في صفحة الورد ميلادي (فتحي، 11 ديسمبر 09:20: «الشهر ميلادى مش هجرى»).
# الهجري فاضل مكانه لاستخدامات تانية، والشريط اللي تحت ما اتلمسش.
python3 tools/patch_wird_207.py
# 2.02: صفحة «حكم يومية» بتخرج خالص: قرار فتحي، تليجرام 84753864، 9 ديسمبر 2026:
# «صفحه حكم يوميا انا عايزك تحذفها خالص». الصفحة كانت تبويب جوه الصفحة الكبيرة (view + قالب
# تطبيق كامل في iframe + مداخلها في القائمة والبحث)، وزيها زي باقي تعديلات الصفحة الكبيرة:
# بتسافر سكريبت بيطبّق الحذف بعد آخر باتش، وبيرفض يكمّل لو فضل أي أثر للصفحة أو لو اتشال
# حاجة مش منها (planetaryHour بتاعة صفحة رصد اللحظة مثلًا). الحراسات بعديه بتشوف الناتج.
python3 tools/prune_hekm_page.py
echo "== source words out of the visible text"
# قرار فتحي، تليجرام 82253956، 9 ديسمبر 2026: شيل «غير مؤكد» و«غير موثوق» و«المصدر» من النصوص
# الظاهرة. الكلمة بس تتشال والنص يفضل: «المصدر» اللي جوه جملة (نص المصدر، بالمصدر) سايبينها،
# و«غير موثوقة» و«غير موثقة» كلمة تانية فسايبينها، وأي مكان الكلمة فيه بيكسر الجملة (6 ملاحظات
# «الدرجة: غير موثق» و3 جمل وقوس mn04) بيفضل زي ما هو وبيتطبع في التقرير لفتحي.
# بيشتغل قبل الحراس عشان guard_pages يعدّي على الناتج بعد المسح، وقبل integrity.json عشان البصمات.
mkdir -p out
python3 tools/strip_source_words.py . --write --report out/source_words.txt | tee out/source_words_out.txt


# the parts directories were a carrier attempt that cannot reproduce the file (one line of
# the page is 1.4 MB, so a part cannot always end at a line break). They must never ship.
rm -rf app/src/main/assets/tools/_parts app/src/main/assets/tools/_parts2
if [ -e app/src/main/assets/tools/_parts ] || [ -e app/src/main/assets/tools/_parts2 ]; then
    echo "FAIL: a parts directory is still in the assets"; exit 1
fi

echo "== bundle drift"
# the bundle is only a carrier: unpack keeps newer tree copies, so a stale bundle cannot
# undo an edit - but it should still be refreshed before pushing (python3 unpack.py --pack)
python3 unpack.py --check || echo "WARNING: src_bundle.json is stale (python3 unpack.py --pack)"

echo "== guard 4: nothing changes outside the change list (blocking)"
# قايمة التعديلات في changes/2.03.json هي المسموح. أي ملف اتغير برّاها بيوقف البناء،
# فمفيش تعديل بيطلع مع الإصدار من غير ما يكون مكتوب.
python3 tools/guard_scope.py . --list changes/2.03.json

echo "== item 7: the deleted page's file leaves the assets"
# صفحة الجواهر الخمس اتشالت من القوايم، وملفها فضل جوه الحزمة (جرد 1.498: tools/jawahir.html
# بـ317 وسم). بيتشال هنا وبوابة تتحقق إنه مش راجع.
rm -f app/src/main/assets/tools/jawahir.html
if [ -e app/src/main/assets/tools/jawahir.html ]; then
  echo "FAIL: tools/jawahir.html is still in the assets"; exit 1
fi

echo "== build leftovers: the awliya index sidecars must not ship"
# 2.01 (Fathy 81926932 + 81942485): ملفين بيتولّدوا مع فهرسة awliya وبيوصلوا جوه أصول الحزمة:
# idx.js.ids.txt و idx.js.rows.json. مفيش كود في التطبيق ولا في الأدوات بيقراهم (المقروء هو
# idx.js نفسه)، فمش مصدر: بيتشالوا قبل التغليف زي tools/jawahir.html عشان الـAPK يبقى قابل
# لإعادة البناء من الكوميت بالظبط. مش بنضيفهم للشجرة لأنهم مشتقين من idx.js وبيتولدوا من جديد
# كل مرة، فأي نسخة في git هتتفرّع عن الأصل.
rm -f app/src/main/assets/awliya/idx.js.ids.txt app/src/main/assets/awliya/idx.js.rows.json
for f in app/src/main/assets/awliya/idx.js.ids.txt app/src/main/assets/awliya/idx.js.rows.json; do
  if [ -e "$f" ]; then echo "FAIL: $f is still in the assets"; exit 1; fi
done

echo "== book sections"
# The two delivered books (المنهاج النوراني / المنوال الرباني) shipped as pages with no
# menu row, so nothing opened them; this puts a section row per book on the menu.
# restore_book_pages.py runs first: it puts back the twelve printed pages the merge had
# folded into their topic page, so each one has a page entry and a row of its own again.
python3 tools/restore_book_pages.py .
python3 tools/apply_book_sections.py .
# صفحة «الجواهر الخمس» وصفحة mn36: فتحي قرر إنهم يتشالوا خالص (تليجرام 82186764،
# 9 ديسمبر 2026، 2:49 ص): «صفحه الجواهر الخمسه ولو ليها محتوى تاني امسحهم» و«الصفحه دي
# فيها تم بعون الله خلاص طالما انحذفت واتشالت شيلها خالص وما تجعلش لها اثر».
# فبيتشالوا هنا مع كل أثر ليهم (الصفحة، عنوانها، بصمتها، مجلد نصها، وملف jawahir.html
# اللي كان لسه بيتحط في الحزمة من حزمة المحتوى).
python3 tools/prune_jawahir_mn36.py .

echo "== item 6: text folders no page opens any more"
# كل مجلد نص مش مربوط بصفحة بيتشال مع مداخله في manifest.json، وبعدها check_manifest
# هو اللي بيقول إن مفيش حاجة بقت معلّقة. مش بيتشال غير اللي في قايمة التعديلات.
python3 tools/prune_orphan_text.py . --list changes/2.03.json --write --report out/orphan_text.txt

echo "== manifest audit"
python3 tools/check_manifest.py .

echo "== guard 1: every page parses and still draws (blocking)"
# the awliya page shipped blank in 1.492 because one inline script never parsed, and a page
# can also parse and draw nothing. guard_pages runs the syntax check and the headless render
# check, adds the empty-page case, and writes out/guard_pages.txt with every page's numbers.
python3 tools/guard_pages.py . --report out/guard_pages.txt

export JAVA_HOME="${JAVA_HOME:-$HOME/android/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${BT:-$HOME/android/build-tools/33.0.2}"
PLATFORM="${PLATFORM:-$HOME/android/platforms/android-33/android.jar}"
# A runner installs the sdk through sdkmanager and puts it on PATH, so the build-tools are not
# under $HOME/android there. Take the ones on PATH when the default is missing.
if [ ! -x "$BT/aapt2" ] && command -v aapt2 >/dev/null 2>&1; then
  BT="$(dirname "$(command -v aapt2)")"
fi
if [ ! -f "$PLATFORM" ] && [ -n "$ANDROID_HOME" ]; then
  PLATFORM="$ANDROID_HOME/platforms/android-33/android.jar"
fi
if [ ! -x "$BT/aapt2" ] || [ ! -f "$PLATFORM" ]; then
  echo "build.sh: no build-tools or no android.jar (BT=$BT PLATFORM=$PLATFORM)"; exit 1
fi

APP=app/src/main
OUT=build
# وضع الأصول ما بيوقعش APK: مفتاح التوقيع مش مطلوب فيه، وطلب KS_PASS هنا كان بيوقف
# بناء الحزمة على أي جهاز مفيهوش المفتاح.
if [ "$ASSETS_ONLY" = "1" ]; then
    KS=""; KS_PASS=""; KEY_ALIAS=""
else
    KS="${KS:-$HOME/awrad-keys/release.jks}"
    KS_PASS="${KS_PASS:?set KS_PASS env}"
    KEY_ALIAS="${KEY_ALIAS:-awrad}"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"


echo "== item 5: banners for the rows that were drawn as text"
# 14 صف في 1.498 كانوا بيترسموا سطر نص (12 بعنوان واتنين بدون عنوان). البانر بيتولد بنفس
# مقاس وألوان البانرات المنشورة، والصف بيتوجّه للملف، فبعد كده كل صف في الدرج بيترسم صورة.
# Pillow is not in the runner image and the banners need it: install it here, once,
# before the script that draws them runs.
# Pillow is not in the runner image. The banners improve the drawer, they are not the
# release: if the install or the drawing fails, say so in the log and keep building.
# وضع الحزمة بيتخطى الرسم ده: البانرات صورة في الـAPK، والحزمة ما بتحملش صور مولّدة،
# والـPillow مش موجودة على أي جهاز بناء غير الـrunner.
if [ "$ASSETS_ONLY" = "1" ]; then
    echo "== row banners skipped (assets only): the banners live in the apk"
elif python3 -m pip install --quiet --disable-pip-version-check Pillow; then
    python3 tools/make_row_banners.py . --write --report out/row_banners.txt \
        || echo "WARNING: row banners skipped (make_row_banners failed) - the drawer keeps its text rows"
else
    echo "WARNING: row banners skipped (Pillow could not be installed) - the drawer keeps its text rows"
fi

echo "== guard 5: صور assets/img مقابل الأساس المنشور"
# 2.01 (Fathy 82198763، 9 ديسمبر 2026): البناء 14 كتب فوق 283 صورة زخرفية (أغلفة كتب
# book_*.webp وصور درج) لأن make_row_banners كان بيعيد رسم أي صف عنوانه img/، ومجموع
# بايتات img نزل 1.6 ميجا ومحدش لاحظ غير المراجع. الحراسة دي بتقارن كل صورة في
# assets/img بأساس الـAPK المنشور (tools/img_base.json، 594 صورة): صورة ناقصة أو زيادة
# أو حجم مختلف = البناء يقف وبيطبع أسماء الملفات. المسموح بس الـ14 بانر المولّدة
# img/row_m185..m392.webp (قايمة ALLOW في السكربت).
# حراسة واحدة بس للصور: اللي اتكتبت في e2d9694 (guard_assets_img) اتشالت في d03e215.
python3 tools/guard_img.py . --base tools/img_base.json

echo "== build run number into the apk"
# 2.01 (Fathy 81926932 + 81942485): التطبيق لازم يعرف رقم تشغيل البناء اللي هو عليه عشان يختار
# حزمة المحتوى pack-b<رقم التشغيل>. versionCode بقى من version.txt (2000) فمفيش طرح ينفع،
# ورقم التشغيل اللي في apk.json بيوصف آخر نسخة منشورة مش بالضرورة اللي على الجهاز.
# 0 = بناء محلي بلا رقم تشغيل، والتطبيق ساعتها بيرجع لـapk.json.
BUILD_RUN="${GITHUB_RUN_NUMBER:-0}"
if [ "$ASSETS_ONLY" = "1" ]; then
  # ما بيتكتبش في وضع الحزمة: الملف بيتغيّر مع كل تشغيل، فمقارنة الأصول بيه هتقع دايماً.
  rm -f app/src/main/assets/buildrun.txt
  echo "buildrun.txt skipped (assets only)"
else
  printf '%s\n' "$BUILD_RUN" > app/src/main/assets/buildrun.txt
  echo "buildrun.txt = $BUILD_RUN"
fi

echo "== integrity manifest"
# بيتخطى في وضع الحزمة لنفس السبب: بصمات كل أصل، فأي تغيير محتوى بيغيّره. التطبيق بيقارن
# بصماته بأصول الـAPK (Backup.checkIntegrity)، والحزمة ما بتأثرش عليها، فهو مش محتاج يتولد.
# Runtime file-integrity baseline (feature-list section 13): sha256 of every
# bundled text/quran asset, checked by Backup.checkIntegrity() on device.
if [ "$ASSETS_ONLY" = "0" ]; then
python3 - <<'PY'
import hashlib, json, os
root = 'app/src/main/assets'
out = {}
for sub in ('text', 'quran'):
    for dirpath, _, names in os.walk(os.path.join(root, sub)):
        for n in sorted(names):
            p = os.path.join(dirpath, n)
            rel = os.path.relpath(p, root).replace(os.sep, '/')
            out[rel] = hashlib.sha256(open(p, 'rb').read()).hexdigest()
for n in ('manifest.json', 'pages.json', 'pages2.json', 'changelog.txt'):
    p = os.path.join(root, n)
    if os.path.exists(p):
        out[n] = hashlib.sha256(open(p, 'rb').read()).hexdigest()
with open(os.path.join(root, 'integrity.json'), 'w', encoding='utf-8') as f:
    json.dump(out, f, sort_keys=True)
print('integrity.json:', len(out), 'files')
PY
else
  echo "integrity.json skipped (assets only)"
fi

if [ "$ASSETS_ONLY" = "1" ]; then
  echo "== assets only: stopping before aapt2 (no res, no dex, no signing)"
  echo "assets tree is final: $(find app/src/main/assets -type f | wc -l) files"
  exit 0
fi

echo "== aapt2 compile"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"

echo "== aapt2 link"
# aapt2 keeps the manifest's own android:versionCode, so the version is written into a
# temporary copy of the manifest before linking (otherwise every build is versionCode 1,
# which also stops Data.init from dropping a content pack from an older build)
VC="${VERSION_CODE:-1}"
VN="${VERSION_NAME:-1.0}"
# version.txt wins when it is there: the version this build carries is a repo fact, so bumping it
# does not need an edit to .github/workflows (the PAT cannot update workflow files).
if [ -f version.txt ]; then
  # version.txt holds the version exactly as it must appear in versionName ("1.478").
  # versionCode is the same line with every non-digit dropped, so the two cannot drift
  # apart again: six releases shipped versionName "1477" instead of "1.477".
  _ver=$(head -n1 version.txt | tr -d ' \t\r\n')
  if [ -n "$_ver" ]; then
    VN="$_ver"
    # versionCode from the version name, one rule for every release: the major number,
    # then the minor part read as a number. 1.498 -> 1498 (the same code the old rule
    # gave), 2.00 -> 2000. Dropping the dot instead gave 200 for 2.00, which is older
    # than every 1.4xx build and the publish gate would have refused it.
    VC=$(python3 -c 'import re,sys;m=re.match(r"^(\d+)\.(\d+)$",sys.argv[1]);print(int(m.group(1))*1000+int(m.group(2)) if m else "")' "$_ver")
    [ -n "$VC" ] || { echo "FAIL: version.txt is not <major>.<minor>: $_ver"; exit 1; }
    # the live versionCode when 2.00 was cut was 1498: the code may never go backwards
    [ "$VC" -gt 1498 ] || { echo "FAIL: versionCode $VC is not newer than 1498"; exit 1; }
    echo "== version from version.txt: $VC / $VN"
  fi
fi
sed -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VC\"/" \
    -e "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VN\"/" \
    "$APP/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest "$OUT/AndroidManifest.xml" \
  --java "$OUT/gen" \
  -A "$APP/assets" \
  --min-sdk-version 21 \
  --target-sdk-version 33 \
  --version-code "$VC" --version-name "$VN" \
  "$OUT/res.zip"

echo "== javac"
javac -encoding UTF-8 -source 8 -target 8 -nowarn -bootclasspath "$PLATFORM" -d "$OUT/classes" \
  $(find "$OUT/gen" -name '*.java') \
  $(find "$APP/java" -name '*.java')

echo "== d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --lib "$PLATFORM" --min-api 21 --output "$OUT/dex" @"$OUT/classes.txt"

echo "== package dex"
python3 - "$OUT" <<'PY'
import sys, zipfile, shutil, os
out = sys.argv[1]
src = os.path.join(out, 'base.apk')
dst = os.path.join(out, 'unaligned.apk')
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        zout.writestr(item, data)
    zout.write(os.path.join(out, 'dex', 'classes.dex'), 'classes.dex')
print('packaged', os.path.getsize(dst))
PY

echo "== zipalign"
"$BT/zipalign" -p -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "== sign"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -v -keystore "$KS" -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Fathy Mohamed, O=Awrad, C=EG" >/dev/null 2>&1
  echo "created keystore $KS"
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$OUT/awrad.apk" "$OUT/aligned.apk"

# sed بدل head: head بيقفل الأنبوبة بعد 5 سطور فياخد apksigner SIGPIPE (exit 141) وset -o pipefail
# بيوقف البناء عند التوقيع الناجح نفسه. sed بيقرا للآخر ويطبع 5 سطور.
"$BT/apksigner" verify --print-certs "$OUT/awrad.apk" | sed -n '1,5p'

echo "== version check"
BADGING=$("$BT/aapt2" dump badging "$OUT/awrad.apk" | sed -n '1p')
echo "$BADGING"
case "$BADGING" in *"versionCode='$VC'"*) ;; *) echo "FAIL: versionCode is not $VC"; exit 1;; esac
case "$BADGING" in *"versionName='$VN'"*) ;; *) echo "FAIL: versionName is not $VN"; exit 1;; esac

echo "== build leftovers check: nothing generated rides in the apk (blocking)"
python3 - <<'PY'
import os, zipfile
z = zipfile.ZipFile(os.path.join(os.environ.get('OUT', 'build'), 'awrad.apk'))
bad = [n for n in z.namelist()
       if n in ('assets/awliya/idx.js.ids.txt', 'assets/awliya/idx.js.rows.json')]
if bad:
    raise SystemExit('FAIL: build leftovers in the apk: %s' % bad)
print('leftovers check ok')
PY

echo "== buildrun check: the apk carries the run number that built it (blocking)"
# شرط فتحي 81926932: لو الملف اللي جوه الـAPK مش رقم التشغيل اللي بنى النسخة، النسخة ما تنشرش.
python3 tools/check_buildrun.py --apk "$OUT/awrad.apk" --expect "$BUILD_RUN"
rm -f app/src/main/assets/buildrun.txt

echo "== guard 2 + 3: the numbers against the frozen 1.498 reference (blocking)"
# tools/counts_1498.json is the frozen reference, written once from the apk that was live as
# 1.498. The new apk is counted the same way and any number that came out smaller stops the
# build, unless the change list names that removal in writing.
python3 tools/guard_counts.py check --apk "$OUT/awrad.apk" --baseline tools/counts_1498.json \
  --allow changes/2.03.json --report out/guard_counts.txt

echo "== content inventory (blocking)"
# 1.492-1.494 each shipped something that was there before and was gone after: a blank
# awliya page, twelve drawer titles turned into page numbers, the analysis and the
# meanings missing. tools/content_inventory.json is the list of what a build must still
# carry. Nothing writes it except a deliberate `write` run in its own commit.
python3 tools/content_inventory.py check --apk "$OUT/awrad.apk" --repo . \
  --inventory tools/content_inventory.json --allow changes/2.03.json

ls -l "$OUT/awrad.apk"
