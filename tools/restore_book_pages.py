#!/usr/bin/env python3
"""Put back the twelve printed pages the book-section merge dropped.

apply_book_sections.py folded a continuation page into the topic page before it: the
topic page kept the continuation's text as an extra text block and the continuation's
own page entry was removed from pages2.json. Twelve printed pages went that way, so
their text was inside the app but the page itself was not in the page map any more:
no row opened it, no title named it, and a reader could not reach it.

They come back here, before the merge runs, with their own page entry, the old title
and the text record the pack already carries - the text is not touched, not re-read
from anywhere and not rewritten: the same text/<id>/s0.txt file, the same sha256 and
the same char count the merged page was carrying.

Idempotent: running it twice changes nothing.

  python3 tools/restore_book_pages.py <project_root>
"""
import json
import os
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
pages2_path = os.path.join(A, 'pages2.json')
titles_path = os.path.join(A, 'titles.json')

# (page id, title) for the pages that come back, in printed order.
RESTORE = [
    ('mn15', 'فبفضل الناس ترى حرا'),
    ('mn16', 'ميزان المرء غريزته'),
    ('mn17', 'أحببت الصفح من الناس'),
    ('mn18', 'حزب العناية لمن أراد الكفاية'),
    ('mw09', 'البقرة ٢٨٦'),
    ('mw10', 'قصار السور'),
    ('mn19', 'المائدة ٢٧'),
    ('mn20', 'تكملة صفحة ١٨'),
    ('mn21', 'تكملة صفحة ١٩'),
    ('mn22', 'تكملة صفحة ٢٠'),
    ('mn23', 'الصلاة على النبي'),
    ('mn24', 'تكملة صفحة ٢٢'),
]

# Where each one sat in the page map before the merge (the shipped 1.489 map): a page is
# put back right after the last id of this order that is still in the map, so the book
# reads in printed order again and nothing else moves.
OLD_ORDER = [
    'mn14', 'mn15', 'mn16', 'mn17', 'mn18', 'mn25', 'mn36', 'mn37',
    'mw03', 'mw04', 'mw05', 'mw06', 'mw07', 'mw08', 'mw09', 'mw10', 'mw13', 'mw15',
    'mw16', 'mw17', 'mw18', 'mw19', 'mw20', 'mw21', 'mw22', 'mw23', 'mw24', 'mw25',
    'mw26', 'mw27', 'mw28', 'mn19', 'mn20', 'mn21', 'mn22', 'mn23', 'mn24', 'mwt01',
]

SHAPE = {'bg': '#ffcfd8dc', 'buttons': [], 'images': []}


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


if not os.path.exists(pages2_path):
    # A missing page map is a real hole in the pack, not a missing text file: stop the build.
    sys.exit('restore: the page map itself is missing (%s)' % pages2_path)
with open(pages2_path, encoding='utf-8') as fh:
    p2 = json.load(fh)
pages = p2.setdefault('pages', {})

titles = {}
if os.path.exists(titles_path):
    with open(titles_path, encoding='utf-8') as fh:
        titles = json.load(fh)

back = 0
skipped = []
for pid, title in RESTORE:
    if pid in pages:
        titles.setdefault('pages', {})[pid] = title
        continue                                   # already back: a second run
    file = 'text/%s/s0.txt' % pid
    if not os.path.exists(os.path.join(A, file)):
        # The pack served today does not carry this page's text (mn15 is gone from it since
        # 2.03 shipped). Restoring the entry without its text would put an empty page on the
        # shelf, so the page is left out - loudly, because this build then does not carry it.
        # A missing page map above still stops the build: that is a hole, this is content.
        print('')
        print('!! WARNING: this build does NOT carry %s (%s).' % (pid, title))
        print('!! WARNING: %s is not in the content pack, so the page is left out of the map.' % file)
        print('')
        skipped.append(pid)
        continue
    titles.setdefault('pages', {})[pid] = title
    # the text record as the merged page carries it: same file, same sha256, same chars
    rec = None
    holder = None
    for other, page in pages.items():
        for tx in page.get('texts') or []:
            if tx.get('file') == file:
                rec = tx
                holder = other
                break
        if rec is not None:
            break
    if rec is None:
        rec = {'file': file,
               'sha256': '',
               'chars': len(open(os.path.join(A, file), encoding='utf-8').read()),
               'style': {'bold': True, 'color': '#FF000000', 'pad': 8.0, 'size': 25.0}}
    else:
        rec = json.loads(json.dumps(rec))
        if holder != pid:
            page = pages[holder]
            page['texts'] = [tx for tx in page['texts'] if tx.get('file') != file]
    entry = dict(SHAPE)
    entry['texts'] = [rec]
    # position: after the last id of the printed order that is still in the map
    pos = OLD_ORDER.index(pid)
    after = None
    for prev in reversed(OLD_ORDER[:pos]):
        if prev in pages:
            after = prev
            break
    if after is None:
        pages[pid] = entry
    else:
        rebuilt = {}
        for k, v in pages.items():
            rebuilt[k] = v
            if k == after:
                rebuilt[pid] = entry
        if pid not in rebuilt:
            rebuilt[pid] = entry
        pages.clear()
        pages.update(rebuilt)
    back += 1
    print('restored %s (%s) after %s' % (pid, title, after))

dump(p2, pages2_path)
if titles:
    dump(titles, titles_path)
print('restore_book_pages: %d page(s) back, %d in the map' % (back, len(pages)))
if skipped:
    print('!! restore_book_pages: this build does NOT carry %d page(s): %s'
          % (len(skipped), ', '.join(skipped)))
