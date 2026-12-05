#!/usr/bin/env python3
"""Remove the Arabic vowel marks (tashkeel) from the shipped page texts, except inside Quran verses.

Fathy 61312665: strip the marks from every page text. The Quran assets stay as they are
(they live in assets/quran, not in assets/text, so they are never touched here).
Fathy 2:02: a Quran verse quoted inside a wird page keeps its marks. A verse is the text
between the ornate brackets U+FD3F ... U+FD3E; the marks inside a matched pair stay.
Fathy 2:07: a lone opening bracket is closed in one of two ways, and nothing is guessed.
  1. the first period after the bracket comes within CLOSE_MAX letters: the verse ends there,
     the bracket goes there and the marks inside come back;
  2. otherwise the verse is found by matching the words against the app's own mushaf
     (assets/quran/quran.txt.gz): bare letters on both sides, word by word, one letter of
     orthographic slack, and the longest run starting at the first word after the bracket.
     A run of CLOSE_WORDS words or more closes the verse there. Anything shorter is left alone.
Every inserted closing bracket is logged as a correction, because it is not in the original.
A closing bracket with no opener is left alone and logged too.

The letter skeleton must not change: U+0654 HAMZA ABOVE and U+0655 HAMZA BELOW are marks
that carry a letter in decomposed text (ا + hamza = أ), so they are kept. Everything else
in the vowel range goes.

Every changed file has its sha256 and chars refreshed in manifest.json and pages2.json,
and manifest._root is recomputed, so the app's own hash checks stay valid.

Usage: python3 tools/strip_tashkeel.py <project_root> [--write] [--report FILE]
                                      [--corrections FILE] [--no-verses]
"""
import argparse
import glob
import gzip
import hashlib
import json
import os
import re
import sys
import unicodedata

KEEP = {0x0654, 0x0655}
RANGES = [(0x0610, 0x061A), (0x064B, 0x0653), (0x0656, 0x065F), (0x0670, 0x0670),
          (0x06D6, 0x06DC), (0x06DF, 0x06E4), (0x06E7, 0x06E8), (0x06EA, 0x06ED)]
VOPEN = "\uFD3F"   # ﴿
VCLOSE = "\uFD3E"  # ﴾
CLOSE_MAX = 60     # letters allowed between an unmatched opener and the period that closes it
CLOSE_WORDS = 15   # words of mushaf match needed to close a verse that has no near period
DROP = {0x0640, 0x06DD, 0x06DE, 0x06E5, 0x06E6, 0x06E9, 0x0621,
        0x08F0, 0x08F1, 0x08F2, 0x0640}
MAP = {0x0623: "\u0627", 0x0625: "\u0627", 0x0622: "\u0627", 0x0671: "\u0627",
       0x0649: "\u064A", 0x0629: "\u0647", 0x0624: "\u0648", 0x0626: "\u064A"}
TRAIL = set(" \t\r\n\u00a0)([]\u00bb\u00ab\u060c,\"\u201d\u201c")


def is_mark(cp):
    if cp in KEEP:
        return False
    return any(lo <= cp <= hi for lo, hi in RANGES)


def bare_char(ch):
    """Bare letter: no marks, no hamza, no tatweel, nothing that is not a letter."""
    cp = ord(ch)
    if cp in DROP or is_mark(cp):
        return ""
    if cp in MAP:
        ch = MAP[cp]
    return ch if unicodedata.category(ch).startswith("L") else ""


def bare_word(w):
    return "".join(bare_char(ch) for ch in w)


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


def letters_between(text, a, b):
    return sum(1 for ch in text[a:b] if not is_mark(ord(ch)) and not ch.isspace())


class Matcher:
    """The app's own mushaf, matched word by word on bare letters."""

    def __init__(self, path):
        self.ok = False
        self.words = []
        self.index = {}
        if not path or not os.path.exists(path):
            return
        raw = gzip.open(path, "rt", encoding="utf-8").read()
        for line in raw.split("\n"):
            parts = line.split("|", 2)
            if len(parts) < 3:
                continue
            for w in parts[2].split():
                nw = bare_word(w)
                if nw:
                    self.words.append(nw)
        for i, w in enumerate(self.words):
            bucket = self.index.setdefault(w, [])
            if len(bucket) < 3000:
                bucket.append(i)
        self.ok = bool(self.words)

    @staticmethod
    def close(a, b):
        if a == b:
            return True
        la, lb = len(a), len(b)
        if abs(la - lb) > 1:
            return False
        if la > lb:
            a, b, la, lb = b, a, lb, la
        i = j = diff = 0
        while i < la and j < lb:
            if a[i] == b[j]:
                i += 1
                j += 1
                continue
            diff += 1
            if diff > 1:
                return False
            if la == lb:
                i += 1
                j += 1
            else:
                j += 1
        return True

    def run(self, query, limit=120):
        """Longest run of mushaf words starting at query[0]. Returns (words, candidate)."""
        query = query[:limit]
        if not query or not self.ok:
            return 0, None
        best = 0
        best_at = None
        for c in self.index.get(query[0], []):
            k = 0
            while k < len(query) and c + k < len(self.words) and self.close(query[k], self.words[c + k]):
                k += 1
            if k > best:
                best = k
                best_at = c
            if best == len(query):
                break
        return best, best_at


def words_from(text, start, limit=6000):
    """(word, start, end) for the tokens after an opener, end trimmed to letters and marks."""
    out = []
    for m in re.finditer(r"\S+", text[start:start + limit]):
        a = start + m.start()
        b = start + m.end()
        while b > a and not (unicodedata.category(text[b - 1]).startswith("L") or is_mark(ord(text[b - 1]))):
            b -= 1
        if b > a:
            out.append((text[a:b], a, b))
    return out


def analyse(text, protect_verses=True, matcher=None):
    spans = verse_spans(text) if protect_verses else []
    opened = {a for a, _ in spans}
    repairs = []   # (start, insert_at, kind, letters_to_period, quran_words)
    logs = []      # (kind, offset, letters_to_period, quran_words)
    if protect_verses:
        for a, ch in enumerate(text):
            if ch != VOPEN or a in opened:
                continue
            d = text.find(".", a + 1)
            letters = letters_between(text, a + 1, d) if d > 0 else -1
            if 0 < letters <= CLOSE_MAX:
                q = d
                moved = True
                while moved and q > a + 1:
                    moved = False
                    while q > a + 1 and text[q - 1] in TRAIL:
                        q -= 1
                        moved = True
                repairs.append((a, q, "added_close_period", letters, -1))
                continue
            k = 0
            if matcher is not None:
                ws = words_from(text, a + 1)
                qw = [bare_word(w) for w, _, _ in ws]
                k, at = matcher.run(qw)
                # the verse ends at the last word that matched letter for letter: a fuzzy
                # match at the tail is how prose gets pulled into a verse.
                exact = 0
                if k:
                    for j in range(k):
                        if qw[j] == matcher.words[at + j]:
                            exact = j + 1
                if exact >= CLOSE_WORDS:
                    repairs.append((a, ws[exact - 1][2], "added_close_quran", letters, exact))
                    continue
                k = exact
            logs.append(("open_without_close", a, letters, k))
    keep = spans + [(a, b) for a, b, _, _, _ in repairs]
    mask = bytearray(len(text))
    for a, b in keep:
        for k in range(a, b):
            mask[k] = 1
    inserts = {q for _, q, _, _, _ in repairs}
    out = []
    removed = {}
    kept = 0
    for i, ch in enumerate(text):
        if i in inserts:
            out.append(VCLOSE)
        if is_mark(ord(ch)):
            if mask[i]:
                kept += 1
                out.append(ch)
            else:
                removed[ch] = removed.get(ch, 0) + 1
        else:
            out.append(ch)
    for pos, ch in enumerate(text):
        if ch == VCLOSE and not any(b - 1 == pos for _, b in keep):
            logs.append(("close_without_open", pos, -1, -1))
    return "".join(out), removed, kept, keep, repairs, logs


def strip(text, protect_verses=True):
    out, removed, kept, keep, repairs, logs = analyse(text, protect_verses)
    return out, removed, kept, keep


def sha(data):
    return hashlib.sha256(data).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("root")
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--report", default="")
    ap.add_argument("--corrections", default="")
    ap.add_argument("--no-verses", action="store_true", help="strip inside the verses too")
    a = ap.parse_args()
    protect = not a.no_verses
    assets = os.path.join(a.root, "app/src/main/assets")
    files = sorted(glob.glob(os.path.join(assets, "text/*/*.txt")))
    if not files:
        print("no text files under", assets)
        return 2
    matcher = Matcher(os.path.join(assets, "quran/quran.txt.gz")) if protect else None
    if protect and not (matcher and matcher.ok):
        print("no mushaf under assets/quran: the verse brackets cannot be matched")
        return 3
    print(f"mushaf words={len(matcher.words)}")

    rows = []
    corrections = []
    total_marks = 0
    total_kept = 0
    marks_by_char = {}
    changed = 0
    bad = []
    pages_with_verses = 0
    pairs = 0
    added = 0
    for path in files:
        raw = open(path, "rb").read()
        text = raw.decode("utf-8")
        new, removed, kept, keep, repairs, logs = analyse(text, protect, matcher)
        n = sum(removed.values())
        rel = os.path.relpath(path, assets).replace(os.sep, "/")
        skel_before = strip(text, False)[0].replace(VCLOSE, "")
        skel_after = strip(new, False)[0].replace(VCLOSE, "")
        ok = (skel_before == skel_after) and (len(text) - len(new) == n - len(repairs))
        if not ok:
            bad.append((rel, len(text), len(new), n, len(repairs)))
        no = text.count(VOPEN)
        nc = text.count(VCLOSE)
        if no or nc:
            pages_with_verses += 1
        pairs += len(verse_spans(text))
        added += len(repairs)
        for _start, q, kind, letters, k in repairs:
            note = ("the first period after the open bracket is %d letters away" % letters
                    if kind == "added_close_period"
                    else "matched %d words of the mushaf after the open bracket" % k)
            corrections.append((rel, kind, q, text.count("\n", 0, q) + 1, letters, k,
                                "closing bracket is not in the original; " + note))
        for kind, pos, letters, k in logs:
            if kind == "open_without_close":
                note = ("left as it is; the first period is %s letters away and the mushaf match is %d words"
                        % ("nowhere" if letters < 0 else str(letters), k))
            else:
                note = "left as it is; a closing bracket with no opening bracket"
            corrections.append((rel, kind, pos, text.count("\n", 0, pos) + 1, letters, k, note))
        if n:
            changed += 1
            total_marks += n
            for ch, c in removed.items():
                marks_by_char[ch] = marks_by_char.get(ch, 0) + c
        total_kept += kept
        rows.append((rel, n, kept, len(verse_spans(text)), len(repairs), len(text), len(new)))
        if a.write and (n or kept or repairs):
            open(path, "wb").write(new.encode("utf-8"))

    for rel in ("text/bnng/s0.txt", "text/faedh/s0.txt", "text/tabak/s0.txt"):
        if os.path.exists(os.path.join(assets, rel)):
            corrections.append((rel, "quran_text_no_brackets", -1, -1, -1, -1,
                                "left as it is; quran wording with no brackets at all"))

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
          f"verse_pairs={pairs} brackets_added={added} "
          f"skeleton_identical={'yes' if not bad else 'NO'}")
    for ch, c in sorted(marks_by_char.items(), key=lambda x: -x[1]):
        print(f"  U+{ord(ch):04X} {unicodedata.name(ch, '?'):40} {c}")
    if corrections:
        kinds = {}
        for c in corrections:
            kinds[c[1]] = kinds.get(c[1], 0) + 1
        print("corrections:", kinds)
    if bad:
        print("SKELETON MISMATCH:", bad[:10])
        return 1
    if a.report:
        with open(a.report, "w", encoding="utf-8") as fh:
            fh.write("file\tmarks_removed\tmarks_kept_in_verses\tverse_pairs\tbrackets_added\tchars_before\tchars_after\n")
            for r in rows:
                fh.write("\t".join(str(x) for x in r) + "\n")
        print("report:", a.report)
    if corrections:
        cpath = a.corrections or (os.path.join(a.root, "notes/corrections.tsv") if a.write else "")
        if cpath:
            d = os.path.dirname(cpath)
            if d:
                os.makedirs(d, exist_ok=True)
            with open(cpath, "w", encoding="utf-8") as fh:
                fh.write("file\tkind\toffset\tline\tletters_to_period\tquran_words\tnote\n")
                for c in corrections:
                    fh.write("\t".join(str(x) for x in c) + "\n")
            print("corrections:", cpath)
    top = sorted(rows, key=lambda r: -r[1])[:5]
    print("top files:", [(r[0], r[1]) for r in top])
    return 0


if __name__ == "__main__":
    sys.exit(main())
