#!/usr/bin/env python3
"""Fill the gate build's assets from the released 2.03 apk, because the served pack is not whole.

The three ASSETS_URL zips used to carry the whole content: on 9 December the 2.03 build got
341 pages in the map and 594 images. The same three links on 10 December deliver 254 pages
and 525 images, so a build from them loses the three books (39 pages, 75k characters) and 69
banners. That is a content-pack problem with its own owner; it is not something this gate can
prove a PIN fix against.

So this step copies the missing content out of the apk that is already in Fathy's hands
(review-2.03, sha256 pinned by the caller) into app/src/main/assets: the page map, every page
text folder the apk carries, and every image it carries. Nothing is invented and nothing is
dropped: after the copy, everything the apk holds must be in the tree, or this exits 1.

  python3 tools/overlay_203.py <project_root> <apk>
"""
import hashlib
import json
import os
import shutil
import sys
import zipfile

root = sys.argv[1] if len(sys.argv) > 1 else '.'
apk = sys.argv[2] if len(sys.argv) > 2 else ''
A = os.path.join(root, 'app/src/main/assets')
if not apk or not os.path.exists(apk):
    sys.exit('overlay_203: no apk given')

z = zipfile.ZipFile(apk)
names = set(z.namelist())

def read(name):
    return z.read(name)

def sha(b):
    return hashlib.sha256(b).hexdigest()

def put(name, blob):
    dst = os.path.join(A, name[len('assets/'):])
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, 'wb') as fh:
        fh.write(blob)
    return dst

def tree(name):
    return os.path.join(A, name[len('assets/'):])

# what the apk holds, and what the pack gave us before the overlay
apk_pages = json.loads(read('assets/pages2.json').decode('utf-8'))
pack_pages = {}
pack_path = os.path.join(A, 'pages2.json')
if os.path.exists(pack_path):
    try:
        with open(pack_path, encoding='utf-8') as fh:
            pack_pages = json.load(fh).get('pages', {})
    except ValueError:
        pack_pages = {}

apk_text = sorted(n for n in names if n.startswith('assets/text/') and not n.endswith('/'))
apk_img = sorted(n for n in names if n.startswith('assets/img/') and not n.endswith('/'))
pack_img = [n for n in apk_img if os.path.exists(tree(n))]
pack_text = [n for n in apk_text if os.path.exists(tree(n))]

missing_pages = [p for p in apk_pages['pages'] if p not in pack_pages]
print('!! CONTENT OVERLAY: the served pack is incomplete. It carries %d pages and %d images; '
      'the released 2.03 apk carries %d pages and %d images.'
      % (len(pack_pages), len(pack_img), len(apk_pages['pages']), len(apk_img)))
if missing_pages:
    print('!! CONTENT OVERLAY: pages the pack does not carry (%d): %s'
          % (len(missing_pages), ', '.join(sorted(missing_pages))))

# 1. the page map, exactly as 2.03 shipped it
put('assets/pages2.json', read('assets/pages2.json'))

# 2. every page text folder the apk carries
add_text = [n for n in apk_text if not os.path.exists(tree(n))]
for n in add_text:
    put(n, read(n))

# 3. every image the apk carries
add_img = [n for n in apk_img if not os.path.exists(tree(n))]
for n in add_img:
    put(n, read(n))

print('!! CONTENT OVERLAY: took the page map, %d page text file(s) in %d page(s) and %d image(s) '
      'from the released 2.03 apk (%s).'
      % (len(add_text), len(set(n.split('/')[2] for n in add_text)), len(add_img),
         os.path.basename(apk)))
print('!! THIS IS A TEST BUILD, NOT A RELEASE: its content is the released 2.03 content, '
      'not what the content pack serves today.')

# strict: everything this step copied has to be in the tree now, byte for byte. Files the
# pack already carries are left alone on purpose - the pack rewrites its texts (tashkeel
# strip) so they are not byte-identical to the apk's, and that is not this step's business.
bad = []
for n in add_text + add_img:
    p = tree(n)
    if not os.path.exists(p):
        bad.append((n, 'missing'))
        continue
    with open(p, 'rb') as fh:
        if sha(fh.read()) != sha(read(n)):
            bad.append((n, 'differs'))
for n in ('assets/pages2.json',):
    with open(tree(n), 'rb') as fh:
        if sha(fh.read()) != sha(read(n)):
            bad.append((n, 'differs'))
if bad:
    print('overlay_203: %d file(s) the apk carries are not in the tree after the copy:' % len(bad))
    for n, why in bad[:40]:
        print('  - %s (%s)' % (n, why))
    sys.exit(1)

with open(os.path.join(A, 'pages2.json'), encoding='utf-8') as fh:
    now = json.load(fh)
print('overlay_203: %d pages in the map, %d text files, %d images; the %d file(s) this step '
      'copied all match the apk' % (len(now['pages']), len(apk_text), len(apk_img),
                                    len(add_text) + len(add_img)))
