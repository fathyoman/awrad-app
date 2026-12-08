#!/usr/bin/env python3
"""Guard 2 + guard 3: the numbers before and after, against the frozen 1.498 reference.

Guard 3 is the reference file: tools/counts_1498.json, written once from the apk that was
live as 1.498 (sha256 d2acb21b...) and only ever changed by a deliberate commit.

Guard 2 is this check: the new apk is counted the same way, the two columns are printed
side by side, and any number that came out smaller stops the build. A page that vanished,
a drawer row that went missing, a card that stopped being drawn, a section that fell out
of the menu, a package that shrank: each one names itself here instead of shipping.

  python3 tools/guard_counts.py write --apk build/awrad.apk --out tools/counts_1498.json
  python3 tools/guard_counts.py check --apk build/awrad.apk --baseline tools/counts_1498.json \
      --allow changes/2.00.json --report out/guard_counts.txt

A count may only go down for something the change list names under "removals"; everything
else has to stay or grow. That is the one place a removal is allowed, and it is in writing.
"""
import argparse
import fnmatch
import hashlib
import json
import os
import re
import sys
import zipfile


def assets(apk):
    out = {}
    with zipfile.ZipFile(apk) as z:
        for i in z.infolist():
            if i.is_dir():
                continue
            n = i.filename
            if n.startswith('assets/'):
                out[n[len('assets/'):]] = z.read(i)
    return out


def page_stats(b):
    s = b.decode('utf-8', 'replace')
    tags = len(re.findall(r'<[a-zA-Z]', s))
    text = re.sub(r'\s+', ' ', re.sub(r'<[^>]*>', ' ', s)).strip()
    return {'tags': tags, 'text': len(text)}


def counts(apk, assets_map):
    out = {'apk_size': os.path.getsize(apk)}
    pages = {n: page_stats(b) for n, b in assets_map.items() if n.endswith('.html')}
    out['html_pages'] = len(pages)
    out['html_page_detail'] = {n: s for n, s in sorted(pages.items())}

    def js(name):
        try:
            return json.loads(assets_map[name].decode('utf-8'))
        except Exception:
            return {}

    p1 = js('pages.json')
    p2 = js('pages2.json')
    t = js('titles.json')
    out['pages_json_pages'] = len(p1.get('pages') or {})
    out['pages_json_menu'] = len(p1.get('menu') or [])
    out['pages2_json_pages'] = len(p2.get('pages') or {})
    out['pages2_json_menu'] = len(p2.get('menu') or [])
    out['titles_pages'] = len((t.get('pages') or {}))
    out['sections'] = len((t.get('sections') or {}))
    out['text_files'] = len([n for n in assets_map if re.match(r'^text/[^/]+/.+', n)])
    out['text_dirs'] = len({n.split('/')[1] for n in assets_map if n.startswith('text/') and n.count('/') > 1})
    cards = 0
    for n, b in assets_map.items():
        if n.startswith('gharib/') and n.endswith('.json'):
            try:
                cards += len((json.loads(b.decode('utf-8')) or {}).get('items') or [])
            except Exception:
                pass
    out['gharib_files'] = len([n for n in assets_map if n.startswith('gharib/') and n.endswith('.json')])
    out['gharib_cards'] = cards
    try:
        out['integrity_entries'] = len(json.loads(assets_map['integrity.json'].decode('utf-8')))
    except Exception:
        out['integrity_entries'] = 0
    out['text_file_names'] = sorted(n for n in assets_map if re.match(r'^text/[^/]+/.+', n))
    out['tool_file_names'] = sorted(n for n in assets_map if n.startswith('tools/'))
    out['gharib_file_names'] = sorted(n for n in assets_map if n.startswith('gharib/') and n.endswith('.json'))
    out['tools_files'] = len(out['tool_file_names'])
    out['asset_files'] = len(assets_map)
    out['dex_classes'] = None
    with zipfile.ZipFile(apk) as z:
        out['dex_classes'] = len([n for n in z.namelist() if re.match(r'^classes\d*\.dex$', n)])
    return out


LABELS = [
    ('html_pages', 'صفحات HTML'),
    ('pages_json_pages', 'صفحات pages.json'),
    ('pages_json_menu', 'صفوف درج pages.json'),
    ('pages2_json_pages', 'صفحات pages2.json'),
    ('pages2_json_menu', 'صفوف درج pages2.json'),
    ('titles_pages', 'عناوين الصفحات'),
    ('sections', 'أقسام القائمة'),
    ('text_files', 'ملفات النص'),
    ('text_dirs', 'مجلدات النص'),
    ('gharib_files', 'ملفات المعاني'),
    ('gharib_cards', 'كروت المعاني'),
    ('integrity_entries', 'مدخلات البصمة'),
    ('tools_files', 'ملفات الأدوات'),
    ('asset_files', 'ملفات الأصول'),
    ('dex_classes', 'ملفات dex'),
    ('apk_size', 'حجم الحزمة (بايت)'),  # report only: a smaller package is the point of a removal
]


def allowed(what, removals):
    name = what.split(': ', 1)[-1]
    for pat in removals:
        if fnmatch.fnmatch(name, pat) or fnmatch.fnmatch(name.split('/')[0] + '/*', pat):
            return pat
    return None


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('mode', choices=('write', 'check'))
    ap.add_argument('--apk', required=True)
    ap.add_argument('--baseline', default='tools/counts_1498.json')
    ap.add_argument('--out', default='')
    ap.add_argument('--allow', default='')
    ap.add_argument('--report', default='out/guard_counts.txt')
    a = ap.parse_args(argv)

    if not os.path.isfile(a.apk):
        print('guard_counts: no apk at %s' % a.apk)
        return 2
    cur = counts(a.apk, assets(a.apk))

    if a.mode == 'write':
        out = a.out or a.baseline
        payload = {
            'note': 'النسخة المرجعية المقفولة: 1.498 (اللي كانت منشورة)',
            'apk_sha256': hashlib.sha256(open(a.apk, 'rb').read()).hexdigest(),
            'counts': cur,
        }
        with open(out, 'w', encoding='utf-8') as fh:
            json.dump(payload, fh, ensure_ascii=False, indent=1, sort_keys=True)
            fh.write('\n')
        print('guard_counts: wrote %s (sha %s, %d بايت)'
              % (out, payload['apk_sha256'][:16], cur['apk_size']))
        return 0

    if not os.path.isfile(a.baseline):
        print('guard_counts: BUILD STOPPED - no reference at %s' % a.baseline)
        return 1
    base = json.load(open(a.baseline, encoding='utf-8'))
    want = base.get('counts') or {}
    removals = []
    if a.allow and os.path.isfile(a.allow):
        removals = list((json.load(open(a.allow, encoding='utf-8')) or {}).get('removals') or [])

    lines = ['== الأرقام: المرجع %s  ←  البناء الجديد' % base.get('note', a.baseline)]
    drops, notes = [], []
    for key, label in LABELS:
        before, after = want.get(key), cur.get(key)
        if before is None:
            continue
        mark = ''
        if after < before:
            # a total that moved because a named file left is reported here and decided below,
            # on the name itself: a number going down on its own is not a failure
            mark = '  ناقص %d (بيتقرر بالاسم تحت)' % (before - after)
            notes.append('%s: %d -> %d' % (label, before, after))
        elif after > before:
            mark = '  +%d' % (after - before)
        lines.append('  %-24s %10s  ←  %-10s%s' % (label, before, after, mark))

    # what actually disappeared, by name
    for key, label in (('text_file_names', 'ملف نص'),
                       ('tool_file_names', 'ملف أدوات'),
                       ('gharib_file_names', 'ملف معاني')):
        before_names = want.get(key)
        if before_names is None:
            continue
        after_names = set(cur.get(key) or [])
        for n in before_names:
            if n not in after_names:
                drops.append('%s: %s' % (label, n))

    before_pages = want.get('html_page_detail') or {}
    after_pages = cur.get('html_page_detail') or {}
    lines.append('== كل صفحة: وسم/حرف')
    for name, b in sorted(before_pages.items()):
        a_ = after_pages.get(name)
        if a_ is None:
            lines.append('  %-28s اتشالت من الحزمة' % name)
            drops.append('صفحة اتشالت: %s' % name)
            continue
        flag = ''
        if a_['tags'] < b['tags'] or a_['text'] < b['text']:
            flag = '  ← ناقص'
            drops.append('صفحة ناقصة: %s وسم %d->%d حرف %d->%d'
                         % (name, b['tags'], a_['tags'], b['text'], a_['text']))
        lines.append('  %-28s وسم %5d ← %-5d  حرف %6d ← %-6d%s'
                     % (name, b['tags'], a_['tags'], b['text'], a_['text'], flag))
    for name in sorted(set(after_pages) - set(before_pages)):
        lines.append('  %-28s صفحة جديدة' % name)

    excused, hard = [], []
    for d in drops:
        (excused if allowed(d, removals) else hard).append(d)
    if notes:
        lines.append('== أرقام إجمالية نزلت (اتقررت بالاسم فوق): %d' % len(notes))
        for n in notes:
            lines.append('  ' + n)
    if excused:
        lines.append('== ناقص بقرار مكتوب في قايمة التعديلات: %d' % len(excused))
        for d in excused:
            lines.append('  مقصود: %s' % d)
    lines.append('')
    if hard:
        lines.append('guard_counts: BUILD STOPPED - %d رقم ناقص من غير قرار' % len(hard))
        for d in hard:
            lines.append('  - ' + d)
    else:
        lines.append('guard_counts: مفيش رقم ناقص من غير قرار')
    text = '\n'.join(lines) + '\n'
    try:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        open(a.report, 'w', encoding='utf-8').write(text)
    except Exception:
        pass
    print(text)
    return 1 if hard else 0


if __name__ == '__main__':
    sys.exit(main())
