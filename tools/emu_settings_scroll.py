#!/usr/bin/env python3
"""Does a settings button put the page back at the top when it is pressed?

Fathy, 10 Dec 2026 (93219795): "بعض زرار الإعدادات لما يضغط عليها الصفحة تطلع لفوق" - some
settings buttons send the page back to the top. He did not name them, and there are 25 places
that rebuild the page (SettingsActivity.recreate()), so the device names them instead of asking
him to remember.

How it measures, without touching the app: the page is dumped before and after the tap, and
every node carries its screen bounds. A label that sat at y0 with the page at the top is at y0
again exactly when the page is back at the top, so the anchor's y after the rebuild is the
answer, and the tapped row's own y says whether the position was kept.

Diagnostic only: it prints, it never fails the leg (the caller ignores its exit code).

  python3 tools/emu_settings_scroll.py            # uses adb from PATH
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = 'com.fathyoman.awrad'
ACT = '.SettingsActivity'

# Toggle rows, which all go through SettingsActivity.toggleRow (:474-486: toggle.run(); recreate()).
# They need no admin session, so the emulator can reach them.
TARGETS = [
    'الوضع الليلي',
    'ملء الشاشة أثناء القراءة',
    'إبقاء الشاشة مضاءة',
    'تنبيه الصلاة',
    'الأذان عند دخول الوقت',
    'تحديث تلقائي بالواي فاي',
]

BOUNDS = re.compile(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]')


def adb(*args, timeout=60):
    return subprocess.run(['adb'] + list(args), capture_output=True, text=True,
                          timeout=timeout).stdout


def focused():
    out = adb('shell', 'dumpsys', 'window')
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ ([^/]+)/(\S+)\}', out)
    return (m.group(1), m.group(2)) if m else ('', '')


def launch(wait=40):
    adb('shell', 'am', 'force-stop', PKG)
    adb('shell', 'am', 'start', '-n', '%s/%s%s' % (PKG, PKG, ACT))
    for _ in range(wait):
        time.sleep(1)
        if focused()[0] == PKG:
            time.sleep(2)
            return True
    return False


def dump():
    """[(text, x_center, y_center, y_top)] for every node with text, in screen order."""
    adb('shell', 'uiautomator', 'dump', '/sdcard/sc.xml')
    raw = adb('shell', 'cat', '/sdcard/sc.xml')
    i = raw.find('<?xml')
    if i < 0:
        return []
    try:
        root = ET.fromstring(raw[i:])
    except ET.ParseError:
        return []
    out = []
    for n in root.iter('node'):
        t = (n.get('text') or '').strip()
        if not t:
            continue
        m = BOUNDS.match(n.get('bounds') or '')
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        out.append((t, (x1 + x2) // 2, (y1 + y2) // 2, y1))
    return out


def find(nodes, text):
    for t, x, y, top in nodes:
        if t == text:
            return (x, y, top)
    return None


def screen_h():
    m = re.search(r'(\d+)x(\d+)', adb('shell', 'wm', 'size'))
    return (int(m.group(1)), int(m.group(2))) if m else (320, 640)


# The first run swiped from 92% to 12% of the screen and never moved the page: 92% of 640 is
# inside the fixed save bar at the bottom, which is outside the ScrollView. 75% to 25% is inside
# the list on both ends.
def fling_down(w, h, times=1):
    for _ in range(times):
        adb('shell', 'input', 'swipe', str(w // 2), str(h * 75 // 100),
            str(w // 2), str(h * 25 // 100), '90')
        time.sleep(0.5)


def to_top(w, h):
    for _ in range(40):
        adb('shell', 'input', 'swipe', str(w // 2), str(h * 25 // 100),
            str(w // 2), str(h * 75 // 100), '90')
        time.sleep(0.15)


def probe(w, h):
    if not launch():
        print('settings-scroll: the settings screen never came to the front')
        return 1
    nodes = dump()
    if not nodes:
        print('settings-scroll: the first dump was empty, nothing to measure')
        return 1
    # The anchor: a row label that sits on screen exactly when the page is at the top. Its y in
    # this dump (page at the top, cold) is y0.
    anchor = None
    for label in TARGETS:
        hit = find(nodes, label)
        if hit:
            anchor = (label, hit[2])
            break
    if anchor is None:
        anchor = (nodes[0][0], nodes[0][3])
    y0 = anchor[1]
    print('settings-scroll: anchor %r at y=%d with the page at the top' % anchor)
    print('settings-scroll: %d rows to press, one app process for all of them' % len(TARGETS))
    top_count = 0
    measured = 0
    for label in TARGETS:
        # One process throughout on purpose: the bug lives in a rebuild inside a live activity,
        # and a fresh process would reset the memory the rebuild uses.
        to_top(w, h)
        hit = None
        for _ in range(0, 24):
            nodes = dump()
            hit = find(nodes, label)
            if hit:
                break
            fling_down(w, h, 1)
        if not hit:
            seen = sorted({t for t, _, _, _ in nodes})[:12]
            print('settings-scroll: %s: never came on screen, skipped (last dump had: %s)'
                  % (label, ' | '.join(seen)))
            continue
        tap_x, tap_y, tap_top = hit
        before_anchor = find(nodes, anchor[0])
        adb('shell', 'input', 'tap', str(tap_x), str(tap_y))
        time.sleep(4)
        after = dump()
        a = find(after, anchor[0])
        row = find(after, label)
        at_top = a is not None and abs(a[2] - y0) <= 8
        measured += 1
        if at_top:
            top_count += 1
        print('settings-scroll: %s: tapped at y=%d (anchor was %s), after the rebuild anchor %s, '
              'row %s -> %s'
              % (label, tap_top,
                 ('y=%d' % before_anchor[2]) if before_anchor else 'off screen',
                 ('y=%d' % a[2]) if a else 'off screen',
                 ('y=%d' % row[2]) if row else 'off screen',
                 'BACK TO THE TOP' if at_top else 'kept its place'))
    print('settings-scroll: %d of %d pressed rows put the page back at the top'
          % (top_count, measured))
    return 0


def main():
    w, h = screen_h()
    return probe(w, h)


if __name__ == '__main__':
    sys.exit(main())
