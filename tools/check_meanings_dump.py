#!/usr/bin/env python3
"""Check a PageActivity uiautomator dump against a gharib json file.

Prints the counts and exits 1 when a check fails, so the workflow can fail the run.
Checks: is the "معاني الكلمات" title on screen, how many of the page's card words are
visible, and (optionally) how many draft words are visible.
"""
import argparse
import json
import sys

TITLE = "معاني الكلمات"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--xml", required=True)
    ap.add_argument("--gharib", required=True)
    ap.add_argument("--label", default="")
    ap.add_argument("--expect-title", choices=["yes", "no"], required=True)
    ap.add_argument("--title-or-card", action="store_true",
                    help="the block counts as shown when a card with its source line is on screen "
                         "even if the heading has scrolled off the top")
    ap.add_argument("--min-any", type=float, default=0.0, help="share of all card words that must be visible")
    ap.add_argument("--min-nondraft", type=float, default=0.0, help="share of reviewed words that must be visible")
    ap.add_argument("--max-draft", type=int, default=-1, help="draft words allowed to be visible (-1 = no check)")
    a = ap.parse_args()

    try:
        xml = open(a.xml, encoding="utf-8", errors="replace").read()
    except OSError as e:
        print(f"{a.label}: cannot read {a.xml}: {e}")
        return 1
    if len(xml) < 200:
        print(f"{a.label}: dump is empty ({len(xml)} bytes)")
        return 1

    g = json.load(open(a.gharib, encoding="utf-8"))
    items = g.get("items") or []
    words = [x.get("w", "") for x in items if x.get("w")]
    nondraft = [x.get("w", "") for x in items if not x.get("draft") and x.get("w")]
    draft = [x.get("w", "") for x in items if x.get("draft") and x.get("w")]

    has_title = TITLE in xml
    has_card = "\u0627\u0644\u0645\u0635\u062f\u0631:" in xml  # «المصدر:» only comes from a card
    if a.title_or_card:
        has_title = has_title or has_card
    seen = [w for w in words if w in xml]
    seen_nd = [w for w in nondraft if w in xml]
    seen_dr = [w for w in draft if w in xml]
    share_any = (len(seen) / len(words)) if words else 0.0
    share_nd = (len(seen_nd) / len(nondraft)) if nondraft else 0.0

    print(f"{a.label}: title={'yes' if has_title else 'no'} card={'yes' if has_card else 'no'} visible={len(seen)}/{len(words)} ({share_any:.0%}) "
          f"reviewed_visible={len(seen_nd)}/{len(nondraft)} draft_visible={len(seen_dr)}/{len(draft)}")

    bad = 0
    if a.expect_title == "yes" and not has_title:
        print(f"{a.label}: FAIL the meanings title is missing")
        bad = 1
    if a.expect_title == "no" and has_title:
        print(f"{a.label}: FAIL the meanings block is showing but should be hidden")
        bad = 1
    if a.max_draft >= 0 and len(seen_dr) > a.max_draft:
        print(f"{a.label}: FAIL {len(seen_dr)} draft cards are visible: {seen_dr[:5]}")
        bad = 1
    if words and share_any < a.min_any:
        print(f"{a.label}: FAIL only {share_any:.0%} of the card words are visible")
        bad = 1
    if nondraft and share_nd < a.min_nondraft:
        print(f"{a.label}: FAIL only {share_nd:.0%} of the reviewed words are visible")
        bad = 1
    return bad


if __name__ == "__main__":
    sys.exit(main())
