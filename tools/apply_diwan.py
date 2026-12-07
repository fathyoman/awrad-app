#!/usr/bin/env python3
"""Merge the delivered diwan lesson pages into the unpacked assets.

The CI build unpacks pages2.json / manifest.json / text / img from the asset
zips, so the delivered patch lives in content_patch/ and is applied here,
after the unpack, before the integrity baseline is written.

  python3 tools/apply_diwan.py <project_root>

Rules from the delivery: never touch an existing page, insert the new menu
rows after m170, and recompute manifest._root the same way the app does.
"""
import hashlib
import json
import os
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
P = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'content_patch')


def sha(path):
    with open(path, 'rb') as fh:
        return hashlib.sha256(fh.read()).hexdigest()


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


pages2_path = os.path.join(A, 'pages2.json')
manifest_path = os.path.join(A, 'manifest.json')
with open(pages2_path, encoding='utf-8') as fh:
    p2 = json.load(fh)
with open(manifest_path, encoding='utf-8') as fh:
    man = json.load(fh)
with open(os.path.join(P, 'pages2_patch.json'), encoding='utf-8') as fh:
    patch_p2 = json.load(fh)
with open(os.path.join(P, 'manifest_patch.json'), encoding='utf-8') as fh:
    patch_man = json.load(fh)

# 1. texts: verify every delivered file before it goes anywhere
copied = 0
for pid, items in patch_man.items():
    for rec in items:
        src = os.path.join(P, rec['file'])
        with open(src, 'rb') as fh:
            blob = fh.read()
        got = hashlib.sha256(blob).hexdigest()
        if got != rec['sha256']:
            sys.exit('sha256 mismatch: ' + rec['file'])
        text = blob.decode('utf-8')
        if len(text) != rec['chars']:
            sys.exit('chars %d != %d: %s' % (len(text), rec['chars'], rec['file']))
        dst = os.path.join(A, rec['file'])
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        with open(dst, 'wb') as fh:
            fh.write(blob)
        copied += 1

# 2. title images
imgdir = os.path.join(P, 'img')
imgs = 0
for name in sorted(os.listdir(imgdir)):
    with open(os.path.join(imgdir, name), 'rb') as fh:
        blob = fh.read()
    os.makedirs(os.path.join(A, 'img'), exist_ok=True)
    with open(os.path.join(A, 'img', name), 'wb') as fh:
        fh.write(blob)
    imgs += 1

# 3. pages: add only what is not there
added = []
for pid, page in patch_p2['pages'].items():
    if pid in p2['pages']:
        print('keep existing page', pid)
        continue
    p2['pages'][pid] = page
    added.append(pid)

# 4. menu rows after the anchor, without touching existing rows
anchor = patch_p2.get('insert_menu_after') or 'm170'
menu = p2['menu']
ids = [row.get('id') for row in menu]
if anchor not in ids:
    sys.exit('anchor %s is not in the menu' % anchor)
at = ids.index(anchor) + 1
rows = [row for row in patch_p2['menu'] if row.get('id') not in ids]
menu[at:at] = rows
for row in rows:
    if row.get('page') and row['page'] not in p2['pages']:
        sys.exit('menu row %s points at missing page %s' % (row.get('id'), row['page']))

# 5. manifest entries and the root the app re-hashes on device
for pid, items in patch_man.items():
    man[pid] = items
lines = []
for pid in sorted(k for k in man if not k.startswith('_')):
    for rec in man[pid]:
        got = sha(os.path.join(A, rec['file']))
        if got != rec['sha256']:
            sys.exit('text changed after copy: ' + rec['file'])
        lines.append('%s  %s' % (rec['file'], got))
lines.sort()
man['_root'] = hashlib.sha256(('\n'.join(lines) + '\n').encode()).hexdigest()

dump(p2, pages2_path)
dump(man, manifest_path)

# A menu row id is the key the app keeps that row's state under, so it never moves: a page
# that arrives later gets an id no other row uses. 1.478 shipped six new المنهاج pages on
# the ids of rows that already existed, which moved every row after them.
import runpy
runpy.run_path(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'fix_manhaj_rows.py'),
               run_name='__main__')
print('diwan: texts +%d, images +%d, pages +%d (%d total), menu rows %d (+%d after %s), manifest ids %d, root %s'
      % (copied, imgs, len(added), len(p2['pages']), len(menu), len(rows), anchor,
         len([k for k in man if not k.startswith('_')]), man['_root'][:12]))
