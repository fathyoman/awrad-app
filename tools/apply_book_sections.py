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
    ('mn01', 'm301', 'الغلاف'),
    ('mn02', 'm302', 'صفحة ١'),
    ('mn03', 'm303', 'صفحة ٢ — الورد الإخلاصي'),
    ('mn04', 'm304', 'صفحة ٣ — السادات ينتفع بهم في الدنيا وبعد الوفاة'),
    ('mn05', 'm305', 'صفحة ٤'),
    ('mn06', 'm306', 'صفحة ٥ — عرض الأعمال علي الأقارب'),
    ('mn07', 'm307', 'صفحة ٦'),
    ('mn08', 'm308', 'صفحة ٧ — وصل'),
    ('mn09', 'm309', 'صفحة ٨'),
    ('mn10', 'm310', 'صفحة ٩ — ياإلهنا وإله كل شيء يالله'),
    ('mn11', 'm311', 'صفحة ١٠ — السلسلة العلية'),
    ('mn12', 'm312', 'صفحة ١١'),
    ('mn13', 'm313', 'صفحة ١٢'),
    ('mn14', 'm314', 'صفحة ١٣ — المنفرجة الباهرة'),
    ('mn15', 'm315', 'صفحة ١٤'),
    ('mn16', 'm316', 'صفحة ١٥'),
    ('mn17', 'm317', 'صفحة ١٦'),
    ('mn18', 'm318', 'صفحة ١٧ — حزب العناية لمن رام الكفاية'),
    ('mn19', 'm354', 'صفحة ١٨'),
    ('mn20', 'm355', 'صفحة ١٩'),
    ('mn21', 'm356', 'صفحة ٢٠'),
    ('mn22', 'm357', 'صفحة ٢١'),
    ('mn23', 'm358', 'صفحة ٢٢'),
    ('mn24', 'm359', 'صفحة ٢٣'),
    ('mn25', 'm319', 'صفحة ٢٤ — النسبة الأحمدية'),
    ('mn26', 'm320', 'صفحة ٢٥'),
    ('mn27', 'm321', 'صفحة ٢٦'),
    ('mn28', 'm322', 'صفحة ٢٧'),
    ('alzakera', 'm360', 'الذخيرة المعدة لكل ضائقة وشدة'),
    ('alstkasa', 'm361', 'الإستغاثة المرجوة الإجابة'),
    ('mn36', 'm323', 'صفحة ٣٥'),
    ('mn37', 'm324', 'المحتويات'),
]

MANWAL = [
    ('mw03', 'm331', 'صفحة ١'),
    ('mw04', 'm332', 'صفحة ٢'),
    ('mw05', 'm333', 'صفحة ٣'),
    ('mw06', 'm334', 'صفحة ٤'),
    ('mw07', 'm335', 'صفحة ٥'),
    ('mw08', 'm336', 'صفحة ٦ — الوصية الإخلاصية لمن أراد الولاية الربانية'),
    ('mw09', 'm337', 'صفحة ٧'),
    ('mw10', 'm338', 'صفحة ٨'),
    ('mw13', 'm339', 'صفحة ١١'),
    ('mw15', 'm340', 'صفحة ١٣ — ورد التلقين'),
    ('mw16', 'm341', 'صفحة ١٤ — التغني'),
    ('mw17', 'm342', 'صفحة ١٥'),
    ('mw18', 'm343', 'صفحة ١٦'),
    ('mw19', 'm344', 'صفحة ١٧ — الذكرة'),
    ('mw20', 'm345', 'صفحة ١٨ — الصوفية'),
    ('mw21', 'm346', 'صفحة ١٩'),
    ('mw22', 'm347', 'صفحة ٢٠'),
    ('mw23', 'm348', 'صفحة ٢١ — المنظومة'),
    ('mw24', 'm349', 'صفحة ٢٢'),
    ('mw25', 'm350', 'صفحة ٢٣'),
    ('mw26', 'm351', 'صفحة ٢٤'),
    ('mw27', 'm352', 'صفحة ٢٥ — المولد النبوي الشريف'),
    ('mw28', 'm353', 'صفحة ٢٦'),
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

missing = [(pid, label) for _, _, _, pages in BOOKS for pid, rid, label in pages
           if pid not in p2['pages']]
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
        for idx, (pid, rid, label) in enumerate(pages):
            titles.setdefault('pages', {})
            if not titles['pages'].get(pid):
                titles['pages'][pid] = label
            if pid in have:
                continue
            # the id is fixed per page: a row id is the key the app keeps that row's
            # state under, so a page that arrives later must not take an id in use
            if rid in used:
                sys.exit('row id %s is already used by another row' % rid)
            used.add(rid)
            kids.insert(min(idx, len(kids)), {
                'id': rid,
                'geom': {'h': 100.0, 'mt': 8.0, 'mb': 0.0},
                'title': label,
                'page': pid,
            })
            added += 1
    dump(p2, pages2_path)
    dump(titles, titles_path)
    print('book sections present: %d page row(s) added' % added)
    sys.exit(0)

used_ids = set(ids)
rows = []
for parent_id, parent_title, child0, pages in BOOKS:
    kids = []
    n = int(child0[1:])
    for pid, rid, label in pages:
        if rid in used_ids:
            sys.exit('row id %s is used twice' % rid)
        used_ids.add(rid)
        kids.append({
            'id': rid,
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
