#!/usr/bin/env python3
"""Titles Main approved (09:23) for four pages whose first line is a verse or a fragment.
Written into assets/titles.json -> pages at build time (the file comes from the asset pack)."""
import json, sys
T = {
    "gggg": "أحكام الطهارة والاستنجاء",
    "shrat": "شروط الصلاة ومواقيتها",
    "slah": "صفة الصلاة",
    "softa": "الحاجة إلى الشيخ المرشد",
}
p = (sys.argv[1] if len(sys.argv) > 1 else ".") + "/app/src/main/assets/titles.json"
d = json.load(open(p, encoding="utf-8"))
pages = d.setdefault("pages", {})
for k, v in T.items():
    assert not pages.get(k), "page %s already has a title: %s" % (k, pages.get(k))
    pages[k] = v
json.dump(d, open(p, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("titles added:", len(T), "pages titled now:", len(pages))
