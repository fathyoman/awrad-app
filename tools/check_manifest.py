#!/usr/bin/env python3
"""Audit: every Activity class started via explicit Intent must be declared
in AndroidManifest.xml. Fails (exit 1) if any started class is missing.

Usage: python3 tools/check_manifest.py <project_root>
Scans app/src/main/java for `new Intent(..., X.class)` and
`Intent.setClass(..., X.class)` patterns, plus startActivity calls,
and compares against <activity android:name=".X"> entries.
"""
import re, sys, os

root = sys.argv[1] if len(sys.argv) > 1 else "."
manifest_path = os.path.join(root, "app/src/main/AndroidManifest.xml")
java_root = os.path.join(root, "app/src/main/java")

man = open(manifest_path, encoding="utf-8").read()
declared = set(re.findall(r'<activity[^>]*android:name="\.([A-Za-z0-9_]+)"', man))
# receivers/services/providers use the same `new Intent(ctx, X.class)` shape in code,
# so they count as declared too
declared |= set(re.findall(r'<(?:receiver|service|provider)[^>]*android:name="\.([A-Za-z0-9_]+)"', man))

started = {}
intent_pat = re.compile(
    r'new\s+Intent\s*\(\s*[A-Za-z0-9_.()]*\s*,\s*([A-Za-z0-9_]+)\.class\s*\)'
    r'|\.setClass\s*\(\s*[A-Za-z0-9_.()]*\s*,\s*([A-Za-z0-9_]+)\.class\s*\)'
)
for dirpath, _, files in os.walk(java_root):
    for fn in files:
        if not fn.endswith(".java"):
            continue
        p = os.path.join(dirpath, fn)
        src = open(p, encoding="utf-8").read()
        for m in intent_pat.finditer(src):
            cls = m.group(1) or m.group(2)
            started.setdefault(cls, []).append(os.path.relpath(p, root))

missing = {c: files for c, files in sorted(started.items()) if c not in declared}

print("declared activities:", ", ".join(sorted(declared)))
print("started via explicit Intent:", ", ".join(sorted(started)))
if missing:
    print("\nMISSING FROM MANIFEST:")
    for c, files in missing.items():
        print(f"  {c}  (started in: {', '.join(sorted(set(files)))})")
    sys.exit(1)
# ---- the daily-wird add fix must be in the unpacked sources -------------------
# The build unpacks app/src/main/java and app/src/main/assets/tools/index.html from
# src_bundle.json, so a java edit that never reached the bundle is silently replaced by
# the old file and the APK ships without it (proof10 lost a whole build this way).
# Fail here, before the build, with the reason.
WIRD_MUST = {
    'app/src/main/java/com/fathyoman/awrad/ToolsActivity.java':
        ['wirdAddsAck', 'pullWirdAdds', 'wirdOpen'],
    'app/src/main/java/com/fathyoman/awrad/WirdAdd.java':
        ['public static String peek', 'public static void clear'],
    'app/src/main/java/com/fathyoman/awrad/PageActivity.java':
        ['addToDailyWird'],
    'app/src/main/java/com/fathyoman/awrad/MenuActivity.java':
        ['pullWirdAdds'],
    'app/src/main/assets/tools/index.html':
        ['awWirdPullAdds', 'wird:addAck', 'wird:openPage'],
}
missing_fix = []
for rel, needles in WIRD_MUST.items():
    p = os.path.join(root, rel)
    if not os.path.exists(p):
        missing_fix.append(rel + '  (file missing)')
        continue
    src = open(p, encoding='utf-8').read()
    for n in needles:
        if n not in src:
            missing_fix.append(f'{rel}: {n}')
if missing_fix:
    print('\nMISSING THE DAILY-WIRD FIX (src_bundle.json is stale: run python3 tools/pack_repo.py):')
    for m in missing_fix:
        print('  -', m)
    sys.exit(1)
print('wird-add fix present in the unpacked sources')

print("\nRESULT OK: every started activity is declared in AndroidManifest.xml")
