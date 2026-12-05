#!/usr/bin/env python3
"""Remove the Arabic vowel marks (tashkeel) from the shipped page texts, except inside Quran verses.

Fathy 61312665: strip the marks from every page text. The Quran assets stay as they are
(they live in assets/quran, not in assets/text, so they are never touched here).
Fathy 2:02 (via Main): a Quran verse quoted inside a wird page keeps its marks. A verse is
the text between the ornate brackets U+FD3F ... U+FD3E; the marks inside a matched pair stay,
everything outside loses them. A bracket with no partner is not guessed: it is counted and
reported, and its marks come off with the rest of the page.

The letter skeleton must not change: U+0654 HAMZA ABOVE and U+0655 HAMZA BELOW are marks
that carry a letter in decomposed text (ا + hamza = أ), so they are kept. Everything else
in the vowel range goes.

Every changed file has its sha256 and chars refreshed in manifest.json and pages2.json,
and manifest._root is recomputed, so the app's own hash checks stay valid.

Usage: python3 tools/strip_tashkeel.py <project_root> [--write] [--report FILE] [--no-verses]
"""
import argparse
import glob
import hashlib
import json
import os
import sys
import unicodedata

KEEP = {0x0654, 0x0655}
RANGES = [(0x0610, 0x061A), (0x064B, 0x0653), (0x0656, 0x065F), (0x0670, 0x0670),
          (0x06D6, 0x06DC), (0x06DF, 0x06E4), (0x06E7, 0x06E8), (0x06EA, 0x06ED)]
VOPEN = "\uFD3F"   # ﴿
VCLOSE = "\uFD3E"  # ﴾


def is_mark(cp):
    if cp in KEEP:
        return False
    return any(lo <= cp <= hi for lo, hi in RANGES)


def verse_spans(text):
    """Matched pairs only: an opener takes the next closer after it."""
    spans = []
    i = 0
    while True:
        a = text.find(VOPEN, i)
        if a < 0:
            break
        b = text.find(VCLOSE, a + 1)
        if b < 0:
            break
        spans.append((a, b + 1))
        i = b + 1
    return spans


def strip(text, protect_verses=True):
    spans = verse_spans(text) if protect_verses else []
    mask = bytearray(len(text))
    for a, b in spans:
        for k in range(a, b):
            mask[k] = 1
    out = []
    removed = {}
    kept = 0
    for i, ch in enumerate(text):
        if is_mark(ord(ch)):
            if mask[i]:
                kept += 1
                out.append(ch)
            else:
                removed[ch] = removed.get(ch, 0) + 1
        else:
            out.append(ch)
    return "".join(out), removed, kept, spans


def sha(data):
    return hashlib.sha256(data).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    ap.add_argument("--no-verses", action="store_true", help="strip inside the verses too")
    a = ap.parse_args()
    protect = not a.no_verses
    assets = os.path.join(a.root, "app/src/main/assets")
    files = sorted(glob.glob(os.path.join(assets, "text/*/*.txt")))
    if not files:
        print("no text files under", assets)
        return 2

    rows = []
    total_marks = 0
    total_kept = 0
    marks_by_char = {}
    changed = 0
    bad = []
    pages_with_verses = 0
    verses = 0
    unmatched = []
    for path in files:
        raw = open(path, "rb").read()
        text = raw.decode("utf-8")
        new, removed, kept, spans = strip(text, protect)
        n = sum(removed.values())
        rel = os.path.relpath(path, assets).replace(os.sep, "/")
        # the letter skeleton must be untouched: strip the marks from both sides and compare.
        skel_before = strip(text, False)[0]
        skel_after = strip(new, False)[0]
        ok = (skel_before == skel_after) and (len(text) - len(new) == n)
        if not ok:
            bad.append((rel, len(text), len(new), n))
        no = text.count(VOPEN)
        nc = text.count(VCLOSE)
        if no or nc:
            pages_with_verses += 1
        verses += len(spans)
        if no != len(spans) or nc != len(spans):
            unmatched.append((rel, no, nc, len(spans)))
        if n:
            changed += 1
            total_marks += n
            for ch, c in removed.items():
                marks_by_char[ch] = marks_by_char.get(ch, 0) + c
        total_kept += kept
        rows.append((rel, n, kept, len(spans), no - len(spans), nc - len(spans), len(text), len(new)))
        if a.write and (n or kept):
            open(path, "wb").write(new.encode("utf-8"))

    # refresh the hashes in the shipped json files
    touched = {r[0]: r for r in rows if r[1] or r[2]}
    for name in ("manifest.json", "pages2.json", "pages.json"):
        jp = os.path.join(assets, name)
        if not os.path.exists(jp) or not touched:
            continue
        data = json.load(open(jp, encoding="utf-8"))

        def fix_entry(entry):
            f = entry.get("file")
            if f in touched:
                b = open(os.path.join(assets, f), "rb").read()
                entry["sha256"] = sha(b)
                entry["chars"] = len(b.decode("utf-8"))

        if name == "manifest.json":
            for k, v in data.items():
                if k.startswith("_"):
                    continue
                for entry in v:
                    fix_entry(entry)
            lines = []
            for k, v in data.items():
                if k.startswith("_"):
                    continue
                for entry in v:
                    lines.append(f"{entry['file']}  {entry['sha256']}")
            data["_root"] = sha(("\n".join(sorted(lines)) + "\n").encode())
        else:
            for pid, page in (data.get("pages") or {}).items():
                for entry in (page.get("texts") or []):
                    fix_entry(entry)
        if a.write:
            json.dump(data, open(jp, "w", encoding="utf-8"), ensure_ascii=False, indent=1)

    print(f"files={len(files)} changed={changed} marks_removed={total_marks} "
          f"marks_kept_in_verses={total_kept} pages_with_verses={pages_with_verses} "
          f"verse_pairs={verses} pages_with_unmatched_brackets={len(unmatched)} "
          f"skeleton_identical={'yes' if not bad else 'NO'}")
    for ch, c in sorted(marks_by_char.items(), key=lambda x: -x[1]):
        print(f"  U+{ord(ch):04X} {unicodedata.name(ch, '?'):40} {c}")
    if unmatched:
        print("unmatched brackets (page, open, close, pairs):")
        for r in unmatched:
            print("  ", r)
    if bad:
        print("SKELETON MISMATCH:", bad[:10])
        return 1
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("file\tmarks_removed\tmarks_kept_in_verses\tverse_pairs\topen_unmatched\tclose_unmatched\tchars_before\tchars_after\n")
            for r in rows:
                fh.write("\t".join(str(x) for x in r) + "\n")
        print("report:", a.report)
    top = sorted(rows, key=lambda r: -r[1])[:5]
    print("top files:", [(r[0], r[1]) for r in top])
    return 0


if __name__ == "__main__":
    sys.exit(main())
