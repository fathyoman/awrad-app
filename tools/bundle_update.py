#!/usr/bin/env python3
"""Put the current working-tree copy of the named files into src_bundle.json, and nothing else.

unpack.py (run first in every CI build) writes each file in the bundle over the checkout, so an
edit that is not in the bundle is silently replaced by the old copy. 1.420 lost its
Data.firstLineTitle change exactly this way. Usage, from the repo root:
  python3 tools/bundle_update.py app/src/main/java/.../Foo.java app/src/main/assets/tools/index.html
  python3 tools/bundle_update.py --check     # fail if a bundled text file differs from the tree
"""
import json
import os
import sys

B = 'src_bundle.json'
d = json.load(open(B, encoding='utf-8'))
if sys.argv[1:] == ['--check']:
    bad = [k for k, v in d.items() if isinstance(v, str) and os.path.isfile(k)
           and open(k, encoding='utf-8', newline='').read() != v]
    print('bundle differs from the tree in %d files' % len(bad))
    for k in bad:
        print('  ', k)
    sys.exit(1 if bad else 0)
for p in sys.argv[1:]:
    d[p] = open(p, encoding='utf-8', newline='').read()
    print('bundled', p, len(d[p]))
with open(B, 'w', encoding='utf-8') as fh:
    json.dump(d, fh, ensure_ascii=False, indent=0, sort_keys=True)
