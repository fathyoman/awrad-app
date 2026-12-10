#!/usr/bin/env bash
# Gate build only: lay the content the released 2.03 apk shipped over the assets tree.
#
# The three ASSETS_URL zips deliver 254 pages and 525 images where they delivered 341 and 594
# on 9 December, so a build from them loses the three books (39 pages) and 69 banners. That is
# a content-pack problem with its own owner, not something this gate can prove a PIN fix
# against. The apk below is the one already in Fathy's hands; its sha256 is pinned, so the
# content is exactly what 2.03 shipped and nothing else.
set -e
APK_URL="https://github.com/fathyoman/awrad-updates/releases/download/review-2.03/awrad-2.03.apk"
APK_SHA="e8a71a24d0dd11e1ab2929b5ce0dc49ab549ec2e3c95e460e679a1c07814ac15"
DEST="${1:-/tmp/awrad-2.03.apk}"
curl -sSL --retry 3 "$APK_URL" -o "$DEST"
echo "$APK_SHA  $DEST" | sha256sum -c -
mkdir -p out
python3 tools/overlay_203.py . "$DEST" | tee out/overlay_203.txt
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo '### content overlay (gate build only, not a release)'
    echo '```'
    cat out/overlay_203.txt
    echo '```'
  } >> "$GITHUB_STEP_SUMMARY"
fi
