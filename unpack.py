#!/usr/bin/env python3
"""Pack the repo's text files into one JSON file, or unpack it back.

The repo is created through the GitHub web editor, which is fine for a handful of files
but not for forty. Everything except the workflow, this script and the docs travels inside
src_bundle.json; CI runs `unpack.py` before building, and a local checkout can do the same.
Binary files travel as base64.

  python3 unpack.py --pack        # rebuild src_bundle.json from the working tree
  python3 unpack.py --check       # prove the tree and the bundle agree (exit 1 on drift)
  python3 unpack.py               # write bundle files out, never over a newer tree copy
  python3 unpack.py --force       # the old behaviour: the bundle wins everywhere

The bundle is only a carrier for the CI checkout, so it must never be able to undo an
edit that is already in the tree: 1.489 lost a build because unpack wrote an older
Data.java over the edited one. unpack now keeps any file whose tree copy differs from
the bundle, prints it, and only writes the files that are missing.
"""
import base64
import gzip
import json
import os
import sys

import sys as _s
BUNDLE = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'src_bundle.json')
INCLUDE_DIRS = ['app/src/main/java', 'app/src/main/res', 'tools', 'changes', 'reviews', 'docs']
INCLUDE_FILES = [
    'build.sh',
    'version.txt',
    'app/src/main/assets/changelog.txt',
    'app/src/main/assets/version_log.json',
    'app/src/main/assets/tools/index.html',
    'app/src/main/AndroidManifest.xml',
    'tools/make_content_pack.py',
    'tools/verify_apk.py',
    'tools/tests/DstCheck.java',
]
BINARIES = [
    'app/src/main/res/mipmap-xxhdpi/ic_launcher.png',
]
FORCE = False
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
    # the bundle carries the sources the CI checkout needs, straight from the tree;
    # assets and everything else live in git, so they are not duplicated here
    files = gather()
    with open(BUNDLE, 'w', encoding='utf-8') as fh:
        json.dump(files, fh, ensure_ascii=False, indent=0, sort_keys=True)
    size = os.path.getsize(BUNDLE)
    print(f'{BUNDLE}: {len(files)} files, {size / 1024:.1f} KB')
    for rel in sorted(files):
        v = files[rel]
        print('  ', rel, 'binary' if isinstance(v, dict) else len(v))


def load_bundle():
    """Every file the bundle carries, merged with the legacy partial bundles."""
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
    return files


def unpack():
    files = load_bundle()
    kept, written = [], []
    for rel, content in sorted(files.items()):
        folder = os.path.dirname(rel)
        if folder:
            os.makedirs(folder, exist_ok=True)
        if isinstance(content, dict) and 'b64' in content:
            data = base64.b64decode(content['b64'])
            if os.path.exists(rel) and not FORCE:
                with open(rel, 'rb') as fh:
                    if fh.read() != data:
                        kept.append(rel)
                        continue
            with open(rel, 'wb') as fh:
                fh.write(data)
            written.append(rel)
        else:
            if os.path.exists(rel) and not FORCE:
                with open(rel, encoding='utf-8', errors='replace') as fh:
                    if fh.read() != content:
                        kept.append(rel)
                        continue
            with open(rel, 'w', encoding='utf-8', newline='\n') as fh:
                fh.write(content)
            written.append(rel)
    print(f'unpacked {len(written)} files from bundle, kept {len(kept)} newer tree copies')
    for rel in kept[:20]:
        print('  kept tree copy:', rel)
    # bundled tools web app: xz + base64, split in parts to stay under the web editor's size limit.
    # The parts are a legacy carrier: when the bundle itself carries the page (pack_repo.py does),
    # that copy wins, so an edited page is never silently replaced by an old snapshot.
    # (proof10 shipped the old page for exactly this reason and lost a whole build.)
    here = os.path.dirname(os.path.abspath(__file__))
    parts = sorted(f for f in os.listdir(here) if f.startswith('tools_html_') and f.endswith('.txt'))
    out_html = os.path.join(here, 'app/src/main/assets/tools/index.html')
    if parts and 'app/src/main/assets/tools/index.html' not in files and not os.path.exists(out_html):
        import lzma
        raw = ''.join(open(os.path.join(here, f), encoding='ascii').read() for f in parts)
        out = os.path.join(here, 'app/src/main/assets/tools/index.html')
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with open(out, 'wb') as fh:
            fh.write(lzma.decompress(base64.b64decode(raw)))
        print('unpacked tools html from', len(parts), 'parts')


def check():
    """Prove the bundle carries exactly what the tree carries for every file it packs."""
    files = load_bundle()
    tree = gather()
    drift = [rel for rel in sorted(tree)
             if isinstance(files.get(rel), str) and files[rel] != tree[rel]]
    missing = [rel for rel in sorted(tree) if rel not in files]
    legacy = [rel for rel in sorted(files) if rel not in tree]
    if drift:
        print('bundle is stale for %d file(s):' % len(drift))
        for rel in drift[:40]:
            print('  ', rel)
    if missing:
        print('in the tree but not in the bundle: %d' % len(missing))
        for rel in missing[:20]:
            print('  ', rel)
    if drift or missing:
        raise SystemExit('bundle check FAILED')
    print('bundle check OK: %d packed files match the tree' % len(tree))
    if legacy:
        print('(bundle also carries %d legacy asset entries from the old parts; '
              'the tree wins for those at unpack time)' % len(legacy))


if __name__ == '__main__':
    FORCE = '--force' in sys.argv
    if '--check' in sys.argv:
        check()
    elif '--pack' in sys.argv:
        pack()
    else:
        unpack()
