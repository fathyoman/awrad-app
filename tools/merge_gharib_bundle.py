#!/usr/bin/env python3
"""Merge the reviewed meaning tables into assets/gharib/<page>.json.

Input: a bundle directory of <page>/<page>.csv files with the columns
word,f,meaning,source,draft (the reviewer's accepted tables).

Rules (Fathy 61290447, batch 6):
  * a row whose meaning is a "not found" verdict, says no dictionary defines the
    word, or has an empty meaning never becomes a card; its word goes to "un".
  * reviewer metadata rows (ملخص / SUMMARY / باحث <page>) are not words: dropped.
  * a page with no file gets a new one; an existing file keeps its order and its
    rv flag, and gains the new words at the end.
  * a ready row (draft=0) replaces an existing card when that card is a draft or
    incomplete (no meaning or no source). When both are ready and the meaning differs,
    the reviewed row wins (Fathy 61313551) and the old card is written to the
    conflict file together with the new one.

Usage: python3 tools/merge_gharib_bundle.py <bundle_dir> <assets_dir> [--write]
Without --write it only reports what it would do.
"""
import csv
import glob
import json
import os
import re
import sys

TASHKEEL = re.compile(r"[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed\u0640]")
META = {"ملخص", "summary", "خلاصة"}


def norm(s):
    s = TASHKEEL.sub("", s or "")
    s = s.replace("أ", "ا").replace("إ", "ا").replace("آ", "ا").replace("ى", "ي").replace("ة", "ه")
    return re.sub(r"\s+", " ", s).strip()


def verdict(row):
    """'card', 'un' or 'meta' for one reviewer row."""
    w = (row.get("word") or "").strip()
    m = (row.get("meaning") or "").strip()
    s = (row.get("source") or "").strip()
    low = m.lower()
    if not w or w.lower() in META or w.startswith("باحث ") or "عدد الكلمات" in w:
        return "meta"
    if not m:
        return "un"
    if low.startswith("not found") or low in ("not found", "-", "—"):
        return "un"
    if "لا يوجد مصدر معتمد يعرّفه" in (s + m):
        return "un"
    return "card"


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    bundle, assets = sys.argv[1], sys.argv[2]
    write = "--write" in sys.argv
    gdir = os.path.join(assets, "gharib")
    os.makedirs(gdir, exist_ok=True)

    before = {"files": 0, "ready": 0, "draft": 0, "pages_with_card": 0, "un": 0}
    for f in glob.glob(gdir + "/*.json"):
        if f.endswith("index.json"):
            continue
        before["files"] += 1
        d = json.load(open(f, encoding="utf-8"))
        items = d.get("items") or []
        r = sum(1 for x in items if not x.get("draft") and x.get("m") and x.get("s"))
        before["ready"] += r
        before["draft"] += sum(1 for x in items if x.get("draft"))
        before["un"] += len(d.get("un") or [])
        if r:
            before["pages_with_card"] += 1

    conflicts = []
    after = {"files": 0, "ready": 0, "draft": 0, "pages_with_card": 0, "un": 0, "new_files": 0}
    counts = {"card": 0, "un": 0, "meta": 0, "replaced": 0, "kept_ready": 0, "conflict": 0}

    for page_dir in sorted(glob.glob(bundle + "/*/")):
        page = os.path.basename(page_dir.rstrip("/"))
        csvs = glob.glob(page_dir + "*.csv")
        if not csvs:
            continue
        rows = list(csv.DictReader(open(csvs[0], encoding="utf-8-sig")))
        path = os.path.join(gdir, page + ".json")
        if os.path.exists(path):
            data = json.load(open(path, encoding="utf-8"))
        else:
            data = {"items": [], "un": [], "rv": 0}
            after["new_files"] += 1
        items = data.get("items") or []
        un = list(data.get("un") or [])

        index = {}
        for i, it in enumerate(items):
            index[norm(it.get("w", ""))] = i
            for form in (it.get("f") or []):
                index.setdefault(norm(form), i)
        un_seen = {norm(x) for x in un}

        def add_un(word):
            k = norm(word)
            if k and k not in un_seen:
                un_seen.add(k)
                un.append(word)

        for row in rows:
            kind = verdict(row)
            counts[kind] += 1
            if kind == "meta":
                continue
            w = (row.get("word") or "").strip()
            if kind == "un":
                add_un(w)
                continue
            m = (row.get("meaning") or "").strip()
            s = (row.get("source") or "").strip()
            forms = [(row.get("f") or "").strip()] if (row.get("f") or "").strip() else []
            new = {"w": w, "f": forms or [w], "m": m, "s": s}
            if str(row.get("draft", "0")).strip() == "1":
                new["draft"] = 1
            key = norm(w)
            hit = index.get(key)
            if hit is None:
                for form in new["f"]:
                    if norm(form) in index:
                        hit = index[norm(form)]
                        break
            if hit is None:
                index[key] = len(items)
                items.append(new)
                continue
            old = items[hit]
            old_ready = (not old.get("draft")) and bool(old.get("m")) and bool(old.get("s"))
            new_ready = not new.get("draft")
            if new_ready and not old_ready:
                items[hit] = new
                counts["replaced"] += 1
            elif new_ready and old_ready:
                if norm(old.get("m", "")) != norm(m):
                    # Fathy 61313551: the reviewed table wins over the older card that came
                    # out of the automatic dictionary pass; the old card is logged.
                    counts["conflict"] += 1
                    conflicts.append((page, w, old.get("m", ""), m, old.get("s", ""), s))
                    items[hit] = new
                else:
                    counts["kept_ready"] += 1
            else:
                counts["kept_ready"] += 1

        data["items"] = items
        data["un"] = un
        if "rv" not in data:
            data["rv"] = 0
        after["files"] += 1
        ready = sum(1 for x in items if not x.get("draft") and x.get("m") and x.get("s"))
        after["ready"] += ready
        after["draft"] += sum(1 for x in items if x.get("draft"))
        after["un"] += len(un)
        if ready:
            after["pages_with_card"] += 1
        if write:
            json.dump(data, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
            open(path, "a", encoding="utf-8").write("\n")

    print("bundle rows:", sum(counts[k] for k in ("card", "un", "meta")))
    print("rows:", counts)
    print("before:", before)
    print("after: ", after)
    if conflicts:
        repo = os.path.abspath(os.path.join(assets, "..", "..", "..", ".."))
        out = os.path.join(repo, "notes", "gharib_conflicts.tsv")
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with open(out, "w", encoding="utf-8") as fh:
            fh.write("page\tword\told_meaning\tkept_meaning\told_source\tkept_source\n")
            for row in conflicts:
                fh.write("\t".join(x.replace("\t", " ") for x in row) + "\n")
        print("conflicts written:", out, len(conflicts))
    return 0


if __name__ == "__main__":
    sys.exit(main())
