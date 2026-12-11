#!/usr/bin/env python3
"""2.04: عدّاد «الشهر» في صفحة الورد يبقى ميلادي (فتحي، 11 ديسمبر 2026، 09:20).

الشكل اللي بعته: 0/11 شهر · 0/179 سنة · 0/10974 عمر. طلبه: «الشهر ميلادى مش هجرى»،
و«الشريط اللي تحت زى ما هو».

الباتش ده بيعمل مسار ميلادي لعدّاد الشهر وحده:
1. awMonthKey: مفتاح الشهر يرجع YYYY-MM الميلادي (المفتاح بيحجز تعديلات الشهر في السجل،
   فلازم يتبع نفس التقويم اللي العدّاد بيحسبه).
2. awComputeMonthProgress: اليوم المستحق = يوم الشهر الميلادي (refDate.getDate())،
   والنافذة من أول الشهر الميلادي لآخره (day 1 .. last day 23:59:59)، والليبل اسم الشهر
   الميلادي + السنة الميلادية.
3. الهجري ما اتلمسش: awHijriParts وawHijriMonthStart وawHijriMonthStart فاضلين زي ما هما
   لاستخدامات تانية (سطر التاريخ الهجري في الهيدر)، وعدّادات السنة والعمر زي ما هي.
4. الشريط اللي تحت (#wirdFrame) ما اتلمسش خالص.

بيرفض يكمّل لو أي نص قديم مش موجود بالظبط مرة واحدة، أو لو الهجري اختفى، أو لو التعديلات
مش ظاهرة في الناتج.
"""
import sys

PAGE = 'app/src/main/assets/tools/index.html'

A_KEY = """  /* الشهر بقى هجري: المفتاح H<سنة>-<شهر> بدل YYYY-MM الميلادي */
  var h = awHijriParts(d);
  if (h && h.year) return 'H' + h.year + '-' + String(h.month).padStart(2,'0');
  return d.getFullYear() + '-' + String(d.getMonth()+1).padStart(2,'0');
"""
N_KEY = """  /* 2.04 (فتحي 11 ديسمبر 09:20): عدّاد الشهر ميلادي — المفتاح ميلادي YYYY-MM.
     الهجري فاضل مكانه في awHijriParts / awHijriMonthStart لاستخدامات تانية. */
  return d.getFullYear() + '-' + String(d.getMonth()+1).padStart(2,'0');
"""

A_PRE = """  var hp = awHijriParts(refDate);
  var daysPassed = hp.day || refDate.getDate();
  var monthStart = awHijriMonthStart(refDate);
  var monthEnd = new Date(refDate.getFullYear(), refDate.getMonth(), refDate.getDate(), 23, 59, 59, 999);
"""
N_PRE = """  /* 2.04: الشهر الميلادي الحالي — من أول الشهر لآخره، واليوم المستحق = يوم الشهر الميلادي */
  var _gy = refDate.getFullYear();
  var _gm = refDate.getMonth();
  var daysPassed = refDate.getDate();
  var monthStart = new Date(_gy, _gm, 1);
  var monthEnd = new Date(_gy, _gm + 1, 0, 23, 59, 59, 999);
"""

A_LBL = """  return { monthKey: mk, daysPassed: daysPassed, rows: rows, monthLabel: (hp.monthName ? hp.monthName + ' · ' : '') + (hp.year ? hp.year + ' هـ' : '') };"""
N_LBL = """  var _mlabel = '';
  try { _mlabel = monthStart.toLocaleDateString('ar-EG', { month: 'long', year: 'numeric' }); } catch(eL){ _mlabel = ''; }
  return { monthKey: mk, daysPassed: daysPassed, rows: rows, monthLabel: _mlabel };"""

HUNKS = [('monthkey', A_KEY, N_KEY), ('preamble', A_PRE, N_PRE), ('label', A_LBL, N_LBL)]

MUST_HAVE = [
    'function awHijriMonthStart(refDate){',
    'function awHijriParts(',
    'var daysPassed = refDate.getDate();',
    'var monthEnd = new Date(_gy, _gm + 1, 0, 23, 59, 59, 999);',
    "return d.getFullYear() + '-' + String(d.getMonth()+1).padStart(2,'0');",
]
MUST_NOT = ['var daysPassed = hp.day || refDate.getDate();', "'H' + h.year"]


def main():
    src = open(PAGE, encoding='utf-8').read()
    out = src
    for name, old, new in HUNKS:
        n = out.count(old)
        if n != 1:
            print('REFUSED: hunk %s matched %d times' % (name, n), file=sys.stderr)
            return 1
        out = out.replace(old, new)
    missing = [m for m in MUST_HAVE if m not in out]
    if missing:
        print('REFUSED: missing after patch: %s' % missing, file=sys.stderr)
        return 1
    left = [m for m in MUST_NOT if m in out]
    if left:
        print('REFUSED: still present after patch: %s' % left, file=sys.stderr)
        return 1
    # الشريط اللي تحت ما اتلمسش
    if 'height:calc(100vh - 54px)' in out:
        print('REFUSED: the bottom band height changed', file=sys.stderr)
        return 1
    if out == src:
        print('REFUSED: nothing changed', file=sys.stderr)
        return 1
    open(PAGE, 'w', encoding='utf-8').write(out)
    print('wird month -> Gregorian: %d hunks, %d -> %d bytes' % (len(HUNKS), len(src), len(out)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
