#!/usr/bin/env python3
"""Does the new content pack carry anything the live one does not?

The workflow used to decide this by comparing the sha256 of the two zip files, and the
zip carries every file's mtime, so a build with no content change still looked different
and bumped the pack version on every release (v18 -> v19 was 187 identical files).

This compares the files themselves: same names, same bytes. Directory entries and mtimes
are ignored on purpose.

  python3 tools/pack_unchanged.py LIVE_ZIP PACK_DIR

exit 0 - the pack is the same content, keep the live version
exit 1 - the content changed, publish a new version
exit 2 - could not read one of the two sides
"""
import hashlib
import os
import sys
import zipfile


def digest(b):
    return hashlib.sha256(b).hexdigest()


def live_files(path):
    out = {}
    with zipfile.ZipFile(path) as z:
        for i in z.infolist():
            if i.is_dir() or i.filename.endswith('/'):
                continue
            out[i.filename] = digest(z.read(i))
    return out


def pack_files(root):
    out = {}
    for base, dirs, files in os.walk(root):
        dirs.sort()
        for f in sorted(files):
            p = os.path.join(base, f)
            rel = os.path.relpath(p, root).replace(os.sep, '/')
            with open(p, 'rb') as fh:
                out[rel] = digest(fh.read())
    return out


def main(argv):
    if len(argv) != 3:
        sys.exit(__doc__)
    live_zip, pack_dir = argv[1], argv[2]
    try:
        live = live_files(live_zip)
        new = pack_files(pack_dir)
    except Exception as e:  # noqa: BLE001 - the caller only needs a clear failure
        print('pack_unchanged: cannot compare: %s' % e)
        return 2

    only_live = sorted(set(live) - set(new))
    only_new = sorted(set(new) - set(live))
    differ = sorted(k for k in set(live) & set(new) if live[k] != new[k])

    print('pack files: live %d new %d, differing %d, only live %d, only new %d'
          % (len(live), len(new), len(differ), len(only_live), len(only_new)))
    for label, names in (('removed', only_live), ('added', only_new), ('changed', differ)):
        for n in names[:10]:
            print('  %s: %s' % (label, n))
        if len(names) > 10:
            print('  %s: ... and %d more' % (label, len(names) - 10))

    if not only_live and not only_new and not differ:
        print('pack content unchanged')
        return 0
    print('pack content changed')
    return 1


if __name__ == '__main__':
    sys.exit(main(sys.argv))
