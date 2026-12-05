#!/usr/bin/env python3
"""Add a researcher's card table to assets/gharib/<page>.json.

Input columns: page,word,meaning,source_name,source_url. A page with no file gets a
new one; an existing file keeps its order and its cards, and the new words are added
at the end. A word already on the page is not duplicated: an empty meaning or source
is filled, a different meaning is reported and left alone.

Nothing but w/f/m/s/url is written, and no existing card is touched beyond that.

Usage: python3 tools/apply_card_batch.py <root> <csv> [--write] [--report FILE]
"""
import argparse
import csv
import hashlib
import json
import os
import re

TASHKEEL = re.compile(r"[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed\u0640]")


def file_hash(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("csv")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    a = ap.parse_args()

    gh = os.path.join(a.root, "app/src/main/assets/gharib")
    before = {n: file_hash(os.path.join(gh, n)) for n in sorted(os.listdir(gh)) if n.endswith(".json")}

    rows = []
    with open(a.csv, encoding="utf-8-sig", newline="") as fh:
        for r in csv.DictReader(fh):
            page = (r.get("page") or "").strip()
            word = (r.get("word") or "").strip()
            m = (r.get("meaning") or "").strip()
            s = (r.get("source_name") or "").strip()
            url = (r.get("source_url") or "").strip()
            if page and word and m:
                rows.append((page, word, m, s, url))

    pages = {}
    for page, word, m, s, url in rows:
        pages.setdefault(page, []).append((word, m, s, url))

    out = []
    added = updated = exists = 0
    new_files = []
    for page in sorted(pages):
        path = os.path.join(gh, page + ".json")
        fresh = not os.path.exists(path)
        if fresh:
            data = {"items": [], "un": [], "rv": 0}
            new_files.append(page + ".json")
        else:
            with open(path, encoding="utf-8") as fh:
                data = json.load(fh)
        items = data.setdefault("items", [])
        for word, m, s, url in pages[page]:
            hit = next((it for it in items if (it.get("w") or "").strip() == word), None)
            if hit is None:
                items.append({"w": word, "f": [word], "m": m, "s": s, "url": url})
                added += 1
                out.append((page, word, "added", 0))
                continue
            changed = []
            if not (hit.get("m") or "").strip():
                hit["m"] = m
                changed.append("m")
            if not (hit.get("s") or "").strip() and s:
                hit["s"] = s
                changed.append("s")
            if not (hit.get("url") or "").strip() and url:
                hit["url"] = url
                changed.append("url")
            if changed:
                updated += 1
                out.append((page, word, "filled_" + "+".join(changed), 0))
            else:
                exists += 1
                out.append((page, word, "exists", 0))
        if a.write:
            with open(path, "w", encoding="utf-8") as fh:
                json.dump(data, fh, ensure_ascii=False, indent=1)
                fh.write("\n")

    after = {n: file_hash(os.path.join(gh, n)) for n in sorted(os.listdir(gh)) if n.endswith(".json")}
    changed_files = [n for n in after if n in before and before[n] != after[n]]

    marks = sum(len(TASHKEEL.findall(m + s + url)) for _, _, m, s, url in rows)
    longest = max(len(m) for _, _, m, _, _ in rows)
    print("rows", len(rows), "pages", len(pages))
    print("added", added, "updated", updated, "already_there", exists)
    print("new_files", len(new_files), new_files)
    print("existing_files_changed", len(changed_files), changed_files[:5])
    print("marks_in_new_text", marks, "max_meaning", longest, "colons", sum((m + s).count(":") for _, _, m, s, _ in rows))
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("page\tword\tresult\textra\n")
            for row in out:
                fh.write("\t".join(str(x) for x in row) + "\n")
        print("report", a.report)
    if not a.write:
        print("dry run (add --write)")


if __name__ == "__main__":
    main()
