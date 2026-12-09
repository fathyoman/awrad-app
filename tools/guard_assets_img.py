#!/usr/bin/env python3
"""Guard 5: the images in assets/img only change where the change list says they may.

2.01, build #14: 283 من 594 صورة في assets/img اتغيّروا في بناء واحد — الـ14 بانر بتوع
الدرج اللي الإصلاح كان ليهم، وزيهم 269 بانر صفحة منشور، لأن make_row_banners بقى بيرسم أي
صف عنوانه مسار صورة مش الصفوف اللي هو مولّدها. مفيش حاجة في البناء لاحظت: الـAPK طلع،
والحراس عدّوا، وشكل التطبيق كله اتغيّر من غير ما حد يشوف.

البوابة دي بتقارن محتوى assets/img بالأساس المنشور: العدد، مجموع البايتات، وsha256 لكل
ملف. اللي في "allowed_changed" (glob) هو اللي مسموح يتغيّر؛ أي حاجة تانية بتوقف البناء
وطباعة الأسماء.

  python3 tools/guard_assets_img.py .
  python3 tools/guard_assets_img.py . --assets-dir /tmp/x/img    # مجلد تاني (اختبار)

Exit 0: كل اللي اتغيّر داخل القايمة المسموحة. Exit 1: فيه حاجة برّاها.
Exit 2: الأساس أو مجلد الصور مش موجود — حارس مش قادر يفحص مش نجاح.
"""
import argparse
import fnmatch
import hashlib
import json
import os
import sys

DEFAULT_ASSETS = os.path.join('app', 'src', 'main', 'assets', 'img')
DEFAULT_BASELINE = os.path.join('tools', 'assets_img_baseline.json')


def sha256(path):
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1 << 20), b''):
            h.update(chunk)
    return h.hexdigest()


def scan(root):
    """مسار نسبي -> [الحجم, sha256] لكل ملف تحت المجلد."""
    out = {}
    for dirpath, _dirnames, filenames in os.walk(root):
        for name in filenames:
            full = os.path.join(dirpath, name)
            rel = os.path.relpath(full, root).replace(os.sep, '/')
            out[rel] = [os.path.getsize(full), sha256(full)]
    return out


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument('root', nargs='?', default='.')
    ap.add_argument('--assets-dir', help='مجلد الصور (افتراضي app/src/main/assets/img)')
    ap.add_argument('--baseline', default=None)
    ap.add_argument('--report', default=None)
    a = ap.parse_args(argv)

    assets = a.assets_dir or os.path.join(a.root, DEFAULT_ASSETS)
    baseline_path = a.baseline or os.path.join(a.root, DEFAULT_BASELINE)
    if not os.path.isdir(assets):
        print('guard_assets_img: لا يوجد مجلد صور: %s' % assets)
        return 2
    if not os.path.isfile(baseline_path):
        print('guard_assets_img: لا يوجد أساس: %s' % baseline_path)
        return 2
    with open(baseline_path, encoding='utf-8') as f:
        base = json.load(f)

    want = base.get('files') or {}
    allowed = base.get('allowed_changed') or []
    got = scan(assets)

    changed, missing, new = [], [], []
    for rel, (size, digest) in sorted(want.items()):
        if rel not in got:
            missing.append(rel)
        elif got[rel][0] != size or got[rel][1] != digest:
            changed.append(rel)
    for rel in sorted(got):
        if rel not in want:
            new.append(rel)

    def permitted(rel):
        return any(fnmatch.fnmatch(rel, pat) for pat in allowed)

    ok = [r for r in changed if permitted(r)]
    bad = [r for r in changed if not permitted(r)]

    total = sum(v[0] for v in got.values())
    base_total = base.get('total_bytes', 0)
    delta = total - base_total

    lines = []
    lines.append('guard_assets_img: %s' % assets)
    lines.append('  الأساس: %s (منشور %s)' % (base.get('apk_sha256', '?')[:12], base.get('source', '')))
    lines.append('  العدد: %d (الأساس %d)   مجموع البايتات: %d (الأساس %d، الفرق %+d)'
                 % (len(got), len(want), total, base_total, delta))
    lines.append('  اتغيّر %d، ناقص %d، جديد %d   مسموح %d، برّه القايمة %d'
                 % (len(changed), len(missing), len(new), len(ok), len(bad) + len(missing) + len(new)))
    for r in ok:
        lines.append('  مسموح:        %s (%d -> %d)' % (r, want[r][0], got[r][0]))
    for r in bad:
        lines.append('  برّه القايمة: %s (%d -> %d)' % (r, want[r][0], got[r][0]))
    for r in missing:
        lines.append('  ناقص:         %s' % r)
    for r in new:
        lines.append('  جديد:         %s (%d)' % (r, got[r][0]))

    stopped = bool(bad or missing or new)
    if stopped:
        lines.append('guard_assets_img: BUILD STOPPED - %d صورة اتغيّرت برّه القايمة المسموحة'
                     % (len(bad) + len(missing) + len(new)))
    else:
        lines.append('guard_assets_img: مفيش صورة اتغيّرت برّه القايمة المسموحة')

    text = '\n'.join(lines)
    print(text)
    if a.report:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        with open(a.report, 'w', encoding='utf-8') as f:
            f.write(text + '\n')
    return 1 if stopped else 0


if __name__ == '__main__':
    sys.exit(main())
