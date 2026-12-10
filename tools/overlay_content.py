#!/usr/bin/env python3
"""Make the gate build's content exactly what the released apk shipped (2.00, Fathy's choice).

The three ASSETS_URL zips used to carry the whole content: on 9 December the 2.03 build got
341 pages in the map and 594 images, and content_inventory said "nothing lost". The same three
links on 10 December deliver 254 pages and 523 images, and the texts they do carry are a
different edition - content_inventory stops the build with 236 texts changed and four pages
gone (gggg, shrat, slah, softa). That is a content-pack problem with its own owner; it is not
something this gate can prove a PIN fix against.

So this step takes the content out of a released apk and lays it over app/src/main/assets: the
page maps, the titles, every page text folder, every image and the gharib word files. After
the copy the tree carries exactly what that apk carried, and every guard still runs on it -
nothing is loosened, and if any file the apk holds is missing or differs in the tree afterwards
this exits 1.

Fathy chose 2.00, the build on his phone, as the content base (10 December). The caller pins
its sha256; content_inventory's own baseline is that same apk, so the gate now runs on the
content it recorded.

  python3 tools/overlay_content.py <project_root> <apk>
"""
import hashlib
import json
import os
import sys
import zipfile

root = sys.argv[1] if len(sys.argv) > 1 else '.'
apk = sys.argv[2] if len(sys.argv) > 2 else ''
A = os.path.join(root, 'app/src/main/assets')
if not apk or not os.path.exists(apk):
    sys.exit('overlay_content: no apk given')

z = zipfile.ZipFile(apk)
names = set(z.namelist())

MAPS = ['assets/pages2.json', 'assets/pages.json', 'assets/titles.json']


def read(name):
    return z.read(name)


def sha(b):
    return hashlib.sha256(b).hexdigest()


def tree(name):
    return os.path.join(A, name[len('assets/'):])


def put(name, blob):
    dst = tree(name)
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, 'wb') as fh:
        fh.write(blob)


for m in MAPS:
    if m not in names:
        sys.exit('overlay_content: the apk has no %s' % m)

apk_pages = json.loads(read('assets/pages2.json').decode('utf-8'))
pack_pages = {}
if os.path.exists(tree('assets/pages2.json')):
    try:
        with open(tree('assets/pages2.json'), encoding='utf-8') as fh:
            pack_pages = json.load(fh).get('pages', {})
    except ValueError:
        pack_pages = {}

# the page texts, the images, and the gharib word files: the three sets the pack rewrote
DIRS = ('assets/text/', 'assets/img/', 'assets/gharib/')
apk_text = sorted(n for n in names if n.startswith('assets/text/') and not n.endswith('/'))
apk_img = sorted(n for n in names if n.startswith('assets/img/') and not n.endswith('/'))
apk_gharib = sorted(n for n in names if n.startswith('assets/gharib/') and not n.endswith('/'))
pack_img = [n for n in apk_img if os.path.exists(tree(n))]

missing_pages = sorted(p for p in apk_pages['pages'] if p not in pack_pages)
print('!! CONTENT OVERLAY: the served pack is a different, smaller edition. It carries %d pages '
      'and %d of the %d images; the released apk carries %d pages and %d images.'
      % (len(pack_pages), len(pack_img), len(apk_img), len(apk_pages['pages']), len(apk_img)))
if missing_pages:
    print('!! CONTENT OVERLAY: pages the pack does not carry (%d): %s'
          % (len(missing_pages), ', '.join(missing_pages)))

copied = {'add': 0, 'replace': 0, 'same': 0}
for name in MAPS + apk_text + apk_img + apk_gharib:
    blob = read(name)
    dst = tree(name)
    if os.path.exists(dst):
        with open(dst, 'rb') as fh:
            if sha(fh.read()) == sha(blob):
                copied['same'] += 1
                continue
        copied['replace'] += 1
    else:
        copied['add'] += 1
    put(name, blob)

print('!! CONTENT OVERLAY: took the page maps and titles, and %d page text file(s) in %d page(s), '
      '%d image(s) and %d gharib file(s) from the released 2.00 apk (%s): %d file(s) added, %d '
      'replaced, %d already identical.'
      % (len(apk_text), len(set(n.split('/')[2] for n in apk_text)), len(apk_img), len(apk_gharib),
         os.path.basename(apk), copied['add'], copied['replace'], copied['same']))
print('!! THIS IS A TEST BUILD, NOT A RELEASE: its content is the released 2.00 content, '
      'not what the content pack serves today.')

bad = []
for name in MAPS + apk_text + apk_img + apk_gharib:
    dst = tree(name)
    if not os.path.exists(dst):
        bad.append((name, 'missing'))
        continue
    with open(dst, 'rb') as fh:
        if sha(fh.read()) != sha(read(name)):
            bad.append((name, 'differs'))
if bad:
    print('overlay_content: %d file(s) the apk carries are not in the tree after the copy:' % len(bad))
    for name, why in bad[:40]:
        print('  - %s (%s)' % (name, why))
    sys.exit(1)

print('overlay_content: %d pages in the map, %d text files, %d images, %d gharib files, every one '
      'matching the apk' % (len(apk_pages['pages']), len(apk_text), len(apk_img), len(apk_gharib)))
