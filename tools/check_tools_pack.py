#!/usr/bin/env python3
"""Fail unless the tools/ files in a content pack are the branch's files, byte for byte.

The tools page travels to the phone inside tools.zip, not inside the APK, so a pack
built from anything other than the branch tree puts an older page on the device than
the one the APK carries (1.491: the pack shipped note-badge with text-align:right
while the APK had center - two CSS lines of drift). This compares every file under
tools/ in the zip against the tree: same list, same bytes.

  python3 tools/check_tools_pack.py <zip> [tools_dir]

Exit 0 only when nothing differs.
"""
import hashlib
import os
import sys
import zipfile


def main():
    if len(sys.argv) < 2:
        sys.exit('usage: check_tools_pack.py <zip> [tools_dir]')
    pack = sys.argv[1]
    tree = sys.argv[2] if len(sys.argv) > 2 else 'app/src/main/assets/tools'
    if not os.path.exists(pack):
        sys.exit('check_tools_pack: no such pack: ' + pack)
    if not os.path.isdir(tree):
        sys.exit('check_tools_pack: no such tools dir: ' + tree)

    # a pack may carry other trees beside tools/ (gharib/, tahlil/): only tools/ is compared here
    prefix = os.path.basename(os.path.normpath(tree)).rstrip('/') + '/'
    with zipfile.ZipFile(pack) as z:
        names = sorted(n for n in z.namelist()
                       if not n.endswith('/') and n.startswith(prefix))
        inzip = {n: z.read(n) for n in names}

    # the zip carries the files as tools/<path>, the same names the app reads
    files = []
    disk = {}
    for dirpath, _, fs in os.walk(tree):
        for f in fs:
            full = os.path.join(dirpath, f)
            rel = os.path.relpath(full, tree).replace(os.sep, '/')
            files.append('tools/' + rel)
            disk['tools/' + rel] = full
    files.sort()

    bad = []
    only_zip = sorted(set(names) - set(files))
    only_tree = sorted(set(files) - set(names))
    if only_zip or only_tree:
        bad.append('file list')
        for n in only_zip:
            print('only in the pack: ' + n)
        for n in only_tree:
            print('only in the tree: ' + n)

    for n in names:
        if n not in inzip or n not in files:
            continue
        blob = open(disk[n], 'rb').read()
        if blob != inzip[n]:
            bad.append(n)
            print('differs: %s  pack %s  tree %s' % (
                n, hashlib.sha256(inzip[n]).hexdigest()[:16],
                hashlib.sha256(blob).hexdigest()[:16]))

    for n in files:
        print('%s  %s' % (hashlib.sha256(open(disk[n], 'rb').read()).hexdigest()[:16], n))

    if bad:
        sys.exit('tools pack does not match the branch tree: ' + ', '.join(bad))
    print('tools pack matches the branch tree: %d files' % len(files))
    return 0


if __name__ == '__main__':
    sys.exit(main())
