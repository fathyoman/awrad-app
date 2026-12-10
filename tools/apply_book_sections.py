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
import hashlib
import json
import os
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
pages2_path = os.path.join(A, 'pages2.json')
manifest_path = os.path.join(A, 'manifest.json')
titles_path = os.path.join(A, 'titles.json')

# (page id, row id, row title) in printed order.
# One row per topic, not per printed page: a page that continues the topic before it
# (the book's own contents page lists only topic starts) has no row of its own, and its
# text is appended to its topic's page by MERGE below. Rows whose text already exists as
# a row above the books (الجوهرة النورانية / الذخيرة المعدة / الإستغاثة المرجوة / حزب
# العناية) are not repeated inside a book.
MINHAJ = [
    ('mn01', 'm301', 'الغلاف'),
    ('mn02', 'm302', 'صفحة المؤلف'),
    ('mn03', 'm303', 'الورد الإخلاصي'),
    ('mn04', 'm304', 'السادات ينتفع بهم في الدنيا وبعد الوفاة'),
    ('mn05', 'm305', 'القرآن يؤيد الحديث'),
    ('mn06', 'm306', 'عرض الأعمال علي الأقارب'),
    ('mn07', 'm307', 'الصلاة علي النبي ﷺ تعرض عليه وهي من جملة الأعمال'),
    ('mn08', 'm308', 'وصل'),
    ('mn10', 'm310', 'ياإلهنا وإله كل شيء يا الله'),
    ('mn11', 'm311', 'السلسلة العلية'),
    ('mn14', 'm314', 'المنفرجة الباهرة'),
    ('mn15', 'm381', 'فبفضل الناس ترى حرا'),
    ('mn16', 'm382', 'ميزان المرء غريزته'),
    ('mn17', 'm383', 'أحببت الصفح من الناس'),
    ('mn18', 'm384', 'حزب العناية لمن أراد الكفاية'),
    ('mn19', 'm385', 'المائدة ٢٧'),
    ('mn20', 'm386', 'تكملة صفحة ١٨'),
    ('mn21', 'm387', 'تكملة صفحة ١٩'),
    ('mn22', 'm388', 'تكملة صفحة ٢٠'),
    ('mn23', 'm389', 'الصلاة على النبي'),
    ('mn24', 'm390', 'تكملة صفحة ٢٢'),
    ('mn25', 'm319', 'النسبة الأحمدية'),
    ('mn37', 'm324', 'المحتويات'),
]

MANWAL = [
    ('mwt01', 'm331', 'مقدمة المنوال'),
    ('mw08', 'm336', 'الوصية الإخلاصية لمن أراد الولاية الربانية'),
    ('mw09', 'm391', 'البقرة ٢٨٦'),
    ('mw10', 'm392', 'قصار السور'),
    ('mw13', 'm339', 'ختام الحضرة'),
    ('mw15', 'm340', 'ورد التلقين'),
    ('mw16', 'm341', 'التغني'),
    ('mwt07', 'm342', 'التوسل بأهل الخير'),
    ('mwt08', 'm364', 'الذكرة'),
    ('mwt09', 'm344', 'الصوفي'),
    ('mwt10', 'm362', 'التصوف'),
    ('mwt11', 'm345', 'الصوفية'),
    ('mwt12', 'm348', 'المنظومة'),
    ('mwt13', 'm352', 'المولد النبوي الشريف'),
]

SAFINA = [
    ('sf07', 'm372', 'النسبة الدسوقية'),
    ('sf09', 'm371', 'تخميس المضربة'),
]

# The الذكرة row: the content pack may already carry it as its own page (mwt08); when it does
# not, the only copy is mw19, a delivered page that carries الذكرة + الصوفي + التصوف in one, and
# it is cut at «الصوفي» below. Either way one row opens one page and no text is lost.
ZIKR = ('mwt08', 'mw19')

# page id -> the pages whose text continues it. Their text is appended to the topic page
# (in printed order) and their own page entry is dropped, so the text is reachable once,
# from the topic row, and does not come back as a second search hit.
# The twelve printed pages that used to be folded in here (mn15-mn18, mn19-mn24, mw09,
# mw10) keep their own page entry again - tools/restore_book_pages.py puts them back in
# the map and they have a row of their own below - so nothing is merged into mn14, aa18
# or mw08 any more: merging them would show the same words twice.
MERGE = {
    'mn08': ['mn09'],                                      # وصل, ص8
    'mn11': ['mn12', 'mn13'],                              # السلسلة العلية, ص11-12
    'mn25': ['mn26', 'mn27', 'mn28'],                      # النسبة الأحمدية, ص25-27
}

# page entries whose text already sits inside a topic page above: the standalone entry is
# a second copy of the same words, so it is dropped and the text stays reachable once.
DUPLICATE_PAGES = [
    'mw17', 'mw18',          # inside mwt07 التوسل بأهل الخير
    'mw20', 'mw21', 'mw22',  # inside mwt11 الصوفية
    'mw24', 'mw25',          # inside mwt12 المنظومة
    'mw27', 'mw28',          # inside mwt13 المولد النبوي الشريف
]

BOOKS = [
    ('m300', 'المنهاج النوراني', 'm301', MINHAJ),
    ('m330', 'المنوال الرباني', 'm331', MANWAL),
    ('m370', 'سفينة النجاة', 'm371', SAFINA),
]


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


with open(pages2_path, encoding='utf-8') as fh:
    p2 = json.load(fh)

# (2026-12-10) pages2.json itself is a hard requirement: without a pages map or a menu there
# is no book to put on the drawer, and a thin-but-valid build is not the same thing.
if not isinstance(p2.get('pages'), dict) or not p2['pages'] or not isinstance(p2.get('menu'), list):
    sys.exit('pages2.json has no pages map or no menu: %s' % pages2_path)

zikr = next((z for z in ZIKR if z in p2.get('pages', {})), 'mw19')
if zikr != 'mw19':
    MANWAL = [(zikr if pid == 'mw19' else pid, rid, label) for pid, rid, label in MANWAL]
    SPLIT = {}
    DUPLICATE_PAGES = DUPLICATE_PAGES + ['mw19']   # its three parts are mwt08 + mwt09 + mwt10
    BOOKS = [(pid, t, c0, MANWAL if pid == 'm330' else rows) for pid, t, c0, rows in BOOKS]
with open(titles_path, encoding='utf-8') as fh:
    titles = json.load(fh)

pages = p2.get('pages', {})

# A delivered page that carries more than one entry is cut at the heading of the entries
# that already have a page of their own, so no two rows open the same page and no text is
# lost (the cut part is the text of mwt09 / mwt10, which keep their own rows).
SPLIT = {
    'mw19': 'الصوفي',
}

# Closing lines that only exist on a page whose body is already the tail of another page:
# append from the marker, so the words are kept once and not repeated.
APPEND_TAIL = {
}

def _page_file(pid):
    e = pages.get(pid) or {}
    ts = e.get('texts') or []
    return os.path.join(A, ts[0]['file']) if ts else None

# --- align to the pack the build actually carries ------------------------------------------
# The pack CI downloads is the shipped assets (1.485). It names two pages differently from
# the pack this file was first written against - row m341 opens mw16 (there is no mwt06),
# row m336 opens mw08 (wazefa is a different ward, «الوظيفة الإخلاصية») - and it carries no
# mn09/mn12/mn13/mn26/mn27/mn28. Read every row's page from the pack's own section children
# and map the page ids below through that table, so nothing here can point at a page the
# build does not carry.
_pack_rows = {}


def _take(_row):
    if _row.get('id') and _row.get('page'):
        _pack_rows.setdefault(_row['id'], _row['page'])


for _r in p2.get('menu') or []:
    _take(_r)                                  # a row already on the drawer (a second run)
    for _ch in _r.get('children') or []:
        _take(_ch)                             # a row still inside its book section (first run)

PAGE_FIX = {}
for _pid, _rid, _label in MINHAJ + MANWAL + SAFINA:
    if _pid in pages:
        continue                               # the id this file carries is in the pack: use it
    _pp = _pack_rows.get(_rid)
    if _pp and _pp in pages:
        PAGE_FIX[_pid] = _pp                   # the pack named this row's page differently
        print('row %s: page %s -> %s (from the pack)' % (_rid, _pid, _pp))
    else:
        print('row %s: page %s is not in the pack and no fallback page is known' % (_rid, _pid))


def _fix(pid):
    return PAGE_FIX.get(pid, pid)


MINHAJ = [(_fix(a), b, c) for a, b, c in MINHAJ]
MANWAL = [(_fix(a), b, c) for a, b, c in MANWAL]
SAFINA = [(_fix(a), b, c) for a, b, c in SAFINA]
BOOKS = [(p, t, c, {'m300': MINHAJ, 'm330': MANWAL, 'm370': SAFINA}[p]) for p, t, c, _ in BOOKS]
MERGE = {_fix(k): [_fix(v) for v in vs] for k, vs in MERGE.items()}
DUPLICATE_PAGES = [_fix(p) for p in DUPLICATE_PAGES]
SPLIT = {_fix(k): v for k, v in SPLIT.items()}
APPEND_TAIL = {_fix(k): v for k, v in APPEND_TAIL.items()}
# A continuation page the pack does not carry is skipped with a line in the log; the build
# does not stop for it. A row's own page is different: that one is resolved from the pack
# above, so a row that still has no page is a real fault and stays fatal.
for _t in list(MERGE):
    _gone = [s for s in MERGE[_t] if s not in pages]
    if _gone:
        print('merge %s: skipping pages the pack does not carry: %s' % (_t, ', '.join(_gone)))
    MERGE[_t] = [s for s in MERGE[_t] if s in pages]
    if not MERGE[_t]:
        MERGE.pop(_t)

for pid, heading in SPLIT.items():
    fp = _page_file(pid)
    if not fp or not os.path.exists(fp):
        continue
    body = open(fp, encoding='utf-8').read()
    lines = body.split('\n')
    cut = next((i for i, ln in enumerate(lines) if ln.strip() == heading), None)
    if cut:
        open(fp, 'w', encoding='utf-8').write('\n'.join(lines[:cut]).rstrip() + '\n')

for pid, (src, mark) in APPEND_TAIL.items():
    fp = _page_file(pid)
    sfp = _page_file(src)
    if not fp or not sfp or not os.path.exists(fp) or not os.path.exists(sfp):
        continue
    body = open(fp, encoding='utf-8').read()
    srcbody = open(sfp, encoding='utf-8').read()
    i = srcbody.find(mark)
    if i < 0 or mark in body:
        continue
    open(fp, 'w', encoding='utf-8').write(body.rstrip() + '\n\n' + srcbody[i:].strip() + '\n')

# Words that exist only on a page whose body is otherwise the same as the topic page: the
# surah references and the «(ثلاثا)» where the topic page instead repeats the dhikr three
# times. They go into the topic page at the place the printed page puts them, so that page
# entry can be dropped with nothing lost.
SPLICE = {
    'aa18': [' البقرة ٢٤٦', ' آل عمران ١٨١', ' النساء ٧٧'],
}
SPLICE = {_fix(k): v for k, v in SPLICE.items()}
COUNT_MARK = ' (ثلاثا).'

for pid, refs in SPLICE.items():
    fp = _page_file(pid)
    if not fp or not os.path.exists(fp):
        continue
    lines = open(fp, encoding='utf-8').read().split('\n')
    verses = [i for i, ln in enumerate(lines) if ln.strip().startswith('﴿')][:len(refs)]
    if len(verses) < len(refs):
        sys.exit('splice: %s has %d verse lines, need %d' % (pid, len(verses), len(refs)))
    for ref, i in zip(refs, verses):
        if not lines[i].rstrip().endswith('﴾'):
            continue
        if ref.strip() not in lines[i]:
            lines[i] = lines[i].rstrip() + ref
        k = i + 1
        while k < len(lines) and not lines[k].strip():
            k += 1
        last = None
        while k < len(lines) and lines[k].strip():
            last = k
            k += 1
        if last is not None and 'ثلاثا' not in lines[last]:
            lines[last] = lines[last].rstrip() + COUNT_MARK
    open(fp, 'w', encoding='utf-8').write('\n'.join(lines))

pages = p2.get('pages', {})
for target, sources in MERGE.items():
    tp = pages.get(target)
    if tp is None:
        sys.exit('merge target page missing: ' + target)
    have = set(t.get('file') for t in tp.get('texts', []))
    for src in sources:
        sp = pages.get(src)
        if sp is None:
            continue
        for tx in sp.get('texts', []):
            if tx.get('file') not in have:
                tp.setdefault('texts', []).append(tx)
                have.add(tx.get('file'))
        pages.pop(src, None)
        titles.get('pages', {}).pop(src, None)

for dup in DUPLICATE_PAGES:
    pages.pop(dup, None)
    titles.get('pages', {}).pop(dup, None)

# The page texts above were written in place, so the recorded sha256/chars and the manifest
# baseline are stale, and both are checked (verify_apk.py at build time, PageActivity on the
# device). Recompute them from the files on disk, then the manifest root the app re-hashes.
def _resync():
    for pid in sorted(pages):
        for tx in pages[pid].get('texts') or []:
            fp = os.path.join(A, tx['file'])
            if not os.path.exists(fp):
                continue
            blob = open(fp, 'rb').read()
            tx['sha256'] = hashlib.sha256(blob).hexdigest()
            tx['chars'] = len(blob.decode('utf-8'))
    if not os.path.exists(manifest_path):
        return
    with open(manifest_path, encoding='utf-8') as fh:
        man = json.load(fh)
    lines = []
    for pid in sorted(k for k in man if not k.startswith('_')):
        for rec in man[pid]:
            fp = os.path.join(A, rec['file'])
            if not os.path.exists(fp):
                continue
            rec['sha256'] = hashlib.sha256(open(fp, 'rb').read()).hexdigest()
            lines.append('%s  %s' % (rec['file'], rec['sha256']))
    lines.sort()
    man['_root'] = hashlib.sha256(('\n'.join(lines) + '\n').encode()).hexdigest()
    dump(man, manifest_path)

_resync()

menu = p2['menu']
ALL_ROWS = [(pid, rid, label) for _, _, _, book_pages in BOOKS for pid, rid, label in book_pages]
if not ALL_ROWS:
    sys.exit('no book entries are defined')

# (2026-12-10) The content pack no longer carries every page the book rows point at, so a
# missing page is skipped and named loudly here instead of stopping the build. What stays a
# hard failure is the pack itself: no pages2.json, no pages map, no menu, no book entries.
missing = [(pid, rid, label) for pid, rid, label in ALL_ROWS if pid not in p2['pages']]
for pid, _rid, label in missing:
    print('\n!! WARNING: this build does NOT carry %s (%s).' % (pid, label))
    print('!! WARNING: page %s is not in pages2.json, so its drawer row is left out.' % pid)
if missing:
    print('\n!! apply_book_sections: this build does NOT carry %d page(s): %s'
          % (len(missing), ', '.join(pid for pid, _rid, _label in missing)))
ROWS = [row for row in ALL_ROWS if row[0] in p2['pages']]

# 1.470 (Fathy): the 27 rows are top-level rows in the same drawer list as everything else -
# no book sections, no containers, no second screen. A row that carried children is re-parented
# to the top level and its child list is dropped, so one tap opens the page (MenuActivity.openEntry
# sends a row with children to SectionActivity and a row with a page straight to PageActivity).
def walk(rows):
    for r in rows:
        yield r
        for k in walk(r.get('children') or []):
            yield k

# every declared row id, including the ones whose page is gone: a row left in the drawer
# that opens a page nobody can open is worse than no row at all, so they are all stripped.
wanted_ids = set(rid for _pid, rid, _label in ALL_ROWS)
wanted_pages = set(pid for pid, _rid, _label in ALL_ROWS)
found = {}
for r in walk(menu):
    if r.get('id') in wanted_ids:
        found.setdefault(r.get('id'), r)

SECTIONS = ('m300', 'm330', 'm370')

def strip(rows):
    out = []
    for r in rows:
        # only the book's own rows and its section containers are removed here: a top-level row
        # that happens to open the same page (m6 opens wazefa, the الوصية topic) is an original
        # drawer row and stays exactly as it is
        if r.get('id') in SECTIONS or r.get('id') in wanted_ids:
            continue
        kids = r.get('children')
        if kids is not None:
            kids = strip(kids)
            if kids:
                r['children'] = kids
            else:
                r.pop('children', None)
        out.append(r)
    return out

menu[:] = strip(menu)
for sid in SECTIONS:
    titles.get('sections', {}).pop(sid, None)

used = set(r.get('id') for r in menu)
added = 0
for pid, rid, label in ROWS:
    if rid in used:
        sys.exit('row id %s is used twice' % rid)
    row = found.get(rid) or {}
    row.update({
        'id': rid,
        'geom': {'h': 100.0, 'mt': 10.0, 'mb': 10.0},
        'title': ('img/book_%s.webp' % rid
                  if os.path.exists(os.path.join(A, 'img', 'book_%s.webp' % rid))
                  else label),
        'page': pid,
    })
    row.pop('children', None)
    menu.append(row)
    used.add(rid)
    added += 1
    titles.setdefault('pages', {})[pid] = label

dump(p2, pages2_path)
dump(titles, titles_path)
print('book rows on the drawer: %d top-level rows (%d added), no sections, drawer rows %d'
      % (len(ROWS), added, len(menu)))
if missing:
    print('!! book rows left out: %d of %d (the pack does not carry their pages)'
          % (len(missing), len(ALL_ROWS)))
