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


# --- book pages (proof branch only): merge bookpages/pages.json into the app assets ---
import os as _os
import shutil as _shutil
import hashlib as _hashlib

_root = sys.argv[1] if len(sys.argv) > 1 else "."
_bp = _os.path.join(_root, "bookpages", "pages.json")
if _os.path.exists(_bp):
    _pages = json.load(open(_bp, encoding="utf-8"))
    _p2p = _os.path.join(_root, "app/src/main/assets/pages2.json")
    _p2 = json.load(open(_p2p, encoding="utf-8"))
    _n = 0
    for _pid, _pg in _pages.items():
        _rel = "text/%s/s0.txt" % _pid
        _dst = _os.path.join(_root, "app/src/main/assets", _rel)
        _os.makedirs(_os.path.dirname(_dst), exist_ok=True)
        _shutil.copyfile(_os.path.join(_root, "bookpages", "text", _pid + ".txt"), _dst)
        _raw = open(_dst, "rb").read()
        _pg["texts"][0]["file"] = _rel
        _pg["texts"][0]["sha256"] = _hashlib.sha256(_raw).hexdigest()
        _pg["texts"][0]["chars"] = len(_raw.decode("utf-8"))
        _p2["pages"][_pid] = _pg
        _n += 1
    # Pages the Manhaj merge folded into a named topic page: the topic page now carries their
    # text verbatim, so the standalone page goes away instead of shipping the same text twice.
    # The text stays reachable from the topic row.
    _absorbed = ["mn09", "mn12", "mn13", "mn26", "mn27", "mn28"]
    _dropped = [_pid for _pid in _absorbed if _p2["pages"].pop(_pid, None) is not None]
    for _pid in _absorbed:
        _shutil.rmtree(_os.path.join(_root, "app/src/main/assets/text", _pid), ignore_errors=True)
    print("absorbed pages dropped:", len(_dropped), _dropped)
    _absorbed_ids = list(_absorbed)

    json.dump(_p2, open(_p2p, "w", encoding="utf-8"), ensure_ascii=False)
    print("book pages injected:", _n, "pages now", len(_p2["pages"]))


# --- book pages: a title strip for every page (Fathy 06-12: صفحات الكتب مفيهاش شريط عنوان) ---
_bp2 = _os.path.join(_root, "bookpages", "pages.json")
if _os.path.exists(_bp2):
    _tpath = _os.path.join(_root, "app/src/main/assets/titles.json")
    _tj = json.load(open(_tpath, encoding="utf-8"))
    _bar = _tj.setdefault("bar", {})
    _meta = json.load(open(_os.path.join(_root, "bookpages", "meta.json"), encoding="utf-8"))
    for _pid, _m in _meta.items():
        _bar[_pid] = _m["bar"]
    # a page the merge absorbed must not keep a title entry either
    for _pid in _absorbed_ids:
        _bar.pop(_pid, None)
        _tj.get("pages", {}).pop(_pid, None)
    json.dump(_tj, open(_tpath, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("bar titles:", len(_meta))
    _cl = _os.path.join(_root, "app/src/main/assets/changelog.txt")
    _line = "1.424: شريط عنوان لكل صفحة من صفحات الكتب الثلاثة (المنهاج والمنوال)"
    _txt = open(_cl, encoding="utf-8").read() if _os.path.exists(_cl) else ""
    if _line not in _txt:
        open(_cl, "a", encoding="utf-8").write(("\n" if _txt and not _txt.endswith("\n") else "") + _line + "\n")
        print("changelog: added")
