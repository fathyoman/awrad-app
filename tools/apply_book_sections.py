#!/usr/bin/env python3
"""Put the two delivered books back on the menu: المنهاج النوراني / المنوال الرباني.

The book pages (mn01..mn37, mw03..mw28) arrived inside pages2.json with no menu row,
no title and nothing pointing at them, so a reader could not open them from anywhere
in the app: they only turned up if a search happened to match their text.

This adds one section row per book, in the same shape as m133 (a row that carries
children and opens the section list), right after the diwan rows, with one child per
delivered page in printed order, and a title for every page so the reader banner and
the search result carry a name instead of «صفحة».

Page numbers come from the book itself: mn37 is the printed table of contents of
المنهاج النوراني (الورد الإخلاصي — 2, السلسلة العلية — 10, حزب العناية — 17 …), and
mn_N sits on printed page N-1. المنوال الرباني has no contents page; its first
delivered page (mw03) opens the book with البسملة, so mw_N is numbered from there.

Idempotent: running it twice changes nothing.

  python3 tools/apply_book_sections.py <project_root>
"""
import json
import os
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
pages2_path = os.path.join(A, 'pages2.json')
titles_path = os.path.join(A, 'titles.json')

# (page id, row title) in printed order. The number is the printed page; the topic is the
# one the book's own contents page puts on that page.
MINHAJ = [
    ('mn01', 'الغلاف'),
    ('mn02', 'صفحة ١'),
    ('mn03', 'صفحة ٢ — الورد الإخلاصي'),
    ('mn04', 'صفحة ٣ — السادات ينتفع بهم في الدنيا وبعد الوفاة'),
    ('mn05', 'صفحة ٤'),
    ('mn06', 'صفحة ٥ — عرض الأعمال علي الأقارب'),
    ('mn07', 'صفحة ٦'),
    ('mn08', 'صفحة ٧ — وصل'),
    ('mn09', 'صفحة ٨'),
    ('mn10', 'صفحة ٩ — ياإلهنا وإله كل شيء يالله'),
    ('mn11', 'صفحة ١٠ — السلسلة العلية'),
    ('mn12', 'صفحة ١١'),
    ('mn13', 'صفحة ١٢'),
    ('mn14', 'صفحة ١٣ — المنفرجة الباهرة'),
    ('mn15', 'صفحة ١٤'),
    ('mn16', 'صفحة ١٥'),
    ('mn17', 'صفحة ١٦'),
    ('mn18', 'صفحة ١٧ — حزب العناية لمن رام الكفاية'),
    ('mn19', 'صفحة ١٨'),
    ('mn20', 'صفحة ١٩'),
    ('mn21', 'صفحة ٢٠'),
    ('mn22', 'صفحة ٢١'),
    ('mn23', 'صفحة ٢٢'),
    ('mn24', 'صفحة ٢٣'),
    ('mn25', 'صفحة ٢٤ — النسبة الأحمدية'),
    ('mn26', 'صفحة ٢٥'),
    ('mn27', 'صفحة ٢٦'),
    ('mn28', 'صفحة ٢٧'),
    ('alzakera', 'الذخيرة المعدة لكل ضائقة وشدة'),
    ('alstkasa', 'الإستغاثة المرجوة الإجابة'),
    ('mn36', 'صفحة ٣٥'),
    ('mn37', 'المحتويات'),
]

MANWAL = [
    ('mw03', 'صفحة ١'),
    ('mw04', 'صفحة ٢'),
    ('mw05', 'صفحة ٣'),
    ('mw06', 'صفحة ٤'),
    ('mw07', 'صفحة ٥'),
    ('mw08', 'صفحة ٦ — الوصية الإخلاصية لمن أراد الولاية الربانية'),
    ('mw09', 'صفحة ٧'),
    ('mw10', 'صفحة ٨'),
    ('mw13', 'صفحة ١١'),
    ('mw15', 'صفحة ١٣ — ورد التلقين'),
    ('mw16', 'صفحة ١٤ — التغني'),
    ('mw17', 'صفحة ١٥'),
    ('mw18', 'صفحة ١٦'),
    ('mw19', 'صفحة ١٧ — الذكرة'),
    ('mw20', 'صفحة ١٨ — الصوفية'),
    ('mw21', 'صفحة ١٩'),
    ('mw22', 'صفحة ٢٠'),
    ('mw23', 'صفحة ٢١ — المنظومة'),
    ('mw24', 'صفحة ٢٢'),
    ('mw25', 'صفحة ٢٣'),
    ('mw26', 'صفحة ٢٤'),
    ('mw27', 'صفحة ٢٥ — المولد النبوي الشريف'),
    ('mw28', 'صفحة ٢٦'),
]

BOOKS = [
    ('m300', 'المنهاج النوراني', 'm301', MINHAJ),
    ('m330', 'المنوال الرباني', 'm331', MANWAL),
]


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


with open(pages2_path, encoding='utf-8') as fh:
    p2 = json.load(fh)
with open(titles_path, encoding='utf-8') as fh:
    titles = json.load(fh)

menu = p2['menu']
ids = [row.get('id') for row in menu]
sections_present = 'm300' in ids and 'm330' in ids

# the row the two sections follow: the last diwan row when it is there, else the anchor
# the diwan itself was inserted after
anchor = 'm283' if 'm283' in ids else ('m170' if 'm170' in ids else None)
at = (ids.index(anchor) + 1) if anchor else len(menu)

missing = [(pid, label) for _, _, _, pages in BOOKS for pid, label in pages if pid not in p2['pages']]
if missing:
    sys.exit('book pages missing from pages2.json: ' + ', '.join(pid for pid, _ in missing))

if sections_present:
    # The sections are already on the menu (the content pack ships them). Row ids stay as
    # they are -- a rename is stored per row id -- and only a page that arrived later gets
    # a new row, inserted in its printed position.
    used = set()

    def collect(rows_):
        for r in rows_:
            used.add(r.get('id'))
            if r.get('children'):
                collect(r['children'])

    collect(menu)
    added = 0
    for parent_id, _parent_title, _child0, pages in BOOKS:
        row = next((r for r in menu if r.get('id') == parent_id), None)
        if row is None:
            continue
        kids = row.setdefault('children', [])
        have = set(k.get('page') for k in kids)
        for idx, (pid, label) in enumerate(pages):
            titles.setdefault('pages', {})
            if not titles['pages'].get(pid):
                titles['pages'][pid] = label
            if pid in have:
                continue
            n = 340
            while 'm%d' % n in used:
                n += 1
            nid = 'm%d' % n
            used.add(nid)
            kids.insert(min(idx, len(kids)), {
                'id': nid,
                'geom': {'h': 100.0, 'mt': 8.0, 'mb': 0.0},
                'title': label,
                'page': pid,
            })
            added += 1
    dump(p2, pages2_path)
    dump(titles, titles_path)
    print('book sections present: %d page row(s) added' % added)
    sys.exit(0)

rows = []
for parent_id, parent_title, child0, pages in BOOKS:
    kids = []
    n = int(child0[1:])
    for pid, label in pages:
        kids.append({
            'id': 'm%d' % n,
            'geom': {'h': 100.0, 'mt': 8.0, 'mb': 0.0},
            'title': label,
            'page': pid,
        })
        titles.setdefault('pages', {})[pid] = label
        n += 1
    rows.append({
        'id': parent_id,
        'geom': {'h': 100.0, 'mt': 10.0, 'mb': 10.0},
        'title': parent_title,
        'children': kids,
    })
    titles.setdefault('sections', {})[parent_id] = parent_title

menu[at:at] = rows
dump(p2, pages2_path)
dump(titles, titles_path)
print('book sections: +%d rows (%s) after %s, pages %d, titles %d'
      % (len(rows), ', '.join(r['title'] for r in rows), anchor,
         sum(len(p) for _, _, _, p in BOOKS), len(titles.get('pages', {}))))
