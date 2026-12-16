#!/usr/bin/env python3
"""Guard inventory: record what the app ships, refuse a build that lost something.

The point is not to describe the app. The point is to make "a page / text /
audio file / tool / activity that is on people's phones is missing from this
build" a red build instead of a silent regression.

    # baseline from the build that is live on phones
    inventory.py build --apk /tmp/live.apk --out /tmp/base.json

    # what this branch would ship
    inventory.py build --assets app/src/main/assets --out /tmp/cur.json

    # compare (exit 1 when something is gone)
    inventory.py check --baseline /tmp/base.json --current /tmp/cur.json \
        --allow tools/guard/allow-removed.json --report guard-report.md \
        --manifest-base /tmp/base-AndroidManifest.xml \
        --manifest-current app/src/main/AndroidManifest.xml

Categories that must never shrink without a deliberate entry in the allow file:
    pages, pages2, menu, menu_pages, texts, audio, tools, top, activities

Category reported and only failed on a large drop (the content bundle from
Drive legitimately churns): asset_files, grouped by top-level folder.

Exit codes: 0 ok, 1 something disappeared, 2 usage or read error.
"""
import argparse
import json
import os
import re
import sys
import zipfile

HARD = ('pages', 'pages2', 'menu', 'menu_pages', 'texts', 'audio', 'tools', 'top')
ALL_CATS = HARD + ('asset_files', 'activities', 'missing_refs')


# ---------- reading a tree of assets (a directory or a built apk) ----------

def names_from_dir(root):
    out = []
    for dirpath, _, files in os.walk(root):
        for f in files:
            rel = os.path.relpath(os.path.join(dirpath, f), root).replace(os.sep, '/')
            out.append('assets/' + rel)
    return out


def reader_dir(root):
    def read(name):
        with open(os.path.join(root, name[len('assets/'):]), 'rb') as fh:
            return fh.read()
    return names_from_dir(root), read


def reader_apk(path):
    z = zipfile.ZipFile(path)
    names = [n for n in z.namelist() if n.startswith('assets/') and not n.endswith('/')]
    return names, z.read


def load_json(read, name):
    try:
        return json.loads(read(name).decode('utf-8'))
    except Exception:
        return None


def walk_menu(items, ids, pages):
    for it in items or []:
        if not isinstance(it, dict):
            continue
        if it.get('id'):
            ids.add(str(it['id']))
        if it.get('page'):
            pages.add(str(it['page']))
        walk_menu(it.get('children'), ids, pages)


def collect(names, read):
    nameset = set(names)
    pages, pages2, menu, menu_pages, texts, audio = (set() for _ in range(6))
    refs = set()

    def page_refs(p):
        for t in p.get('texts') or []:
            if isinstance(t, dict) and t.get('file'):
                texts.add(str(t['file']))
                refs.add(str(t['file']))
        for a in p.get('audio') or []:
            if isinstance(a, dict) and a.get('file'):
                audio.add(str(a['file']))
                refs.add(str(a['file']))
        for im in p.get('images') or []:
            if isinstance(im, str):
                refs.add(im)
        if isinstance(p.get('bg'), str) and p['bg'] and not p['bg'].startswith('#'):
            refs.add(p['bg'])

    p1 = load_json(read, 'assets/pages.json')
    if p1:
        pages |= {str(k) for k in (p1.get('pages') or {})}
        walk_menu(p1.get('menu'), menu, menu_pages)
        for p in (p1.get('pages') or {}).values():
            page_refs(p)

    p2 = load_json(read, 'assets/pages2.json')
    if p2:
        pages2 |= {str(k) for k in (p2.get('pages') or {})}
        walk_menu(p2.get('menu'), menu, menu_pages)
        for p in (p2.get('pages') or {}).values():
            page_refs(p)

    # files that are actually in the bundle, not only the ones a json points at
    texts |= {n[len('assets/'):] for n in nameset if n.startswith('assets/text/')}
    audio |= {n[len('assets/'):] for n in nameset if n.startswith('assets/audio/')}
    tools = {n[len('assets/'):] for n in nameset if n.startswith('assets/tools/')}
    top = {n[len('assets/'):] for n in nameset
           if n.startswith('assets/') and n.count('/') == 1}

    # a page that points at a file the bundle no longer has is the exact
    # failure this guard exists for: the page opens and shows nothing.
    missing_refs = sorted(r for r in refs
                          if not r.startswith('overlay/') and ('assets/' + r) not in nameset)

    return {
        'missing_refs': missing_refs,
        'pages': sorted(pages),
        'pages2': sorted(pages2),
        'menu': sorted(menu),
        'menu_pages': sorted(menu_pages),
        'texts': sorted(texts),
        'audio': sorted(audio),
        'tools': sorted(tools),
        'top': sorted(top),
        'asset_files': sorted(nameset),
        'counts': {
            'pages': len(pages), 'pages2': len(pages2), 'menu': len(menu),
            'texts': len(texts), 'audio': len(audio), 'tools': len(tools),
            'top': len(top), 'asset_files': len(nameset),
            'missing_refs': len(missing_refs),
        },
    }


ACTIVITY_RE = re.compile(
    r'<(activity|activity-alias|receiver|service|provider)[^>]*android:name="\.([A-Za-z0-9_]+)"')


def activities(manifest_path):
    if not manifest_path or not os.path.exists(manifest_path):
        return None
    text = open(manifest_path, encoding='utf-8', errors='replace').read()
    return sorted({m.group(2) for m in ACTIVITY_RE.finditer(text)})


# ---------- allow list ----------

def load_allow(path):
    if not path or not os.path.exists(path):
        return {}
    data = json.load(open(path, encoding='utf-8'))
    data = data.get('removed', data) if isinstance(data, dict) else {}
    out = {}
    for cat, val in (data or {}).items():
        if isinstance(val, dict):
            out[cat] = {str(k) for k in val}          # {"a18": "reason"}
        elif isinstance(val, list):
            out[cat] = {str(v) for v in val}
    return out


# ---------- compare ----------

def top_folder(asset_path):
    parts = asset_path.split('/')
    return parts[1] if len(parts) > 2 else '(root)'


def compare(base, cur, allow):
    fails, warns = [], []

    for cat in HARD:
        b, c = set(base.get(cat) or []), set(cur.get(cat) or [])
        gone = sorted(b - c - allow.get(cat, set()))
        if gone:
            fails.append((cat, gone))

    # the current bundle is the one that matters here: a reference with no file
    # behind it is broken now, whatever the baseline looked like
    broken = sorted(set(cur.get('missing_refs') or []) - allow.get('missing_refs', set()))
    if broken:
        fails.append(('missing_refs', broken))

    if base.get('activities') is not None and cur.get('activities') is not None:
        gone_acts = sorted(set(base['activities']) - set(cur['activities'])
                           - allow.get('activities', set()))
        if gone_acts:
            fails.append(('activities', gone_acts))

    b_files = set(base.get('asset_files') or [])
    c_files = set(cur.get('asset_files') or [])
    gone_files = b_files - c_files - allow.get('asset_files', set())
    if gone_files:
        by_dir = {}
        for f in gone_files:
            by_dir.setdefault(top_folder(f), []).append(f)
        b_dirs = {}
        for f in b_files:
            b_dirs[top_folder(f)] = b_dirs.get(top_folder(f), 0) + 1
        vanished = [d for d in by_dir if b_dirs.get(d, 0) - len(by_dir[d]) <= 0]
        limit = max(25, int(len(b_files) * 0.02))
        if vanished or len(gone_files) > limit:
            fails.append(('asset_files', sorted(gone_files)))
        else:
            warns.append(('asset_files', sorted(gone_files)))
    return fails, warns


def render_report(base_meta, cur_meta, base, cur, fails, warns, allow_path):
    lines = ['# guard: did anything disappear?', '']
    lines.append('baseline: %s' % (base_meta,))
    lines.append('current:  %s' % (cur_meta,))
    lines.append('allow list: %s' % (allow_path if allow_path else '(none)'))
    lines.append('')
    lines.append('| category | baseline | now | lost |')
    lines.append('|---|---|---|---|')
    lost_by_cat = {c: len(v) for c, v in fails + warns}
    for cat in ALL_CATS:
        b = base.get('counts', {}).get(cat)
        if b is None:
            b = len(base.get(cat) or [])
        c = cur.get('counts', {}).get(cat)
        if c is None:
            c = len(cur.get(cat) or [])
        lines.append('| %s | %s | %s | %s |' % (cat, b, c, lost_by_cat.get(cat, 0)))
    lines.append('')
    if fails:
        lines.append('## GONE (this build must not ship)')
        for cat, items in fails:
            lines.append('### %s: %s' % (cat, len(items)))
            for it in items[:200]:
                lines.append('- `%s`' % it)
            if len(items) > 200:
                lines.append('- ... and %s more' % (len(items) - 200))
        lines.append('')
        lines.append('If a removal is intended, name it in `tools/guard/allow-removed.json` '
                     'with a reason, in the same pull request:')
        lines.append('')
        lines.append('```json')
        lines.append('{"removed": {"pages": {"a18": "why it is gone"}}}')
        lines.append('```')
        lines.append('')
    if warns:
        lines.append('## warn (content churn, below the fail threshold)')
        for cat, items in warns:
            lines.append('### %s: %s' % (cat, len(items)))
            for it in items[:50]:
                lines.append('- `%s`' % it)
        lines.append('')
    if not fails and not warns:
        lines.append('Nothing is missing. OK.')
    lines.append('')
    return '\n'.join(lines)


def cmd_build(args):
    if args.apk:
        names, read = reader_apk(args.apk)
        meta = {'kind': 'apk', 'path': os.path.basename(args.apk),
                'versionCode': args.version_code, 'versionName': args.version_name}
    else:
        names, read = reader_dir(args.assets)
        meta = {'kind': 'assets-dir', 'path': args.assets}
    inv = collect(names, read)
    inv['meta'] = meta
    acts = activities(args.manifest)
    if acts is not None:
        inv['activities'] = acts
        inv['counts']['activities'] = len(acts)
    with open(args.out, 'w', encoding='utf-8') as fh:
        json.dump(inv, fh, indent=1, sort_keys=True)
    print('wrote', args.out, json.dumps(inv['counts'], sort_keys=True))
    return 0


def cmd_check(args):
    base = json.load(open(args.baseline, encoding='utf-8'))
    cur = json.load(open(args.current, encoding='utf-8'))
    if args.manifest_base:
        base['activities'] = activities(args.manifest_base)
    if args.manifest_current:
        cur['activities'] = activities(args.manifest_current)
    allow = load_allow(args.allow)
    fails, warns = compare(base, cur, allow)
    report = render_report(base.get('meta'), cur.get('meta'), base, cur, fails, warns, args.allow)
    print(report)
    if args.report:
        with open(args.report, 'w', encoding='utf-8') as fh:
            fh.write(report)
    if fails and not args.report_only:
        print('RESULT: FAIL - something that exists on the live app is missing from this build')
        return 1
    if fails:
        print('RESULT: WARN (report-only) - missing items listed above')
        return 0
    print('RESULT: OK')
    return 0


def main(argv):
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest='mode', required=True)

    b = sub.add_parser('build')
    b.add_argument('--assets')
    b.add_argument('--apk')
    b.add_argument('--out', required=True)
    b.add_argument('--manifest')
    b.add_argument('--version-code')
    b.add_argument('--version-name')

    c = sub.add_parser('check')
    c.add_argument('--baseline', required=True)
    c.add_argument('--current', required=True)
    c.add_argument('--allow')
    c.add_argument('--report')
    c.add_argument('--manifest-base')
    c.add_argument('--manifest-current')
    c.add_argument('--report-only', action='store_true')

    args = p.parse_args(argv)
    if args.mode == 'build':
        if bool(args.assets) == bool(args.apk):
            p.error('build needs exactly one of --assets or --apk')
        return cmd_build(args)
    return cmd_check(args)


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
