#!/usr/bin/env python3
"""Render every HTML page that ships in the app and fail if one lost its content.

The awliya page shipped blank from 1.492 to 1.493 because one inline script no longer
parsed: the syntax check catches that one, but a page can also render nothing with valid
JavaScript (a data file renamed, a render function returning early). So each page is
rendered in headless Chrome and its element count and text length are compared with
tools/page_render_baseline.json. A page under 80% of its baseline fails the build.

Regenerate the baseline on purpose, after checking the page still looks right:
    python3 tools/check_pages_render.py . --write-baseline
"""
import json, os, re, shutil, subprocess, sys, tempfile

CHROME_CANDIDATES = ['google-chrome', 'google-chrome-stable', 'chromium', 'chromium-browser']
BASELINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'page_render_baseline.json')
FLOOR = 0.80

def chrome():
    for c in CHROME_CANDIDATES:
        p = shutil.which(c)
        if p:
            return p
    return None

def render(exe, path, js=True):
    d, n = os.path.split(path)
    target = path
    tmp = None
    if not js:
        tmp = os.path.join(d, '_nojs_' + n)
        h = open(path, encoding='utf-8', errors='replace').read()
        open(tmp, 'w', encoding='utf-8').write(re.sub(r'<script[^>]*>.*?</script>', '', h, flags=re.S | re.I))
        target = tmp
    cmd = [exe, '--headless=new', '--disable-gpu', '--no-sandbox', '--disable-dev-shm-usage',
           '--allow-file-access-from-files', '--virtual-time-budget=9000', '--dump-dom',
           'file://' + os.path.abspath(target)]
    try:
        out = subprocess.run(cmd, capture_output=True, text=True, timeout=120).stdout
    finally:
        if tmp and os.path.exists(tmp):
            os.unlink(tmp)
    tags = len(re.findall(r'<[a-zA-Z]', out))
    text = len(re.sub(r'\s+', ' ', re.sub(r'<[^>]+>', ' ', out)).strip())
    return tags, text

def pages(root):
    out = []
    for dp, dn, fn in os.walk(os.path.join(root, 'app/src/main/assets')):
        for f in sorted(fn):
            if f.endswith('.html'):
                out.append(os.path.join(dp, f))
    return out

def main():
    root = '.'
    write = '--write-baseline' in sys.argv
    for a in sys.argv[1:]:
        if not a.startswith('--'):
            root = a
    exe = chrome()
    if not exe:
        print('page render: no headless Chrome here, check skipped')
        return 0
    base = {}
    if os.path.exists(BASELINE) and not write:
        base = json.load(open(BASELINE, encoding='utf-8'))
    now = {}
    bad = []
    for p in pages(root):
        key = p.split('app/src/main/assets/', 1)[-1]
        tags, text = render(exe, p)
        now[key] = {'tags': tags, 'text': text}
        if write:
            print('  %-26s tags %5d text %7d' % (key, tags, text))
            continue
        b = base.get(key)
        if not b:
            print('  %-26s tags %5d text %7d (no baseline)' % (key, tags, text))
            continue
        ok = tags >= b['tags'] * FLOOR and text >= b['text'] * FLOOR
        print('  %-26s tags %5d/%-5d text %7d/%-7d %s' % (key, tags, b['tags'], text, b['text'], 'ok' if ok else 'LOW'))
        if not ok:
            bad.append(key)
    if write:
        json.dump(now, open(BASELINE, 'w', encoding='utf-8'), ensure_ascii=False, indent=1, sort_keys=True)
        print('page render: baseline written for %d pages' % len(now))
        return 0
    if bad:
        print('page render: %d page(s) render less than 80%% of their baseline: %s' % (len(bad), ', '.join(bad)))
        return 1
    print('page render: every page renders its content')
    return 0

if __name__ == '__main__':
    sys.exit(main())
