#!/usr/bin/env python3
"""Check the per-page analysis files that travel in the content pack.

Shape (one file per page, the page id is the key and the file name):

  tahlil/<page_id>.json
  {"page_id": "a444",                 # اختياري: لازم يطابق اسم الملف
   "title": "…",                      # اختياري: العنوان الافتراضي = عنوان الصفحة
   "intro": "…",                      # أول فقرة: المقدمة، تظهر بلا عنوان قبل أي قسم
   "sections": [                      # بالترتيب كما في الملف
     {"title": "…", "paragraphs": ["…", "…"]}
   ]}

Rules this checks, so a bad file never reaches a phone:
  * the file name is the page id, and page_id inside matches it when present
  * at least one of intro / a non-empty section, and every string non-empty
  * no source keys anywhere (source, sources, refs, source_line, meta) and no «المصدر:»
    text: the analysis shows no source line under anything
  * no HTML and no other keys the renderer would ignore silently

  python3 tools/check_tahlil.py <dir> [pages2.json]

With a page map as the second argument every analysis file must belong to a page the app
actually carries: a file for a page id that is not in the map would sit in the pack and
never be shown, so it fails the check instead.

  python3 tools/check_tahlil.py <dir> [pages2.json]
"""
import glob
import json
import os
import re
import sys

ID = re.compile(r'^[A-Za-z0-9_\-]{1,64}$')
SOURCE_SPLIT = re.compile(r'[.؟!\n]+')
SOURCE_LINE = re.compile(r'^(المصدر|المصادر|المرجع|المأخذ)\s*:')
FORBIDDEN = ('source', 'sources', 'source_line', 'refs', 'meta', 'provenance')
ALLOWED_TOP = ('page_id', 'title', 'intro', 'sections')
ALLOWED_SEC = ('title', 'paragraphs', 'text')


def check_string(path, where, s, bad):
    if not isinstance(s, str):
        bad.append('%s: %s is not a string' % (path, where))
        return
    t = s.strip()
    if not t:
        bad.append('%s: %s is empty' % (path, where))
        return
    if '<' in t and '>' in t:
        bad.append('%s: %s carries markup' % (path, where))
    # a source line is a citation sentence that starts with the word: «المصدر: ديوان كذا».
    # The word inside a sentence is ordinary prose («الاتصال بالمصدر:»، «من الأثر إلى المصدر:»)
    # and is not a source line, so the test is on the sentence start, not on the substring.
    for sentence in SOURCE_SPLIT.split(t):
        if SOURCE_LINE.match(sentence.strip()):
            bad.append('%s: %s carries a source line' % (path, where))
            break


def check_file(path):
    bad = []
    name = os.path.basename(path)[:-5]
    if not ID.match(name):
        bad.append('%s: file name is not a page id' % path)
    try:
        with open(path, encoding='utf-8') as fh:
            d = json.load(fh)
    except Exception as e:
        return ['%s: %s' % (path, e)]
    if not isinstance(d, dict):
        return ['%s: not a JSON object' % path]
    for k in d:
        if k.lower() in FORBIDDEN:
            bad.append('%s: forbidden key %r (no source line)' % (path, k))
        elif k not in ALLOWED_TOP:
            bad.append('%s: unknown key %r' % (path, k))
    if 'page_id' in d and d['page_id'] != name:
        bad.append('%s: page_id %r does not match the file name' % (path, d['page_id']))
    if 'title' in d:
        check_string(path, 'title', d['title'], bad)
    if 'intro' in d:
        check_string(path, 'intro', d['intro'], bad)
    secs = d.get('sections')
    if secs is not None and not isinstance(secs, list):
        bad.append('%s: sections is not a list' % path)
        secs = []
    for i, s in enumerate(secs or []):
        if not isinstance(s, dict):
            bad.append('%s: sections[%d] is not an object' % (path, i))
            continue
        for k in s:
            if k.lower() in FORBIDDEN:
                bad.append('%s: sections[%d] has forbidden key %r' % (path, i, k))
            elif k not in ALLOWED_SEC:
                bad.append('%s: sections[%d] has unknown key %r' % (path, i, k))
        if 'title' in s:
            check_string(path, 'sections[%d].title' % i, s['title'], bad)
        ps = s.get('paragraphs')
        if ps is not None and not isinstance(ps, list):
            bad.append('%s: sections[%d].paragraphs is not a list' % (path, i))
            ps = None
        for j, p in enumerate(ps or []):
            check_string(path, 'sections[%d].paragraphs[%d]' % (i, j), p, bad)
        if 'text' in s:
            check_string(path, 'sections[%d].text' % i, s['text'], bad)
        if not s.get('paragraphs') and not s.get('text'):
            bad.append('%s: sections[%d] has no paragraphs' % (path, i))
    if not d.get('intro') and not secs:
        bad.append('%s: neither an intro nor a section' % path)
    return bad


def known_pages(path):
    """every page id the app can open: the map's pages and every menu row that opens one."""
    with open(path, encoding='utf-8') as fh:
        root = json.load(fh)
    ids = set((root.get('pages') or {}).keys())
    stack = list(root.get('menu') or [])
    while stack:
        row = stack.pop()
        if not isinstance(row, dict):
            continue
        if row.get('page'):
            ids.add(row['page'])
        stack.extend(row.get('children') or [])
    return ids


def main():
    if len(sys.argv) < 2:
        sys.exit('usage: check_tahlil.py <dir> [pages2.json]')
    d = sys.argv[1]
    files = sorted(glob.glob(os.path.join(d, '*.json')))
    if not files:
        print('check_tahlil: no analysis files in %s' % d)
        return 0
    bad = []
    for f in files:
        bad += check_file(f)
    if len(sys.argv) > 2 and os.path.exists(sys.argv[2]):
        known = known_pages(sys.argv[2])
        for f in files:
            pid = os.path.basename(f)[:-5]
            if pid not in known:
                bad.append('%s: page id %r is not in the page map' % (f, pid))
        print('check_tahlil: page map %s carries %d ids' % (sys.argv[2], len(known)))
    for b in bad:
        print(b)
    if bad:
        sys.exit('check_tahlil: %d problem(s) in %d file(s)' % (len(bad), len(files)))
    print('check_tahlil: %d file(s) ok' % len(files))
    return 0


if __name__ == '__main__':
    sys.exit(main())
