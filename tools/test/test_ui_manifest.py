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


# ---- the four checks that only tested for a substring, fixed 10 Dec ----
# Each one is a tree where the old check passed and the thing is actually gone.
import hashlib
import json
import shutil
import importlib

spec2 = importlib.util.spec_from_file_location('uihtml', os.path.join(TOOLS, 'uihtml.py'))
uihtml = importlib.util.module_from_spec(spec2)
spec2.loader.exec_module(uihtml)

# F: tools - a call only counts where an element's own attribute makes it
doc = uihtml.read("<div onclick=\"awOpenTool('awShowQibla')\">x</div>"
                  "<script>// awOpenTool('awGone')\n/* awOpenTool('awAlsoGone') */</script>")
entries = uihtml.tool_call_sites(doc)
case('F a call on an element is a tool entry', entries.get('awShowQibla') == 1, str(entries))
case('F a call in a js comment is not a tool entry',
     'awGone' not in entries and 'awAlsoGone' not in entries, str(entries))
case('F the tool set is read from the same calls', uihtml.tool_entries(doc) == {'awShowQibla'},
     str(uihtml.tool_entries(doc)))

# G: markers - class="card" counts on elements, not in a comment
doc = uihtml.read('<div class="card">a</div><!-- class="card" class="card" -->')
m = uihtml.metrics(doc, ('class:card',))
case('G a class token on an element is counted', m.get('class:card') == 1, str(m))

# H: elements and ids - a commented element is not an element
doc = uihtml.read('<div id="a">1</div><!-- <div id="b">2</div> --><span>3</span>')
case('H a commented element is not counted', doc.elements == 2, str(doc.elements))
case('H a commented id is not counted', 'a' in doc.ids and 'b' not in doc.ids, str(doc.ids))


def synthetic_assets(texts):
    """A build tree with its own page map, the way a real one carries one."""
    d = tempfile.mkdtemp(prefix='uiman-assets-')
    page = {'texts': [], 'audio': [], 'images': []}
    for rel, body in texts.items():
        full = os.path.join(d, rel)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        open(full, 'w', encoding='utf-8').write(body)
        page['texts'].append({'file': rel, 'sha256': hashlib.sha256(body.encode()).hexdigest()})
    open(os.path.join(d, 'pages2.json'), 'w', encoding='utf-8').write(
        json.dumps({'pages': {'p1': page}}, ensure_ascii=False))
    return d


MAN = os.path.join(tempfile.mkdtemp(prefix='uiman-man-'), 'm.json')
json.dump({'pages': {'p1': {}}, 'counts': {'pages': 1, 'menu_rows': 0, 'web_pages': 0,
           'tools_entries': 0, 'settings_rows': 0, 'required_inline_counter_pages': 0,
           'known_gap_pages': 0}, 'tools_entries': {}, 'web_pages': {}, 'menu': [],
           'settings_rows': [], 'required_inline_counters': []}, open(MAN, 'w', encoding='utf-8'))


def run_check(tree, repo='.'):
    r = subprocess.run([sys.executable, CHECK, tree, '--repo', repo, '--manifest', MAN],
                       capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


# I: the page check - a text swapped for different text of the same byte count
good = synthetic_assets({'text/p1/s0.txt': 'سلام عليكم'})
case('I a consistent tree passes', run_check(good)[0] == 0, run_check(good)[1][-300:])
swap = os.path.join(good, 'text/p1/s0.txt')
body = open(swap, encoding='utf-8').read()
open(swap, 'w', encoding='utf-8').write(body[::-1])
rc, out = run_check(good)
case('I the same byte count with different text fails', rc != 0, str(rc))
case('I it says the text changed', 'changed' in out, out[-300:])

# J: the pack's own map/text disagreements are a recorded baseline, not a threshold.
# The same tree passes when every disagreement is named in known_gaps.texts, and fails the
# moment there is one more than the baseline says - on any tree, no percentage rule.
def manifest_with_known(known):
    d = tempfile.mkdtemp(prefix='uiman-man-')
    p = os.path.join(d, 'm.json')
    json.dump({'pages': {'p1': {}}, 'counts': {'pages': 1, 'menu_rows': 0, 'web_pages': 0,
               'tools_entries': 0, 'settings_rows': 0, 'required_inline_counter_pages': 0,
               'known_gap_pages': 0}, 'tools_entries': {}, 'web_pages': {}, 'menu': [],
               'settings_rows': [], 'required_inline_counters': [],
               'known_gaps': {'pages': [], 'texts': known}}, open(p, 'w', encoding='utf-8'))
    return p


def run_check_with(tree, manifest):
    r = subprocess.run([sys.executable, CHECK, tree, '--repo', '.', '--manifest', manifest],
                       capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


mixed = synthetic_assets({'text/p1/s%d.txt' % i: 'نص %d' % i for i in range(5)})
known = {}
for i in range(4):
    f = 'text/p1/s%d.txt' % i
    body = 'تبديل %d' % i
    open(os.path.join(mixed, f), 'w', encoding='utf-8').write(body)
    known[f] = hashlib.sha256(body.encode()).hexdigest()

man_known = manifest_with_known(known)
rc, out = run_check_with(mixed, man_known)
case('J the named disagreements are known gaps, not failures', rc == 0, out[-300:])
case('J and it names them as known pack gaps', 'known pack gap' in out, out[-300:])

rc, out = run_check_with(mixed, MAN)
case('J without the baseline the same tree fails', rc != 0, str(rc))

# one more disagreement than the baseline records
f5 = os.path.join(mixed, 'text/p1/s4.txt')
open(f5, 'w', encoding='utf-8').write('نص 4'[::-1])
rc, out = run_check_with(mixed, man_known)
case('J a 239th disagreement fails', rc != 0, str(rc))
case('J it names the file that moved', 's4.txt' in out, out[-300:])

print('%d failed' % len(FAILED))
sys.exit(1 if FAILED else 0)
