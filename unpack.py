#!/usr/bin/env python3
"""Pack the repo's text files into one JSON file, or unpack it back.

The repo is created through the GitHub web editor, which is fine for a handful of files
but not for forty. Everything except the workflow, this script and the docs travels inside
src_bundle.json; CI runs `unpack.py` before building, and a local checkout can do the same.
Binary files travel as base64.

  python3 pack_repo.py            # rebuild src_bundle.json from the working tree
  python3 unpack.py               # write every file from src_bundle.json back out
"""
import base64
import gzip
import json
import os
import sys

import sys as _s
BUNDLE = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'src_bundle.json')
INCLUDE_DIRS = ['app/src/main/java', 'app/src/main/res']
INCLUDE_FILES = [
    'build.sh',
    'app/src/main/AndroidManifest.xml',
    'tools/make_content_pack.py',
    'tools/verify_apk.py',
]
BINARIES = [
    'app/src/main/res/mipmap-xxhdpi/ic_launcher.png',
]
SKIP_EXT = {'.png', '.jpg', '.webp', '.ogg', '.ttf', '.otf', '.dex', '.apk', '.zip'}


def gather():
    files = {}
    for d in INCLUDE_DIRS:
        for dirpath, _, names in os.walk(d):
            for n in sorted(names):
                p = os.path.join(dirpath, n)
                if os.path.splitext(n)[1].lower() in SKIP_EXT:
                    continue
                rel = p.replace(os.sep, '/')
                with open(p, encoding='utf-8') as fh:
                    files[rel] = fh.read()
    for rel in INCLUDE_FILES:
        if not os.path.exists(rel):
            continue
        with open(rel, encoding='utf-8') as fh:
            files[rel] = fh.read()
    for rel in BINARIES:
        if not os.path.exists(rel):
            continue
        with open(rel, 'rb') as fh:
            files[rel] = {'b64': base64.b64encode(fh.read()).decode('ascii')}
    return files


def pack():
    files = gather()
    with open(BUNDLE, 'w', encoding='utf-8') as fh:
        json.dump(files, fh, ensure_ascii=False, indent=0, sort_keys=True)
    size = os.path.getsize(BUNDLE)
    print(f'{BUNDLE}: {len(files)} files, {size / 1024:.1f} KB')
    for rel in sorted(files):
        v = files[rel]
        print('  ', rel, 'binary' if isinstance(v, dict) else len(v))


def unpack():
    if os.path.exists(BUNDLE):
        with open(BUNDLE, encoding='utf-8') as fh:
            files = json.load(fh)
    elif os.path.exists(BUNDLE + '.gz'):
        with gzip.open(BUNDLE + '.gz', 'rt', encoding='utf-8') as fh:
            files = json.load(fh)
    elif os.path.exists(BUNDLE + '.gz.b64'):
        with open(BUNDLE + '.gz.b64', encoding='utf-8') as fh:
            raw = base64.b64decode(fh.read())
        files = json.loads(gzip.decompress(raw).decode('utf-8'))
    else:
        raise SystemExit('no src_bundle.json, .gz or .gz.b64')
    _here = os.path.dirname(os.path.abspath(__file__))
    for _n in sorted(os.listdir(_here)):
        if _n.startswith('bundle_') and _n.endswith('.json.gz.b64'):
            with open(os.path.join(_here, _n), encoding='utf-8') as fh:
                _extra = json.loads(gzip.decompress(base64.b64decode(fh.read())).decode('utf-8'))
            # legacy partial bundles: fill gaps only, never override the main bundle
            for _k, _v in _extra.items():
                files.setdefault(_k, _v)
    for rel, content in sorted(files.items()):
        folder = os.path.dirname(rel)
        if folder:
            os.makedirs(folder, exist_ok=True)
        if isinstance(content, dict) and 'b64' in content:
            with open(rel, 'wb') as fh:
                fh.write(base64.b64decode(content['b64']))
        else:
            with open(rel, 'w', encoding='utf-8', newline='\n') as fh:
                fh.write(content)
    print(f'unpacked {len(files)} files from bundle')
    # bundled tools web app: xz + base64, split in parts to stay under the web editor's size limit
    here = os.path.dirname(os.path.abspath(__file__))
    parts = sorted(f for f in os.listdir(here) if f.startswith('tools_html_') and f.endswith('.txt'))
    if parts:
        import lzma
        raw = ''.join(open(os.path.join(here, f), encoding='ascii').read() for f in parts)
        out = os.path.join(here, 'app/src/main/assets/tools/index.html')
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with open(out, 'wb') as fh:
            fh.write(lzma.decompress(base64.b64decode(raw)))
        print('unpacked tools html from', len(parts), 'parts')
    inject_book_pages()


def inject_book_pages():
    """Proof-only: merge bookpages/pages.json into the app asset set.

    Runs only when the branch carries bookpages/ (the book page proof branch), so a normal
    build is untouched. The assets themselves still come from the ASSETS_URL packs.
    """
    here = os.path.dirname(os.path.abspath(__file__))
    src = os.path.join(here, 'bookpages', 'pages.json')
    if not os.path.exists(src):
        return
    import hashlib
    import shutil
    pages = json.load(open(src, encoding='utf-8'))
    p2p = os.path.join(here, 'app/src/main/assets/pages2.json')
    p2 = json.load(open(p2p, encoding='utf-8'))
    n = 0
    for pid, pg in pages.items():
        rel = 'text/%s/s0.txt' % pid
        dst = os.path.join(here, 'app/src/main/assets', rel)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(os.path.join(here, 'bookpages', 'text', pid + '.txt'), dst)
        raw = open(dst, 'rb').read()
        pg['texts'][0]['file'] = rel
        pg['texts'][0]['sha256'] = hashlib.sha256(raw).hexdigest()
        pg['texts'][0]['chars'] = len(raw.decode('utf-8'))
        p2['pages'][pid] = pg
        n += 1
    with open(p2p, 'w', encoding='utf-8') as fh:
        json.dump(p2, fh, ensure_ascii=False)
    print('book pages injected:', n, 'total pages now', len(p2['pages']))


if __name__ == '__main__' and '--unpack' in sys.argv:
    inject_book_pages()


if __name__ == '__main__':
    if sys.argv[0].endswith('unpack.py') or '--unpack' in sys.argv:
        unpack()
    else:
        pack()

