#!/usr/bin/env python3
"""Replace the meaning ("m") of the cards a researcher shortened, and nothing else.

Main 07:02: the 163 meanings over 120 characters came back shortened, matched by page and
word against the published apk. Only "m" is written: the source ("s"), the url, the headword
("w"), the search forms ("f") and the notes stay byte for byte as they are.

Usage: python3 tools/apply_short_meanings.py <project_root> <csv> [--write] [--report FILE]
"""
import argparse
import csv
import hashlib
import json
import os


def load_pages(assets):
    pages = {}
    d = os.path.join(assets, "gharib")
    for name in sorted(os.listdir(d)):
        if not name.endswith(".json") or name == "index.json":
            continue
        pages[name[:-5]] = json.load(open(os.path.join(d, name), encoding="utf-8"))
    return pages


def other_hash(item):
    """A hash of every field except the meaning, so a change outside "m" shows up."""
    h = hashlib.sha256()
    for k in sorted(item):
        if k == "m":
            continue
        h.update(k.encode())
        h.update(json.dumps(item[k], ensure_ascii=False, sort_keys=True).encode())
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("csv")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    a = ap.parse_args()
    assets = os.path.join(a.root, "app/src/main/assets")
    pages = load_pages(assets)
    rows = []
    matched = missing = ambiguous = 0
    before_other = {}
    for page, d in pages.items():
        for i, it in enumerate(d.get("items") or []):
            before_other[(page, i)] = other_hash(it)
    with open(a.csv, encoding="utf-8-sig", newline="") as fh:
        for r in csv.DictReader(fh):
            page = (r.get("page") or "").strip()
            word = (r.get("word") or "").strip()
            new = (r.get("meaning") or "").strip()
            if not page or not word or not new:
                missing += 1
                rows.append((page, word, "empty_row", 0, 0))
                continue
            d = pages.get(page)
            if not d:
                missing += 1
                rows.append((page, word, "no_page", 0, 0))
                continue
            hits = [(i, it) for i, it in enumerate(d.get("items") or [])
                    if (it.get("w") or "").strip() == word]
            if not hits:
                missing += 1
                rows.append((page, word, "no_word", 0, 0))
                continue
            if len(hits) > 1:
                hits = [(i, it) for i, it in hits if len(it.get("m") or "") > 120]
            if len(hits) != 1:
                ambiguous += 1
                rows.append((page, word, "ambiguous_%d" % len(hits), 0, 0))
                continue
            i, it = hits[0]
            old = it.get("m") or ""
            matched += 1
            rows.append((page, word, "ok", len(old), len(new)))
            if a.write:
                it["m"] = new
    changed_files = 0
    bad_other = 0
    if a.write:
        for page, d in pages.items():
            for i, it in enumerate(d.get("items") or []):
                if before_other[(page, i)] != other_hash(it):
                    bad_other += 1
        for page, d in pages.items():
            p = os.path.join(assets, "gharib", page + ".json")
            with open(p, "w", encoding="utf-8") as fh:
                json.dump(d, fh, ensure_ascii=False, indent=1)
                fh.write("\n")
            changed_files += 1
    left = sum(1 for d in pages.values() for it in (d.get("items") or [])
               if len(it.get("m") or "") > 120)
    mx = max((len(it.get("m") or "") for d in pages.values() for it in (d.get("items") or [])),
             default=0)
    print("rows=%d matched=%d missing=%d ambiguous=%d written=%s files_written=%d"
          % (len(rows), matched, missing, ambiguous, a.write, changed_files))
    print("after: cards_over_120=%d max_len=%d fields_changed_outside_m=%d" % (left, mx, bad_other))
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("page\tword\tstatus\told_chars\tnew_chars\n")
            for r in rows:
                fh.write("%s\t%s\t%s\t%d\t%d\n" % r)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
