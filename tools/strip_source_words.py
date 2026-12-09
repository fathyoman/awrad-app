#!/usr/bin/env python3
"""2.00: the source words leave the text the app shows.

Fathy's decision (telegram 82253956, 9 December 2026): drop the words «غير مؤكد», «غير موثوق»
and «المصدر» from the visible text, and the warning notes built on «غير موثق» as well. The
word only - the content around it stays as it is.

Rules, deliberately narrow so nothing is mangled:

  * «المصدر:» is removed as a label (the word, its colon and the space after it) when it stands
    at the start of a sentence, line, cell or tag; the value after it stays. A «المصدر» inside
    a sentence - «نص المصدر», «فتح المصدر الأصلي», «بالمصدر» - is prose and is left alone.
  * «غير مؤكد» and «غير موثوق» are removed as whole words only: «غير موثوقة» is a different
    word and stays.
  * an aside that starts with one of them, «[غير مؤكد: ...]», goes as a whole: an empty bracket
    or a bare «[: ...]» reads worse than the note did.
  * a grade note, {"k":"grade","t":"الدرجة: غير موثق ..."}, is removed whole: it is a warning
    about the hadith, not a word in a sentence.
  * the nine sentences listed in EXACT are rewritten to the approved wording: the warning part
    goes, the sentence stays whole, no empty brackets. Each one was reviewed one by one.
  * the list of grade names in a heading is a definition, not a warning, and is left alone.
  * version_log.json is the record of Fathy's own requests, so it is skipped: scrubbing it would
    falsify the words it quotes.

  python3 tools/strip_source_words.py . [--write] [--report out/source_words.txt]
Without --write it only counts and prints.
"""
import argparse
import os
import re
import sys

ROOT = 'app/src/main/assets'
EXT = {'.json', '.js', '.txt', '.html', '.htm', '.md', '.csv'}
# The version log records Fathy's own words; scrubbing it would falsify the record.
SKIP = {'version_log.json'}
LETTER = '\u0621-\u064A'
LABEL = re.compile(r'(^|[\s\n\t>"\'،()\[\]؛])المصدر\s*:\s?')
UNSURE = re.compile(r'غير مؤكد(?![' + LETTER + r'])')
UNTRUSTED = re.compile(r'غير موثوق(?![' + LETTER + r'])')
ASIDE = re.compile(r'[ \t]*\[(?:غير مؤكد|غير موثوق)[^\]]*\]')
GRADE = re.compile(r'\{"k":"grade","t":"الدرجة: غير موثق[^"]*"(?:,"b":"[^"]*")?\},')

# Approved one by one: the warning part goes, nothing else does.
EXACT = [
    ('وما وُسم «من المناقب» أو «غير موثق» فهو للعبرة لا للاحتجاج.', ''),
    (' (غير موثق بكتاب، القسم 8)', ''),
    (' فهو غير موثق ويُترك للقارئ بوصفه ملاحظة لا حقيقة مثبتة.', ''),
    ('؛ موضع القبر نفسه غير موثق في المصدر المفتوح', ''),
    (' المعنى الصوفي غير موثق', ''),
    ('"credit": "الصورة: غير موثق — الرخصة: ملكية عامة — المصدر:"',
     '"credit": "الرخصة: ملكية عامة"'),
    ('(الفسطاط).  السيرة غير موثقة من مصدر مفتوح"', '(الفسطاط)."'),
    ('<p class=nt><b>ملاحظة:</b> السيرة غير موثقة من مصدر مفتوح</p>', ''),
    (' (غير موثقة)', ''),
]


def scrub(s):
    """Returns the scrubbed text and a dict of how many of each rule fired."""
    hits = {}
    s, hits['grade'] = GRADE.subn('', s)
    for old, new in EXACT:
        if old in s:
            hits['exact'] = hits.get('exact', 0) + s.count(old)
            s = s.replace(old, new)
    s, hits['aside'] = ASIDE.subn(' ', s)
    s, hits['label'] = LABEL.subn(r'\1', s)
    s, hits['unsure'] = UNSURE.subn('', s)
    s, hits['untrusted'] = UNTRUSTED.subn('', s)
    return s, hits


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report', default='')
    a = ap.parse_args()
    root = os.path.join(a.repo, ROOT)
    rows = []
    total = 0
    per_rule = {}
    for dirpath, _, names in os.walk(root):
        for name in sorted(names):
            if os.path.splitext(name)[1].lower() not in EXT or name in SKIP:
                continue
            p = os.path.join(dirpath, name)
            rel = p.replace(os.sep, '/').lstrip('./')
            try:
                with open(p, encoding='utf-8') as fh:
                    s = fh.read()
            except (UnicodeDecodeError, OSError):
                continue
            out, hits = scrub(s)
            n = sum(hits.values())
            if not n:
                continue
            total += n
            rows.append((rel, n))
            for k, v in hits.items():
                per_rule[k] = per_rule.get(k, 0) + v
            if a.write:
                with open(p, 'w', encoding='utf-8', newline='') as fh:
                    fh.write(out)
    print('source words removed: %d in %d files' % (total, len(rows)))
    for k in sorted(per_rule):
        print('  rule %-9s %d' % (k, per_rule[k]))
    for rel, n in rows:
        print('  %-52s %d' % (rel, n))
    if a.report:
        os.makedirs(os.path.dirname(a.report), exist_ok=True)
        with open(a.report, 'w', encoding='utf-8') as fh:
            fh.write('source words removed: %d in %d files\n' % (total, len(rows)))
            for k in sorted(per_rule):
                fh.write('rule %-9s %d\n' % (k, per_rule[k]))
            for rel, n in rows:
                fh.write('%-52s %d\n' % (rel, n))
    return 0


if __name__ == '__main__':
    sys.exit(main())
