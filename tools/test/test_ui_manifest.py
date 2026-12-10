#!/usr/bin/env python3
"""The tests behind tools/check_ui_manifest.py, starting with the hole it had.

Run: python3 tools/test/test_ui_manifest.py

Case B is the one that matters: it is the exact build that got through on the trial branch
(commit cfa2e6b). The settings row was deleted, the label survived in the scroll-speed
dialog's title, and the old check - which tested the label against the whole file - passed.
The check now reads the row calls, so the same file fails.
"""
import importlib.util
import os
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.dirname(HERE)
ROOT = os.path.dirname(TOOLS)
CHECK = os.path.join(TOOLS, 'check_ui_manifest.py')
SETTINGS_REL = 'app/src/main/java/com/fathyoman/awrad/SettingsActivity.java'

spec = importlib.util.spec_from_file_location('check_ui_manifest', CHECK)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)

FAILED = []


def case(name, ok, detail=''):
    print(('ok   ' if ok else 'FAIL ') + name + (('  ' + detail) if detail and not ok else ''))
    if not ok:
        FAILED.append(name)


def repo_with(src):
    d = tempfile.mkdtemp(prefix='uiman-')
    p = os.path.join(d, SETTINGS_REL)
    os.makedirs(os.path.dirname(p))
    open(p, 'w', encoding='utf-8').write(src)
    return d


ROW = '''        LinearLayout scspd = row(card, R.drawable.ic_scroll_down, "سرعة التمرير", null);
        dropValue(scspd, scrollSpeedName(Data.scrollSpeedMs()));
'''

# A: the row is there
d = repo_with(ROW)
labels = check.settings_row_labels(d)
case('A the row call is read as a row', 'سرعة التمرير' in (labels or []), str(labels))

# B: the exact case that got through - row gone, label left in the dialog title
BAD = '''    private void scrollSpeedDialog() {
        new ImgBuilder(this)
                .setTitle("سرعة التمرير")
                .show();
    }
'''
d = repo_with(BAD)
labels = check.settings_row_labels(d)
case('B a label in a dialog title is not a row', 'سرعة التمرير' not in (labels or []), str(labels))

# C: the label moved to a toast
d = repo_with('        android.widget.Toast.makeText(this, "سرعة التمرير", 0).show();\n')
labels = check.settings_row_labels(d)
case('C a label in a toast is not a row', 'سرعة التمرير' not in (labels or []), str(labels))

# D: no settings file at all
d = tempfile.mkdtemp(prefix='uiman-')
case('D no file is None, not an empty list', check.settings_row_labels(d) is None)

# E: end to end, on the assets if they are here: the bad tree must fail the build check
assets = os.path.join(ROOT, 'app/src/main/assets')
if os.path.isdir(assets) and os.path.isfile(os.path.join(assets, 'pages2.json')):
    d = repo_with(BAD)
    r = subprocess.run([sys.executable, CHECK, assets, '--repo', d],
                       capture_output=True, text=True)
    case('E the checker exits non-zero on the bad tree', r.returncode != 0, str(r.returncode))
    case('E it names the missing row', 'settings:' in (r.stdout + r.stderr), (r.stdout + r.stderr)[-200:])
else:
    print('skip E: no assets tree next to the sources')

print('%d failed' % len(FAILED))
sys.exit(1 if FAILED else 0)
