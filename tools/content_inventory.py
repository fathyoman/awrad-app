#!/usr/bin/env python3
"""A fixed inventory of everything a build must still carry, and the gate that enforces it.

Every release in the last two days shipped something that was there before and was gone
after: the awliya page blank, twelve drawer titles turned into page numbers, the analysis
and the meanings missing. A build that drops content has to fail instead of shipping.

  # write the inventory from a build that is known good
  python3 tools/content_inventory.py write --apk build/awrad.apk --pack-dir /tmp/pack \
      --inventory tools/content_inventory.json --note "1.494"

  # the gate: compare a fresh build against the inventory, fail on any loss
  python3 tools/content_inventory.py check --apk build/awrad.apk --repo . \
      --inventory tools/content_inventory.json

The inventory file is only ever changed by a deliberate commit. Nothing here writes it
except the explicit `write` mode.
"""
import argparse
import fnmatch
import hashlib
import json
import os
import re
import sys
import zipfile

INVENTORY_VERSION = 1
MAX_TITLE_CHARS = 40
NUMERIC_TITLE = re.compile(r'^[\s]*(صفحة|صفحه)?[\s]*[0-9٠-٩]+[\s]*$')
BRIDGE_CALL = re.compile(r'\b(AwBridge|AwlBridge|Awl2Bridge)\.([A-Za-z_$][\w$]*)\s*\(')
TEXT_FILE = re.compile(r'^text/[^/]+/s0\.txt$')
PACK_DIRS = ('tools', 'gharib', 'tahlil')
# a marker per page: the thing whose disappearance would mean a card or a button was
# dropped. Counting it names the loss instead of hiding it inside a total.
MARKERS = {
    'awliya/index.html': ['\u25c8'],
    'maqamat/index.html': ['class="card"'],
    'sufi/index.html': ['class="card"'],
    'tools/index.html': ["awOpenTool('"],
}


def sha(b):
    return hashlib.sha256(b).hexdigest()


def short(b):
    return sha(b)[:16]


def apk_assets(apk):
    """name -> bytes for every file under assets/ in the apk."""
    out = {}
    with zipfile.ZipFile(apk) as z:
        for i in z.infolist():
            if i.is_dir():
                continue
            n = i.filename
            if n.startswith('assets/'):
                out[n[len('assets/'):]] = z.read(i)
    return out


def pack_tree(root):
    """name -> bytes for the pack layout (tools/, gharib/, tahlil/) under root."""
    out = {}
    for d in PACK_DIRS:
        base = os.path.join(root, d)
        if not os.path.isdir(base):
            continue
        for b, dirs, files in os.walk(base):
            dirs.sort()
            for f in sorted(files):
                p = os.path.join(b, f)
                rel = os.path.relpath(p, root).replace(os.sep, '/')
                with open(p, 'rb') as fh:
                    out[rel] = fh.read()
    return out


def pack_from_repo(repo, names):
    """the same pack entries, read from the repo tree the way the build reads them."""
    out = {}
    for rel in names:
        if rel.startswith('tahlil/'):
            p = os.path.join(repo, rel)
        elif rel.startswith('gharib/'):
            p = os.path.join(repo, 'app/src/main/assets', rel)
        elif rel.startswith('tools/'):
            p = os.path.join(repo, 'app/src/main/assets', rel)
        else:
            continue
        if os.path.isfile(p):
            with open(p, 'rb') as fh:
                out[rel] = fh.read()
    return out


def page_stats(b):
    s = b.decode('utf-8', 'replace')
    tags = len(re.findall(r'<[a-zA-Z]', s))
    text = re.sub(r'<[^>]*>', ' ', s)
    text = re.sub(r'\s+', ' ', text).strip()
    return {'tags': tags, 'text': len(text)}


def bridge_calls(assets):
    calls = {}
    for name, b in assets.items():
        if not name.endswith('.html'):
            continue
        for m in BRIDGE_CALL.finditer(b.decode('utf-8', 'replace')):
            calls.setdefault(m.group(1), set()).add(m.group(2))
    return {k: sorted(v) for k, v in calls.items()}


def dex_names(apk):
    """the raw bytes of every classes*.dex, for the bridge existence check."""
    out = []
    with zipfile.ZipFile(apk) as z:
        for i in z.infolist():
            if re.match(r'^classes\d*\.dex$', i.filename):
                out.append(z.read(i))
    return out


def build(apk, pack, note):
    assets = apk_assets(apk)
    titles = json.loads(assets['titles.json'].decode('utf-8'))
    pages = titles.get('pages', {})
    inv = {
        'inventory_version': INVENTORY_VERSION,
        'note': note,
        'source': {
            'versionName': json.loads(assets['pages.json'].decode('utf-8')).get('versionName')
            if 'pages.json' in assets else None,
            'apk_sha256': sha(open(apk, 'rb').read()),
            'apk_size': os.path.getsize(apk),
        },
        'rules': {'max_title_chars': MAX_TITLE_CHARS},
        'titles': dict(sorted(pages.items())),
        'text_files': {n: short(b) for n, b in sorted(assets.items()) if TEXT_FILE.match(n)},
        'integrity_count': len(json.loads(assets['integrity.json'].decode('utf-8'))),
        'gharib_apk': {n[len('gharib/'):]: short(b)
                       for n, b in sorted(assets.items())
                       if n.startswith('gharib/') and n.endswith('.json')},
        'pages': {n: page_stats(b) for n, b in sorted(assets.items()) if n.endswith('.html')},
        'markers': {n: {m: assets[n].decode('utf-8', 'replace').count(m) for m in ms}
                    for n, ms in MARKERS.items() if n in assets},
        'bridges': bridge_calls(assets),
        'pack': {n: short(b) for n, b in sorted(pack.items())},
    }
    return inv


def compare(inv, assets, pack, dex_blobs):
    """returns (missing, changed, extra) as three lists of 'what: name' strings."""
    missing, changed, extra = [], [], []

    # --- drawer titles
    titles = json.loads(assets['titles.json'].decode('utf-8')).get('pages', {})
    want = inv['titles']
    for k, v in want.items():
        if k not in titles:
            missing.append('title: %s' % k)
        elif titles[k] != v:
            changed.append('title: %s %r -> %r' % (k, v, titles[k]))
    for k in titles:
        if k not in want:
            extra.append('title: %s' % k)
    for k, v in titles.items():
        if not str(v).strip():
            missing.append('title empty: %s' % k)
        elif NUMERIC_TITLE.match(str(v)):
            changed.append('title is a page number: %s = %r' % (k, v))
    # the 40-character rule is for titles written from now on; the older pages carry
    # longer ones and the gate must not fail a build for text that was always there
    for k in extra:
        if not k.startswith('title: '):
            continue
        name = k.split(': ', 1)[1]
        if len(str(titles.get(name, ''))) > MAX_TITLE_CHARS:
            changed.append('new title too long (%d): %s'
                           % (len(str(titles[name])), name))

    # --- page texts
    texts = {n: short(b) for n, b in assets.items() if TEXT_FILE.match(n)}
    for n, h in inv['text_files'].items():
        if n not in texts:
            missing.append('text: %s' % n)
        elif texts[n] != h:
            changed.append('text: %s' % n)
    for n in texts:
        if n not in inv['text_files']:
            extra.append('text: %s' % n)

    # --- integrity.json
    if 'integrity.json' not in assets:
        missing.append('file: integrity.json')
    else:
        n = len(json.loads(assets['integrity.json'].decode('utf-8')))
        if n != inv['integrity_count']:
            changed.append('integrity.json entries: %d -> %d' % (inv['integrity_count'], n))

    # --- gharib inside the apk
    gh = {n[len('gharib/'):]: short(b) for n, b in assets.items()
          if n.startswith('gharib/') and n.endswith('.json')}
    for n, h in inv['gharib_apk'].items():
        if n not in gh:
            missing.append('gharib: %s' % n)
        elif gh[n] != h:
            changed.append('gharib: %s' % n)
    for n in gh:
        if n not in inv['gharib_apk']:
            extra.append('gharib: %s' % n)

    # --- the html pages
    stats = {n: page_stats(b) for n, b in assets.items() if n.endswith('.html')}
    for n, s in inv['pages'].items():
        if n not in stats:
            missing.append('page: %s' % n)
        elif stats[n] != s:
            changed.append('page: %s tags %d -> %d, text %d -> %d'
                           % (n, s['tags'], stats[n]['tags'], s['text'], stats[n]['text']))
    for n in stats:
        if n not in inv['pages']:
            extra.append('page: %s' % n)

    # --- one marker per page: a dropped card or button shows up here by name
    for n, ms in inv.get('markers', {}).items():
        if n not in assets:
            missing.append('page for markers: %s' % n)
            continue
        body = assets[n].decode('utf-8', 'replace')
        for m, want in ms.items():
            got = body.count(m)
            if got < want:
                missing.append('elements in %s: %r %d -> %d' % (n, m, want, got))
            elif got > want:
                extra.append('elements in %s: %r %d -> %d' % (n, m, want, got))

    # --- bridge calls and the methods behind them
    calls = bridge_calls(assets)
    blob = b'\x00'.join(dex_blobs)
    for obj, methods in inv['bridges'].items():
        for m in methods:
            if m not in calls.get(obj, []):
                missing.append('bridge call: %s.%s' % (obj, m))
            if blob and m.encode() not in blob:
                missing.append('bridge method in dex: %s.%s' % (obj, m))

    # --- the content pack
    for n, h in inv['pack'].items():
        if n not in pack:
            missing.append('pack: %s' % n)
        elif short(pack[n]) != h:
            changed.append('pack: %s' % n)
    for n in pack:
        if n not in inv['pack']:
            extra.append('pack: %s' % n)

    return missing, changed, extra


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('mode', choices=('write', 'check'))
    ap.add_argument('--apk', required=True)
    ap.add_argument('--inventory', default='tools/content_inventory.json')
    ap.add_argument('--pack-dir', help='a directory holding tools/, gharib/, tahlil/')
    ap.add_argument('--repo', help='the repo root; the pack files are read from it')
    ap.add_argument('--note', default='')
    ap.add_argument('--allow', default='',
                    help='changes/<version>.json: the removals this release decided on')
    a = ap.parse_args(argv)

    assets = apk_assets(a.apk)
    if 'titles.json' not in assets:
        print('content_inventory: the apk carries no assets/titles.json')
        return 2

    if a.mode == 'write':
        if a.pack_dir:
            pack = pack_tree(a.pack_dir)
        elif a.repo:
            pack = pack_from_repo(a.repo, list(_inventory_pack_names(a.inventory)))
        else:
            ap.error('write needs --pack-dir or --repo')
        inv = build(a.apk, pack, a.note)
        with open(a.inventory, 'w', encoding='utf-8') as fh:
            json.dump(inv, fh, ensure_ascii=False, indent=1, sort_keys=True)
            fh.write('\n')
        print('content_inventory: wrote %s (%d titles, %d texts, %d gharib, %d pages, %d pack files)'
              % (a.inventory, len(inv['titles']), len(inv['text_files']),
                 len(inv['gharib_apk']), len(inv['pages']), len(inv['pack'])))
        return 0

    with open(a.inventory, encoding='utf-8') as fh:
        inv = json.load(fh)
    if a.pack_dir:
        pack = pack_tree(a.pack_dir)
    elif a.repo:
        pack = pack_from_repo(a.repo, list(inv['pack']))
    else:
        ap.error('check needs --pack-dir or --repo')

    missing, changed, extra = compare(inv, assets, pack, dex_names(a.apk))

    # A removal this release decided on, in writing, is not a loss: the change list names
    # it and the build says so out loud. Everything else still stops the build.
    allowed = []
    if a.allow:
        try:
            allowed = list((json.load(open(a.allow, encoding='utf-8')) or {}).get('removals') or [])
        except Exception as e:
            print('content_inventory: could not read %s: %s' % (a.allow, e))
            return 2

    def decided(item):
        name = item.split(': ', 1)[-1]
        for pat in allowed:
            if fnmatch.fnmatch(name, pat) or fnmatch.fnmatch(name.split('/')[0] + '/*', pat):
                return True
        return False

    excused = [x for x in missing + changed if decided(x)]
    missing = [x for x in missing if not decided(x)]
    changed = [x for x in changed if not decided(x)]

    total = (len(inv['titles']) + len(inv['text_files']) + len(inv['gharib_apk'])
             + len(inv['pages']) + len(inv['pack'])
             + sum(len(v) for v in inv['bridges'].values())
             + sum(len(v) for v in inv.get('markers', {}).values()) + 1)
    print('content_inventory: %d entries checked against %s' % (total, a.inventory))
    for label, items in (('ناقص', missing), ('اتغير', changed), ('زايد', extra)):
        for it in items[:40]:
            print('  %s: %s' % (label, it))
        if len(items) > 40:
            print('  %s: ... and %d more' % (label, len(items) - 40))
    if excused:
        print('  مقصود بقرار مكتوب: %d' % len(excused))
        for it in excused[:40]:
            print('    مقصود: %s' % it)
    print('inventory change: +%d -%d ~%d   |   الجرد اتغير: +%d -%d'
          % (len(extra), len(missing), len(changed), len(extra), len(missing)))
    if missing or changed:
        print('content_inventory: BUILD STOPPED - the build lost content that 1.494 carried')
        return 1
    print('content_inventory: nothing lost')
    return 0


def _inventory_pack_names(path):
    try:
        with open(path, encoding='utf-8') as fh:
            return json.load(fh)['pack'].keys()
    except Exception:
        return []


if __name__ == '__main__':
    sys.exit(main())
