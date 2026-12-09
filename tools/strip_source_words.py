#!/usr/bin/env python3
"""2.00: the source words leave the text the app shows - the word only, nothing else.

Fathy's decision (telegram 82253956, 9 December 2026): «غير مؤكد» و«غير موثق» و«المصدر:»
تتشال كلمات بس والنصوص تفضل زي ما هي.

So this script removes the words and never the sentence around them:

  * «المصدر:» is removed as a label (the word, its colon and the space after it) when it stands
    at the start of a sentence, line, cell or tag; the value after it stays. A «المصدر» inside
    a sentence - «نص المصدر», «بالمصدر» - is prose and is left alone.
  * «غير مؤكد», «غير موثوق» and «غير موثق» are removed as whole words only. «غير موثوقة» is a different
    word and stays, and so does «غير موثقة».
  * a place where taking the word out would leave the sentence broken - a grade note, a
    parenthetical, a predicate - is left exactly as it is and printed in the report, so it can
    be shown to Fathy instead of being rewritten here. Nothing is deleted on this script's own
    judgement: no bracket, no sentence, no aside.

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
# the content says «غير موثق» more often than «غير موثوق»; both are the same warning word
UNVERIFIED = re.compile(r'غير موثق(?![' + LETTER + r'])')
# a grade note is a warning about a hadith, not a word in a sentence
GRADE = re.compile(r'\{"k":"grade","t":"الدرجة: غير موثق[^"]*"(?:,"b":"[^"]*")?\},')

# The exact places where the word cannot come out without breaking the sentence. They stay as
# they are and every one that is found is printed, for Fathy to decide on.
KEEP = [
    'وما وُسم «من المناقب» أو «غير موثق» فهو للعبرة لا للاحتجاج.',
    ' (غير موثق بكتاب، القسم 8)',
    ' فهو غير موثق ويُترك للقارئ بوصفه ملاحظة لا حقيقة مثبتة.',
    '"credit": "الصورة: غير موثق — الرخصة: ملكية عامة — المصدر:"',
    '؛ موضع القبر نفسه غير موثق في المصدر المفتوح',
    ' المعنى الصوفي غير موثق',
    '[غير مؤكد: رمز بعد الاسم]',
    'غير موثق لم تُتحقق درجته',   # the legend that defines the grade names, not a warning
]

TOK = '\x00%d\x00'


def scrub(s):
    """Returns the scrubbed text, a dict of rule counts, and the kept spans found."""
    hits = {}
    kept = []
    store = []

    def hold(m):
        store.append(m.group(0))
        return TOK % (len(store) - 1)

    grades = GRADE.findall(s)
    s = GRADE.sub(hold, s)
    for old in KEEP:
        while old in s:
            s = s.replace(old, hold(re.match(re.escape(old), old)), 1)
            kept.append(old)
    s, hits['label'] = LABEL.subn(r'\1', s)
    s, hits['unsure'] = UNSURE.subn('', s)
    s, hits['untrusted'] = UNTRUSTED.subn('', s)
    s, hits['unverified'] = UNVERIFIED.subn('', s)
    for i, v in enumerate(store):
        s = s.replace(TOK % i, v)
    return s, hits, kept + ['grade note: ' + g[:80] for g in grades]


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
    kept_all = []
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
            out, hits, kept = scrub(s)
            for k in kept:
                kept_all.append((rel, k))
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
    lines = ['source words removed: %d in %d files' % (total, len(rows))]
    for k in sorted(per_rule):
        lines.append('  rule %-9s %d' % (k, per_rule[k]))
    lines.append('left as they are (the word cannot come out without breaking the sentence): %d'
                 % len(kept_all))
    for rel, k in kept_all:
        lines.append('  KEEP %s | %s' % (rel, k[:90]))
    for rel, n in rows:
        lines.append('  %-52s %d' % (rel, n))
    print('\n'.join(lines))
    if a.report:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        with open(a.report, 'w', encoding='utf-8') as fh:
            fh.write('\n'.join(lines) + '\n')
    return 0


if __name__ == '__main__':
    sys.exit(main())
