#!/usr/bin/env python3
"""Drop the "word : " head from a meaning when the meaning repeats its own headword.

The cards often read «الجارحة : العضو العامل ...»: the headword, a colon, then the meaning.
The card already shows the headword above the text, so the head is a duplicate.

The rule is narrow on purpose:
  * only when the meaning STARTS with the card's own word (after normalising the marks and the
    spelling variants), optionally followed by a space and then ':' (Arabic colon or the ASCII
    one);
  * only that head and the colon are removed, the rest of the text is written back untouched;
  * a card whose word is not at the very start is left alone, colon and all;
  * the removal never leaves less than MIN_CHARS characters behind.

Nothing is retyped: the meaning is cut, not rewritten.

Usage: python3 tools/strip_meaning_prefix.py <project_root> [--write] [--report FILE]
"""
import argparse
import glob
import json
import os
import re
import sys

MIN_CHARS = 3
MARKS = re.compile(r'[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]')
SEP = re.compile(r'^[ \t]*:[ \t]*')


def fold(ch):
    """One letter for one letter, so an index in the folded text is an index in the original."""
    cp = ord(ch)
    if cp == 0x0640:
        return ''
    if any(lo <= cp <= hi for lo, hi in ((0x0610, 0x061A), (0x064B, 0x065F), (0x0670, 0x0670),
                                         (0x06D6, 0x06ED))):
        return ''
    if cp in (0x0623, 0x0625, 0x0622, 0x0671):
        return '\u0627'
    if cp == 0x0649:
        return '\u064A'
    if cp == 0x0629:
        return '\u0647'
    if cp == 0x0624:
        return '\u0648'
    if cp == 0x0626:
        return '\u064A'
    return ch


def folded_pairs(text):
    """[(folded char, index in text)] for the characters that survive folding."""
    out = []
    for i, ch in enumerate(text):
        f = fold(ch)
        if f:
            out.append((f, i))
    return out


def word_heads(word):
    """The word itself, plus the part before a parenthetical: «واقية (كواقية الوليد)» -> «واقية»."""
    w = (word or '').strip()
    heads = [w]
    cut = re.split(r'[\(（]', w, 1)[0].strip()
    if cut and cut != w:
        heads.append(cut)
    return [h for h in heads if h]


def head_match(m, head):
    """Index in m right after `head` when m starts with it, else None. Spaces count."""
    pairs = folded_pairs(m)
    hp = [f for f, _ in folded_pairs(head)]
    while hp and not hp[0].strip():
        hp.pop(0)
    while hp and not hp[-1].strip():
        hp.pop()
    if not hp or len(pairs) < len(hp):
        return None
    while pairs and not pairs[0][0].strip():
        pairs.pop(0)
    if [f for f, _ in pairs[:len(hp)]] != hp:
        return None
    return pairs[len(hp) - 1][1] + 1


def strip_head(m, word):
    """Return (new meaning, removed head) or (None, '') when the rule does not apply."""
    if not m:
        return None, ''
    for head in word_heads(word):
        end = head_match(m, head)
        if end is None:
            continue
        rest = m[end:]
        m2 = SEP.sub('', rest, count=1)
        if m2 == rest:          # no colon right after the word: not this shape
            continue
        m2 = m2.lstrip(' \t')
        if len(m2) < MIN_CHARS:
            continue
        return m2, m[:end]
    return None, ''


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('root')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report')
    a = ap.parse_args()
    files = [f for f in sorted(glob.glob(os.path.join(a.root, 'app/src/main/assets/gharib/*.json')))
             if not f.endswith('index.json')]
    changed = 0
    rows = []
    still = 0
    still_rows = []
    for f in files:
        d = json.load(open(f, encoding='utf-8'))
        dirty = False
        page = os.path.basename(f)[:-5]
        for it in d.get('items') or []:
            w = it.get('w') or ''
            m = it.get('m') or ''
            new, head = strip_head(m, w)
            if new is not None:
                changed += 1
                rows.append((page, w, head, m[:120], new[:120]))
                if a.write:
                    it['m'] = new
                    dirty = True
                m = new
            # does the card still begin with its own word (whatever follows)?
            for h in word_heads(w):
                if head_match(m, h) is not None:
                    still += 1
                    still_rows.append((page, w, m[:100]))
                    break
        if dirty:
            with open(f, 'w', encoding='utf-8') as fh:
                fh.write(json.dumps(d, ensure_ascii=False, indent=1) + '\n')
    print('cards_changed=%d written=%s still_start_with_word=%d' % (changed, a.write, still))
    if a.report:
        with open(a.report, 'w', encoding='utf-8') as fh:
            fh.write('page\tword\thead_removed\tbefore\tafter\n')
            for r in rows:
                fh.write('\t'.join(x.replace('\t', ' ') for x in r) + '\n')
    for r in still_rows[:8]:
        print('  still:', r[0], '|', r[1], '|', r[2])


if __name__ == '__main__':
    main()
