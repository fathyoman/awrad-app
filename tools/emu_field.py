#!/usr/bin/env python3
"""Print the center of an editable field in a uiautomator dump ('x y').

A negative index counts from the end: -1 is the last EditText on screen. The
dialogs these legs type into are separate windows that come after the activity in
the dump, so -1 is the dialog's last field even when the screen behind it has its
own search box (settings does). Exit 1 when there is no such field.
"""
import re
import sys


def main():
    want = int(sys.argv[1]) if len(sys.argv) > 1 else 0
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
    fields = []
    for m in re.finditer(r'<node[^>]*>', xml):
        tag = m.group(0)
        cls = re.search(r'class="([^"]*)"', tag)
        if not cls or 'EditText' not in cls.group(1):
            continue
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not b:
            continue
        x1, y1, x2, y2 = (int(v) for v in b.groups())
        fields.append(((x1 + x2) // 2, (y1 + y2) // 2))
    if not fields:
        return 1
    if want < 0:
        want = len(fields) + want
    if want < 0 or want >= len(fields):
        return 1
    print(fields[want][0], fields[want][1])
    return 0


if __name__ == '__main__':
    sys.exit(main())
