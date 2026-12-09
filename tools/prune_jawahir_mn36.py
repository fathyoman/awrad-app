#!/usr/bin/env python3
"""2.00: «الجواهر الخمس» وmn36 يتشالوا خالص — صفحة وعنوان وبصمة ومجلد نص وملف."""
import json
import os
import shutil
import sys

root = sys.argv[1] if len(sys.argv) > 1 else '.'
A = os.path.join(root, 'app/src/main/assets')
PAGES = ('mn36', 'jawahir')
out = []


def dump(o, p):
    with open(p, 'w', encoding='utf-8') as fh:
        json.dump(o, fh, ensure_ascii=False, separators=(',', ':'))


def rows(rs):
    keep = []
    for r in rs:
        if isinstance(r, dict) and r.get('page') in PAGES:
            out.append('صف: %s (%s)' % (r.get('id'), r.get('page')))
            continue
        if isinstance(r, dict) and r.get('children'):
            r['children'] = rows(r['children'])
        keep.append(r)
    return keep


for name in ('pages2.json', 'pages.json'):
    p = os.path.join(A, name)
    if not os.path.isfile(p):
        continue
    d = json.load(open(p, encoding='utf-8'))
    ch = False
    for pid in PAGES:
        if pid in (d.get('pages') or {}):
            d['pages'].pop(pid)
            out.append('%s: صفحة %s' % (name, pid))
            ch = True
    if isinstance(d.get('menu'), list):
        n = len(d['menu'])
        d['menu'] = rows(d['menu'])
        ch = ch or len(d['menu']) != n
    if ch:
        dump(d, p)

p = os.path.join(A, 'titles.json')
if os.path.isfile(p):
    t = json.load(open(p, encoding='utf-8'))
    ch = False
    for sec in ('pages', 'sections', 'bar', 'cleanLists'):
        v = t.get(sec)
        if isinstance(v, dict):
            for pid in list(v):
                if pid in PAGES or 'jawahir' in str(pid):
                    v.pop(pid)
                    out.append('titles.%s: %s' % (sec, pid))
                    ch = True
        elif isinstance(v, list):
            nv = [x for x in v if x not in PAGES and 'jawahir' not in str(x)]
            if len(nv) != len(v):
                t[sec] = nv
                out.append('titles.%s: %d' % (sec, len(v) - len(nv)))
                ch = True
    if ch:
        dump(t, p)

for name in ('integrity.json', 'manifest.json'):
    p = os.path.join(A, name)
    if not os.path.isfile(p):
        continue
    g = json.load(open(p, encoding='utf-8'))
    ch = False
    for k in list(g):
        if k.startswith('text/mn36') or 'jawahir' in k:
            g.pop(k)
            out.append('%s: %s' % (name, k))
            ch = True
    if ch:
        dump(g, p)

p = os.path.join(A, 'text', 'mn36')
if os.path.isdir(p):
    shutil.rmtree(p)
    out.append('مجلد: text/mn36')

p = os.path.join(A, 'tools', 'jawahir.html')
if os.path.isfile(p):
    os.remove(p)
    out.append('ملف: tools/jawahir.html')

for x in out:
    print('  - ' + x)
print('prune_jawahir_mn36: %d أثر اتشال' % len(out))
