#!/usr/bin/env python3
"""Guard 4: nothing may change outside the declared change list.

The change list is changes/<version>.json ("files"). A build that carries a file the
list does not name stops here, so an edit nobody asked for cannot ride along with a
release: that is the whole point of the list Fathy approved.

  python3 tools/guard_scope.py . --list changes/2.00.json --base 93f42f1
  python3 tools/guard_scope.py . --list changes/2.00.json          # working tree vs HEAD

Exit 0: every changed path is declared. Exit 1: at least one path is not.
Exit 2: the guard could not verify (no git, or the base commit is not here) - a guard
that cannot check is not a pass.
"""
import argparse
import fnmatch
import json
import os
import subprocess
import sys


def git(repo, *args):
    p = subprocess.run(['git', '-C', repo] + list(args), capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError((p.stderr or p.stdout).strip())
    return p.stdout


def changed_paths(repo, base):
    out = set()
    if base:
        for line in git(repo, 'diff', '--name-only', base, 'HEAD').splitlines():
            if line.strip():
                out.add(line.strip())
    else:
        for line in git(repo, 'diff', '--name-only', 'HEAD').splitlines():
            if line.strip():
                out.add(line.strip())
    # staged changes, so a local run before committing sees the same set a commit would
    for line in git(repo, 'diff', '--name-only', '--cached').splitlines():
        if line.strip():
            out.add(line.strip())
    # untracked files are deliberately not here: the build's own steps (the assets zips, the
    # content pack) create hundreds of them and none of them is a change to the repo. The
    # guard is about what a commit carries.
    return out


def matches(path, patterns):
    for pat in patterns:
        if pat.endswith('/') and path.startswith(pat):
            return pat
        if fnmatch.fnmatch(path, pat):
            return pat
    return None


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('repo', nargs='?', default='.')
    ap.add_argument('--list', default='', help='changes/<version>.json')
    ap.add_argument('--base', default='', help='the commit the change list was written against')
    ap.add_argument('--print-list', action='store_true', help='print the declared files and exit')
    a = ap.parse_args(argv)

    if not a.list or not os.path.isfile(a.list):
        print('guard_scope: no change list at %r - nothing is declared, so nothing may change'
              % a.list)
        return 2
    with open(a.list, encoding='utf-8') as fh:
        lst = json.load(fh)
    declared = list(lst.get('files') or [])
    if not declared:
        print('guard_scope: %s declares no files' % a.list)
        return 2
    if a.print_list:
        for p in declared:
            print(p)
        return 0

    base = a.base or (lst.get('base') or {}).get('commit') or ''
    try:
        if base:
            try:
                git(a.repo, 'cat-file', '-e', base + '^{commit}')
            except Exception:
                # a shallow CI checkout does not carry the base commit: fetch just it, so the
                # guard can always compare against the commit the change list was written on
                try:
                    git(a.repo, 'fetch', '--depth=1', 'origin', base)
                except Exception:
                    pass
        changed = changed_paths(a.repo, base)
    except Exception as e:
        print('guard_scope: could not verify against %r: %s' % (base, e))
        print('guard_scope: BUILD STOPPED - a guard that cannot check is not a pass')
        return 2

    ok, bad = [], []
    for path in sorted(changed):
        (ok if matches(path, declared) else bad).append(path)

    print('guard_scope: change list %s (base %s)' % (a.list, base or 'HEAD'))
    print('  declared %d paths, changed %d, inside the list %d, outside %d'
          % (len(declared), len(changed), len(ok), len(bad)))
    for p in ok:
        print('  في القايمة:   %s' % p)
    for p in bad:
        print('  برّه القايمة: %s' % p)
    if bad:
        print('guard_scope: BUILD STOPPED - %d file(s) changed outside the change list' % len(bad))
        return 1
    print('guard_scope: nothing changed outside the change list')
    return 0


if __name__ == '__main__':
    sys.exit(main())
