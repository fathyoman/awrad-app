#!/usr/bin/env python3
"""Print the center of the Nth editable field in a uiautomator dump ('x y').
Used by tools/save_after_kill.sh to type into a specific EditText, because a
text label is not unique inside these dialogs. Exit 1 when there is no such field."""
import re
import sys


def main():
    want = int(sys.argv[1]) if len(sys.argv) > 1 else 0
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
    seen = 0
    for m in re.finditer(r'<node[^>]*>', xml):
        tag = m.group(0)
        cls = re.search(r'class="([^"]*)"', tag)
        if not cls or 'EditText' not in cls.group(1):
            continue
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not b:
            continue
        if seen == want:
            x1, y1, x2, y2 = (int(v) for v in b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            return 0
        seen += 1
    return 1


if __name__ == '__main__':
    sys.exit(main())
