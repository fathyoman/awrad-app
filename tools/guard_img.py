#!/usr/bin/env python3
"""بوابة 2.01: صور assets/img تفضل زي الأساس المنشور بالظبط.

البناء 14 (b905046) عدّى بكارثة صامتة: make_row_banners أعاد رسم كل صف عنوانه img/،
فـ283 صورة زخرفية (أغلفة الكتب book_*.webp وصور الدرج) بقت لوحات نص فاضية، ومجموع
بايتات المجلد نزل من 20,165,268 لـ~18.5M وحجم الـAPK نزل 1.6 ميجا، ومحدش لاحظ غير
المراجع بعد البناء (Fathy 82198763، 9 ديسمبر 2026).

الحراسة دي بتقارن المجلد بـtools/img_base.json (أسماء وأحجام صور الـAPK المنشور) وبتوقف
البناء لو: صورة ناقصة، صورة زيادة، أو حجم صورة اتغير. الاستثناء الوحيد هو الـ14 بانر
اللي بيتولدوا (img/row_m185.webp … img/row_m392.webp) — دول بس اللي حجمهم مسموح يتغير،
وعددهم ثابت.

  python3 tools/guard_img.py . --base tools/img_base.json
  python3 tools/guard_img.py . --list tools/img_base.json --allow img/row_m385.webp
"""
import argparse
import json
import os
import sys

EXT = ('.webp', '.png', '.jpg', '.jpeg')

# نفس قايمة BANNER_ROWS في tools/make_row_banners.py: البانرات الـ14 المولّدة، وحدها
# المسموح إن بايتاتها تتغير من بناء لبناء.
ALLOW = frozenset('img/row_%s.webp' % r for r in (
    'm185', 'm211',
    'm381', 'm382', 'm383', 'm384', 'm385', 'm386',
    'm387', 'm388', 'm389', 'm390', 'm391', 'm392',
))


def scan(img_dir):
    out = {}
    for root, _dirs, files in os.walk(img_dir):
        for f in files:
            if not f.lower().endswith(EXT):
                continue
            p = os.path.join(root, f)
            rel = 'img/' + os.path.relpath(p, img_dir).replace(os.sep, '/')
            out[rel] = os.path.getsize(p)
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--base', default='tools/img_base.json')
    ap.add_argument('--allow', default=None,
                    help='ملفات مسموح حجمها يتغير، مفصولة بفاصلة (الافتراضي: البانرات الـ14)')
    a = ap.parse_args(argv)

    base_path = os.path.join(a.repo, a.base)
    try:
        with open(base_path, encoding='utf-8') as fh:
            base = json.load(fh)
    except Exception as e:
        print('guard_img: مش قادر أقرا الأساس %s: %s' % (a.base, e))
        return 2
    allow = set(x.strip() for x in a.allow.split(',') if x.strip()) if a.allow else set(ALLOW)

    img_dir = os.path.join(a.repo, 'app/src/main/assets/img')
    if not os.path.isdir(img_dir):
        print('guard_img: مفيش مجلد %s' % img_dir)
        return 2
    cur = scan(img_dir)

    missing = sorted(set(base) - set(cur))
    extra = sorted(set(cur) - set(base))
    changed = sorted(k for k in set(base) & set(cur)
                     if base[k] != cur[k] and k not in allow)

    b_files, b_bytes = len(base), sum(base.values())
    c_files, c_bytes = len(cur), sum(cur.values())
    print('guard_img: الأساس %d صورة / %d بايت — الحالي %d صورة / %d بايت'
          % (b_files, b_bytes, c_files, c_bytes))
    if not (missing or extra or changed):
        print('guard_img: مفيش صورة اتغيرت برّه قايمة البانرات (%d مسموح)' % len(allow))
        return 0

    if missing:
        print('FAIL: %d صورة ناقصة:' % len(missing))
        for k in missing[:60]:
            print('  - %s (%d بايت في الأساس)' % (k, base[k]))
    if extra:
        print('FAIL: %d صورة زيادة:' % len(extra))
        for k in extra[:60]:
            print('  + %s (%d بايت)' % (k, cur[k]))
    if changed:
        print('FAIL: %d صورة اتغير حجمها برّه قايمة البانرات:' % len(changed))
        for k in changed[:60]:
            print('  ~ %s: %d → %d بايت' % (k, base[k], cur[k]))
    return 1


if __name__ == '__main__':
    sys.exit(main())
