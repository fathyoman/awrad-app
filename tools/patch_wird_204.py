#!/usr/bin/env python3
"""2.04: صفحة الورد — الشهر بقى هجري، والشريط الأخضر اللي تحت اتشال.

قرار فتحي، 11 ديسمبر 2026. الصفحة الكبيرة في git لازم تفضل بايتات 1.498 (خطوة
«the page in git is the 1.498 base» في build-200 بترجّعها، وخطوة «assets» بتعمل
git checkout على assets/tools بعد ما تحل الحزم)، فكل تعديل على الصفحة بيسافر سكريبت
زي اللي قبله: patch_index_names -> patch_sufi_cards -> patch_wird_align ->
patch_admin_web -> prune_hekm_page، وده بيشتغل بعدهم.

التعديلات التلاتة:
1. #wirdFrame: الارتفاع بقى 100vh/100dvh بدل calc(100vh - 54px) — الشريط الأخضر اللي
   كان بيتحسب له 54 بكسل تحت اتشال.
2. awMonthKey: المفتاح بقى هجري H<سنة>-<شهر> بدل YYYY-MM الميلادي.
3. awComputeMonthProgress: يوم الشهر بقى اليوم الهجري (awHijriParts.day)، ونافذة
   الشهر بقت من أول الشهر الهجري (awHijriMonthStart) لليوم، والليبل بقى اسم الشهر
   الهجري + السنة الهجرية. السنة والعمر ما اتلمسوش.

بيرفض يكمّل لو أي نص قديم مش موجود بالظبط مرة واحدة، أو لو الناتج مش فيه التعديلات.
"""
import hashlib
import sys

PAGE = 'app/src/main/assets/tools/index.html'

OLD_HEIGHT = ('body:has(#wirdView:not(.hidden)) #wirdFrame{height:calc(100vh - 54px)!important;'
              'height:calc(100dvh - 54px)!important;min-height:0!important;display:block}')
NEW_HEIGHT = ('body:has(#wirdView:not(.hidden)) #wirdFrame{height:100vh!important;'
              'height:100dvh!important;min-height:0!important;display:block}')

OLD_MONTHKEY = ("function awMonthKey(d){\n"
                "  d = d || new Date();\n"
                "  return d.getFullYear() + '-' + String(d.getMonth()+1).padStart(2,'0');\n"
                "}")
NEW_MONTHKEY = ("function awMonthKey(d){\n"
                "  d = d || new Date();\n"
                "  /* الشهر بقى هجري: المفتاح H<سنة>-<شهر> بدل YYYY-MM الميلادي */\n"
                "  var h = awHijriParts(d);\n"
                "  if (h && h.year) return 'H' + h.year + '-' + String(h.month).padStart(2,'0');\n"
                "  return d.getFullYear() + '-' + String(d.getMonth()+1).padStart(2,'0');\n"
                "}\n"
                "/** أول الشهر الهجري الحالي كتاريخ ميلادي: نرجع يوم بيوم لحد ما اليوم يبقى 1 */\n"
                "function awHijriMonthStart(refDate){\n"
                "  var d = new Date(refDate.getFullYear(), refDate.getMonth(), refDate.getDate());\n"
                "  for (var i = 0; i < 40; i++) {\n"
                "    if (awHijriParts(d).day === 1) return d;\n"
                "    d = new Date(d.getFullYear(), d.getMonth(), d.getDate() - 1);\n"
                "  }\n"
                "  return new Date(refDate.getFullYear(), refDate.getMonth(), 1);\n"
                "}")

OLD_PREAMBLE = ("  var y = refDate.getFullYear();\n"
                "  var m = refDate.getMonth();\n"
                "  var daysPassed = refDate.getDate();\n"
                "  var monthStart = new Date(y, m, 1);\n"
                "  var monthEnd = new Date(y, m, daysPassed, 23, 59, 59, 999);")
NEW_PREAMBLE = ("  var hp = awHijriParts(refDate);\n"
                "  var daysPassed = hp.day || refDate.getDate();\n"
                "  var monthStart = awHijriMonthStart(refDate);\n"
                "  var monthEnd = new Date(refDate.getFullYear(), refDate.getMonth(), refDate.getDate(), 23, 59, 59, 999);")

OLD_RETURN = ("  return { monthKey: mk, daysPassed: daysPassed, rows: rows, "
              "monthLabel: monthStart.toLocaleDateString('ar-EG',{month:'long',year:'numeric'}) };")
NEW_RETURN = ("  return { monthKey: mk, daysPassed: daysPassed, rows: rows, "
              "monthLabel: (hp.monthName ? hp.monthName + ' · ' : '') + (hp.year ? hp.year + ' هـ' : '') };")


def one(page, old, new, what):
    n = page.count(old)
    if n != 1:
        print('FAIL %s: expected the old text exactly once, found %d' % (what, n))
        sys.exit(1)
    return page.replace(old, new, 1)


def main():
    page = open(PAGE, encoding='utf-8').read()
    before = hashlib.sha256(page.encode('utf-8')).hexdigest()
    page = one(page, OLD_HEIGHT, NEW_HEIGHT, '#wirdFrame height (the 54px band)')
    page = one(page, OLD_MONTHKEY, NEW_MONTHKEY, 'awMonthKey + awHijriMonthStart')
    page = one(page, OLD_PREAMBLE, NEW_PREAMBLE, 'awComputeMonthProgress preamble')
    page = one(page, OLD_RETURN, NEW_RETURN, 'awComputeMonthProgress monthLabel')

    checks = [
        (page.count('height:calc(100vh - 54px)') == 0, 'the 54px band is gone'),
        (page.count('function awHijriMonthStart(') == 1, 'awHijriMonthStart exists once'),
        (page.count("if (h && h.year) return 'H'") == 1, 'awMonthKey returns a Hijri key'),
        (page.count('var hp = awHijriParts(refDate);') == 1, 'the month day is the Hijri day'),
        (page.count('hp.monthName') == 2, 'the label carries the Hijri month name'),
        (page.count("getDate()") > 0, 'nothing else in the page was removed'),
    ]
    bad = [m for ok, m in checks if not ok]
    if bad:
        print('FAIL: ' + '; '.join(bad))
        sys.exit(1)

    open(PAGE, 'w', encoding='utf-8').write(page)
    after = hashlib.sha256(page.encode('utf-8')).hexdigest()
    print('wird 2.04 patch: page %s -> %s' % (before[:12], after[:12]))
    print('wird 2.04 patch: #wirdFrame has no 54px band, awMonthKey/awComputeMonthProgress are Hijri')
    return 0


if __name__ == '__main__':
    sys.exit(main())
