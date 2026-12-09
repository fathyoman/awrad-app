#!/usr/bin/env python3
"""2.00: the text inside the daily-wird boxes is right-aligned.

Fathy's decision (telegram 82271981, 9 December 2026, 3:20 AM): «النصوص اللي جوه المربعات في
الورد اليومي تبقى محاذاة يمين بدل النص أو الشمال». The wird app template draws each card's
main text in .card .name, and the template centres it. This flips that one declaration to
right inside the wird template only - the 157 pages are untouched - and refuses to continue
unless the result is the page this script was written against.

The page is edited by more than one hand, so the script checks the rule itself instead of
pinning a base sha: if the right-aligned rule is already there it leaves the page alone;
otherwise it flips the one centred rule and refuses to continue unless the result is right.
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'


OLD = '.card .name{text-align:center;font-family:'
NEW = '.card .name{text-align:right;font-family:'


def sha(b):
    return hashlib.sha256(b).hexdigest()


def main():
    data = open(REL, 'rb').read()
    s = data.decode('utf-8')
    if NEW in s and OLD not in s:
        print('index.html: the wird boxes are already right-aligned, sha256 %s' % sha(data))
        return 0
    n = s.count(OLD)
    if n != 1:
        print('index.html: %d centred .card .name rules, want exactly 1 - stopping' % n)
        return 1
    out = s.replace(OLD, NEW, 1).encode('utf-8')
    if NEW not in out.decode('utf-8') or OLD in out.decode('utf-8'):
        print('index.html: the rule is not right-aligned after patching - stopping')
        return 1
    open(REL, 'wb').write(out)
    print('index.html: wird box text right-aligned, sha256 %s' % sha(out))
    return 0


if __name__ == '__main__':
    sys.exit(main())
