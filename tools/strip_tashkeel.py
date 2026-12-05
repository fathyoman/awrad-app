#!/usr/bin/env python3
"""Remove the Arabic vowel marks (tashkeel) from the shipped page texts.

Fathy 61312665: strip the marks from every page text; the Quran assets stay as they are
(they live in assets/quran, not in assets/text, so they are never touched here).

The letter skeleton must not change: U+0654 HAMZA ABOVE and U+0655 HAMZA BELOW are marks
that carry a letter in decomposed text (ا + hamza = أ), so they are kept. Everything else
in the vowel range goes.

Every changed file has its sha256 and chars refreshed in manifest.json and pages2.json,
and manifest._root is recomputed, so the app's own hash checks stay valid.

Usage: python3 tools/strip_tashkeel.py <project_root> [--write] [--report FILE]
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


def is_mark(cp):
    if cp in KEEP:
        return False
    return any(lo <= cp <= hi for lo, hi in RANGES)


def strip(text):
    out = []
    removed = {}
    for ch in text:
        if is_mark(ord(ch)):
            removed[ch] = removed.get(ch, 0) + 1
        else:
            out.append(ch)
    return "".join(out), removed


def sha(data):
    return hashlib.sha256(data).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    a = ap.parse_args()
    assets = os.path.join(a.root, "app/src/main/assets")
    files = sorted(glob.glob(os.path.join(assets, "text/*/*.txt")))
    if not files:
        print("no text files under", assets)
        return 2

    rows = []
    total_marks = 0
    marks_by_char = {}
    changed = 0
    bad = []
    for path in files:
        raw = open(path, "rb").read()
        text = raw.decode("utf-8")
        new, removed = strip(text)
        n = sum(removed.values())
        rel = os.path.relpath(path, assets).replace(os.sep, "/")
        # a token that is nothing but marks is noise, not a word: it disappears with the marks.
        # every real word must survive, in order, and lose nothing but its marks.
        real_before = [strip(w)[0] for w in text.split() if any(not is_mark(ord(c)) for c in w)]
        real_after = new.split()
        words_before = len(real_before)
        words_after = len(real_after)
        mark_only = len(text.split()) - words_before
        ok = (real_before == real_after) and (len(text) - len(new) == n)
        if not ok:
            bad.append((rel, words_before, words_after, len(text), len(new), n, mark_only))
        if n:
            changed += 1
            total_marks += n
            for ch, c in removed.items():
                marks_by_char[ch] = marks_by_char.get(ch, 0) + c
        rows.append((rel, n, words_before, words_after, mark_only, len(text), len(new)))
        if a.write and n:
            open(path, "wb").write(new.encode("utf-8"))

    # refresh the hashes in the shipped json files
    touched = {r[0]: r for r in rows if r[1]}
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
          f"words_identical={'yes' if not bad else 'NO'} mark_only_tokens={sum(r[4] for r in rows)}")
    for ch, c in sorted(marks_by_char.items(), key=lambda x: -x[1]):
        print(f"  U+{ord(ch):04X} {unicodedata.name(ch, '?'):40} {c}")
    if bad:
        print("WORD/CHAR MISMATCH:", bad[:10])
        return 1
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("file\tmarks_removed\twords\twords_after\tmark_only_tokens\tchars_before\tchars_after\n")
            for r in rows:
                fh.write("\t".join(str(x) for x in r) + "\n")
        print("report:", a.report)
    top = sorted(rows, key=lambda r: -r[1])[:5]
    print("top files:", [(r[0], r[1]) for r in top])
    return 0


if __name__ == "__main__":
    sys.exit(main())
