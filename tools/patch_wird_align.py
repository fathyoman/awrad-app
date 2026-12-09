#!/usr/bin/env python3
"""2.00: the text inside the daily-wird boxes is right-aligned.

Fathy's decision (telegram 82271981, 9 December 2026, 3:20 AM): «النصوص اللي جوه المربعات في
الورد اليومي تبقى محاذاة يمين بدل النص أو الشمال». The wird app template draws each card's
main text in .card .name, and the template centres it. This flips that one declaration to
right inside the wird template only - the 157 pages are untouched - and refuses to continue
unless the result is the page this script was written against.

  in  (after patch_sufi_cards.py) sha fc29a300c2c917d55c3ce605b1ca675ffb48bed6ded40079ada5c16226d4869a
  out                              sha c2655ad3ffe2bde2b9da347192148d3ecbc311e1006b224ecc9fe7722548dd82
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'
WANT_IN = 'fc29a300c2c917d55c3ce605b1ca675ffb48bed6ded40079ada5c16226d4869a'
WANT_OUT = 'c2655ad3ffe2bde2b9da347192148d3ecbc311e1006b224ecc9fe7722548dd82'

OLD = '.card .name{text-align:center;font-family:'
NEW = '.card .name{text-align:right;font-family:'


def sha(b):
    return hashlib.sha256(b).hexdigest()


def main():
    data = open(REL, 'rb').read()
    cur = sha(data)
    if cur == WANT_OUT:
        print('index.html: the wird boxes are already right-aligned')
        return 0
    if cur != WANT_IN:
        print('index.html: unexpected file, sha %s (want %s)' % (cur, WANT_IN[:12]))
        return 1
    s = data.decode('utf-8')
    n = s.count(OLD)
    if n != 1:
        print('index.html: %d centred .card .name rules, want exactly 1 - stopping' % n)
        return 1
    out = s.replace(OLD, NEW, 1).encode('utf-8')
    got = sha(out)
    if got != WANT_OUT:
        print('index.html: patched file is %s, expected %s - stopping' % (got, WANT_OUT))
        return 1
    open(REL, 'wb').write(out)
    print('index.html: wird box text right-aligned, sha256 %s' % got)
    return 0


if __name__ == '__main__':
    sys.exit(main())
