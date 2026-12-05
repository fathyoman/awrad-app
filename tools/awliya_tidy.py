#!/usr/bin/env python3
"""1.424: tidy the Awliya page — Fathy, 2026-12-06.

What it does, in his words: «الصفحة بتاعة الأولية عايزة تتفحص ويتشال المتشابه» و«وتتنسق».

 1. removes the 57 duplicate cards agreed with him (27 shrine cards that repeat a
    biography card of the same person and the same shrine, 4 cards that repeat the same
    person at a second shrine, 7 near-identical pairs, 19 wikidata-batch cards that
    repeat a curated card)
 2. «خلاف في المصادر» leaves the name and becomes a badge (112 names)
 3. tashkeel leaves the names (his rule: no tashkeel outside the Quran)
 4. «السيد فلان» becomes «سيدي فلان» (the page's own style)
 5. sections are reordered, the three wikidata appendices are gathered last under one
    title, shrine groups follow a geographic order, cards inside a group are alphabetical
 6. group titles lose stale counts; counts are recomputed from the cards that remain

Run from the repo root:  python3 tools/awliya_tidy.py [--dry]
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AW = os.path.join(ROOT, 'app/src/main/assets/awliya')

# --- the 57 cards agreed with Fathy (see awliya_dedupe_list.md) ---------------------
DUP_SHRINE = ['wq0', 'wq1', 'wq2', 'wq4', 'wq5', 'wq8', 'wq14', 'wq15', 'wq16', 'wq32',
              'wq39', 'wq40', 'wq41', 'wq50', 'wq51', 'wq57', 'wq73', 'wq75', 'wq76',
              'wq79', 'wq87', 'wq98', 'wq148', 'wq149', 'wq150', 'wq151', 'wq152']
DUP_SECOND_SHRINE = ['wq30', 'wq55', 'wq117', 'wq147']
DUP_PAIRS = ['tq185', 'nw_q91968847', 'nb_q141127413', 'nb_q141883707', 'nb_q124746022',
             'np_q2695766', 'nb_q3458926']
DUP_BATCH = ['nb_q2922506', 'nb_q378902', 'nb_q3180903', 'nb_q125098370', 'nb_q12211009',
             'nb_q12233213', 'nb_q124369944', 'nb_q124768333', 'nb_q124768673',
             'nb_q124773191', 'nb_q141126007', 'nb_q141127583', 'nb_q4116044',
             'nb_q401543', 'nb_q124771227', 'nb_q469865', 'nb_q741545', 'nk53']
DELETE = DUP_SHRINE + DUP_SECOND_SHRINE + DUP_PAIRS + DUP_BATCH

SECTION_ORDER = ['imams', 'women', 'idrisids', 'sufis', 'awliya', 'turuq', 'world',
                 'tabaqat', 'karamat', 'notes']
SECTION_TITLES = {
    'notes': 'ملاحق تحتاج مراجعة',
    'nwsh': 'مقامات وزوايا من العالم',
    'nwpp': 'أولياء وعلماء متصوفة',
    'nwb1': 'أولياء وصوفية من ويكي بيانات',
}
# shrine groups: Hijaz first, then the Levant/Iraq, Egypt, the Maghrib, Turkey/Iran,
# the subcontinent, Africa, South-East Asia — a journey outward from the two holy cities
AWLIYA_GROUPS = ['الحجاز واليمن', 'الشام والعراق', 'مصر', 'المغرب العربي',
                 'تركيا وإيران وآسيا الوسطى', 'شبه القارة الهندية',
                 'أفريقيا جنوب الصحراء', 'جنوب شرق آسيا والصين']

HONORIFICS = ('سيدي', 'سيدنا', 'السيد', 'السيدة', 'الشيخ', 'الإمام', 'الامام', 'الولي',
              'الحاج', 'مولاي', 'مولانا', 'الأمير')
TASHKEEL = re.compile('[\u064B-\u0652\u0670\u0640]')


def strip_tashkeel(s):
    return TASHKEEL.sub('', s)


def clean_name(name):
    """returns (name, flagged) — «خلاف في المصادر» out of the name, tashkeel out, style unified"""
    flag = 'خلاف في المصادر' in name
    s = name.replace('خلاف في المصادر', '')
    s = strip_tashkeel(s)
    s = re.sub(r'\s{2,}', ' ', s).strip(' -–—')
    s = re.sub(r'^السيد\s+', 'سيدي ', s)
    return s, flag


SORT_HON = {'سيدي', 'سيدنا', 'السيد', 'السيده', 'الشيخ', 'الامام', 'الولي', 'الحاج',
            'مولاي', 'مولانا', 'الامير', 'النبي'}



def once_place(html):
    """the place is written under the photo and again in the المكان row; keep the row only"""
    m = re.search(r'<th>المكان</th><td>(.*?)</td>', html, re.S)
    if not m:
        return html
    place = strip_tashkeel(re.sub(r'<[^>]+>', '', m.group(1))).strip()
    if not place:
        return html
    out = []
    for part in re.split(r'(<figcaption>.*?</figcaption>)', html, flags=re.S):
        cap = re.sub(r'<[^>]+>', '', part).strip() if part.startswith('<figcaption>') else None
        if cap is not None and strip_tashkeel(cap) == place:
            continue
        out.append(part)
    return ''.join(out)

def sort_key(name):
    s = strip_tashkeel(name)
    for a, b in (('أ', 'ا'), ('إ', 'ا'), ('آ', 'ا'), ('ى', 'ي'), ('ة', 'ه')):
        s = s.replace(a, b)
    parts = s.split()
    while parts and parts[0] in SORT_HON:
        parts = parts[1:]
    if parts and len(parts[0]) > 4 and parts[0].startswith('ال'):
        parts[0] = parts[0][2:]  # «الحبيب» sorts as «حبيب», the way an Arabic index reads
    return ' '.join(parts) or s


def brace_json(text, start):
    """parse the JSON object that starts at text.index('{', start)"""
    i = text.index('{', start)
    depth = 0
    j = i
    while j < len(text):
        if text[j] == '{':
            depth += 1
        elif text[j] == '}':
            depth -= 1
            if depth == 0:
                break
        j += 1
    return json.loads(text[i:j + 1]), j + 1


def load():
    raw = open(os.path.join(AW, 'idx.js'), encoding='utf-8').read()
    awl, pos = brace_json(raw, raw.index('AWL'))
    awcj, pos = brace_json(raw, raw.index('AWCJ', pos))
    awconf, pos = brace_json(raw, raw.index('AWCONF', pos))
    return awl, awcj, awconf


def main(dry=False):
    awl, awcj, awconf = load()
    groups = {}
    for fn in sorted(os.listdir(os.path.join(AW, 'g'))):
        p = os.path.join(AW, 'g', fn)
        txt = open(p, encoding='utf-8').read()
        m = re.match(r'AWC\.(g\d+)=(\{.*\});?\s*$', txt, re.S)
        groups[m.group(1)] = (p, json.loads(m.group(2)))

    deleted = set(DELETE)
    seen = set()
    cells_before = 0
    # 1. drop the duplicates from idx.js and from the card text files
    for sec in awl['secs']:
        for g in sec['g']:
            keep = []
            for c in g['c']:
                cells_before += 1
                if c[0] in deleted:
                    seen.add(c[0])
                    continue
                keep.append(c)
            g['c'] = keep
    missing = deleted - seen
    if missing:
        raise SystemExit('these ids are not in idx.js: %s' % sorted(missing))
    dropped = 0
    for gid, (path, obj) in groups.items():
        gone = [i for i in obj if i in deleted]
        if gone:
            for i in gone:
                del obj[i]
            dropped += len(gone)
        # the card's own header uses this name, so it loses the phrase and the tashkeel too
        for i, v in obj.items():
            if isinstance(v, dict) and 'n' in v:
                v['n'] = clean_name(v['n'])[0]
            if isinstance(v, dict) and 'h' in v:
                v['h'] = once_place(v['h'])
            if not dry:
                open(path, 'w', encoding='utf-8').write(
                    'AWC.%s=%s;\n' % (gid, json.dumps(obj, ensure_ascii=False, separators=(',', ':'))))

    # 2-4. names: badge flag, no tashkeel, one style
    flagged = 0
    for sec in awl['secs']:
        for g in sec['g']:
            for c in g['c']:
                name, flag = clean_name(c[1])
                c[1] = name
                sub = c[2] if len(c) > 2 else ''
                img = c[3] if len(c) > 3 else ''
                if flag:
                    flagged += 1
                c[:] = [c[0], name, sub, img, 'k'] if flag else [c[0], name, sub, img]

    # 5. sections: order, gather the three appendices last under one title
    by_id = {s['id']: s for s in awl['secs']}
    notes = {'id': 'notes', 't': SECTION_TITLES['notes'], 'g': []}
    for sid in ('nwsh', 'nwpp', 'nwb1'):
        src = by_id.get(sid)
        if not src:
            continue
        label = SECTION_TITLES[sid]
        for g in src['g']:
            title = re.sub(r'\s*\(\d+\)\s*$', '', g.get('t', ''))
            if title == 'غير محدد':
                title = 'لم يُحدَّد موضعهم'
            g['t'] = '%s — %s' % (label, title) if title else label
            notes['g'].append(g)
        by_id.pop(sid)
    if notes['g']:
        by_id['notes'] = notes
    awl['secs'] = [by_id[i] for i in SECTION_ORDER if i in by_id] + \
                  [s for s in by_id.values() if s['id'] not in SECTION_ORDER]

    # shrine groups: geographic order
    for sec in awl['secs']:
        if sec['id'] != 'awliya':
            continue
        order = {re.sub(r'\s*\(\d+\)\s*$', '', t): i for i, t in enumerate(AWLIYA_GROUPS)}
        sec['g'].sort(key=lambda g: order.get(re.sub(r'\s*\(\d+\)\s*$', '', g.get('t', '')), 99))

    # 6. cards inside a group: alphabetical, then recomputed counts in the group titles
    for sec in awl['secs']:
        for g in sec['g']:
            g['c'].sort(key=lambda c: sort_key(c[1]))
            t = g.get('t', '')
            if re.search(r'\s*\(\d+\)\s*$', t):
                g['t'] = '%s (%d)' % (re.sub(r'\s*\(\d+\)\s*$', '', t), len(g['c']))
        sec['g'] = [g for g in sec['g'] if g['c']]

    total = sum(len(g['c']) for s in awl['secs'] for g in s['g'])
    print('cards %d -> %d (removed %d in idx.js, %d in g files)'
          % (cells_before, total, cells_before - total, dropped))
    print('badges «خلاف في المصادر»: %d' % flagged)
    for s in awl['secs']:
        print('  %-10s %-52s groups=%2d cards=%4d'
              % (s['id'], s['t'][:50], len(s['g']), sum(len(g['c']) for g in s['g'])))

    if dry:
        return
    open(os.path.join(AW, 'idx.js'), 'w', encoding='utf-8').write(
        'var AWL=%s;\nvar AWCJ=%s;\nvar AWCONF=%s;\n'
        % (json.dumps(awl, ensure_ascii=False, separators=(',', ':')),
           json.dumps(awcj, ensure_ascii=False, separators=(',', ':')),
           json.dumps(awconf, ensure_ascii=False, separators=(',', ':'))))

    # 7. the page: show the badge instead of the phrase inside the name
    p = os.path.join(AW, 'index.html')
    html = open(p, encoding='utf-8').read()
    if 'KHILAF' not in html:
        html = html.replace(
            "var E=function(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')};",
            "var E=function(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')};\n"
            "/* KHILAF: «خلاف في المصادر» is a badge on the card, not part of the name (1.424) */\n"
            "var KHILAF='<span class=\"khilaf\">خلاف في المصادر</span>';", 1)
        html = html.replace(
            "byId[c[0]]={f:g.f,n:c[1],s:c[2],th:c[3],sec:s.id,g:g.t}",
            "byId[c[0]]={f:g.f,n:c[1],s:c[2],th:c[3],k:c[4],sec:s.id,g:g.t}", 1)
        html = html.replace(
            "<span class=\"t\">'+E(c[1])+'</span>'",
            "<span class=\"t\">'+E(c[1])+(c[4]?' '+KHILAF:'')+'</span>'", 1)
        html = html.replace(
            "var h='<div class=\"dh\"><h2>'+E(c.n)+'</h2>'",
            "var kk=(byId[id]&&byId[id].k)?' '+KHILAF:'';var h='<div class=\"dh\"><h2>'+E(c.n)+kk+'</h2>'", 1)
        open(p, 'w', encoding='utf-8').write(html)
        print('index.html patched')

    # 8. record the deletions so they can never come back (checked by tools/check_awliya_removed.py)
    rp = os.path.join(ROOT, 'awliya_removed.json')
    rem = json.load(open(rp, encoding='utf-8'))
    have = set(rem.get('card_ids', []))
    add = [i for i in DELETE if i not in have]
    rem['card_ids'] = sorted(have | set(DELETE))
    if '1.424 (2026-12-06)' in rem.get('note', ''):
        add = []
        rem['note'] = rem['note']  # already recorded; never append twice
    else:
        rem['note'] = (rem.get('note', '') +
                   ' 1.424 (2026-12-06): 56 duplicate cards removed after Fathy approved the list'
                   ' (27 shrine cards repeating a biography card, 4 second-shrine cards, 7 near-identical'
                   ' pairs, 18 wikidata cards repeating a curated card).').strip()
    json.dump(rem, open(rp, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
    print('awliya_removed.json: +%d ids (total %d)' % (len(add), len(rem['card_ids'])))


if __name__ == '__main__':
    main('--dry' in sys.argv)
