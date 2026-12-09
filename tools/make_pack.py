#!/usr/bin/env python3
"""Build the content pack from a pack_gate plan: the files it lists, nothing else.

The pack is an overlay: it carries only the files whose bytes differ from the live apk's
assets (plus tools/index.html, which ContentChannel.install insists on). Everything else
the app reads falls back to the apk's own copy, so an overlay is safe by construction.

  python3 tools/make_pack.py --plan /tmp/pack-plan.json --tree app/src/main/assets --out /tmp/pack

Exit 0 and print the file count. Exit 1 when a planned file is missing from the tree.
"""
import argparse
import json
import os
import shutil
import sys


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--plan', required=True)
    ap.add_argument('--tree', default='app/src/main/assets')
    ap.add_argument('--out', required=True)
    a = ap.parse_args()
    with open(a.plan, encoding='utf-8') as fh:
        plan = json.load(fh)
    files = list(plan.get('include') or [])
    if not files:
        sys.exit('make_pack: the plan carries no files')
    if os.path.isdir(a.out):
        shutil.rmtree(a.out)
    total = 0
    for rel in files:
        # مسار من ملف الخطة: ممنوع .. أو مسار مطلق (الخطة بتتولد في نفس التشغيل،
        # بس التحقق رخيص والثمن غالي)
        if rel.startswith('/') or '..' in rel.split('/'):
            sys.exit('make_pack: refusing unsafe path: %s' % rel)
        src = os.path.join(a.tree, rel)
        if not os.path.isfile(src):
            sys.exit('make_pack: missing in the tree: %s' % rel)
        dst = os.path.join(a.out, rel)
        os.makedirs(os.path.dirname(dst) or a.out, exist_ok=True)
        shutil.copy2(src, dst)
        total += os.path.getsize(src)
    print('make_pack: %d files, %d bytes -> %s' % (len(files), total, a.out))
    for rel in files:
        # مسار من ملف الخطة: ممنوع .. أو مسار مطلق (الخطة بتتولد في نفس التشغيل،
        # بس التحقق رخيص والثمن غالي)
        if rel.startswith('/') or '..' in rel.split('/'):
            sys.exit('make_pack: refusing unsafe path: %s' % rel)
        print('  ' + rel)


if __name__ == '__main__':
    main()
