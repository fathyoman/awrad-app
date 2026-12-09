#!/usr/bin/env python3
"""بوابة 2.01: صور assets/img تفضل زي الأساس المنشور بالظبط.

البناء 14 (b905046) عدّى بكارثة صامتة: make_row_banners أعاد رسم كل صف عنوانه img/،
فـ283 صورة زخرفية (أغلفة الكتب book_*.webp وصور الدرج) بقت لوحات نص فاضية، ومجموع
بايتات المجلد نزل 1.6 ميجا، ومحدش لاحظ غير المراجع بعد البناء (Fathy 82198763).

الحراسة بتقارن كل صورة في assets/img بالأساس في tools/img_base.json — الاسم، الحجم،
وsha256 (البصمة، عشان صورة اتعاد ترميزها بنفس الحجم بالظبط ما تعديش). الأساس من الـAPK
المنشور 2.00 (cb5aad4d). بتوقف البناء لو: صورة ناقصة، صورة زيادة، أو صورة اتغيرت
بصمتها. الاستثناء الوحيد الـ14 بانر اللي make_row_banners بيولّدها
(img/row_m185.webp … img/row_m392.webp) — دول بس اللي مسموح يتغيروا.

  python3 tools/guard_img.py . --base tools/img_base.json
  python3 tools/guard_img.py . --allow img/row_m385.webp      # اختبار
"""
import argparse
import hashlib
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


def digest(path):
    h = hashlib.sha256()
    with open(path, 'rb') as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b''):
            h.update(chunk)
    return h.hexdigest()


def scan(img_dir):
    """مسار نسبي -> [الحجم، sha256] لكل صورة تحت المجلد."""
    out = {}
    for root, _dirs, files in os.walk(img_dir):
        for f in files:
            if not f.lower().endswith(EXT):
                continue
            p = os.path.join(root, f)
            rel = 'img/' + os.path.relpath(p, img_dir).replace(os.sep, '/')
            out[rel] = [os.path.getsize(p), digest(p)]
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--base', default='tools/img_base.json')
    ap.add_argument('--allow', default=None,
                    help='ملفات مسموح بصمتها تتغير، مفصولة بفاصلة (الافتراضي: البانرات الـ14)')
    a = ap.parse_args(argv)

    base_path = os.path.join(a.repo, a.base)
    try:
        with open(base_path, encoding='utf-8') as fh:
            base_doc = json.load(fh)
    except Exception as e:
        print('guard_img: مش قادر أقرا الأساس %s: %s — الحارس مش قادر يفحص، وده مش نجاح.'
              % (a.base, e))
        return 2
    base = base_doc.get('files') or base_doc
    allow = set(x.strip() for x in a.allow.split(',') if x.strip()) if a.allow else set(ALLOW)

    img_dir = os.path.join(a.repo, 'app/src/main/assets/img')
    if not os.path.isdir(img_dir):
        print('guard_img: مفيش مجلد %s — الصور لسه ما اتفكّتش (خطوة unpack/assets بتيجي '
              'قبل build.sh). الحارس مش قادر يفحص، وده مش نجاح.' % img_dir)
        return 2
    cur = scan(img_dir)

    missing = sorted(set(base) - set(cur))
    extra = sorted(set(cur) - set(base))
    changed = sorted(k for k in set(base) & set(cur)
                     if list(base[k]) != list(cur[k]) and k not in allow)

    b_files, b_bytes = len(base), sum(v[0] for v in base.values())
    c_files, c_bytes = len(cur), sum(v[0] for v in cur.values())
    print('guard_img: الأساس %d صورة / %d بايت (%s) — الحالي %d صورة / %d بايت'
          % (b_files, b_bytes, (base_doc.get('apk_sha256') or '')[:12], c_files, c_bytes))
    if not (missing or changed):
        print('guard_img: مفيش صورة ناقصة ولا بصمة اتغيرت (%d بانر مسموح، %d صورة جديدة)'
              % (len(allow), len(extra)))
        return 0

    if missing:
        print('FAIL: %d صورة ناقصة:' % len(missing))
        for k in missing[:60]:
            print('  - %s (%d بايت في الأساس)' % (k, base[k][0]))
    if extra:
        # 2.02 (مراجعة): صورة جديدة = صفحة جديدة بصورتها، ودي حالة شرعية في حزمة المحتوى.
        # اللي بيفضل يوقف البناء هو صورة ناقصة أو بصمة اتغيرت (ده اللي حصل في 2.01).
        print('صور جديدة (بتسافر في حزمة المحتوى): %d' % len(extra))
        for k in extra[:60]:
            print('  + %s (%d بايت)' % (k, cur[k][0]))
    if changed:
        print('FAIL: %d صورة اتغيرت بصمتها برّه قايمة البانرات:' % len(changed))
        for k in changed[:60]:
            print('  ~ %s: %d → %d بايت، sha256 %s → %s'
                  % (k, base[k][0], cur[k][0], base[k][1][:12], cur[k][1][:12]))
    return 1 if (missing or changed) else 0


if __name__ == '__main__':
    sys.exit(main())
