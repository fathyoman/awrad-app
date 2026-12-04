#!/usr/bin/env python3
"""Static checks on a built APK, no device needed.

1. every text file matches the sha256 in the shipped manifest, and the manifest root
   reproduces (proves the Arabic texts are byte-exact and nothing drifted)
2. every asset pages.json references exists
3. every menu entry points at a page that exists
4. prints sizes per category

Usage: verify_apk.py [build/awrad.apk] [outdir-with-pages_manifest.json]
Exit code 1 on any failure.
"""
import hashlib
import json
import os
import sys
import zipfile

apk_path = sys.argv[1] if len(sys.argv) > 1 else 'build/awrad.apk'
outdir = sys.argv[2] if len(sys.argv) > 2 else ''

z = zipfile.ZipFile(apk_path)
names = set(z.namelist())
problems = []

if 'assets/pages.json' not in names or 'assets/manifest.json' not in names:
    print('FAIL: pages.json / manifest.json missing from the APK')
    sys.exit(1)

pages = json.loads(z.read('assets/pages.json').decode('utf-8'))
manifest = json.loads(z.read('assets/manifest.json').decode('utf-8'))

# 1. texts vs manifest
lines = []
checked = 0
for pid in sorted(k for k in manifest if not k.startswith('_')):
    for rec in manifest[pid]:
        path = 'assets/' + rec['file']
        if path not in names:
            problems.append('missing ' + path)
            continue
        got = hashlib.sha256(z.read(path)).hexdigest()
        checked += 1
        if got != rec['sha256']:
            problems.append('text changed: ' + rec['file'])
        lines.append(f'{rec["file"]}  {got}')
lines.sort()
root = hashlib.sha256(('\n'.join(lines) + '\n').encode()).hexdigest()
if root != manifest.get('_root'):
    problems.append('manifest root mismatch: ' + root)

# 2. referenced assets
for pid, p in pages['pages'].items():
    refs = [p.get('bg')] + [t['file'] for t in p.get('texts') or []] + \
           [i for i in p.get('images') or []] + [a['file'] for a in p.get('audio') or []]
    for ref in refs:
        if ref and not ref.startswith('overlay/') and 'assets/' + ref not in names:
            problems.append(f'{pid}: missing asset {ref}')

# 3. menu
def walk(items, depth=0):
    out = []
    for it in items:
        out.append((depth, it))
        out.extend(walk(it.get('children') or [], depth + 1))
    return out

flat = walk(pages['menu'])
for d, it in flat:
    page = it.get('page')
    if page and page not in pages['pages']:
        problems.append(f'menu {it.get("id")} points at missing page {page}')

# 4. optional comparison with the original extraction
diff = 0
if outdir and os.path.exists(os.path.join(outdir, 'pages_manifest.json')):
    orig = json.load(open(os.path.join(outdir, 'pages_manifest.json'), encoding='utf-8'))
    by_class = {p.get('class'): pid for pid, p in pages['pages'].items() if p.get('class')}
    for cls, info in orig.items():
        if cls.startswith('androidx') or '$' in cls:
            continue
        pid = by_class.get(cls)
        if not pid:
            problems.append('page missing for ' + cls)
            continue
        for s in info['strings']:
            path = f'assets/text/{pid}/s{s["idx"]}.txt'
            if path not in names:
                problems.append('missing ' + path)
                continue
            if hashlib.sha256(z.read(path)).hexdigest() != s['sha256']:
                diff += 1
                problems.append(f'page differs from original: {cls} s{s["idx"]}')

# 5. the daily-wird add fix really is inside the built apk ---------------------
# The assets step unpacks ASSETS_URL_1..3 over app/src/main/assets after the sources are
# unpacked, so a pack that carries tools/index.html would silently replace the fixed page.
# And a java edit that never reached src_bundle.json never reaches classes.dex.
if 'assets/tools/index.html' not in names:
    problems.append('assets/tools/index.html missing from the APK')
else:
    html = z.read('assets/tools/index.html').decode('utf-8', 'replace')
    for needle in ('awWirdPullAdds', 'wird:addAck', 'wird:openPage'):
        if needle not in html:
            problems.append('assets/tools/index.html lacks ' + needle)
dex = b''.join(z.read(n) for n in sorted(names) if n.endswith('.dex'))
for needle in (b'pullWirdAdds', b'wirdAddsAck', b'wirdOpen', b'addToDailyWird'):
    if needle not in dex:
        problems.append('classes.dex lacks ' + needle.decode())

def size_of(prefix):
    return sum(i.file_size for i in z.infolist() if i.filename.startswith(prefix))

total = sum(i.file_size for i in z.infolist())
print(f'apk {apk_path}: {total/1e6:.1f} MB')
print(f'  texts checked {checked} | manifest root {"ok" if root == manifest.get("_root") else "MISMATCH"}')
print(f'  pages {len(pages["pages"])} | menu entries {len(flat)} | pages that differ from original {diff}')
print(f'  assets/text {size_of("assets/text")/1e6:.2f} MB | img {size_of("assets/img")/1e6:.1f} MB'
      f' | audio {size_of("assets/audio")/1e6:.1f} MB | dex {size_of("classes")/1e6:.1f} MB')
if problems:
    print(f'FAIL: {len(problems)} problem(s)')
    for p in problems[:20]:
        print('  -', p)
    sys.exit(1)
print('OK: all checks passed')
