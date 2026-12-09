#!/usr/bin/env python3
"""Gate: the apk carries the run number of the build that produced it.

2.01 (Fathy 81926932 + 81942485): the app reads assets/buildrun.txt to know which
content pack (pack-b<run>) belongs to the build it is running. versionCode no longer
carries the run number (2.00 = 2000 from version.txt), so this file is the only local
fact. A build whose apk says a different run than the one that built it stops here:
the wrong number would make every phone pick the wrong pack, and a phone that never
updates content is worse than a build that never ships.

  python3 tools/check_buildrun.py --apk build/awrad.apk --expect "$GITHUB_RUN_NUMBER"

Exit 0: the apk says the expected run. Exit 1: missing or different (blocking).
Exit 2: the apk cannot be read.
"""
import argparse
import sys
import zipfile


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--apk', required=True)
    ap.add_argument('--expect', required=True, help='the run number that built this apk (0 = local build)')
    a = ap.parse_args(argv)
    want = str(a.expect).strip()
    try:
        with zipfile.ZipFile(a.apk) as z:
            raw = z.read('assets/buildrun.txt').decode('utf-8', 'replace').strip()
    except KeyError:
        sys.exit('GATE FAIL: assets/buildrun.txt is not in the apk')
    except Exception as e:
        sys.exit('GATE FAIL: cannot read %s (%s)' % (a.apk, e))
    if raw != want:
        sys.exit('GATE FAIL: buildrun.txt says %r but the build run is %r' % (raw, want))
    print('GATE ok: buildrun.txt = %s' % raw)
    return 0


if __name__ == '__main__':
    sys.exit(main())
