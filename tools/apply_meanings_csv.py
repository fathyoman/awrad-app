#!/usr/bin/env python3
"""Apply the meanings researcher's CSV to app/src/main/assets/gharib/*.json.

The CSV is applied as it is: every meaning, source name and source URL is written
into the card exactly as the file has it. This script never writes or rewrites
Arabic text of its own; it only moves the researcher's cells into the card.

  python3 tools/apply_meanings_csv.py --csv meanings.csv           # dry run, prints counts
  python3 tools/apply_meanings_csv.py --csv meanings.csv --write   # writes the json files

CSV columns (header row required, order free):
  page,word,meaning,source name,source URL
`page` is the gharib file name without .json (a18, vvhf, drs2x, ...).
`word` matches the card's "w", or any of its "f" forms.

Rules that keep the build honest:
  * a card is only ever updated in place, never added or removed, so the card
    count stays 15339 (the apk check asserts it);
  * a row whose page file is missing, or whose word matches no card, is reported
    and skipped - it is not invented into the file;
  * a word that matches more than one card updates the first and is reported, so
    the count of touched cards can be checked by hand;
  * files are rewritten with the same layout the repo uses (indent 1, UTF-8).
"""
import argparse
import csv
import difflib
import glob
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GHARIB = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'gharib')


def load(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def dump(path, data):
    with open(path, 'w', encoding='utf-8') as f:
        f.write(json.dumps(data, ensure_ascii=False, indent=1) + '\n')


MARKS = re.compile(r'[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]')


def bare(t):
    """The word without tashkeel or spelling variants, so a row whose word only
    differs in diacritics still finds its card. It is used for matching only:
    the meaning that gets written is the csv cell, untouched."""
    t = MARKS.sub('', t or '')
    for a, b in (('\u0623', '\u0627'), ('\u0625', '\u0627'), ('\u0622', '\u0627'),
                 ('\u0671', '\u0627'), ('\u0649', '\u064a'), ('\u0629', '\u0647')):
        t = t.replace(a, b)
    t = re.sub(r'[^\w\s]', ' ', t)
    return re.sub(r'\s+', ' ', t).strip()


def find_card(items, word):
    w = (word or '').strip()
    hits = []
    for i, it in enumerate(items):
        if not isinstance(it, dict):
            continue
        if (it.get('w') or '').strip() == w:
            hits.append(i)
            continue
        for f in it.get('f') or []:
            if (f or '').strip() == w:
                hits.append(i)
                break
    if hits:
        return hits
    # second pass: same letters, different diacritics, against the card's own keys only
    nw = bare(w)
    for i, it in enumerate(items):
        if not isinstance(it, dict):
            continue
        keys = [it.get('w')] + list(it.get('f') or [])
        if any(bare(k) == nw for k in keys if k):
            hits.append(i)
    return hits


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--csv', required=True)
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--gharib', default=GHARIB)
    a = ap.parse_args()

    with open(a.csv, encoding='utf-8-sig', newline='') as f:  # utf-8-sig drops the BOM
        rows = list(csv.DictReader(f))
    if not rows:
        print('the csv is empty')
        return 1

    def norm(k):
        # the researcher's header carries a BOM on the first column and uses
        # source_name / source_url with underscores, so both spellings are accepted
        return (k or '').strip().lstrip('\ufeff').lower().replace(' ', '_')

    def cell(row, *names):
        want = set(n.replace(' ', '_') for n in names)
        for k, v in row.items():
            if norm(k) in want:
                return (v or '').strip()
        return ''

    touched = {}          # file -> (parsed data, set of item indexes)
    missing_page = []
    missing_word = []
    ambiguous = []
    no_meaning = []
    before_after = []

    # a word can sit on more than one card of the same page (two cards with the same headword,
    # or one card whose search forms carry it). The csv repeats the word once per card in those
    # cases, so the k-th row for a word goes to the k-th matching card; a lone row that matches
    # several cards goes to the one whose current text is closest to the new one.
    def plan(page_rows):
        out = {}
        by_word = {}
        for r in page_rows:
            by_word.setdefault(cell(r, 'word', 'الكلمة'), []).append(r)
        for word, group in by_word.items():
            path = os.path.join(a.gharib, cell(group[0], 'page', 'الصفحة', 'id') + '.json')
            if not os.path.exists(path):
                continue
            items = (touched[path][0] if path in touched else load(path)).get('items') or []
            hits = find_card(items, word)
            if not hits:
                continue
            if len(hits) == len(group):
                for r, i in zip(group, hits):
                    out[id(r)] = i
            elif len(hits) == 1:
                for r in group:
                    out[id(r)] = hits[0]
            else:
                free = list(hits)
                for r in group:
                    if not free:
                        break
                    want = cell(r, 'meaning', 'المعنى')
                    best = max(free, key=lambda i: difflib.SequenceMatcher(
                        None, items[i].get('m') or '', want).ratio())
                    out[id(r)] = best
                    free.remove(best)
        return out

    plan_cache = {}

    for row in rows:
        page = cell(row, 'page', 'الصفحة', 'id')
        word = cell(row, 'word', 'الكلمة')
        meaning = cell(row, 'meaning', 'المعنى')
        src = cell(row, 'source_name', 'source', 'المصدر')
        url = cell(row, 'source_url', 'url', 'رابط المصدر')
        if not page or not word:
            missing_word.append((page, word))
            continue
        if not meaning:
            no_meaning.append((page, word))
            continue
        path = os.path.join(a.gharib, page + '.json')
        if not os.path.exists(path):
            missing_page.append((page, word))
            continue
        # one load per page, kept: reloading inside the loop threw away every
        # update after the first row of a page (only 96 of the 643 rows landed)
        if path in touched:
            data = touched[path][0]
        else:
            data = load(path)
        items = data.get('items') or []
        if page not in plan_cache:
            plan_cache[page] = plan([r for r in rows if cell(r, 'page', 'الصفحة', 'id') == page])
        hits = find_card(items, word)
        if not hits:
            missing_word.append((page, word))
            continue
        idx = plan_cache[page].get(id(row), hits[0])
        if len(hits) > 1:
            ambiguous.append((page, word, len(hits)))
        it = items[idx]
        before_after.append((page, word, len(it.get('m') or ''), len(meaning)))
        it['m'] = meaning
        if src:
            it['s'] = src
        if url:
            it['url'] = url
        else:
            it.pop('url', None)
        touched.setdefault(path, (data, set()))[1].add(idx)

    if a.write:
        for path, (data, _idxs) in touched.items():
            dump(path, data)

    print('rows=%d pages=%d cards=%d write=%s' % (
        len(rows), len(touched), sum(len(v[1]) for v in touched.values()), a.write))
    if missing_page:
        print('missing page file: %d %s' % (len(missing_page), missing_page[:5]))
    if missing_word:
        print('no card for the word: %d %s' % (len(missing_word), missing_word[:5]))
    if ambiguous:
        print('word matched more than one card (paired in file order): %d %s' % (len(ambiguous), ambiguous[:5]))
    if no_meaning:
        print('row without a meaning: %d %s' % (len(no_meaning), no_meaning[:5]))
    if before_after:
        print('example: %s' % (before_after[:3],))
    return 0


if __name__ == '__main__':
    sys.exit(main())
