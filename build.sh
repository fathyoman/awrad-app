#!/usr/bin/env bash
# Build the APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
set -euo pipefail

cd "$(dirname "$0")"

# The assets step extracts the content packs over app/src/main/assets after the repo is
# unpacked, so a pack that carries tools/index.html would ship an old page. Restore the
# committed page from src_bundle.json before compiling.
python3 - <<'PY'
import json, os
rel = 'app/src/main/assets/tools/index.html'
src = json.load(open('src_bundle.json', encoding='utf-8')).get(rel)
cur = open(rel, encoding='utf-8').read() if os.path.exists(rel) else ''
if src and cur != src:
    open(rel, 'w', encoding='utf-8', newline='\n').write(src)
    print('restored', rel, 'from src_bundle.json (the assets pack had replaced it)')
PY

echo "== bundle drift"
# the bundle is only a carrier: unpack keeps newer tree copies, so a stale bundle cannot
# undo an edit - but it should still be refreshed before pushing (python3 unpack.py --pack)
python3 unpack.py --check || echo "WARNING: src_bundle.json is stale (python3 unpack.py --pack)"

echo "== manifest audit"
python3 tools/check_manifest.py .

echo "== js syntax (blocking)"
# the awliya page shipped blank in 1.492 because one inline script never parsed
python3 tools/check_js_syntax.py . --strict

echo "== pages render"
# every html page must still render at least 80% of the content it had when the
# baseline was taken: a page that parses but draws nothing fails here
python3 tools/check_pages_render.py .

export JAVA_HOME="${JAVA_HOME:-$HOME/android/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${BT:-$HOME/android/build-tools/33.0.2}"
PLATFORM="${PLATFORM:-$HOME/android/platforms/android-33/android.jar}"

APP=app/src/main
OUT=build
KS="${KS:-$HOME/awrad-keys/release.jks}"
KS_PASS="${KS_PASS:?set KS_PASS env}"
KEY_ALIAS="${KEY_ALIAS:-awrad}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== book sections"
# The two delivered books (المنهاج النوراني / المنوال الرباني) shipped as pages with no
# menu row, so nothing opened them; this puts a section row per book on the menu.
# restore_book_pages.py runs first: it puts back the twelve printed pages the merge had
# folded into their topic page, so each one has a page entry and a row of its own again.
python3 tools/restore_book_pages.py .
python3 tools/apply_book_sections.py .

echo "== integrity manifest"
# Runtime file-integrity baseline (feature-list section 13): sha256 of every
# bundled text/quran asset, checked by Backup.checkIntegrity() on device.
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
    VC=$(printf '%s' "$_ver" | tr -cd '0-9')
    [ -n "$VC" ] || { echo "FAIL: no digits in version.txt: $_ver"; exit 1; }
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

"$BT/apksigner" verify --print-certs "$OUT/awrad.apk" | head -5

echo "== version check"
BADGING=$("$BT/aapt2" dump badging "$OUT/awrad.apk" | head -1)
echo "$BADGING"
case "$BADGING" in *"versionCode='$VC'"*) ;; *) echo "FAIL: versionCode is not $VC"; exit 1;; esac
case "$BADGING" in *"versionName='$VN'"*) ;; *) echo "FAIL: versionName is not $VN"; exit 1;; esac

echo "== content inventory (blocking)"
# 1.492-1.494 each shipped something that was there before and was gone after: a blank
# awliya page, twelve drawer titles turned into page numbers, the analysis and the
# meanings missing. tools/content_inventory.json is the list of what a build must still
# carry. Nothing writes it except a deliberate `write` run in its own commit.
python3 tools/content_inventory.py check --apk "$OUT/awrad.apk" --repo . \
  --inventory tools/content_inventory.json

ls -l "$OUT/awrad.apk"
