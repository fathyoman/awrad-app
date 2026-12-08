#!/usr/bin/env python3
"""Item 6: drop the page-text folders no page opens any more.

Every text folder under assets/text that no page in pages.json / pages2.json refers to is
dead weight inside the apk (the audit found eleven of them still shipping after their
pages were deleted). This deletes a folder only when the change list names it, and it
takes the folder's records out of manifest.json in the same pass, so the app's own
original-text check stays complete; check_manifest.py runs right after and stops the
build if anything is left dangling.

  python3 tools/prune_orphan_text.py . --list changes/2.00.json           # report only
  python3 tools/prune_orphan_text.py . --list changes/2.00.json --write   # delete

Folders that an activity reads by name instead of through a page (irshad, jihad, anfas)
are never touched, whatever the report says.
"""
import argparse
import fnmatch
import json
import os
import shutil
import sys

# read by IrshadActivity / JihadActivity / the anfas screens, not through a page entry
KEEP = {'irshad', 'jihad', 'anfas', 'absence_notice.txt'}


def load(path, default=None):
    if not os.path.isfile(path):
        return default
    with open(path, encoding='utf-8') as fh:
        return json.load(fh)


def dump(obj, path):
    with open(path, 'w', encoding='utf-8') as fh:
        json.dump(obj, fh, ensure_ascii=False, separators=(',', ':'))


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--list', default='changes/2.00.json')
    ap.add_argument('--write', action='store_true')
    ap.add_argument('--report', default='out/orphan_text.txt')
    a = ap.parse_args(argv)
    A = os.path.join(a.repo, 'app/src/main/assets')
    text_dir = os.path.join(A, 'text')
    if not os.path.isdir(text_dir):
        print('prune_orphan_text: no assets/text - nothing to do')
        return 0

    blobs = ''
    for name in ('pages.json', 'pages2.json', 'titles.json'):
        p = os.path.join(A, name)
        if os.path.isfile(p):
            blobs += open(p, encoding='utf-8', errors='replace').read()

    allowed = []
    if os.path.isfile(a.list):
        lst = load(a.list, {}) or {}
        allowed = list(lst.get('removals') or [])

    dirs = sorted(d for d in os.listdir(text_dir) if os.path.isdir(os.path.join(text_dir, d)))
    orphans = [d for d in dirs if d not in KEEP and ('text/%s/' % d) not in blobs]

    lines = ['== مجلدات نص مش مربوطة بأي صفحة: %d' % len(orphans)]
    removable = []
    for d in orphans:
        n = sum(len(f) for _, _, f in os.walk(os.path.join(text_dir, d)))
        named = any(fnmatch.fnmatch('text/%s/*' % d, pat) or pat == 'text/%s/' % d
                    for pat in allowed)
        lines.append('  text/%s/  %d ملف  %s' % (d, n, 'في قايمة التعديلات' if named else 'مش في القايمة — مش هيتشال'))
        if named:
            removable.append(d)

    if a.write and removable:
        man_path = os.path.join(A, 'manifest.json')
        man = load(man_path, {}) or {}
        dropped_pages = []
        for pid in list(man.keys()):
            recs = man[pid]
            if not isinstance(recs, list):
                continue
            keep = [r for r in recs
                    if not (isinstance(r, dict) and str(r.get('file', '')).split('/')[0] == 'text'
                            and str(r.get('file', '')).split('/')[1:2]
                            and str(r.get('file', '')).split('/')[1] in removable)]
            if len(keep) != len(recs):
                if keep:
                    man[pid] = keep
                else:
                    del man[pid]
                    dropped_pages.append(pid)
        if man:
            dump(man, man_path)
        for d in removable:
            shutil.rmtree(os.path.join(text_dir, d), ignore_errors=True)
        lines.append('  اتشالوا: %d مجلد، واتشال معاهم %d صفحة من manifest.json'
                     % (len(removable), len(dropped_pages)))

    left = [d for d in os.listdir(text_dir)
            if os.path.isdir(os.path.join(text_dir, d)) and d in removable] if a.write else []
    if left:
        lines.append('  لسه موجود: %s' % ', '.join(left))

    text = '\n'.join(lines) + '\n'
    try:
        os.makedirs(os.path.dirname(a.report) or '.', exist_ok=True)
        open(a.report, 'w', encoding='utf-8').write(text)
    except Exception:
        pass
    print(text)
    return 1 if left else 0


if __name__ == '__main__':
    sys.exit(main())
