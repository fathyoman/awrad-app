#!/usr/bin/env python3
"""Find a text node in a uiautomator dump and print where it is.

    python3 tools/dump_find.py --xml out/vvhf.xml --text 'المصدر'
    python3 tools/dump_find.py --xml out/wird.xml --prefix 'ورد '

Prints "found y1 y2 x1 x2" for the top-most visible match, "0 0 0 0 0" when
there is none. Nodes with an empty or zero-size box are skipped, so the
closed drawers that keep their rows at [0,0][0,0] never match.
"""
import argparse
import re
import sys

ap = argparse.ArgumentParser()
ap.add_argument('--xml', required=True)
ap.add_argument('--text', help='match a substring of the node text')
ap.add_argument('--prefix', help='match the start of the node text')
ap.add_argument('--exact', help='match the whole node text, so a toast that quotes the label never matches')
ap.add_argument('--exclude', help='skip nodes whose text contains this (a toast that quotes the label)')
ap.add_argument('--index', type=int, default=0, help='0 = top-most match')
a = ap.parse_args()

try:
    s = open(a.xml, encoding='utf-8', errors='replace').read()
except OSError:
    print('0 0 0 0 0')
    sys.exit(0)

hits = []
for m in re.finditer(r'<node[^>]*>', s):
    tag = m.group(0)
    tm = re.search(r'text="([^"]*)"', tag)
    bm = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', tag)
    if not tm or not bm:
        continue
    t = tm.group(1)
    if not t.strip():
        continue
    if a.exclude and a.exclude in t:
        continue
    ok = False
    if a.text and a.text in t:
        ok = True
    if a.prefix and t.startswith(a.prefix):
        ok = True
    if a.exact and t.strip() == a.exact.strip():
        ok = True
    if not ok:
        continue
    x1, y1, x2, y2 = map(int, bm.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    hits.append((y1, y2, x1, x2))

if not hits:
    print('0 0 0 0 0')
    sys.exit(0)
hits.sort()
y1, y2, x1, x2 = hits[min(a.index, len(hits) - 1)]
print('1 %d %d %d %d' % (y1, y2, x1, x2))
