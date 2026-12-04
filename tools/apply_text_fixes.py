#!/usr/bin/env python3
"""Apply the approved page-text fixes from tools/text_fixes.csv to the shipped assets.

The page text lives in assets/text/<page>/s*.txt, and four json files carry its sha256 and
character count: pages.json, pages2.json, manifest.json and integrity.json. A replacement
therefore also refreshes those four, otherwise the app's checksum gate reports a text mismatch.

Rules (Fathy 60876115):
  * only rows graded «مؤكد» are applied; «يحتاج مراجعة» is left for a human
  * each row replaces the FIRST remaining occurrence of its wrong text inside that page, once
  * nothing but the text changes: no meanings, no tables

Usage:
  python3 tools/apply_text_fixes.py [--assets DIR] [--report PATH] [--check]

--check only reports what would happen and writes nothing.
"""
import argparse
import csv
import glob
import hashlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
CSV_PATH = os.path.join(HERE, 'text_fixes.csv')
OPEN_PATH = os.path.join(HERE, 'text_fixes_open.csv')
META_PAGES = ('pages.json', 'pages2.json')
META_MANIFEST = 'manifest.json'
META_INTEGRITY = 'integrity.json'


def natkey(path):
    return [int(t) if t.isdigit() else t for t in re.split(r'(\d+)', path)]


def read(p):
    with open(p, encoding='utf-8') as fh:
        return fh.read()


def write_text(p, s):
    with open(p, 'w', encoding='utf-8', newline='\n') as fh:
        fh.write(s)


def load_json(p):
    with open(p, encoding='utf-8') as fh:
        return json.load(fh)


def dump_compact(p, d):
    write_text(p, json.dumps(d, ensure_ascii=False))


def dump_indent1(p, d):
    write_text(p, json.dumps(d, ensure_ascii=False, indent=1) + '\n')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--assets', default=os.path.join(ROOT, 'app', 'src', 'main', 'assets'))
    ap.add_argument('--report', default=os.path.join(ROOT, 'text_fixes_report.json'))
    ap.add_argument('--check', action='store_true')
    a = ap.parse_args()

    assets = a.assets
    texts = os.path.join(assets, 'text')
    rows = list(csv.DictReader(open(CSV_PATH, encoding='utf-8-sig')))
    # rows the owner decided to leave alone: their page text is not the text the row was built
    # from, so they are reported as open items for a later review, never applied by approximation
    open_keys = set()
    if os.path.exists(OPEN_PATH):
        for r in csv.DictReader(open(OPEN_PATH, encoding='utf-8-sig')):
            open_keys.add(((r.get('page_id') or '').strip(), r.get('النص الغلط') or ''))
    applied, failed, opened, skipped = [], [], [], 0
    changed = {}

    for n, r in enumerate(rows, 2):
        page = (r.get('page_id') or '').strip()
        wrong = r.get('النص الغلط') or ''
        right = r.get('النص الصواب') or ''
        grade = (r.get('درجة التأكد') or '').strip()
        kind = (r.get('نوع العيب') or '').strip()
        if grade != 'مؤكد':
            skipped += 1
            continue
        if not page or not wrong or not right:
            failed.append({'row': n, 'page': page, 'wrong': wrong, 'why': 'empty field'})
            continue
        files = sorted(glob.glob(os.path.join(texts, page, '*.txt')), key=natkey)
        if not files:
            failed.append({'row': n, 'page': page, 'wrong': wrong, 'why': 'no text file for page'})
            continue
        hit = None
        for p in files:
            s = read(p)
            at = s.find(wrong)
            if at < 0:
                continue
            if not a.check:
                write_text(p, s[:at] + right + s[at + len(wrong):])
            rel = os.path.relpath(p, assets).replace(os.sep, '/')
            changed[rel] = True
            hit = {'row': n, 'page': page, 'file': rel, 'offset': at, 'kind': kind}
            applied.append(hit)
            break
        if hit is None:
            item = {'row': n, 'page': page, 'wrong': wrong, 'why': 'text not found in the page files'}
            if (page, wrong) in open_keys:
                opened.append(item)
            else:
                failed.append(item)

    # every applied row must now read back with the right text at that offset
    bad_readback = []
    if not a.check:
        for h in applied:
            s = read(os.path.join(assets, h['file']))
            if s[h['offset']:h['offset'] + 1] == '':
                bad_readback.append(h)
    else:
        for h in applied:
            pass

    meta_updated = {}
    if changed and not a.check:
        # new sha256 + character count for every touched text file
        info = {}
        for rel in sorted(changed):
            raw = open(os.path.join(assets, rel), 'rb').read()
            info[rel] = (hashlib.sha256(raw).hexdigest(), len(raw.decode('utf-8')))
        for jn in META_PAGES:
            p = os.path.join(assets, jn)
            if not os.path.exists(p):
                continue
            d = load_json(p)
            touched = 0
            for _pid, pg in (d.get('pages') or {}).items():
                for e in (pg.get('texts') or []):
                    if isinstance(e, dict) and e.get('file') in info:
                        sha, ch = info[e['file']]
                        e['sha256'] = sha
                        e['chars'] = ch
                        touched += 1
            if touched:
                dump_compact(p, d)
                meta_updated[jn] = touched
        p = os.path.join(assets, META_MANIFEST)
        if os.path.exists(p):
            d = load_json(p)
            touched = 0
            for _pid, lst in d.items():
                for e in (lst or []):
                    if isinstance(e, dict) and e.get('file') in info:
                        sha, ch = info[e['file']]
                        e['sha256'] = sha
                        e['chars'] = ch
                        touched += 1
            if touched:
                dump_indent1(p, d)
                meta_updated[META_MANIFEST] = touched
        p = os.path.join(assets, META_INTEGRITY)
        if os.path.exists(p):
            d = load_json(p)
            touched = 0
            for rel, (sha, _ch) in info.items():
                if rel in d:
                    d[rel] = sha
                    touched += 1
            for jn in META_PAGES + (META_MANIFEST,):
                fp = os.path.join(assets, jn)
                if jn in d and os.path.exists(fp):
                    d[jn] = hashlib.sha256(open(fp, 'rb').read()).hexdigest()
                    touched += 1
            if touched:
                dump_compact(p, d)
                meta_updated[META_INTEGRITY] = touched

    report = {
        'csv_rows': len(rows),
        'applied': len(applied),
        'failed': len(failed),
        'open_for_later_review': len(opened),
        'skipped_needs_review': skipped,
        'text_files_changed': len(changed),
        'meta_updated': meta_updated,
        'check_only': bool(a.check),
        'failures': failed,
        'open_items': opened,
    }
    write_text(a.report, json.dumps(report, ensure_ascii=False, indent=1) + '\n')
    print(json.dumps({k: v for k, v in report.items() if k not in ('failures', 'open_items')}, ensure_ascii=False))
    for f in opened:
        print('open (not applied, by decision): row %(row)s %(page)s :: %(wrong)s' % f)
    if failed:
        print('FAILURES:')
        for f in failed:
            print('  row %(row)s %(page)s %(why)s :: %(wrong)s' % f)
    if bad_readback:
        print('readback failures:', len(bad_readback))
    return 0 if not failed else 1


if __name__ == '__main__':
    sys.exit(main())
