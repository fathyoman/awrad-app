#!/usr/bin/env python3
"""Component gate: every Activity / Service / BroadcastReceiver / ContentProvider /
AppWidgetProvider class in the code must be declared in AndroidManifest.xml.

Why this exists: a component that is not in the manifest compiles fine and then
crashes on the phone with "Unable to instantiate" / "Unable to start activity
ComponentInfo{...}: not found" the first time anything touches it. That is the
crash Fathy hit and could not reproduce. build.sh runs this before every build,
so the build stops instead.

Unlike tools/check_manifest.py (which reads explicit `new Intent(..., X.class)`
call sites), this walks the class declarations themselves, so a screen that is
only reachable from a notification, a widget or a deep link is covered too.

Usage: python3 tools/check_components.py <project_root>
Exit 0 when every component is declared, 1 with the list when something is missing.
"""
import os
import re
import sys

COMPONENT_SUFFIXES = ('Activity', 'Service', 'Receiver', 'Provider', 'AppWidgetProvider', 'JobService')
TAG_FOR = {
    'Activity': 'activity',
    'Service': 'service',
    'Receiver': 'receiver',
    'Provider': 'provider',
    'AppWidgetProvider': 'receiver',
    'JobService': 'service',
}

DECL = re.compile(r'\b(class|interface|enum)\s+(\w+)([^{]*)\{')

# Components that are in the code on purpose and are not in the manifest.
# Keep this list short and say why next to each one: an entry here is a promise
# that nothing outside the app ever instantiates it.
ALLOWED_UNREGISTERED = {
    'com.fathyoman.awrad.AwAdvice':
        'widget preview only (WidgetPreviewActivity renders it); it is not offered on the home screen',
}


def read(path):
    with open(path, encoding='utf-8', errors='replace') as f:
        return f.read()


def match_brace(src, open_at):
    """Index just past the '}' that closes the '{' at open_at."""
    depth = 0
    i = open_at
    while i < len(src):
        ch = src[i]
        if ch == '{':
            depth += 1
        elif ch == '}':
            depth -= 1
            if depth == 0:
                return i + 1
        i += 1
    return len(src)


def manifest_components(root):
    man = read(os.path.join(root, 'app/src/main/AndroidManifest.xml'))
    pkg = re.search(r'package="([^"]+)"', man).group(1)
    declared = {}
    for m in re.finditer(r'<(activity|activity-alias|service|receiver|provider)\b([^>]*)>', man):
        tag, attrs = m.group(1), m.group(2)
        name = re.search(r'android:name="([^"]+)"', attrs)
        if not name:
            continue
        n = name.group(1)
        if n.startswith('.'):
            n = pkg + n
        elif '.' not in n:
            n = pkg + '.' + n
        declared[n] = tag
    return pkg, declared


def classes_in(path, pkg):
    """[(fqn, superclass_simple_name, is_abstract, kind)] for one java file."""
    src = read(path)
    out = []
    for m in DECL.finditer(src):
        kind, name, between = m.group(1), m.group(2), m.group(3)
        if kind != 'class':
            continue
        body = (m.start(), match_brace(src, m.end() - 1))
        # enclosing class: the tightest declaration whose body contains this one
        outer = None
        for om in DECL.finditer(src):
            if om.start() >= body[0]:
                break
            if om.group(1) != 'class':
                continue
            if match_brace(src, om.end() - 1) > body[1]:
                outer = om.group(2)
        fqn = pkg + '.' + (outer + '$' + name if outer else name)
        sup = re.search(r'\bextends\s+([\w.$]+)', between)
        # modifiers sit before the keyword, so look back a little as well
        head = src[max(0, m.start() - 120):m.start()]
        is_abstract = 'abstract' in head or re.search(r'\babstract\b', between) is not None
        out.append((fqn, sup.group(1).split('.')[-1] if sup else '', is_abstract, kind))
    return out


def main():
    root = sys.argv[1] if len(sys.argv) > 1 else '.'
    pkg, declared = manifest_components(root)
    java_root = os.path.join(root, 'app/src/main/java')

    components = []
    for dirpath, _, files in os.walk(java_root):
        for fn in sorted(files):
            if not fn.endswith('.java'):
                continue
            rel = os.path.relpath(os.path.join(dirpath, fn), root)
            for fqn, sup, is_abstract, _ in classes_in(os.path.join(dirpath, fn), pkg):
                if is_abstract or not sup:
                    continue
                if sup in TAG_FOR or any(sup.endswith(s) for s in COMPONENT_SUFFIXES):
                    components.append((fqn, sup, rel))

    missing = []
    allowed = []
    for fqn, sup, rel in components:
        if fqn in declared:
            continue
        if fqn in ALLOWED_UNREGISTERED:
            allowed.append((fqn, rel))
            continue
        want = TAG_FOR.get(sup) or ('activity' if sup.endswith('Activity') else 'service')
        missing.append((fqn, want, rel))

    print('manifest components:', len(declared))
    print('component classes in code:', len(components))
    for fqn, rel in sorted(allowed):
        print('known-unregistered (allowed): %s — %s' % (fqn, ALLOWED_UNREGISTERED[fqn]))
    if missing:
        print('\nMISSING FROM AndroidManifest.xml:')
        for fqn, want, rel in sorted(missing):
            print('  <%s android:name="%s" />   declared in %s' % (want, fqn, rel))
        print('\nRESULT FAIL: %d component(s) would crash with "not found"' % len(missing))
        return 1
    print('\nRESULT OK: every component class in the code is declared in the manifest')
    return 0


if __name__ == '__main__':
    sys.exit(main())
