#!/usr/bin/env python3
"""Build tools/ui_assert.json: the on-device half of the ui manifest.

tools/ui_manifest.json is static. It reads an apk or an assets tree and counts what is
there, so it can see a page disappear, a counter array come out of the source, a button
lose its label. It cannot see whether the app actually puts those things on the screen,
and it cannot see a java-only feature that no asset mentions at all.

These assertions close that gap. Each one names a screen, how to open it, and what the
device has to show; tools/run_ui_assert.py walks them on the emulator and fails the leg
when one does not hold.

Every expected string is read out of the shipped assets and the manifest at generation
time, never typed here, so this file cannot drift from what the app really has:

  python3 tools/gen_ui_assert.py --assets app/src/main/assets
  python3 tools/gen_ui_assert.py --assets app/src/main/assets --json   # the object only
"""
import argparse
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
MANIFEST = os.path.join(HERE, 'ui_manifest.json')
OUT = os.path.join(HERE, 'ui_assert.json')

PKG = 'com.fathyoman.awrad'
SNIP = 30          # characters in a text snippet: long enough to be that page's own line
MIN_LINE = 40      # a line shorter than this is a heading, not a sentence to look for

# The screens Main named: the daily wird page, a book page, the awliya page, the tools
# page and the menu. almotr rides with the daily wird page: it is the second page the
# inline counters belong to, so it is the second place a silent removal shows up.
SCREENS = [
    # long: the page is taller than the screen on purpose (thousands of characters of text), so
    # if the walker's swipes never moved it, the walker failed - not the app. The runner uses
    # this to put those checks under HARNESS instead of reporting them as app failures.
    ('wazefa', {'activity': '.PageActivity', 'extras': {'page': 'wazefa'}, 'scroll': True,
                'long': True}),
    ('almotr', {'activity': '.PageActivity', 'extras': {'page': 'almotr'}, 'scroll': True,
                'long': True}),
    ('a18', {'activity': '.PageActivity', 'extras': {'page': 'a18'}, 'scroll': True,
             'long': True}),
    ('awliya', {'activity': '.AwliyaActivity', 'extras': {}, 'scroll': False,
                'js': "(function(){return JSON.stringify({t:document.title,"
                      "imgs:document.images.length,"
                      "links:document.querySelectorAll('a').length,"
                      "txt:(document.body.innerText||'').length});})()"}),
    ('tools', {'activity': '.ToolsActivity', 'extras': {}, 'scroll': False, 'wait': 60}),
    ('menu', {'activity': '.MenuActivity', 'extras': {}, 'scroll': True}),
]

CRASH = ['keeps stopping', 'has stopped', 'Unfortunately']


def norm(s):
    return re.sub(r'\s+', ' ', s or '').strip()


def lines_of(path):
    try:
        raw = open(path, encoding='utf-8').read()
    except OSError:
        return []
    return [norm(l) for l in raw.splitlines()]


def snippets(text_path, want):
    """Pick short, single-line excerpts of a page's own text, skipping the title.

    The first line of a page's text is the title, and the app draws it as a banner image
    (the wazefa screenshot on the emulator shows the title inside the image), so a check
    for it as text can never pass. Start at the second line: that one is the first line
    the page actually renders as a text block.
    """
    all_l = [l for l in lines_of(text_path) if l]
    ls = [l for l in all_l[1:] if len(l) >= MIN_LINE]
    if not ls:
        return []
    picks = [ls[0], ls[len(ls) // 2], ls[-1]][:want]
    out = []
    for p in picks:
        s = p[:SNIP].strip()
        if len(s) >= 10 and s not in out:
            out.append(s)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--assets', default=os.path.join(ROOT, 'app/src/main/assets'))
    ap.add_argument('--manifest', default=MANIFEST)
    ap.add_argument('--out', default=OUT)
    ap.add_argument('--json', action='store_true', help='print the object, write nothing')
    a = ap.parse_args()

    man = json.load(open(a.manifest, encoding='utf-8'))
    counters = (man.get('code_features', {}).get('inline_counters', {}) or {}).get('pages', {})

    pages = {}
    p2 = os.path.join(a.assets, 'pages2.json')
    if os.path.exists(p2):
        pages = json.load(open(p2, encoding='utf-8')).get('pages', {})

    checks = []
    notes = []

    def add(cid, screen, kind, value=None, **kw):
        c = {'id': cid, 'screen': screen, 'kind': kind}
        if value is not None:
            c['value'] = value
        c.update(kw)
        checks.append(c)

    # ---- the two counter pages -------------------------------------------------
    # "من <target>" is produced by PageActivity.inlineCounter only: it appears nowhere in
    # the assets (checked), so seeing it on the device proves the java path is live.
    for pid, screen in (('wazefa', 'wazefa'), ('almotr', 'almotr')):
        add(screen + '.open', screen, 'open')
        spec = counters.get(pid) or []
        seen = []
        for block, target in spec:
            t = 'من %d' % target
            if t in seen:
                continue
            seen.append(t)
            add('%s.counter.%d' % (screen, target), screen, 'text_exact', t,
                why='inline counter block %d: PageActivity.INLINE_COUNTERS["%s"]' % (block, pid))
        if not spec:
            notes.append('%s: the manifest carries no inline counter spec' % pid)
        for want in ('سبح', 'إعادة'):
            add('%s.button.%s' % (screen, want), screen, 'text_exact', want,
                why='PageActivity.counterButton label on the inline counter')
        page = pages.get(pid) or {}
        texts = page.get('texts') or []
        if texts:
            f = texts[0].get('file')
            if f:
                for i, s in enumerate(snippets(os.path.join(a.assets, f), 2)):
                    add('%s.text.%d' % (screen, i), screen, 'text', s,
                        why='a line of %s' % f)
        else:
            notes.append('%s: no page text in %s (assets not downloaded?)' % (pid, p2))
        for other, oid in (('wazefa', 'من 66'), ('almotr', 'من 129')):
            if other != pid:
                add('%s.no-counter-of-%s' % (screen, other), screen, 'absent_exact', oid,
                    why='the counters stay on their own page')
        for i, c in enumerate(CRASH):
            add('%s.no-crash.%d' % (screen, i), screen, 'absent', c)

    # ---- a book page: it must have its text and none of the counters ------------
    add('a18.open', 'a18', 'open')
    page = pages.get('a18') or {}
    texts = page.get('texts') or []
    if texts and texts[0].get('file'):
        for i, s in enumerate(snippets(os.path.join(a.assets, texts[0]['file']), 3)):
            add('a18.text.%d' % i, 'a18', 'text', s, why='a line of %s' % texts[0]['file'])
    else:
        notes.append('a18: no page text in %s (assets not downloaded?)' % p2)
    for v in ('سبح', 'إعادة', 'من 66', 'من 129'):
        add('a18.no-counter-%s' % v.replace(' ', '-'), 'a18', 'absent_exact', v,
            why='a416219 took the counters off the book pages; they must not come back there')
    for i, c in enumerate(CRASH):
        add('a18.no-crash.%d' % i, 'a18', 'absent', c)

    # ---- the awliya page: a web page, so the facts come from the page itself ----
    add('awliya.open', 'awliya', 'open')
    title = ''
    idx = os.path.join(a.assets, 'awliya/index.html')
    if os.path.exists(idx):
        m = re.search(r'<title>([^<]*)', open(idx, encoding='utf-8').read())
        title = norm(m.group(1)) if m else ''
    if title:
        add('awliya.title', 'awliya', 'js_fact', key='t', eq=title,
            why='the page title in awliya/index.html')
    else:
        notes.append('awliya: no <title> in the assets (assets not downloaded?)')
    add('awliya.images', 'awliya', 'js_fact', key='imgs', min=1, why='the wali photos render')
    add('awliya.links', 'awliya', 'js_fact', key='links', min=3, why='the index has entries to open')
    add('awliya.text', 'awliya', 'js_fact', key='txt', min=200, why='the page is not blank')
    for i, c in enumerate(CRASH):
        add('awliya.no-crash.%d' % i, 'awliya', 'absent', c)

    # ---- the tools page: it is a WebView, so the proof it loaded is its own log --
    add('tools.open', 'tools', 'open')
    add('tools.loaded', 'tools', 'log', 'page=', tag='AWRTOOLS',
        why='ToolsActivity.onPageFinished logs the url it really loaded')
    for i, c in enumerate(CRASH):
        add('tools.no-crash.%d' % i, 'tools', 'absent', c)

    # ---- the menu: it opens, its rows are there, and it carries no counters -----
    add('menu.open', 'menu', 'open')
    add('menu.burger', 'menu', 'text', 'القائمة', why='MenuActivity sets that content description')
    add('menu.rows', 'menu', 'node_class_min', 'android.widget.ImageView', min=5,
        why='the menu rows are images')
    add('menu.no-counter', 'menu', 'absent_exact', 'سبح')
    for i, c in enumerate(CRASH):
        add('menu.no-crash.%d' % i, 'menu', 'absent', c)

    doc = {
        'assert_version': 1,
        'pkg': PKG,
        'note': ('What the app must show on a device. Generated by tools/gen_ui_assert.py '
                 'from tools/ui_manifest.json and the shipped assets; run by '
                 'tools/run_ui_assert.py on the emulator.'),
        'manifest_counts': man.get('counts'),
        'screens': {name: cfg for name, cfg in SCREENS},
        'checks': checks,
        'notes': notes,
    }

    if a.json:
        json.dump(doc, sys.stdout, ensure_ascii=False, indent=1)
        print()
        return 0
    with open(a.out, 'w', encoding='utf-8') as f:
        json.dump(doc, f, ensure_ascii=False, indent=1)
        f.write('\n')
    print('wrote %s: %d checks over %d screens' % (a.out, len(checks), len(doc['screens'])))
    for n in notes:
        print('  note:', n)
    return 0


if __name__ == '__main__':
    sys.exit(main())
