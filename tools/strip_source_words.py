#!/usr/bin/env python3
"""2.00: the source words leave the text the app shows.

Fathy's decision (telegram 82253956, 9 December 2026): drop the words «غير مؤكد», «غير موثوق»
and «المصدر» from the visible text. The word only - the content around it stays as it is.

The rules are deliberately narrow, so nothing is mangled:

  * «المصدر:» is removed as a label (the word and its colon, and the space after it) when it
    stands at the start of a sentence, line, cell or tag. The value after it stays.
    A «المصدر» inside a sentence - «نص المصدر», «فتح المصدر الأصلي», «بالمصدر» - is prose,
    not a label, and is left alone.
  * «غير مؤكد» and «غير موثوق» are removed as whole words only: «غير موثوقة» is a different
    word and stays.
  * an aside that starts with one of them, «[غير مؤكد: ...]», goes as a whole: an empty
    bracket or a bare «[: ...]» reads worse than the note did.

  python3 tools/strip_source_words.py . [--write] [--report out/source_words.txt]
Without --write it only counts and prints.
"""
import argparse
import os
import re
import sys

ROOT = 'app/src/main/assets'
EXT = {'.json', '.js', '.txt', '.html', '.htm', '.md', '.csv'}
LETTER = '\u0621-\u064A'
LABEL = re.compile(r'(^|[\s\n\t>"\'،()\[\]؛])المصدر\s*:\s?')
UNSURE = re.compile(r'غير مؤكد(?![' + LETTER + r'])')
UNTRUSTED = re.compile(r'غير موثوق(?![' + LETTER + r'])')
ASIDE = re.compile(r'[ \t]*\[(?:غير مؤكد|غير موثوق)[^\]]*\][ \t]*')


def scrub(s):
    n = 0
    s, k = LABEL.subn(r'\1', s)
    n += k
    s, k = ASIDE.subn(' ', s)
    n += k
    s, k = UNSURE.subn('', s)
    n += k
    s, k = UNTRUSTED.subn('', s)
    n += k
    return s, n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report', default='')
    a = ap.parse_args()
    root = os.path.join(a.repo, ROOT)
    rows = []
    total = 0
    for dirpath, _, names in os.walk(root):
        for name in sorted(names):
            if os.path.splitext(name)[1].lower() not in EXT:
                continue
            p = os.path.join(dirpath, name)
            rel = p.replace(os.sep, '/').lstrip('./')
            try:
                with open(p, encoding='utf-8') as fh:
                    s = fh.read()
            except (UnicodeDecodeError, OSError):
                continue
            out, n = scrub(s)
            if not n:
                continue
            total += n
            rows.append((rel, n))
            if a.write:
                with open(p, 'w', encoding='utf-8', newline='') as fh:
                    fh.write(out)
    print('source words removed: %d in %d files' % (total, len(rows)))
    for rel, n in rows:
        print('  %-52s %d' % (rel, n))
    if a.report:
        os.makedirs(os.path.dirname(a.report), exist_ok=True)
        with open(a.report, 'w', encoding='utf-8') as fh:
            fh.write('source words removed: %d in %d files\n' % (total, len(rows)))
            for rel, n in rows:
                fh.write('%-52s %d\n' % (rel, n))
    return 0


if __name__ == '__main__':
    sys.exit(main())
