#!/usr/bin/env python3
"""Check a built APK (or a built assets tree) against tools/ui_manifest.json.

What it does: reads what the build actually carries, compares it with the recorded manifest,
prints exactly what disappeared - by page and by name - and exits non-zero.

Usage:
  python3 tools/check_ui_manifest.py <apk-or-assets-dir> [--repo DIR] [--manifest PATH]
                                     [--allow-pending] [--json]

Exit codes:
  0  everything the manifest requires is there (or only pending target items, with --allow-pending)
  1  a regression: something the manifest requires has disappeared or shrank
  2  usage error, unreadable input, or a manifest that cannot be read

Pending items are the things the manifest requires but the current sources do not have yet
(the inline counters lost in a416219). They are reported separately and fail the run unless
--allow-pending is given: the gap is recorded, not forgiven.
"""
import argparse
import json
import os
import re
import sys
import zipfile

SETTINGS_FILE = 'app/src/main/java/com/fathyoman/awrad/SettingsActivity.java'
PAGE_FILE = 'app/src/main/java/com/fathyoman/awrad/PageActivity.java'
INLINE_PUT = re.compile(
    r'INLINE_COUNTERS\.put\(\s*"([A-Za-z0-9_]+)"\s*,\s*new\s+int\[\]\[\]\s*\{(.*?)\}\s*\)', re.S)


def read_assets(path):
    """Accept either a .apk (zip) or a built assets directory."""
    if os.path.isdir(path):
        out = {}
        for root, _, files in os.walk(path):
            for f in files:
                full = os.path.join(root, f)
                out[os.path.relpath(full, path)] = open(full, 'rb').read()
        return out
    if not os.path.isfile(path):
        raise SystemExit('no such file or directory: ' + path)
    z = zipfile.ZipFile(path)
    return {n[len('assets/'):]: z.read(n) for n in z.namelist()
            if n.startswith('assets/') and not n.endswith('/')}


def load_pages(assets):
    merged = {}
    for name in ('pages.json', 'pages2.json'):
        if name not in assets:
            continue
        doc = json.loads(assets[name].decode('utf-8'))
        pages = doc.get('pages') or {}
        items = pages.items() if isinstance(pages, dict) else [(p.get('id'), p) for p in pages]
        for pid, page in items:
            if isinstance(page, dict) and pid:
                merged.setdefault(pid, {}).update(page)
    return merged


def menu_pages(assets):
    for name in ('pages2.json', 'pages.json'):
        if name not in assets:
            continue
        menu = json.loads(assets[name].decode('utf-8')).get('menu')
        if isinstance(menu, list) and menu:
            return [m.get('page') for m in menu if isinstance(m, dict)]
    return []


# A settings row is a call to one of these builders followed by its Arabic label. This is
# the same extraction tools/gen_ui_manifest.py:99-112 used to record the rows. The check
# used to test the label against the whole file ("lbl not in src"), and that let a row go
# while its label survived somewhere else: on the trial branch (commit cfa2e6b) the row was
# deleted and the label stayed in the scroll-speed dialog's title, and the check passed.
SETTINGS_CALL = re.compile(r'\b(toggleRow|addRow|settingRow|switchRow|row)\s*\(')
ARABIC_STR = re.compile(r'"([^"\\]*[\u0600-\u06FF][^"\\]*)"')


def settings_row_labels(repo):
    """The labels of the rows the settings screen actually builds, or None if there is no file."""
    path = os.path.join(repo, SETTINGS_FILE)
    if not os.path.isfile(path):
        return None
    src = open(path, encoding='utf-8', errors='replace').read()
    labels = []
    for m in SETTINGS_CALL.finditer(src):
        hit = ARABIC_STR.search(src[m.end():m.end() + 400])
        if hit:
            label = hit.group(1).strip()
            if 2 < len(label) <= 40 and label not in labels:
                labels.append(label)
    return labels


def parse_inline_counters(repo):
    """page id -> [[block, target], ...] as the current source has it."""
    path = os.path.join(repo, PAGE_FILE)
    if not os.path.isfile(path):
        return None
    src = open(path, encoding='utf-8', errors='replace').read()
    out = {}
    for m in INLINE_PUT.finditer(src):
        pairs = []
        for a, b in re.findall(r'\{\s*(\d+)\s*,\s*(\d+)\s*\}', m.group(2)):
            pairs.append([int(a), int(b)])
        out[m.group(1)] = pairs
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('target', help='APK file or built assets directory')
    ap.add_argument('--repo', default='.')
    ap.add_argument('--manifest', default='tools/ui_manifest.json')
    ap.add_argument('--allow-pending', action='store_true',
                    help='report required-but-missing target items without failing')
    ap.add_argument('--json', action='store_true')
    args = ap.parse_args()

    if not os.path.isfile(args.manifest):
        print('manifest not found:', args.manifest, file=sys.stderr)
        return 2
    man = json.load(open(args.manifest, encoding='utf-8'))
    assets = read_assets(args.target)
    pages = load_pages(assets)

    problems = []       # regressions: something the manifest requires disappeared
    pending = []        # required targets the sources do not have yet (fail unless --allow-pending)
    gaps = []           # known content gaps, accepted by decision, reported only
    gap_pages = set(((man.get('known_gaps') or {}).get('pages')) or [])

    # ---- pages: id must exist, recorded fields must not shrink
    for pid, row in man.get('pages', {}).items():
        page = pages.get(pid)
        if page is None:
            if pid in gap_pages:
                gaps.append(f'page {pid}: not in this build (known content gap, the pack does not carry it)')
            else:
                problems.append(f'page {pid}: gone (the manifest requires it)')
            continue
        for field, want in row.items():
            if field in ('banner', 'class'):
                if field == 'banner' and not page.get('banner'):
                    problems.append(f'page {pid}: banner gone')
                if field == 'class' and page.get('class') != want:
                    problems.append(f'page {pid}: class {want} -> {page.get("class")}')
                continue
            got = page.get(field)
            if isinstance(got, (list, dict)):
                got = len(got)
            got = got or 0
            if got < want:
                problems.append(f'page {pid}: {field} {want} -> {got}')

    # ---- menu rows
    want_menu = [m.get('page') for m in man.get('menu', []) if isinstance(m, dict)]
    got_menu = menu_pages(assets)
    if want_menu and got_menu:
        missing = [p for p in want_menu if p not in got_menu]
        real = [p for p in missing if p not in gap_pages]
        if missing and len(missing) != len(real):
            gaps.append(f'menu: {len(missing) - len(real)} row(s) point at known-gap pages')
        if real:
            problems.append(f'menu: {len(real)} row(s) gone, first: {", ".join(real[:5])}')
    elif want_menu and not got_menu:
        problems.append('menu: no menu at all in the build')

    # ---- web pages: file, size, tag count, marker counts
    for path, row in man.get('web_pages', {}).items():
        data = assets.get(path)
        if data is None:
            problems.append(f'web page {path}: gone')
            continue
        text = data.decode('utf-8', 'replace')
        if len(data) < row.get('bytes', 0):
            problems.append(f'web page {path}: bytes {row.get("bytes")} -> {len(data)}')
        tags = text.count('<')
        if tags < row.get('tags', 0):
            problems.append(f'web page {path}: tags {row.get("tags")} -> {tags}')
        for marker, want in (row.get('markers') or {}).items():
            got = text.count(marker)
            if got < want:
                problems.append(f'web page {path}: marker {marker!r} {want} -> {got}')

    # ---- tools entries
    tools_html = assets.get('tools/index.html')
    if man.get('tools_entries') and tools_html:
        text = tools_html.decode('utf-8', 'replace')
        got = set(re.findall(r"awOpenTool\('([A-Za-z0-9_]+)'", text))
        missing = [e for e in man['tools_entries'] if e not in got]
        if missing:
            problems.append(f'tools: {len(missing)} tool(s) gone: {", ".join(missing[:8])}')

    # ---- settings rows (sources, not assets)
    # A row must exist as a row, not as a label somewhere in the file. A guard that cannot
    # read the rows at all is a failure, not a pass.
    if man.get('settings_rows'):
        labels = settings_row_labels(args.repo)
        if labels is None:
            problems.append(f'settings: {SETTINGS_FILE} not found under --repo {args.repo}')
        elif not labels:
            problems.append(f'settings: could not read a single row out of {SETTINGS_FILE}, '
                            f'so the {len(man["settings_rows"])} recorded rows cannot be checked')
        else:
            missing = [lbl for lbl in man['settings_rows'] if lbl not in labels]
            if missing:
                problems.append(f'settings: {len(missing)} row(s) gone: {", ".join(missing[:8])}')

    # ---- required code features: inline counters
    required = ((man.get('code_features') or {}).get('inline_counters') or {}).get('pages') or {}
    if required:
        have = parse_inline_counters(args.repo)
        if have is None:
            problems.append(f'code: {PAGE_FILE} not found under --repo {args.repo}')
        else:
            for pid, want in required.items():
                got = have.get(pid)
                if got != want:
                    pending.append(
                        f'inline counters on {pid}: required {want}, in the source '
                        + ('nothing' if not got else str(got)))

    ok = not problems and (not pending or args.allow_pending)
    if args.json:
        print(json.dumps({'ok': ok, 'problems': problems, 'pending': pending, 'known_gaps': gaps,
                          'checked': os.path.basename(args.target)}, ensure_ascii=False))
    else:
        for p in problems:
            print('REGRESSION:', p)
        for p in pending:
            print('MISSING (required, not yet restored):', p)
        if gaps:
            print(f'known content gaps (accepted, not failing): {len(gaps)}')
        if problems:
            print(f'FAIL: {len(problems)} regression(s), {len(pending)} pending item(s), '
                  f'{len(gaps)} known gap(s)')
        elif pending:
            print(('PASS (with ' + str(len(pending)) + ' pending item(s) allowed, '
                   + str(len(gaps)) + ' known gap(s))')
                  if args.allow_pending else
                  ('FAIL: ' + str(len(pending)) + ' required item(s) missing from the sources'))
        else:
            print('PASS: everything in the manifest is present'
                  + (f' ({len(gaps)} known content gap(s))' if gaps else ''))
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())
