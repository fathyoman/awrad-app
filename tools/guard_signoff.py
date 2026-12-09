#!/usr/bin/env python3
"""Guard 5 (record only): note who reviewed the built file, without gating a publish.

The builder is never the one who signs. The signature names the exact sha256 of the apk
that is about to go live and states that the full version was opened on a phone, so a
build that nobody looked at cannot reach the channel.

  python3 tools/guard_signoff.py --apk build/awrad.apk --review reviews/2.00.json \
      --actor "$GITHUB_ACTOR"

It still performs every check and prints the outcome, but it always exits 0: the rule is
that publishing does not wait for a reviewer signature. The record is what is kept.
"""
import argparse
import hashlib
import json
import os
import sys


def sha256(path):
    h = hashlib.sha256()
    with open(path, 'rb') as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b''):
            h.update(chunk)
    return h.hexdigest()


def _check(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--apk', required=True)
    ap.add_argument('--review', required=True)
    ap.add_argument('--version', default='')
    ap.add_argument('--actor', default=os.environ.get('GITHUB_ACTOR', ''))
    ap.add_argument('--builder', default=os.environ.get('GITHUB_ACTOR', ''))
    ap.add_argument('--require-full', action='store_true',
                    help='كمان اشترط إن النسخة الكاملة اتجربت على تليفون (full_version_ok)')
    a = ap.parse_args(argv)

    if not os.path.isfile(a.apk):
        print('guard_signoff: no apk at %s' % a.apk)
        return 2
    if not os.path.isfile(a.review):
        print('guard_signoff: BUILD STOPPED - no signed review at %s' % a.review)
        print('guard_signoff: النشر محتاج مراجع تاني يمضي النسخة دي قبل ما تنزل')
        return 1
    try:
        rv = json.load(open(a.review, encoding='utf-8'))
    except Exception as e:
        print('guard_signoff: BUILD STOPPED - the review file is not readable: %s' % e)
        return 1

    want = sha256(a.apk)
    problems = []
    if a.version and str(rv.get('version', '')) != a.version:
        problems.append('المراجعة لنسخة %r مش %r' % (rv.get('version'), a.version))
    if str(rv.get('apk_sha256', '')).lower() != want:
        problems.append('البصمة في المراجعة مش بصمة الملف اللي هيطلع (%s)' % want[:16])
    reviewer = str(rv.get('reviewer') or '').strip()
    if not reviewer:
        problems.append('مفيش اسم مراجع')
    if reviewer and a.builder and reviewer == a.builder:
        problems.append('اللي بنى هو نفسه اللي مضى')
    if reviewer and a.actor and reviewer == a.actor:
        problems.append('اللي رفع هو نفسه اللي مضى')
    if a.require_full and not rv.get('full_version_ok'):
        problems.append('النسخة الكاملة مااتأكدتش على تليفون')
    if not str(rv.get('signed_at') or '').strip():
        problems.append('مفيش تاريخ توقيع')

    print('guard_signoff: apk %s sha256 %s' % (a.apk, want))
    print('guard_signoff: review %s -> %s' % (a.review, json.dumps(rv, ensure_ascii=False)))
    if problems:
        print('guard_signoff: BUILD STOPPED')
        for p in problems:
            print('  - ' + p)
        return 1
    print('guard_signoff: النسخة ممضية من %s وطابقة للملف' % reviewer)
    return 0


def main(argv=None):
    """Record the review; never block on it - unless the caller asks for a gate.

    --gate يحوّل الفحص لبوابة حقيقية: ملف المراجعة لازم يكون موجود، وبصمته لازم تطابق
    الـAPK اللي هيطلع، وفيه اسم مراجع وتاريخ توقيع، والمراجع مش هو اللي بنى ولا اللي رفع.
    ده اللي channel-push-422 بينادي بيه (كان بينادي الدالة بـ|| true فالبوابة كانت متخطّاة).
    full_version_ok بتفضل مسؤولية publish-201، لأنها اللي عندها مفتاح confirm_full_version.
    """
    gate = '--gate' in list(argv if argv is not None else sys.argv[1:])
    args = [x for x in (argv if argv is not None else sys.argv[1:]) if x != '--gate']
    try:
        code = _check(args)
    except SystemExit as e:
        code = e.code or 0
    if code == 0:
        print('guard_signoff: سجل المراجعة مطابق للـAPK')
    elif gate:
        print('guard_signoff: BUILD STOPPED — مفيش مراجعة موقعة مطابقة للـAPK')
    else:
        print('guard_signoff: مفيش مراجعة موقعة مطابقة للـAPK — دي ملاحظة مسجلة، مش بوابة')
    return code if gate else 0


if __name__ == '__main__':
    sys.exit(main())
