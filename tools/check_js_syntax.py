#!/usr/bin/env python3
"""Syntax-check every JavaScript unit that ships inside the app.

Covers: every .js file under app/src/main/assets (and app/src/main/res/raw/*.html),
and every inline <script> in any .html there. Uses `node --check`, one unit at a time,
so a broken page is named with its file and the line inside it.

Report-only by default: a finding is printed and summarised, and the build continues.
Pass --strict to exit 1 when anything is broken.

Built after the awliya page shipped blank from 1.424 to 1.492 because of a single
`var kk=;` inside a 12 KB inline script that nothing ever parsed.
"""
import os, re, subprocess, sys, tempfile

def units(root):
    for dp, dn, fn in os.walk(os.path.join(root, 'app/src/main/assets')):
        for f in fn:
            if f.endswith('.js'):
                yield os.path.join(dp, f), None
            elif f.endswith('.html'):
                for u in inline(os.path.join(dp, f)):
                    yield u
    raw = os.path.join(root, 'app/src/main/res/raw')
    if os.path.isdir(raw):
        for f in os.listdir(raw):
            if f.endswith('.html'):
                for u in inline(os.path.join(raw, f)):
                    yield u

def inline(path):
    h = open(path, encoding='utf-8', errors='replace').read()
    for m in re.finditer(r'<script([^>]*)>(.*?)</script>', h, re.S | re.I):
        attrs, body = m.group(1), m.group(2)
        if re.search(r'\bsrc\s*=', attrs, re.I):
            continue
        if re.search(r'type\s*=\s*["\'](application/json|text/template|application/ld\+json)', attrs, re.I):
            continue
        if not body.strip():
            continue
        yield path, (h[:m.start(2)].count('\n') + 1, body)

def check(src, module=False):
    fd, tmp = tempfile.mkstemp(suffix='.mjs' if module else '.js')
    os.write(fd, src.encode('utf-8')); os.close(fd)
    try:
        r = subprocess.run(['node', '--check', tmp], capture_output=True, text=True)
    except FileNotFoundError:
        return 'node-not-found'
    finally:
        os.unlink(tmp)
    if r.returncode == 0:
        return None
    lines = [x.strip() for x in r.stderr.strip().split('\n') if x.strip()]
    return lines[-1] if lines else 'syntax error'

def main():
    root = sys.argv[1] if len(sys.argv) > 1 else '.'
    strict = '--strict' in sys.argv
    n = bad = 0
    for path, inline_unit in units(root):
        if inline_unit is None:
            src = open(path, encoding='utf-8', errors='replace').read()
            where = ''
        else:
            line, src = inline_unit
            where = ' inline script at line %d' % line
        n += 1
        err = check(src)
        if err and ('import ' in src or 'export ' in src):
            err = check(src, True)
        if err == 'node-not-found':
            print('js syntax: node is not installed here, check skipped')
            return 0
        if err:
            bad += 1
            print('JS SYNTAX  %s%s\n           %s' % (path, where, err))
    print('js syntax: %d units checked, %d broken' % (n, bad))
    return 1 if (bad and strict) else 0

if __name__ == '__main__':
    sys.exit(main())
