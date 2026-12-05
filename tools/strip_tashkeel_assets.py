#!/usr/bin/env python3
"""Remove the Arabic vowel marks from the shipped asset files that are not page texts.

Fathy's rule is zero tashkeel everywhere except the Quran pages, and the same rule the page
texts (tools/strip_tashkeel.py) and the meanings (tools/strip_gharib.py) already follow: a
quote between the ornate brackets U+FD3F ... U+FD3E keeps its marks. U+0654 HAMZA ABOVE and
U+0655 HAMZA BELOW stay, because in decomposed text they carry the letter.

The files here are extracted at build time from the asset zips, so this runs after the assets
step and before build.sh. build.sh rewrites assets/integrity.json from the shipped bytes, so
the app's own hash check stays valid. The Quran (assets/quran) and the proofreader corpora
(assets/tools) are never touched.

Usage: python3 tools/strip_tashkeel_assets.py <project_root> [--write] [--report FILE]
                                              [--with-json-texts]
"""
import argparse
import glob
import os

KEEP = {0x0654, 0x0655}
RANGES = [(0x0610, 0x061A), (0x064B, 0x0653), (0x0656, 0x065F), (0x0670, 0x0670),
          (0x06D6, 0x06DC), (0x06DF, 0x06E4), (0x06E7, 0x06E8), (0x06EA, 0x06ED)]
VOPEN = "\uFD3F"
VCLOSE = "\uFD3E"

# what the shadow team measured on 1.419, in the order they listed it
TARGETS = [
    "awliya",
    "sufi",
    "maqamat",
    "relics",
    "books_catalog.json",
    "library",
    "titles.json",
    "text/absence_notice.txt",
]
# text/ holds the page texts, and strip_tashkeel.py already walks text/*/*.txt; these two are
# .json, so that glob never reaches them (4,924 and 281 marks in the shipped 1.419 apk).
JSON_TEXTS = ["text/irshad/irshad.json", "text/jihad/additions.json"]

SKIP_EXT = {".webp", ".png", ".jpg", ".jpeg", ".gif", ".woff", ".woff2", ".ttf", ".otf",
            ".gz", ".zip", ".mp3", ".m4a", ".ogg", ".pdf"}


def is_mark(cp):
    if cp in KEEP:
        return False
    return any(lo <= cp <= hi for lo, hi in RANGES)


def strip(text):
    """Strip the marks outside every pair of ornate brackets. Returns (new, removed, kept)."""
    out = []
    inside = False
    removed = 0
    kept = 0
    for ch in text:
        if ch == VOPEN:
            inside = True
            out.append(ch)
        elif ch == VCLOSE:
            inside = False
            out.append(ch)
        elif is_mark(ord(ch)):
            if inside:
                kept += 1
                out.append(ch)
            else:
                removed += 1
        else:
            out.append(ch)
    return "".join(out), removed, kept


def files_for(assets, target):
    path = os.path.join(assets, target)
    if os.path.isfile(path):
        return [path]
    if os.path.isdir(path):
        out = []
        for f in sorted(glob.glob(os.path.join(path, "**", "*"), recursive=True)):
            if os.path.isfile(f) and os.path.splitext(f)[1].lower() not in SKIP_EXT:
                out.append(f)
        return out
    return []


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    ap.add_argument("--with-json-texts", action="store_true",
                    help="also strip text/irshad/irshad.json and text/jihad/additions.json")
    a = ap.parse_args()
    assets = os.path.join(a.root, "app/src/main/assets")
    targets = list(TARGETS) + (JSON_TEXTS if a.with_json_texts else [])
    rows = []
    tot_rm = tot_kept = 0
    for t in targets:
        files = files_for(assets, t)
        if not files:
            print("missing:", t)
            continue
        tr = tk = 0
        for f in files:
            raw = open(f, "rb").read()
            try:
                text = raw.decode("utf-8")
            except UnicodeDecodeError:
                continue
            new, removed, kept = strip(text)
            if removed:
                if a.write:
                    open(f, "wb").write(new.encode("utf-8"))
                rows.append((os.path.relpath(f, assets).replace(os.sep, "/"), removed + kept, kept, removed))
            tr += removed
            tk += kept
        tot_rm += tr
        tot_kept += tk
        print(f"{t}: removed={tr} kept_in_verses={tk} files={len(files)}")
    print(f"total removed={tot_rm} kept_in_verses={tot_kept} files_changed={len(rows)}")
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("file\tmarks_before\tmarks_after\tremoved\n")
            for r in rows:
                fh.write("%s\t%d\t%d\t%d\n" % r)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
