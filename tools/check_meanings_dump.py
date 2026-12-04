#!/usr/bin/env python3
"""Check a PageActivity uiautomator dump against a gharib json file.

Prints the counts and exits 1 when a check fails, so the workflow can fail the run.
Checks: is the "معاني الكلمات" title in the dump, how many reviewed (non-draft) card
words are visible, and how many draft words leaked into a reader's screen.
"""
import argparse, json, sys

TITLE = "معاني الكلمات"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--xml", required=True)
    ap.add_argument("--gharib", required=True)
    ap.add_argument("--label", default="")
    ap.add_argument("--expect-title", choices=["yes", "no"], required=True)
    ap.add_argument("--min-nondraft", type=float, default=0.0, help="share of reviewed words that must be visible")
    ap.add_argument("--max-draft", type=int, default=0, help="draft words allowed to be visible")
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
    nondraft = [x.get("w", "") for x in items if not x.get("draft")]
    draft = [x.get("w", "") for x in items if x.get("draft")]

    has_title = TITLE in xml
    seen_nd = [w for w in nondraft if w and w in xml]
    seen_dr = [w for w in draft if w and w in xml]
    share = (len(seen_nd) / len(nondraft)) if nondraft else 0.0

    print(f"{a.label}: title={'yes' if has_title else 'no'} "
          f"reviewed_visible={len(seen_nd)}/{len(nondraft)} ({share:.0%}) "
          f"draft_visible={len(seen_dr)}/{len(draft)}")

    bad = 0
    if a.expect_title == "yes" and not has_title:
        print(f"{a.label}: FAIL the meanings title is missing")
        bad = 1
    if a.expect_title == "no" and has_title:
        print(f"{a.label}: FAIL the meanings block is showing but should be hidden")
        bad = 1
    if len(seen_dr) > a.max_draft:
        print(f"{a.label}: FAIL {len(seen_dr)} draft cards are visible: {seen_dr[:5]}")
        bad = 1
    if nondraft and share < a.min_nondraft:
        print(f"{a.label}: FAIL only {share:.0%} of the reviewed words are visible")
        bad = 1
    return bad


if __name__ == "__main__":
    sys.exit(main())
