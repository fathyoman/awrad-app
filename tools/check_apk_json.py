#!/usr/bin/env python3
"""Gate: the apk.json we publish must carry the version of the apk it points at.

A constant in channel-push-422.yml (WANT_VC/WANT_VN) once published versionCode 1422
next to a 1.492 apk. The number now comes from the apk itself, and this check runs
before the upload and again on the public copy after it, so a wrong number fails the
run loudly instead of reaching a phone.

usage:
  python3 tools/check_apk_json.py --apk build/awrad.apk --json /tmp/new/apk.json
  python3 tools/check_apk_json.py --json /tmp/x.json --badging-file /tmp/b.txt   # test hook
"""
import argparse
import json
import re
import subprocess
import sys


def badging_text(apk, aapt2):
    r = subprocess.run([aapt2, "dump", "badging", apk],
                       capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("GATE FAIL: aapt2 could not read %s: %s"
                 % (apk, (r.stderr or r.stdout).strip()[:300]))
    return r.stdout


def version_of(text):
    vc = re.search(r"versionCode='([0-9]+)'", text)
    vn = re.search(r"versionName='([^']*)'", text)
    if not vc or not vn:
        sys.exit("GATE FAIL: no versionCode/versionName in the badging text")
    return int(vc.group(1)), vn.group(1)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", help="the apk the json points at")
    ap.add_argument("--json", required=True, help="the apk.json about to be published")
    ap.add_argument("--aapt2", default="aapt2", help="path to aapt2")
    ap.add_argument("--badging-file",
                    help="read the badging from this file instead of the apk (for tests)")
    a = ap.parse_args()

    if a.badging_file:
        text = open(a.badging_file, encoding="utf-8").read()
    elif a.apk:
        text = badging_text(a.apk, a.aapt2)
    else:
        sys.exit("GATE FAIL: give --apk or --badging-file")
    vc, vn = version_of(text)

    try:
        d = json.load(open(a.json, encoding="utf-8"))
    except Exception as e:
        sys.exit("GATE FAIL: cannot read %s: %s" % (a.json, e))
    jvc, jvn = d.get("versionCode"), d.get("versionName")
    if jvc is None or jvn is None:
        sys.exit("GATE FAIL: apk.json has no versionCode/versionName (the apk is %d / %s)"
                 % (vc, vn))
    if int(jvc) != vc or str(jvn) != vn:
        sys.exit("GATE FAIL: apk.json says %s / %s but the apk is %d / %s"
                 % (jvc, jvn, vc, vn))
    print("GATE ok: apk.json %s / %s matches the apk" % (jvc, jvn))


if __name__ == "__main__":
    main()
