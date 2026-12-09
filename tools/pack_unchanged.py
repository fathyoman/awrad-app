#!/usr/bin/env python3
"""هل الحزمة دي هتغيّر اللي التطبيق بيقراه؟

  python3 tools/pack_unchanged.py [--manifest assets.sha256] LIVE_ZIP PACK_DIR

التطبيق بيقرا صفحاته كده: أصول الـAPK، متراكبة عليها ملفات الحزمة. فالسؤال مش «الزيبين
متطابقين» — الحزمة تراكب بيحمل الملفات اللي بتختلف عن الـAPK بس، والمجموعة دي بتتغير مع
كل إصدار، فأي مقارنة مباشرة بين زيبين تراكبين بترجع «مختلف» كل مرة. السؤال الصح: هل كل
ملف التطبيق شايفه ليه نفس البايتات في الحالتين.

مع --manifest (assets.sha256 بتاع الـAPK الحيّ) الملف اللي مش في الحزمة بيرجع لبصمة الـAPK
— بالظبط زي التطبيق. من غير --manifest بيتقارن الزيبين على طول (للمسارات اللي بتبعت حزمة
كاملة).

  python3 tools/pack_unchanged.py /tmp/live.zip /tmp/pack
  python3 tools/pack_unchanged.py --manifest /tmp/live/assets.sha256 /tmp/live/tools.zip /tmp/pack

exit 0 - التطبيق شايف نفس البايتات، سيب النسخة الحيّة
exit 1 - فيه حاجة التطبيق بيقراها بتتغير، انشر نسخة جديدة
exit 2 - واحد من المدخلات ما اتقريش (مش قادر أقارن = مفيش نشر)
"""
import argparse
import hashlib
import os
import sys
import zipfile

ABSENT = object()


def digest(b):
    return hashlib.sha256(b).hexdigest()


def live_files(path):
    out = {}
    with zipfile.ZipFile(path) as z:
        for i in z.infolist():
            if i.is_dir() or i.filename.endswith('/'):
                continue
            out[i.filename] = digest(z.read(i))
    return out


def pack_files(root):
    out = {}
    for base, dirs, files in os.walk(root):
        dirs.sort()
        for f in sorted(files):
            p = os.path.join(base, f)
            rel = os.path.relpath(p, root).replace(os.sep, '/')
            with open(p, 'rb') as fh:
                out[rel] = digest(fh.read())
    return out


def manifest_files(path):
    out = {}
    with open(path, encoding='utf-8') as fh:
        for n, line in enumerate(fh, 1):
            line = line.strip()
            if not line:
                continue
            parts = line.split(None, 1)
            if len(parts) != 2:
                raise ValueError('line %d: %r is not "<sha256> <path>"' % (n, line[:100]))
            h, name = parts
            h = h.lower()
            if len(h) != 64 or any(c not in '0123456789abcdef' for c in h):
                raise ValueError('line %d: %r is not a sha256' % (n, h[:100]))
            if name.startswith('assets/'):
                name = name[len('assets/'):]
            out[name] = h
    return out


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument('--manifest', default='', help='assets.sha256 of the live APK (overlay mode)')
    ap.add_argument('live_zip')
    ap.add_argument('pack_dir')
    a = ap.parse_args(argv[1:])

    # مفيش حزمة حيّة = أول نشر للحزمة، ودي تغيير بالتأكيد.
    if not os.path.exists(a.live_zip) or os.path.getsize(a.live_zip) == 0:
        print('pack_unchanged: مفيش حزمة حيّة على القناة (%s) — الحزمة دي جديدة' % a.live_zip)
        return 1

    try:
        live = live_files(a.live_zip)
        new = pack_files(a.pack_dir)
        apk = manifest_files(a.manifest) if a.manifest else {}
    except Exception as e:  # noqa: BLE001 - the caller only needs a clear failure
        print('pack_unchanged: cannot compare: %s' % e)
        return 2

    differ, only_live, only_new = [], [], []
    for name in sorted(set(live) | set(new)):
        left = live.get(name, apk.get(name, ABSENT))
        right = new.get(name, apk.get(name, ABSENT))
        if left is ABSENT and right is ABSENT:
            continue
        if left is ABSENT:
            only_new.append(name)
        elif right is ABSENT:
            only_live.append(name)
        elif left != right:
            differ.append(name)

    print('app-visible files: live pack %d, new pack %d, apk %d | changed %d, only in new %d, only in live %d'
          % (len(live), len(new), len(apk), len(differ), len(only_new), len(only_live)))
    for label, names in (('changed', differ), ('only-new', only_new), ('only-live', only_live)):
        for n in names[:10]:
            print('  %s: %s' % (label, n))
        if len(names) > 10:
            print('  %s: ... and %d more' % (label, len(names) - 10))

    if not differ and not only_new and not only_live:
        print('pack content unchanged — التطبيق شايف نفس البايتات')
        return 0
    print('pack content changed')
    return 1


if __name__ == '__main__':
    sys.exit(main(sys.argv))
