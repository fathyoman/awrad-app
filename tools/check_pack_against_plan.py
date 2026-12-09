#!/usr/bin/env python3
"""The pack carries exactly the files the gate planned, and each one is the tree's bytes.

An overlay pack is a list, so the list is the thing to check: no file may ride along that
the gate did not approve, and no approved file may be missing or stale.

  python3 tools/check_pack_against_plan.py --plan /tmp/pack-plan.json --zip /tmp/tools.zip \
      --tree app/src/main/assets

Exit 0 only when the zip's file list is exactly the plan and every byte matches the tree.
"""
import argparse
import hashlib
import json
import os
import sys
import zipfile


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--plan', required=True)
    ap.add_argument('--zip', required=True)
    ap.add_argument('--tree', default='app/src/main/assets')
    a = ap.parse_args()
    plan = json.load(open(a.plan, encoding='utf-8'))
    want = set(plan.get('include') or [])
    if not want:
        sys.exit('check_pack: the plan carries no files')
    with zipfile.ZipFile(a.zip) as z:
        got = set(n for n in z.namelist() if not n.endswith('/'))
        extra = sorted(got - want)
        missing = sorted(want - got)
        bad = []
        for n in sorted(got & want):
            if n.startswith('/') or '..' in n.split('/'):
                bad.append(n + ' (unsafe path)')
                continue
            disk = os.path.join(a.tree, n)
            if not os.path.isfile(disk):
                bad.append(n + ' (not in the tree)')
                continue
            if hashlib.sha256(z.read(n)).digest() != hashlib.sha256(open(disk, 'rb').read()).digest():
                bad.append(n + ' (differs from the tree)')
    if extra or missing or bad:
        for n in extra:
            print('in the pack, not in the plan: ' + n)
        for n in missing:
            print('in the plan, not in the pack: ' + n)
        for n in bad:
            print('bad: ' + n)
        sys.exit('check_pack: the pack is not what the gate approved')
    print('check_pack: %d files, exactly the plan, all byte-identical to the tree' % len(got))
    return 0


if __name__ == '__main__':
    main()
