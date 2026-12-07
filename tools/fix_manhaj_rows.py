#!/usr/bin/env python3
"""Keep every المنهاج row on the id it has always had, and give late pages new ids.

1.478 shipped a defect: the six pages added later (mn19..mn24) took the ids of rows that
already existed (m319..m324 were mn25, mn26, mn27, mn28, mn36, mn37), so every row after
them moved down and two ids ended up used twice (m331/m332 were both a المنهاج page and a
المنوال page). A row id is the key the app stores a row's state under, so ids must never
move: an existing page keeps the id it shipped with, and a page that arrives later gets an
id no row anywhere else uses.

This rewrites the m300 children list to the canonical layout below, creating a row for a
page that has none, and refuses to write if anything would be lost: a page the table does
not know, a missing book page, or an id used twice. Idempotent.

  python3 tools/fix_manhaj_rows.py <project_root>
"""
import json
import os
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
pages2_path = os.path.join(A, 'pages2.json')
titles_path = os.path.join(A, 'titles.json')

SECTION = 'm300'
GEOM = {'h': 100.0, 'mt': 8.0, 'mb': 0.0}

# printed order -> (page id, row id it keeps, title)
ROWS = [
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


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


with open(pages2_path, encoding='utf-8') as fh:
    p2 = json.load(fh)
with open(titles_path, encoding='utf-8') as fh:
    titles = json.load(fh)

menu = p2['menu']
section = next((r for r in menu if r.get('id') == SECTION), None)
if section is None:
    sys.exit('section row %s is not in the menu' % SECTION)

kids = section.get('children') or []
by_page = {}
for row in kids:
    page = row.get('page')
    if page in by_page:
        sys.exit('two rows point at page %s (%s, %s)' % (page, by_page[page].get('id'), row.get('id')))
    by_page[page] = row

known = {p for p, _, _ in ROWS}
extra = sorted(set(by_page) - known)
if extra:
    sys.exit('rows for pages this table does not know: ' + ', '.join(extra))

missing_pages = [p for p, _, _ in ROWS if p not in p2['pages']]
if missing_pages:
    sys.exit('book pages missing from pages2.json: ' + ', '.join(missing_pages))

# ids used by every other row in the tree
used = set()
def collect(rows):
    for r in rows:
        if r.get('id') == SECTION:
            continue
        used.add(r.get('id'))
        if r.get('children'):
            collect(r['children'])
collect(menu)

want = [rid for _, rid, _ in ROWS]
clash = sorted({rid for rid in want if rid in used})
if clash:
    sys.exit('ids already used outside the section: ' + ', '.join(clash))

before = [r.get('id') for r in kids]
new = []
created = []
for page, rid, title in ROWS:
    row = by_page.get(page)
    if row is None:
        row = {'geom': dict(GEOM), 'title': title, 'page': page}
        created.append(page)
    row['id'] = rid
    row['title'] = title
    new.append(row)
    titles.setdefault('pages', {})
    if not titles['pages'].get(page):
        titles['pages'][page] = title

changed = before != want
section['children'] = new

seen = []
def walk(rows):
    for r in rows:
        seen.append(r.get('id'))
        if r.get('children'):
            walk(r['children'])
walk(menu)
dupes = sorted({i for i in seen if seen.count(i) > 1})
if dupes:
    sys.exit('duplicate ids in the menu: ' + ', '.join(dupes))

if not changed:
    print('manhaj rows already canonical: %d rows, no change' % len(new))
    sys.exit(0)

dump(p2, pages2_path)
dump(titles, titles_path)
print('manhaj rows: %d rows (%d created: %s), ids %s..%s, no duplicate ids'
      % (len(new), len(created), ', '.join(created) or 'none', new[0]['id'], new[-1]['id']))
