#!/usr/bin/env python3
"""Guard 1: every page must parse, must still draw, and the report must name it.

The awliya page shipped blank in two releases because nothing opened it. This runs the
two checks the build already carried - the JavaScript syntax check and the headless
render check - makes both blocking, and adds the case neither caught on its own: a page
that loads without an error but draws an empty body.

  python3 tools/guard_pages.py . [--report out/guard_pages.txt]

Exit 1 on any finding, or when the render check cannot run (no headless Chrome): a
guard that could not look is not a pass.
"""
import argparse
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
FLOOR = 0.80


def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True)
    return p.returncode, (p.stdout or '') + (p.stderr or '')


def page_bodies(repo):
    out = []
    for dp, dn, fn in os.walk(os.path.join(repo, 'app/src/main/assets')):
        for f in sorted(fn):
            if f.endswith('.html'):
                out.append(os.path.join(dp, f))
    return sorted(out)


def body_stats(path):
    s = open(path, encoding='utf-8', errors='replace').read()
    tags = len(re.findall(r'<[a-zA-Z]', s))
    text = re.sub(r'<[^>]*>', ' ', s)
    text = re.sub(r'\s+', ' ', text).strip()
    return {'tags': tags, 'text': len(text), 'bytes': len(s)}


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--report', default='out/guard_pages.txt')
    a = ap.parse_args(argv)
    repo = a.repo
    lines, fails = [], []

    code, out = run([sys.executable, os.path.join(HERE, 'check_js_syntax.py'), repo, '--strict'])
    lines.append('== فحص صياغة الجافاسكريبت (blocking) exit=%d' % code)
    lines.extend(out.rstrip().splitlines()[-40:])
    if code != 0:
        fails.append('صفحة فيها جافاسكريبت مش بيتقرأ (check_js_syntax --strict)')

    code, out = run([sys.executable, os.path.join(HERE, 'check_pages_render.py'), repo])
    lines.append('== رسم كل صفحة في كروم (blocking) exit=%d' % code)
    lines.extend(out.rstrip().splitlines()[-60:])
    if code != 0:
        fails.append('صفحة مرسومتش أو ناقصة عن المرجع (check_pages_render)')
    elif 'no headless Chrome' in out or 'check skipped' in out:
        fails.append('الفحص البصري ماحصلش: مفيش كروم على الجهاز، والحراسة مش بتعدّي من غير ما تبص')

    baseline_path = os.path.join(HERE, 'page_render_baseline.json')
    baseline = {}
    if os.path.isfile(baseline_path):
        try:
            baseline = json.load(open(baseline_path, encoding='utf-8'))
        except Exception:
            baseline = {}

    lines.append('== كل صفحة: وسم/حرف/بايت (وباقي النسبة من المرجع)')
    for p in page_bodies(repo):
        rel = os.path.relpath(p, os.path.join(repo, 'app/src/main/assets')).replace(os.sep, '/')
        st = body_stats(p)
        base = baseline.get(rel) if isinstance(baseline, dict) else None
        share = ''
        if isinstance(base, dict):
            bt = base.get('text') or base.get('text_len') or 0
            if bt:
                share = '  نص %.0f%% من المرجع' % (100.0 * st['text'] / bt)
        lines.append('  %-40s وسم %5d  حرف %6d  بايت %8d%s'
                     % (rel, st['tags'], st['text'], st['bytes'], share))
        if st['tags'] < 10 or st['text'] < 200:
            fails.append('صفحة شبه فاضية: %s (%d وسم، %d حرف)' % (rel, st['tags'], st['text']))
        if isinstance(base, dict):
            bt = base.get('text') or base.get('text_len') or 0
            if bt and st['text'] < FLOOR * bt:
                fails.append('صفحة نزلت تحت %.0f%% من المرجع: %s' % (100 * FLOOR, rel))

    lines.append('')
    if fails:
        lines.append('guard_pages: BUILD STOPPED')
        for f in fails:
            lines.append('  - ' + f)
    else:
        lines.append('guard_pages: كل الصفحات بتتقرأ وبترسم')
    text = '\n'.join(lines) + '\n'
    try:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        open(a.report, 'w', encoding='utf-8').write(text)
    except Exception:
        pass
    print(text)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
