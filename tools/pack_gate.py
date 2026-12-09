#!/usr/bin/env python3
"""May this release go out as a content pack only, and what does the pack carry?

The decision is measured against the assets the live apk really has, not against a list of
source paths: `assets.sha256` is written at publish time from the apk the reviewer signed
and uploaded next to apk.json. A file may travel in a pack only when its bytes differ from
that apk AND its path is allowed; anything else that differs means the release needs a full
apk. A file that was deleted never travels: the app falls back to the apk's copy for a path
the pack does not carry (Data.contentFile -> null -> readAsset), so a pack cannot delete.

  python3 tools/pack_gate.py --repo . --manifest assets.sha256 \
      --tree app/src/main/assets --apk-json apk.json --content-json content.json \
      --switch pack-only.json --plan /tmp/pack-plan.json

exit 0  a decision was made (read --plan: {"mode": "pack"|"apk"|"none", "reason": ...})
exit 2  the gate could not decide - a gate that cannot check is not a pass
"""
import argparse
import hashlib
import json
import os
import subprocess
import sys

# ما يدخلش الحزمة أبداً: القرآن بيتقرا كوحدة، وtitles.json التطبيق بيقراه من الأصول بس
# (Data.apkOnlyAsset)، وintegrity.json وbuildrun.txt بيتولّدوا مع كل بناء.
DENY = ('quran/', 'titles.json', 'integrity.json', 'buildrun.txt')
# أسماء ممنوعة في أي مجلد: titles.json نفسه ما بيسافرش حتى لو تحت text/
DENY_NAMES = ('titles.json', 'integrity.json', 'buildrun.txt')
# بيتولّدوا في كل بناء فبيختلفوا دايماً: ما بيتقارنوش، وما بيدخلوش الحزمة.
GENERATED = ('integrity.json', 'buildrun.txt')
# 2.02 (مراجعة): قايمة السماح صريحة. مسار جديد برّه دول = apk.
ALLOW_ROOTS = ('tools/', 'text/', 'img/', 'gharib/', 'tahlil/', 'audio/', 'fonts/',
               'awliya/', 'library/', 'maqamat/', 'sufi/', 'relics/', 'menufonts/', 'diwan/')
ALLOW_FILES = ('pages.json', 'pages2.json', 'manifest.json', 'books_catalog.json',
               'changelog.txt', 'version_log.json')
# ContentChannel.install بيرفض أي حزمة مفيهاش الملف ده (INDEX_PATH)، فلازم يكون في كل حزمة.
ALWAYS = ('tools/index.html',)
# أي تغيير هنا معناه كود جديد: الحزمة ما تنفعش.
CODE_ROOTS = ('app/src/main/java/', 'app/src/main/res/', 'app/src/main/AndroidManifest.xml')


def sha(path):
    h = hashlib.sha256()
    with open(path, 'rb') as fh:
        for b in iter(lambda: fh.read(1 << 20), b''):
            h.update(b)
    return h.hexdigest()


def git(repo, *args):
    p = subprocess.run(['git', '-C', repo] + list(args), capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError((p.stderr or p.stdout).strip())
    return p.stdout


def read_manifest(path):
    """assets.sha256 -> {path: sha256}. صارم بالعمد.

    المانيفست ده أساس المقارنة كلها. سطر مش مفهوم معناها إن البوابة بتقيس على مرجع
    ناقص، فبترفع ValueError والبوابة بتخرج 2 — مش بتفترض apk ولا asset-missing.
    """
    out = {}
    with open(path, encoding='utf-8') as fh:
        for n, line in enumerate(fh, 1):
            line = line.rstrip('\n')
            if not line.strip():
                continue
            parts = line.split(None, 1)
            if len(parts) != 2:
                raise ValueError('line %d: %r is not "<sha256> <path>"' % (n, line[:100]))
            h, name = parts
            h = h.strip().lower()
            if len(h) != 64 or any(c not in '0123456789abcdef' for c in h):
                raise ValueError('line %d: %r is not a sha256' % (n, h[:100]))
            if name.startswith('assets/'):
                name = name[len('assets/'):]
            out[name] = h
    return out


def read_tree(root):
    out = {}
    for base, dirs, files in os.walk(root):
        dirs.sort()
        for n in sorted(files):
            p = os.path.join(base, n)
            rel = os.path.relpath(p, root).replace(os.sep, '/')
            out[rel] = p
    return out


def denied(rel):
    """الممنوع بيتقارن بحروف صغيرة: أندرويد حساس لحالة الحروف، فـQuran/ غير quran/ في
    الـzip لكنه نفس المجلد على أنظمة ملفات كتير، والباب لازم يقفل بالاتنين."""
    low = rel.lower()
    if any(low == d or low.startswith(d) for d in DENY):
        return True
    return low.rsplit('/', 1)[-1] in DENY_NAMES


def allowed(rel):
    """قايمة سماح صريحة: مسار جديد في مكان متعارف عليه بس. أي حاجة تانية = apk.
    (قبل كده كان «مسموح = مش في قايمة منع من 4 مدخلات»، فأي مسار جديد كان بيسافر.)"""
    if denied(rel):
        return False
    if rel in ALLOW_FILES:
        return True
    return any(rel.startswith(r) for r in ALLOW_ROOTS)


def generated(rel):
    """ملفات البناء بيكتبها: integrity.json وbuildrun.txt بيتولدوا في بناء الـapk،
    وبانرات img/row_*.webp بيرسمها make_row_banners.py وقت بناء الـapk برضه
    (و--assets-only بيتخطاها). مش في الشجرة، ومش معنى كده إنها اتشالت."""
    if rel in GENERATED:
        return True
    return rel.startswith('img/row_') and rel.endswith('.webp')


def commit_of(path):
    try:
        with open(path, encoding='utf-8') as fh:
            d = json.load(fh)
        c = str(d.get('commit') or '').strip()
        return c
    except Exception:
        return ''


def exists_commit(repo, c):
    if not c:
        return False
    try:
        git(repo, 'cat-file', '-e', c + '^{commit}')
        return True
    except Exception:
        return False


def is_ancestor(repo, a, b):
    p = subprocess.run(['git', '-C', repo, 'merge-base', '--is-ancestor', a, b],
                       capture_output=True, text=True)
    return p.returncode == 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--repo', default='.')
    ap.add_argument('--manifest', required=True, help='assets.sha256 of the live apk')
    ap.add_argument('--tree', default='app/src/main/assets')
    ap.add_argument('--apk-json', default='')
    ap.add_argument('--content-json', default='')
    ap.add_argument('--switch', default='')
    ap.add_argument('--assume-live-commit', default='')
    ap.add_argument('--mode', default='auto', choices=['auto', 'pack', 'apk'])
    ap.add_argument('--plan', required=True)
    a = ap.parse_args()

    def decide(mode, reason, extra=None):
        plan = {'mode': mode, 'reason': reason, 'include': [], 'base': '', 'count': 0}
        if extra:
            plan.update(extra)
        with open(a.plan, 'w', encoding='utf-8') as fh:
            json.dump(plan, fh, indent=1, ensure_ascii=False)
        print('pack_gate: MODE=%s REASON=%s' % (mode, reason))
        for line in (plan.get('detail') or []):
            print('  ' + line)
        return 0

    if a.mode == 'apk':
        return decide('apk', 'forced-by-input')
    forced_pack = a.mode == 'pack'

    # 1) المفتاح: غيابه = الحزمة-بس مقفولة = السلوك القديم.
    # غياب --switch مش معناه إن القناة مفتوحة: بنقرا مفتاح الريبو (pack-only.json)،
    # وغياب الملف = مقفولة. قبل كده السكربت لوحده كان بيفتح القناة من غير مفتاح.
    switch_path = '' if forced_pack else (a.switch or os.path.join(a.repo, 'pack-only.json'))
    on = forced_pack
    if switch_path and os.path.isfile(switch_path):
        try:
            with open(switch_path, encoding='utf-8') as fh:
                on = bool(json.load(fh).get('enabled', False))
        except Exception:
            on = False
    if not on:
        return decide('apk', 'switch-off')

    # 2) أساس المقارنة: كوميت آخر نشر. لو مش معروف -> apk (مش تخمين).
    base = ''
    if forced_pack:
        # --mode pack: القرار pack مهما كان الكوميت الحيّ معروف أو لأ، والأساس HEAD.
        # فحوص الحذف والكود اللي تحت لسه شغالة (حزمة ما بتحذفش وما بتحملش كود).
        try:
            base = git(a.repo, 'rev-parse', 'HEAD').strip()
        except Exception as e:
            print('pack_gate: cannot resolve HEAD in %s: %s' % (a.repo, e))
            return 2
    cands = [] if forced_pack else [c for c in (commit_of(a.apk_json), commit_of(a.content_json)) if c]
    cands = [c for c in cands if exists_commit(a.repo, c)]
    if len(cands) == 2 and cands[0] != cands[1]:
        if is_ancestor(a.repo, cands[0], cands[1]):
            base = cands[1]
        elif is_ancestor(a.repo, cands[1], cands[0]):
            base = cands[0]
        else:
            return decide('apk', 'live-commit-unrelated', {'detail': cands})
    elif cands:
        base = cands[0]
    if not base and not forced_pack and a.assume_live_commit and exists_commit(a.repo, a.assume_live_commit):
        base = a.assume_live_commit
    if not base:
        return decide('apk', 'live-commit-unknown')

    # 3) أي حذف أو إعادة تسمية = apk. الحزمة ما بتحذفش.
    try:
        name_status = git(a.repo, 'diff', '--name-status', '--no-renames', base, 'HEAD')
        code_diff = git(a.repo, 'diff', '--name-only', base, 'HEAD', '--', *CODE_ROOTS)
    except Exception as e:
        print('pack_gate: cannot diff %s..HEAD: %s' % (base, e))
        return 2
    deleted = [ln.split('\t')[-1] for ln in name_status.splitlines() if ln.startswith('D')]
    renamed = [ln for ln in name_status.splitlines() if ln.startswith('R')]
    if deleted or renamed:
        return decide('apk', 'deleted-path', {'base': base, 'detail': (deleted + renamed)[:20]})
    if code_diff.strip():
        return decide('apk', 'code-changed',
                      {'base': base, 'detail': code_diff.splitlines()[:20]})

    # 4) الأصول: الشجرة مقابل بصمات الـapk الحيّ.
    try:
        live = read_manifest(a.manifest)
    except Exception as e:
        print('pack_gate: cannot read manifest %s: %s' % (a.manifest, e))
        return 2
    if not live:
        # مانيفست موجود وفاضي = مفيش مرجع. مش قرار apk، ده «مش قادرة أقيس».
        print('pack_gate: manifest %s is empty - مفيش بصمات، البوابة ما تقدرش تقرر' % a.manifest)
        return 2
    tree = read_tree(a.tree)
    if not tree:
        print('pack_gate: tree %s is empty' % a.tree)
        return 2

    gone = sorted(r for r in (set(live) - set(tree)) if not generated(r))
    if gone:
        return decide('apk', 'asset-missing', {'base': base, 'detail': gone[:20]})
    changed, new, outside = [], [], []
    for rel, p in sorted(tree.items()):
        if generated(rel):
            continue
        if rel not in live:
            new.append(rel)
            if not allowed(rel):
                outside.append(rel)
            continue
        if sha(p) != live[rel]:
            changed.append(rel)
            if not allowed(rel):
                outside.append(rel)
    if outside:
        return decide('apk', 'asset-outside-allow',
                      {'base': base, 'detail': sorted(outside)[:20]})
    include = sorted(set(changed) | set(new) | set(ALWAYS))
    extra = {'base': base, 'include': include, 'count': len(include),
             'changed': len(changed), 'new': len(new)}
    if not changed and not new:
        return decide('none', 'nothing-to-publish', extra)
    return decide('pack', 'content-only', extra)


if __name__ == '__main__':
    sys.exit(main())
