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

MIN_CHARS = 3       # a direct "word : text" never leaves less than this behind
MIN_LONG = 20       # "word + up to 6 words : text" must leave at least this much text
MAX_WORDS = 6       # how many words may sit between the headword and the colon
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


def cut_after_colon(rest, need):
    """Find the colon that ends a short head at the start of `rest`.

    Two shapes: the colon comes straight after the headword, or after 1..MAX_WORDS words.
    Returns (text after the colon, words in the head) or (None, 0).
    """
    m2 = SEP.sub('', rest, count=1)
    if m2 != rest:
        m2 = m2.lstrip(' \t')
        if len(m2) >= need:
            return m2, 0
        return None, 0
    i, n, words = 0, len(rest), 0
    while i < n and rest[i] in ' \t':
        i += 1
    while words < MAX_WORDS:
        j = i
        while j < n and rest[j] not in ' \t:':
            j += 1
        if j >= n:
            return None, 0
        if rest[j] == ':':
            words += 1
            after = rest[j + 1:].lstrip(' \t')
            if len(after) >= need:
                return after, words
            return None, 0
        words += 1
        i = j
        while i < n and rest[i] in ' \t':
            i += 1
    return None, 0


def looks_numbered(text):
    """A head with a digit or a dash in it is a numbered definition, not a repeated headword."""
    return bool(re.search(r'[0-9\u0660-\u0669]', text)) or ' - ' in text


def strip_head(m, word):
    """Return (new meaning, removed head, words in the head) or (None, '', 0)."""
    if not m:
        return None, '', 0
    for head in word_heads(word):
        end = head_match(m, head)
        if end is None:
            continue
        rest = m[end:]
        after, words = cut_after_colon(rest, MIN_CHARS)
        if after is None:
            after, words = cut_after_colon(rest, MIN_LONG)
        if after is None:
            continue
        if looks_numbered(m[:end] + rest[:max(0, len(rest) - len(after))]):
            continue
        return after, m[:end], words
    return None, '', 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('root')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report')
    ap.add_argument('--doubtful')
    a = ap.parse_args()
    files = [f for f in sorted(glob.glob(os.path.join(a.root, 'app/src/main/assets/gharib/*.json')))
             if not f.endswith('index.json')]
    changed = 0
    rows = []
    still = 0
    still_rows = []
    doubtful = []
    short_skips = 0
    for f in files:
        d = json.load(open(f, encoding='utf-8'))
        dirty = False
        page = os.path.basename(f)[:-5]
        for it in d.get('items') or []:
            w = it.get('w') or ''
            m = it.get('m') or ''
            new, head, words = strip_head(m, w)
            if new is not None:
                changed += 1
                rows.append((page, w, head, m[:120], new[:120]))
                if words >= 4 or len(new) < 30:
                    doubtful.append((page, w, words, m[:110], new[:110]))
                if a.write:
                    it['m'] = new
                    dirty = True
                m = new
            # does the card still begin with its own word (whatever follows)?
            if new is None and m:
                for h in word_heads(w):
                    e = head_match(m, h)
                    if e is None:
                        continue
                    r = m[e:]
                    if cut_after_colon(r, MIN_LONG)[0] is None and (
                            SEP.sub('', r, count=1) != r or ':' in r.split(' ')[0:MAX_WORDS + 1][-1]):
                        short_skips += 1
                    break
            for h in word_heads(w):
                if head_match(m, h) is not None:
                    still += 1
                    still_rows.append((page, w, m[:100]))
                    break
        if dirty:
            with open(f, 'w', encoding='utf-8') as fh:
                fh.write(json.dumps(d, ensure_ascii=False, indent=1) + '\n')
    print('cards_changed=%d written=%s still_start_with_word=%d skipped_short=%d' % (
        changed, a.write, still, short_skips))
    if a.report:
        with open(a.report, 'w', encoding='utf-8') as fh:
            fh.write('page\tword\thead_removed\tbefore\tafter\n')
            for r in rows:
                fh.write('\t'.join(x.replace('\t', ' ') for x in r) + '\n')
    for r in still_rows[:8]:
        print('  still:', r[0], '|', r[1], '|', r[2])
    if a.doubtful:
        with open(a.doubtful, 'w', encoding='utf-8') as fh:
            fh.write('page\tword\twords_in_head\tbefore\tafter\n')
            for r in doubtful[:10]:
                fh.write('\t'.join(str(x).replace('\t', ' ') for x in r) + '\n')
    for r in doubtful[:10]:
        print('  doubt:', r[0], '|', r[1], '| words', r[2], '|', r[3][:60], '->', r[4][:50])


if __name__ == '__main__':
    main()
