#!/usr/bin/env python3
"""Item 5: every drawer row that is drawn as a line of text gets a banner image.

The drawer draws a row as its banner when the row's title is an image path (img/*.webp) and
as text otherwise. In 1.498 fourteen rows were text: twelve with a written title (the mn*
book rows and two Qur'an rows) and two with no title at all (anwar, gtii - their name comes
from titles.json).

This draws a banner for each of those rows in the same plate as the shipped banners (559x169,
dark green plate, cream lettering, the app's own font from assets/fonts) and points the row
at it, so the drawer draws an image instead of a line of text. Nothing else is touched: a row
that already has a banner keeps it.

  python3 tools/make_row_banners.py .            # report only
  python3 tools/make_row_banners.py . --write    # draw the files and patch pages.json/pages2.json
"""
import argparse
import json
import os
import sys

W, H = 559, 169
PLATE_TOP = (19, 46, 50)
PLATE_BOTTOM = (9, 23, 29)
INK = (216, 211, 196)
GOLD = (224, 184, 74)


def load(path, default=None):
    if not os.path.isfile(path):
        return default
    with open(path, encoding='utf-8') as fh:
        return json.load(fh)


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


def rows(menu):
    for e in menu or []:
        if isinstance(e, dict):
            yield e
            for c in rows(e.get('children')):
                yield c


# the drawer's own lettering fonts live in assets/menufonts; assets/fonts is kept as a
# fallback for a pack that ships them the other way (build.sh used to warn and skip).
FONT_DIRS = ('menufonts', 'fonts', 'tools/fonts')
# 2.01 (Fathy 81926932 + 81942485): البانر لازم يطلع بنفس نص العنوان بالحرف. jazeera_bold.otf
# و muslimah.ttf بيرسموا ٠-٩ (U+0660..U+0669) بنفس شكل 0-9 اللاتيني — اتأكدنا بمقارنة الجليف —
# فـ«المائدة ٢٧» كانت بتطلع «المائدة 27». boutros و arefruqaa عندهم الأرقام العربي-هندي
# الحقيقية، وهما من خطوط الدرج نفسها، فبيتقدموا، والخطوط التانية بترجع آخر الاختيارات.
FONT_NAMES = ('boutros.ttf', 'arefruqaa.ttf', 'yyyy.ttf', 'iii.ttf', 'mmm.ttf',
              'jazeera_bold.otf', 'muslimah.ttf')


def has_arabic_digits(path):
    """الخط بيرسم ٢ بشكل مختلف عن 2؟ لو نفس الشكل يبقى أرقامه لاتينية ومينفعش للبانر."""
    try:
        from PIL import Image, ImageDraw, ImageFont
        f = ImageFont.truetype(path, 48)
        sig = []
        for ch in ('\u0662', '2'):
            im = Image.new('L', (64, 64), 0)
            ImageDraw.Draw(im).text((4, 4), ch, font=f, fill=255)
            sig.append(im.tobytes())
        return sig[0] != sig[1]
    except Exception:
        return False


def pick_font(assets):
    from PIL import ImageFont
    for d in FONT_DIRS:
        for name in FONT_NAMES:
            p = os.path.join(assets, d, name)
            if os.path.isfile(p) and has_arabic_digits(p):
                return p, ImageFont.truetype(p, 10)
    for d in FONT_DIRS:
        folder = os.path.join(assets, d)
        if not os.path.isdir(folder):
            continue
        for f in sorted(os.listdir(folder)):
            if f.endswith(('.ttf', '.otf')):
                p = os.path.join(folder, f)
                if has_arabic_digits(p):
                    return p, ImageFont.truetype(p, 10)
    return None, None


def plate():
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (W, H), PLATE_BOTTOM)
    d = ImageDraw.Draw(im)
    for y in range(H):
        t = y / float(H - 1)
        c = tuple(int(PLATE_TOP[i] + (PLATE_BOTTOM[i] - PLATE_TOP[i]) * t) for i in range(3))
        d.line([(0, y), (W, y)], fill=c)
    # a soft light in the middle, the way the shipped plates sit under the calligraphy
    glow = Image.new('L', (W, H), 0)
    gd = ImageDraw.Draw(glow)
    gd.ellipse([-W * 0.25, -H * 0.9, W * 1.25, H * 1.9], fill=70)
    from PIL import ImageFilter
    glow = glow.filter(ImageFilter.GaussianBlur(40))
    light = Image.new('RGB', (W, H), (26, 62, 62))
    im = Image.composite(light, im, glow)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W - 1, H - 1], outline=GOLD, width=1)
    return im


def draw_banner(font_path, text, out_path):
    from PIL import Image, ImageDraw, ImageFont
    im = plate()
    d = ImageDraw.Draw(im)
    size = 62
    while size > 18:
        font = ImageFont.truetype(font_path, size)
        box = d.textbbox((0, 0), text, font=font, direction='rtl', language='ar')
        tw = box[2] - box[0]
        th = box[3] - box[1]
        if tw <= W - 56 and th <= H - 46:
            break
        size -= 2
    font = ImageFont.truetype(font_path, size)
    # centre on the ink, not on the font box: boutros and jazeera carry different
    # ascender/descender padding, so anchor='mm' sat the line ~8px off centre
    probe = Image.new('L', (W, H), 0)
    ImageDraw.Draw(probe).text((W / 2, H / 2), text, font=font, fill=255,
                               anchor='mm', direction='rtl', language='ar')
    bb = probe.getbbox()
    cx = W / 2.0 - ((bb[0] + bb[2]) / 2.0 - W / 2.0) if bb else W / 2.0
    cy = H / 2.0 - ((bb[1] + bb[3]) / 2.0 - H / 2.0) if bb else H / 2.0
    # shadow, then the lettering, centred
    for dx, dy in ((2, 2), (1, 1)):
        d.text((cx + dx, cy + dy), text, font=font, fill=(6, 14, 18),
               anchor='mm', direction='rtl', language='ar')
    d.text((cx, cy), text, font=font, fill=INK, anchor='mm',
           direction='rtl', language='ar')
    im.save(out_path, 'WEBP', quality=92, method=6)
    return size


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report', default='out/row_banners.txt')
    a = ap.parse_args(argv)
    A = os.path.join(a.repo, 'app/src/main/assets')
    titles = (load(os.path.join(A, 'titles.json'), {}) or {}).get('pages') or {}
    font_path, _ = pick_font(A)
    if not font_path:
        print('make_row_banners: no font under %s - nothing drawn' % ', '.join(FONT_DIRS))
        return 2

    lines = []
    total = 0
    for name in ('pages2.json', 'pages.json'):
        path = os.path.join(A, name)
        doc = load(path)
        if not doc:
            continue
        made = []
        for e in rows(doc.get('menu')):
            title = str(e.get('title') or '')
            rid = str(e.get('id') or '')
            if not rid:
                continue
            # صف عنوانه بقى مسار صورة من بناء قديم: بنعيد رسم بانره من عنوان صفحته في
            # titles.json، عشان إصلاح الخط يوصل للصفوف اللي اتولد بانرها قبل كده.
            existing = title if title.startswith('img/') else ''
            page_title = str(titles.get(e.get('page') or '') or '').strip()
            text = page_title if existing else (title.strip() or page_title)
            if not text:
                continue
            rel = existing or ('img/row_%s.webp' % rid)
            out = os.path.join(A, rel)
            if a.write:
                os.makedirs(os.path.dirname(out), exist_ok=True)
                px = draw_banner(font_path, text, out)
                e['title'] = rel
                made.append((rid, text, px))
            else:
                made.append((rid, text, 0))
        if a.write and made:
            dump(doc, path)
        total += len(made)
        lines.append('== %s: %d صف بيترسم نص' % (name, len(made)))
        for rid, text, px in made:
            lines.append('  %-6s %-40s %s' % (rid, text, ('بانر %dpx' % px) if px else 'لسه'))

    if not total:
        lines.append('== كل صفوف الدرج عندها بانر صورة')
    text = '\n'.join(lines) + '\n'
    try:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        open(a.report, 'w', encoding='utf-8').write(text)
    except Exception:
        pass
    print(text)
    return 0


if __name__ == '__main__':
    sys.exit(main())
