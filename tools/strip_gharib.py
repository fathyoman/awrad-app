#!/usr/bin/env python3
"""Remove the Arabic vowel marks (tashkeel) from the meanings shipped in assets/gharib.

Fathy's rule: zero tashkeel everywhere except the Quran pages. The page texts are handled by
tools/strip_tashkeel.py; the meanings block draws straight from assets/gharib/*.json, so the
same rule has to be applied here or the cards still show marks.

What is stripped: the meaning ("m"), the headword ("w"), the search forms ("f"), the
"unconfirmed words" list ("un"), the source line ("s"), the url and the per-card note ("u").
The page text ships without marks, so a search form that kept its marks would never match it.
Main 07:00: the source line is drawn on the card in front of the user, so it follows the same
rule as the meaning.
Fathy: «قهار» without the marks is fine, and the rule is zero tashkeel everywhere except the
Quran pages, with no exception. The search forms ("f"),
the source ("s"), the url and the draft flag are left as the researcher sent them.

Marks inside a quoted Quran verse (between the ornate brackets U+FD3F ... U+FD3E) stay, the
same rule the page texts follow. U+0654 HAMZA ABOVE and U+0655 HAMZA BELOW are kept because in
decomposed text they carry the letter (ا + hamza = أ).

Usage: python3 tools/strip_gharib.py <project_root> [--write] [--report FILE]
"""
import argparse
import glob
import json
import os

KEEP = {0x0654, 0x0655}
RANGES = [(0x0610, 0x061A), (0x064B, 0x0653), (0x0656, 0x065F), (0x0670, 0x0670),
          (0x06D6, 0x06DC), (0x06DF, 0x06E4), (0x06E7, 0x06E8), (0x06EA, 0x06ED)]
VOPEN = "\uFD3F"
VCLOSE = "\uFD3E"


def is_mark(cp):
    if cp in KEEP:
        return False
    return any(lo <= cp <= hi for lo, hi in RANGES)


def strip(text):
    """Strip the marks outside every matched pair of ornate brackets. Returns (new, removed)."""
    out = []
    inside = False
    removed = 0
    for ch in text:
        if ch == VOPEN:
            inside = True
        elif ch == VCLOSE:
            inside = False
        elif not inside and is_mark(ord(ch)):
            removed += 1
            continue
        out.append(ch)
    return "".join(out), removed


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report")
    a = ap.parse_args()
    files = sorted(glob.glob(os.path.join(a.root, "app/src/main/assets/gharib/*.json")))
    files = [f for f in files if not f.endswith("index.json")]
    rows = []
    cards = changed_cards = marks = 0
    for f in files:
        d = json.load(open(f, encoding="utf-8"))
        dirty = False
        for it in d.get("items") or []:
            cards += 1
            hit = 0
            for field in ("m", "w", "s", "url", "u"):
                v = it.get(field)
                if not v:
                    continue
                new, n = strip(v)
                if n:
                    hit += n
                    if a.write:
                        it[field] = new
                        dirty = True
            forms = it.get("f")
            if isinstance(forms, list):
                for k, v in enumerate(forms):
                    if not isinstance(v, str):
                        continue
                    new, n = strip(v)
                    if n:
                        hit += n
                        if a.write:
                            forms[k] = new
                            dirty = True
            if hit:
                marks += hit
                changed_cards += 1
                rows.append((os.path.basename(f)[:-5], it.get("w", ""), hit))
        un = d.get("un")
        if isinstance(un, list):
            for k, u in enumerate(un):
                if not isinstance(u, str):
                    continue
                new_u, n = strip(u)
                if n:
                    marks += n
                    rows.append((os.path.basename(f)[:-5], "un", n))
                    if a.write:
                        un[k] = new_u
                        dirty = True
        if dirty:
            with open(f, "w", encoding="utf-8") as fh:
                json.dump(d, fh, ensure_ascii=False, indent=1)
                fh.write("\n")
    print("files=%d cards=%d cards_with_marks=%d marks_removed=%d written=%s"
          % (len(files), cards, changed_cards, marks, a.write))
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("page\tword\tmarks_removed\n")
            for r in rows:
                fh.write("%s\t%s\t%d\n" % r)


if __name__ == "__main__":
    main()
