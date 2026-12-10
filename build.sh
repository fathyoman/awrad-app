#!/usr/bin/env bash
# Build the APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
set -euo pipefail

cd "$(dirname "$0")"

echo "== manifest audit"
python3 tools/check_manifest.py .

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
  _ver=$(head -n1 version.txt | tr -d ' \t\r\n')
  if [ -n "$_ver" ]; then
    VN="$_ver"
    # versionCode from the version name: major*1000 + minor read as a number, so 2.04 -> 2004
    # and the two cannot drift apart.
    VC=$(python3 -c 'import re,sys;m=re.match(r"^(\d+)\.(\d+)$",sys.argv[1]);print(int(m.group(1))*1000+int(m.group(2)) if m else "")' "$_ver")
    [ -n "$VC" ] || { echo "FAIL: version.txt is not <major>.<minor>: $_ver"; exit 1; }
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
  --version-code "${VERSION_CODE:-1}" --version-name "${VERSION_NAME:-1.0}" \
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
ls -l "$OUT/awrad.apk"
