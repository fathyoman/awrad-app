#!/usr/bin/env python3
"""Generate tools/ui_manifest.json: everything the app must have, recorded from a shipped APK.

Why this exists: Fathy asked for a way to know that nothing disappeared without having to
trawl the app himself after every edit. This file is that record. It is generated from a
shipped APK plus the sources, and tools/check_ui_manifest.py fails a build when something
in it goes missing.

The manifest records the TARGET state, not merely whatever the last build happened to
contain: the inline counters on the wazefa and almotr pages were removed in commit a416219
(1.430) and are recorded here as required, so restoring them closes a known gap instead of
being a memory test.

Usage:
  python3 tools/gen_ui_manifest.py --apk /path/to/awrad-2.03.apk [--repo .] [--out tools/ui_manifest.json]
"""
import argparse
import hashlib
import json
import os
import re
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import uihtml

# Page fields that describe what a page offers. A drop in any of these is a regression.
PAGE_INT_FIELDS = ('counters', 'buttons', 'texts', 'audio', 'images')

# Stable markers counted inside a web page. Only counts above zero are stored, so the file
# stays readable; a marker that goes to zero is exactly the kind of loss this catches.
WEB_MARKERS = ('class="card"', "awOpenTool(", '◈', 'data-id=', '<img', 'class="chip"')

# The counters the app must have on its wird pages. Taken from the lines removed in
# commit a416219 (1.430), which is when they were lost: block index -> target count.
REQUIRED_INLINE_COUNTERS = {
    'wazefa': [[0, 66], [2, 1], [3, 100], [4, 1], [5, 1], [6, 100]],
    'almotr': [[0, 129]],
}

SETTINGS_CALL = re.compile(r'\b(toggleRow|addRow|settingRow|switchRow|row)\s*\(')
ARABIC_STR = re.compile(r'"([^"\\]*[\u0600-\u06FF][^"\\]*)"')


def apk_assets(apk):
    z = zipfile.ZipFile(apk)
    return {n[len('assets/'):]: z.read(n) for n in z.namelist()
            if n.startswith('assets/') and not n.endswith('/')}


def load_pages(assets):
    """pages2.json wins over pages.json for the same id; missing keys fall back."""
    merged = {}
    for name in ('pages.json', 'pages2.json'):
        if name not in assets:
            continue
        doc = json.loads(assets[name].decode('utf-8'))
        pages = doc.get('pages') or {}
        items = pages.items() if isinstance(pages, dict) else [(p.get('id'), p) for p in pages]
        for pid, page in items:
            if not isinstance(page, dict) or not pid:
                continue
            merged.setdefault(pid, {})
            merged[pid].update({k: v for k, v in page.items()})
    return merged


def menu_rows(assets):
    for name in ('pages2.json', 'pages.json'):
        if name not in assets:
            continue
        doc = json.loads(assets[name].decode('utf-8'))
        menu = doc.get('menu')
        if isinstance(menu, list) and menu:
            return [{'id': m.get('id'), 'page': m.get('page')} for m in menu if isinstance(m, dict)]
    return []


def web_pages(assets):
    """Structure, not substring counts: elements, ids, and named metrics (tools/uihtml.py)."""
    out = {}
    for path, data in sorted(assets.items()):
        if not path.endswith('.html'):
            continue
        doc = uihtml.read(data.decode('utf-8', 'replace'))
        out[path] = {'bytes': len(data), 'elements': doc.elements,
                     'ids': len(doc.ids), 'markers': uihtml.metrics(doc, uihtml.MARKERS)}
    return out


def tools_entries(assets):
    """code -> number of places the page calls it (attribute or its own script)."""
    if 'tools/index.html' not in assets:
        return {}
    return uihtml.tool_call_sites(uihtml.read(assets['tools/index.html'].decode('utf-8', 'replace')))


def settings_rows(repo):
    path = os.path.join(repo, 'app/src/main/java/com/fathyoman/awrad/SettingsActivity.java')
    if not os.path.isfile(path):
        return []
    src = open(path, encoding='utf-8', errors='replace').read()
    labels = []
    for m in SETTINGS_CALL.finditer(src):
        tail = src[m.end():m.end() + 400]
        hit = ARABIC_STR.search(tail)
        if hit:
            label = hit.group(1).strip()
            if 2 < len(label) <= 40 and label not in labels:
                labels.append(label)
    return labels


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--apk', required=True)
    ap.add_argument('--repo', default='.')
    ap.add_argument('--out', default='tools/ui_manifest.json')
    ap.add_argument('--pack-dir', default='',
                    help='directory holding the pages.json/pages2.json the build inputs carry; '
                         'pages in the manifest that it lacks are recorded as known_gaps, not as '
                         'regressions')
    args = ap.parse_args()

    raw = open(args.apk, 'rb').read()
    assets = apk_assets(args.apk)
    pages = load_pages(assets)

    manifest = {
        'manifest_version': 1,
        'note': ('Everything the app must have, recorded from a shipped APK plus the sources. '
                 'tools/check_ui_manifest.py fails a build when any of it disappears. '
                 'Recorded as the target state: code_features holds things that must exist even '
                 'where the current source has lost them.'),
        'source': {
            'apk': os.path.basename(args.apk),
            'apk_sha256': hashlib.sha256(raw).hexdigest(),
            'apk_bytes': len(raw),
            'app_version': '2.03 (versionCode 2003)',
        },
        'counts': {},
        'pages': {},
        'menu': menu_rows(assets),
        'web_pages': web_pages(assets),
        'tools_entries': tools_entries(assets),
        'settings_rows': settings_rows(args.repo),
        'code_features': {
            'inline_counters': {
                'note': ('page id -> [block index, target count]. Removed in a416219 (1.430); '
                         'the manifest requires them back, so the build stays red until they are.'),
                'pages': REQUIRED_INLINE_COUNTERS,
            },
        },
    }

    for pid, page in sorted(pages.items()):
        row = {}
        for f in PAGE_INT_FIELDS:
            v = page.get(f)
            if isinstance(v, (list, dict)):
                v = len(v)
            if isinstance(v, int) and v:
                row[f] = v
        if page.get('banner'):
            row['banner'] = True
        if page.get('class'):
            row['class'] = page['class']
        if row:
            manifest['pages'][pid] = row

    # The build inputs (the three content zips) carry a smaller edition than the shipped APK:
    # 76 pages exist in 2.03 and not in them. Fathy decided on 10 Dec not to change the pack, so
    # those pages are recorded as a known gap - required by the app, not supplied by the pack -
    # and the check reports them separately instead of failing on them.
    gap_pages = []
    if args.pack_dir:
        pack_ids = set()
        for name in ('pages.json', 'pages2.json'):
            path = os.path.join(args.pack_dir, name)
            if os.path.isfile(path):
                doc = json.load(open(path, encoding='utf-8'))
                pages_ = doc.get('pages') or {}
                pack_ids |= set(pages_.keys() if isinstance(pages_, dict)
                                else [p.get('id') for p in pages_])
        gap_pages = sorted(set(manifest['pages']) - pack_ids)
    # The pack's own page map and its own text files disagree in 238 files: the pack's texts were
    # rewritten after its map was built. That is the pack's defect, so it is recorded here as a
    # named baseline instead of being handled by a threshold in the check. The check then enforces
    # hashes on every tree: a file whose hash is the one written here is a known gap, and any other
    # difference - a 239th file, or one of these changing again - is a regression.
    gap_texts = {}
    if args.pack_dir:
        pack_map = {}
        for name in ('pages2.json', 'pages.json'):
            path = os.path.join(args.pack_dir, name)
            if os.path.isfile(path):
                doc = json.load(open(path, encoding='utf-8'))
                pages_ = doc.get('pages') or {}
                items = (pages_.items() if isinstance(pages_, dict)
                         else [(p.get('id'), p) for p in pages_])
                for pid, page in items:
                    if not (isinstance(page, dict) and pid):
                        continue
                    for t in (page.get('texts') or []):
                        f, want = (t or {}).get('file'), (t or {}).get('sha256')
                        if f and want:
                            pack_map.setdefault(f, want)
        for f, want in sorted(pack_map.items()):
            full = os.path.join(args.pack_dir, f)
            if not os.path.isfile(full):
                continue
            got = hashlib.sha256(open(full, 'rb').read()).hexdigest()
            if got != want:
                gap_texts[f] = got

    manifest['known_gaps'] = {
        'note': ('Pages the app has and the current content zips do not carry (the pack is a '
                 'smaller edition; decision 10 Dec 2026: leave the pack as it is). A build from '
                 'those zips reports them as MISSING (known content gap), not as regressions. '
                 'texts records the pack files whose own hash differs from the pack page map, '
                 'with the hash they have: those are reported as known gaps, anything else is a '
                 'regression.'),
        'pages': gap_pages,
        'texts': gap_texts,
    }

    manifest['counts'] = {
        'pages': len(manifest['pages']),
        'menu_rows': len(manifest['menu']),
        'web_pages': len(manifest['web_pages']),
        'tools_entries': len(manifest['tools_entries']),
        'settings_rows': len(manifest['settings_rows']),
        'required_inline_counter_pages': len(REQUIRED_INLINE_COUNTERS),
        'known_gap_pages': len(gap_pages),
    }

    os.makedirs(os.path.dirname(args.out) or '.', exist_ok=True)
    with open(args.out, 'w', encoding='utf-8') as f:
        json.dump(manifest, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write('\n')
    print('wrote', args.out, os.path.getsize(args.out), 'bytes')
    print(json.dumps(manifest['counts'], ensure_ascii=False))


if __name__ == '__main__':
    sys.exit(main())
