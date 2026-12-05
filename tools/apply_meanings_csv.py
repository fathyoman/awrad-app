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
import glob
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GHARIB = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'gharib')


def load(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def dump(path, data):
    with open(path, 'w', encoding='utf-8') as f:
        f.write(json.dumps(data, ensure_ascii=False, indent=1) + '\n')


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
    return hits


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--csv', required=True)
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--gharib', default=GHARIB)
    a = ap.parse_args()

    with open(a.csv, encoding='utf-8-sig', newline='') as f:
        rows = list(csv.DictReader(f))
    if not rows:
        print('the csv is empty')
        return 1

    def cell(row, *names):
        for n in names:
            for k in row:
                if k and k.strip().lower() == n:
                    v = row[k]
                    return (v or '').strip()
        return ''

    touched = {}          # file -> (parsed data, set of item indexes)
    missing_page = []
    missing_word = []
    ambiguous = []
    no_meaning = []
    before_after = []

    for row in rows:
        page = cell(row, 'page', 'الصفحة', 'id')
        word = cell(row, 'word', 'الكلمة')
        meaning = cell(row, 'meaning', 'المعنى')
        src = cell(row, 'source name', 'source', 'المصدر')
        url = cell(row, 'source url', 'url', 'رابط المصدر')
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
        data = load(path)
        items = data.get('items') or []
        hits = find_card(items, word)
        if not hits:
            missing_word.append((page, word))
            continue
        if len(hits) > 1:
            ambiguous.append((page, word, len(hits)))
        it = items[hits[0]]
        before_after.append((page, word, len(it.get('m') or ''), len(meaning)))
        it['m'] = meaning
        if src:
            it['s'] = src
        if url:
            it['url'] = url
        else:
            it.pop('url', None)
        touched.setdefault(path, (data, set()))[1].add(hits[0])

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
        print('word matched more than one card: %d %s' % (len(ambiguous), ambiguous[:5]))
    if no_meaning:
        print('row without a meaning: %d %s' % (len(no_meaning), no_meaning[:5]))
    if before_after:
        print('example: %s' % (before_after[:3],))
    return 0


if __name__ == '__main__':
    sys.exit(main())
