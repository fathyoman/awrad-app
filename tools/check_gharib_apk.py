#!/usr/bin/env python3
"""One gate for the meanings and the page map a build ships.

Every expected number is read from the tree (app/src/main/assets), never typed
into a workflow: the apk must carry exactly the cards, files and pages the tree
carries. The only fixed numbers are a catastrophe floor, far below the real
data, so a truncated data set cannot ship.

    python3 tools/check_gharib_apk.py build/awrad.apk
"""
import json
import os
import re
import sys
import zipfile

ASSETS = 'app/src/main/assets'
FLOOR_CARDS = 10000   # catastrophe floor, not an expected count
FLOOR_PAGES = 200     # catastrophe floor, not an expected count

# anchor cards: the researcher's text must survive to the apk
SENTINELS = [
    ('a18', 'أبو الحسن الشاذلي', 'علي بن عبد الله الحسني الإدريسي'),
    ('a22', 'كهيعص', 'من الحروف المقطعة في فواتح السور'),
    ('a444', 'برهان الدين أبو الإخلاص الزرقاني', 'شيخ صوفي شاذلي، أسس الفرع الإخلاصي'),
    ('a666', 'الاستِدراج', 'عند الصوفية المكر الإلهي'),
]
MARKS = re.compile('[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]')


def bare(t):
    return MARKS.sub('', t or '')


def tally(items):
    """ready = a card with a meaning and no draft flag; the source field is gone."""
    ready = sum(1 for x in items if not x.get('draft') and (x.get('m') or '').strip())
    draft = sum(1 for x in items if x.get('draft'))
    empty = sum(1 for x in items if not x.get('draft') and not (x.get('m') or '').strip())
    return ready, draft, empty


def tree_gharib():
    base = os.path.join(ASSETS, 'gharib')
    files = sorted(f for f in os.listdir(base) if f.endswith('.json') and f != 'index.json')
    out = {'files': files, 'raw': {}, 'cards': 0, 'ready': 0, 'draft': 0,
           'withcard': 0, 'withready': 0, 'empty': 0}
    for f in files:
        path = os.path.join(base, f)
        raw = open(path, 'rb').read()
        d = json.loads(raw.decode('utf-8'))
        items = d.get('items') or []
        r, dr, em = tally(items)
        out['raw'][f] = raw
        out['cards'] += len(items)
        out['ready'] += r
        out['draft'] += dr
        out['empty'] += em
        out['withcard'] += 1 if items else 0
        out['withready'] += 1 if r else 0
    return out


def apk_gharib(z):
    names = sorted(n for n in z.namelist()
                   if n.startswith('assets/gharib/') and n.endswith('.json')
                   and not n.endswith('index.json'))
    out = {'files': [os.path.basename(n) for n in names], 'raw': {}, 'cards': 0, 'ready': 0,
           'draft': 0, 'withcard': 0, 'withready': 0, 'empty': 0}
    for n in names:
        raw = z.read(n)
        d = json.loads(raw.decode('utf-8'))
        items = d.get('items') or []
        r, dr, em = tally(items)
        out['raw'][os.path.basename(n)] = raw
        out['cards'] += len(items)
        out['ready'] += r
        out['draft'] += dr
        out['empty'] += em
        out['withcard'] += 1 if items else 0
        out['withready'] += 1 if r else 0
    return out


def fail(msg):
    print('FAIL: ' + msg)
    raise SystemExit(1)


def main():
    apk = sys.argv[1] if len(sys.argv) > 1 else 'build/awrad.apk'
    if not os.path.exists(apk):
        fail('no apk at ' + apk)

    tree = tree_gharib()
    with zipfile.ZipFile(apk) as z:
        apk_gh = apk_gharib(z)
        apk_pages2 = json.loads(z.read('assets/pages2.json').decode('utf-8'))
        apk_has_pages2 = True
    print('tree: files=%d cards=%d ready=%d draft=%d withcard=%d withready=%d'
          % (len(tree['files']), tree['cards'], tree['ready'], tree['draft'],
             tree['withcard'], tree['withready']))
    print('apk:  files=%d cards=%d ready=%d draft=%d withcard=%d withready=%d'
          % (len(apk_gh['files']), apk_gh['cards'], apk_gh['ready'], apk_gh['draft'],
             apk_gh['withcard'], apk_gh['withready']))

    # the apk must carry the tree, file for file and byte for byte
    if apk_gh['files'] != tree['files']:
        only_tree = sorted(set(tree['files']) - set(apk_gh['files']))
        only_apk = sorted(set(apk_gh['files']) - set(tree['files']))
        fail('gharib file set differs: missing from apk %s, only in apk %s'
             % (only_tree[:5], only_apk[:5]))
    for f in tree['files']:
        if apk_gh['raw'][f] != tree['raw'][f]:
            fail('gharib file %s in the apk is not the tree file' % f)
    for key in ('cards', 'ready', 'draft', 'withcard', 'withready'):
        if apk_gh[key] != tree[key]:
            fail('gharib %s: apk %d != tree %d' % (key, apk_gh[key], tree[key]))
    if tree['empty']:
        fail('%d card(s) are neither draft nor carrying a meaning' % tree['empty'])

    # catastrophe floor: a truncated data set must not ship
    if tree['cards'] < FLOOR_CARDS:
        fail('only %d cards in the tree, below the floor of %d' % (tree['cards'], FLOOR_CARDS))
    if len(tree['files']) < FLOOR_PAGES:
        fail('only %d gharib files in the tree, below the floor of %d'
             % (len(tree['files']), FLOOR_PAGES))

    # the researcher's text, on four anchor cards
    for page, word, head in SENTINELS:
        raw = apk_gh['raw'].get(page + '.json')
        if raw is None:
            fail('anchor page %s is not in the apk' % page)
        items = json.loads(raw.decode('utf-8')).get('items') or []
        hit = [i for i in items if bare(i.get('w')) == bare(word)]
        if not hit:
            fail('card %s/%s is missing' % (page, word))
        if not bare(hit[0].get('m')).startswith(bare(head)):
            fail('card %s/%s is not the researcher text: %s' % (page, word, bare(hit[0].get('m'))[:50]))

    # the page map the app reads must be the tree map
    tree_pages2 = json.load(open(os.path.join(ASSETS, 'pages2.json'), encoding='utf-8'))
    if sorted(apk_pages2['pages']) != sorted(tree_pages2['pages']):
        fail('the apk pages2.json is not the tree pages2.json')
    if len(apk_pages2['menu']) != len(tree_pages2['menu']):
        fail('the apk menu has %d rows, the tree has %d'
             % (len(apk_pages2['menu']), len(tree_pages2['menu'])))

    print('OK: gharib files=%d cards=%d ready=%d draft=%d pages=%d menu=%d anchors=%d'
          % (len(tree['files']), tree['cards'], tree['ready'], tree['draft'],
             len(tree_pages2['pages']), len(tree_pages2['menu']), len(SENTINELS)))


if __name__ == '__main__':
    main()
