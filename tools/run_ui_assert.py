#!/usr/bin/env python3
"""Run tools/ui_assert.json on an emulator and fail when a screen has lost something.

This is the half of the ui manifest that looks at the device instead of the tree. It
launches each screen by itself, walks the page, and checks what the app really renders.

  python3 tools/run_ui_assert.py                 # all screens, evidence into results/
  python3 tools/run_ui_assert.py --list          # print the checks, touch no device
  python3 tools/run_ui_assert.py --only wazefa,a18

Exit 0 every check passed. Exit 1 at least one check failed. Exit 2 the harness could not
run the check at all (no adb, no device, a screen that never came up) - a check that could
not run is not a pass, and the log says which it was.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
ASSERT = os.path.join(HERE, 'ui_assert.json')

FAILS = []
PASSES = []
HARNESS = []


def adb(*args, timeout=60):
    try:
        p = subprocess.run(['adb'] + list(args), capture_output=True, text=True, timeout=timeout)
        return p.stdout or ''
    except (OSError, subprocess.SubprocessError) as e:
        HARNESS.append('adb %s: %s' % (' '.join(args), e))
        return ''


def focused():
    out = adb('shell', 'dumpsys', 'window')
    for line in out.splitlines():
        if 'mCurrentFocus' in line:
            return line.strip()
    return ''


def norm(s):
    s = (s or '').replace('&#10;', ' ').replace('&amp;', '&').replace('&lt;', '<')
    s = s.replace('&gt;', '>').replace('&quot;', '"').replace('&apos;', "'")
    return re.sub(r'\s+', ' ', s).strip()


def dump_nodes():
    """Every node on the current screen: (class, text, desc). Empty when the dump failed."""
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    xml = adb('exec-out', 'cat', '/sdcard/ui.xml')
    if not xml.strip():
        return []
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return []
    out = []
    for n in root.iter('node'):
        out.append((n.get('class', ''), norm(n.get('text', '')), norm(n.get('content-desc', ''))))
    return out


def launch(pkg, cfg, extra=None):
    """Force-stop, open the activity, wait until it holds the focus."""
    act = cfg['activity']
    if not act.startswith('.'):
        act = '.' + act
    adb('shell', 'am', 'force-stop', pkg)
    time.sleep(1)
    cmd = ['shell', 'am', 'start', '-n', '%s/%s' % (pkg, act)]
    for k, v in (cfg.get('extras') or {}).items():
        cmd += ['--es', str(k), str(v)]
    for k, v in (extra or {}).items():
        cmd += ['--es', str(k), str(v)]
    adb(*cmd)
    # a screen that builds a 4.4 MB WebView needs longer than a plain list: the tools page
    # was still starting at 20s on the emulator and the first version called that a failure.
    for _ in range(int(cfg.get('wait', 25))):
        time.sleep(1)
        if pkg in focused():
            time.sleep(2)   # let the first layout settle before the first dump
            return True
    return False


def walk(cfg):
    """Scroll to the bottom of the screen, dumping as it goes, and keep every node seen.

    A book page is a long column: wazefa's first block alone is 9,191 characters, about 25
    screens at 20sp on a 320x640 emulator. The first version dumped every swipe of a short
    scroll and never reached the counters, which is how 24 checks failed on a build that
    was correct. So: a fast fling each time, a dump every third fling, and enough flings to
    cross a 25,000-character page.
    """
    seen = []
    hashes = []
    steps = 90 if cfg.get('scroll') else 1
    size = adb('shell', 'wm', 'size').strip()
    m = re.search(r'(\d+)x(\d+)', size)
    w, hgt = (int(m.group(1)), int(m.group(2))) if m else (320, 640)
    for i in range(steps):
        if not cfg.get('scroll'):
            seen.extend(dump_nodes())
            break
        if i % 3 == 0 or i == steps - 1:
            nodes = dump_nodes()
            seen.extend(nodes)
            hashes.append(hash(tuple(nodes)))
            if len(hashes) >= 3 and hashes[-1] == hashes[-2] == hashes[-3]:
                break
        adb('shell', 'input', 'swipe', str(w // 2), str(hgt * 95 // 100),
            str(w // 2), str(hgt * 5 // 100), '80')
        time.sleep(0.4)
    # Did the page actually move? Every dump identical means the swipes did nothing, so the
    # walk never saw anything below the fold - and a check failing there says nothing about
    # the app. The old runner counted that as an app failure and still reported
    # "0 harness problem(s)", which is the same defect as a check that passes on a missing row.
    moved = len(set(hashes)) > 1 or not cfg.get('scroll')
    return seen, moved


def js_facts(pkg, cfg, tag='AWLDBG'):
    """The screen's own js expression, evaluated by the app itself, read back from logcat."""
    expr = cfg.get('js')
    if not expr:
        return None
    adb('logcat', '-c')
    # js runs at 9s and js2 at 17s (AwliyaActivity), so pass both: a 4 MB page is often
    # still parsing at 9s, and the later run is the one that reports real numbers.
    if not launch(pkg, cfg, {'js': expr, 'js2': expr}):
        return None
    time.sleep(22)
    out = adb('logcat', '-d')
    for line in reversed(out.splitlines()):
        if tag in line:
            body = line.split(tag, 1)[1].lstrip(' :')
            try:
                v = json.loads(body)
                if isinstance(v, str):
                    v = json.loads(v)
                if isinstance(v, dict):
                    return v
            except ValueError:
                continue
    return None


def check(kind, chk, screen_nodes, texts, descs, exact_texts, exact_descs, classes, facts, logtext):
    """Return None when the check passes, else the reason it failed."""
    v = chk.get('value')
    if kind == 'open':
        return None if screen_nodes else 'the screen came up empty'
    if kind == 'text':
        # v is a short excerpt (SNIP characters) of a text block the page renders as one
        # paragraph, so equality could never hold: it has to be found inside a node's text.
        if any(v in t for t in texts) or any(v in d for d in descs):
            return None
        return 'not on the screen: %r' % v
    if kind == 'text_exact':
        if v in exact_texts or v in exact_descs:
            return None
        return 'no element whose whole text is %r' % v
    if kind == 'absent':
        if v in texts or v in descs:
            return 'on the screen but must not be: %r' % v
        return None
    if kind == 'absent_exact':
        if v in exact_texts or v in exact_descs:
            return 'on the screen but must not be: an element whose whole text is %r' % v
        return None
    if kind == 'node_class_min':
        n = classes.get(v, 0)
        if n >= int(chk.get('min', 1)):
            return None
        return 'expected at least %s %s, saw %d' % (chk.get('min'), v, n)
    if kind == 'log':
        if v in logtext:
            return None
        return 'not in logcat under %s: %r' % (chk.get('tag'), v)
    if kind == 'js_fact':
        if facts is None:
            return 'the page never reported its facts (no %s line)' % 'AWLDBG'
        k = chk.get('key')
        if k not in facts:
            return 'the page did not report %r (got %r)' % (k, sorted(facts))
        got = facts[k]
        if 'eq' in chk:
            return None if str(got) == str(chk['eq']) else '%s is %r, expected %r' % (k, got, chk['eq'])
        if 'min' in chk:
            try:
                ok = float(got) >= float(chk['min'])
            except (TypeError, ValueError):
                return '%s is %r, not a number' % (k, got)
            return None if ok else '%s is %r, expected at least %r' % (k, got, chk['min'])
        return 'the check says neither eq nor min'
    return 'unknown check kind %r' % kind


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--asserts', default=ASSERT)
    ap.add_argument('--out', default='results')
    ap.add_argument('--only', default='')
    ap.add_argument('--list', action='store_true')
    a = ap.parse_args()

    doc = json.load(open(a.asserts, encoding='utf-8'))
    pkg = doc['pkg']
    screens = doc['screens']
    checks = doc['checks']
    only = [s for s in a.only.split(',') if s]
    if only:
        checks = [c for c in checks if c['screen'] in only]

    if a.list:
        for c in checks:
            print('%-28s %-8s %-14s %s' % (c['id'], c['screen'], c['kind'],
                                           c.get('value') or c.get('key') or ''))
        print('%d checks over %d screens' % (len(checks), len({c['screen'] for c in checks})))
        return 0

    if not adb('version'):
        print('HARNESS: adb is not available')
        return 2
    if not adb('shell', 'getprop', 'sys.boot_completed').strip().startswith('1'):
        print('HARNESS: the emulator is not booted')
        return 2

    os.makedirs(a.out, exist_ok=True)
    lines = []
    report = {'screens': {}, 'checks': []}

    for name in dict.fromkeys(c['screen'] for c in checks):
        cfg = screens.get(name)
        if cfg is None:
            HARNESS.append('%s: no screen definition' % name)
            continue
        mine = [c for c in checks if c['screen'] == name]
        print('== screen %s (%s)' % (name, cfg['activity']))

        adb('logcat', '-c')
        if not launch(pkg, cfg):
            with open(os.path.join(a.out, 'ui-assert-%s.logcat.txt' % name), 'w',
                      encoding='utf-8') as f:
                f.write(adb('logcat', '-d', '-t', '200'))
            for c in mine:
                FAILS.append((c['id'], 'the screen never came up (focus: %s)' % focused()))
            HARNESS.append('%s: the activity never reached the foreground' % name)
            continue

        shot = os.path.join(a.out, 'ui-assert-%s.png' % name)
        with open(shot, 'wb') as f:
            f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'],
                                   capture_output=True).stdout or b'')
        nodes, moved = walk(cfg)
        texts = {t for _, t, _ in nodes if t}
        descs = {d for _, _, d in nodes if d}
        classes = {}
        for cls, _, _ in nodes:
            classes[cls] = classes.get(cls, 0) + 1
        logtext = adb('logcat', '-d')

        facts = js_facts(pkg, cfg) if any(c['kind'] == 'js_fact' for c in mine) else None
        if facts is not None:
            # the js launch replaced the screen: take its nodes as the screen
            nodes = dump_nodes()
            texts = {t for _, t, _ in nodes if t}
            descs = {d for _, _, d in nodes if d}
            classes = {}
            for cls, _, _ in nodes:
                classes[cls] = classes.get(cls, 0) + 1

        # keep what the walker actually saw, so the next failure can be read instead of guessed
        with open(os.path.join(a.out, 'ui-assert-%s.nodes.txt' % name), 'w',
                  encoding='utf-8') as f:
            for t in sorted(texts):
                f.write(t.replace('\n', ' ') + '\n')
        blocked = None
        if cfg.get('long') and not moved:
            blocked = ('the page never scrolled: every dump was identical, so nothing below '
                       'the fold was seen')
            HARNESS.append('%s: %s' % (name, blocked))
            print('   HARNESS %s: %s' % (name, blocked))
        report['screens'][name] = {'nodes': len(nodes), 'facts': facts, 'shot': shot,
                                   'moved': moved}
        for c in mine:
            why = check(c['kind'], c, nodes, texts, descs,
                        {t for _, t, _ in nodes if t}, {d for _, _, d in nodes if d},
                        classes, facts, logtext)
            if why is None:
                PASSES.append(c['id'])
                lines.append('PASS %s' % c['id'])
                print('   PASS %s' % c['id'])
            elif blocked:
                HARNESS.append('%s: %s' % (c['id'], blocked))
                lines.append('HARNESS %s: %s (%s)' % (c['id'], why, blocked))
                print('   HARNESS %s: %s' % (c['id'], why))
            else:
                FAILS.append((c['id'], why))
                lines.append('FAIL %s: %s' % (c['id'], why))
                print('   FAIL %s: %s' % (c['id'], why))
            report['checks'].append({'id': c['id'], 'screen': name, 'kind': c['kind'],
                                     'value': c.get('value') or c.get('key'),
                                     'result': ('pass' if why is None else
                                                ('harness' if blocked else 'fail')),
                                     'why': why})

    summary = ('ui asserts: %d passed, %d failed, %d harness problem(s), %d screens'
               % (len(PASSES), len(FAILS), len(HARNESS), len(report['screens'])))
    print(summary)
    for cid, why in FAILS:
        print('FAILED %s: %s' % (cid, why))
    for h in HARNESS:
        print('HARNESS: %s' % h)

    with open(os.path.join(a.out, 'ui-assert.txt'), 'w', encoding='utf-8') as f:
        f.write(summary + '\n' + '\n'.join(lines) + '\n')
        for cid, why in FAILS:
            f.write('FAILED %s: %s\n' % (cid, why))
        for h in HARNESS:
            f.write('HARNESS: %s\n' % h)
    report['summary'] = {'passed': len(PASSES), 'failed': len(FAILS), 'harness': HARNESS}
    with open(os.path.join(a.out, 'ui-assert.json'), 'w', encoding='utf-8') as f:
        json.dump(report, f, ensure_ascii=False, indent=1)

    if FAILS:
        return 1
    if HARNESS:
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main())
