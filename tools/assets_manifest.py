#!/usr/bin/env python3
"""sha256 of every asset inside an APK, one line per file: `<sha>  assets/<path>`.

Written at publish time from the apk the reviewer signed, uploaded next to apk.json, and
read back by tools/pack_gate.py: a content pack may only carry files whose bytes differ
from these, and nothing outside the allowed set may differ at all.

  python3 tools/assets_manifest.py --apk build/awrad.apk --out /tmp/new/assets.sha256

Exit 0 on success. Exit 2 when the apk cannot be read (a gate that cannot check is not a pass).
"""
import argparse
import hashlib
import sys
import zipfile


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--apk', required=True)
    ap.add_argument('--out', required=True)
    a = ap.parse_args()
    try:
        z = zipfile.ZipFile(a.apk)
    except Exception as e:
        sys.exit('assets_manifest: cannot read %s: %s' % (a.apk, e))
    rows = []
    with z:
        for i in z.infolist():
            if i.is_dir() or not i.filename.startswith('assets/'):
                continue
            if i.filename.startswith('assets/tools/_parts'):
                continue  # build carriers that must never ship
            rows.append((i.filename, hashlib.sha256(z.read(i)).hexdigest()))
    if not rows:
        sys.exit('assets_manifest: no assets in %s' % a.apk)
    rows.sort()
    with open(a.out, 'w', encoding='utf-8') as fh:
        for name, h in rows:
            fh.write('%s  %s\n' % (h, name))
    print('assets_manifest: %d assets -> %s' % (len(rows), a.out))


if __name__ == '__main__':
    main()
