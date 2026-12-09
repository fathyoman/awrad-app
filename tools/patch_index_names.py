#!/usr/bin/env python3
"""2.00: put the names fix into assets/tools/index.html at build time.

The page is 4.4 MB. The only write route to the branch is the GitHub editor, which
cannot carry a file that size, so the branch keeps the 1.498 page and the fix travels
as this script. It applies the two hunks of commit 9bea479 and then refuses to go on
unless the result is byte for byte the page that was reviewed:

The page is edited by more than one hand, so the script no longer pins a base sha: it
checks the page for the fix itself. If both marks of the fix are already there it says so
and leaves the page alone; if a hunk is already in it skips that hunk; otherwise it applies
each hunk where its old text occurs exactly once and then refuses to continue unless both
marks are present in the result. A patch that cannot prove its result is not a patch.
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'
DONE = ('function awNamesApply()', "d.type === 'aw:names'")

H1_OLD = (
    "setTimeout(function(){ try{ if (awEnsureV412()) { save(); renderToday({skipEnsure:true}); } }catch(e){} }, 2500);"
)
H1_NEW = (
    "function awNamesApply(){ try{ if (awEnsureV412()) { save(); renderToday({skipEnsure:true}); } }catch(e){} }\n"
    "setTimeout(awNamesApply, 2500);\n"
    "/* الأسماء كانت تُقرأ مرة واحدة بعد 2.5 ثانية، فإن وصلت بعدها أو تغيّر الاسم بعد الحفظ لا شيء يعيدها */\n"
    "var _awNamesTries = 0;\n"
    "var _awNamesPoll = setInterval(function(){\n"
    "  try{\n"
    "    var _an = window.parent && window.parent.__awNames;\n"
    "    if (_an && _an.length) { clearInterval(_awNamesPoll); awNamesApply(); return; }\n"
    "    if (++_awNamesTries >= 20) clearInterval(_awNamesPoll);\n"
    "  }catch(_e){ clearInterval(_awNamesPoll); }\n"
    "}, 700);"
)
H2_OLD = (
    "    if(historyPage.classList.contains('open')) renderHistory();\n"
    "  } else if(d.type === 'wird:openHistory'){"
)
H2_NEW = (
    "    if(historyPage.classList.contains('open')) renderHistory();\n"
    "  } else if(d.type === 'aw:names'){\n"
    "    awNamesApply();\n"
    "  } else if(d.type === 'wird:openHistory'){"
)


def sha(b):
    return hashlib.sha256(b).hexdigest()


def main():
    data = open(REL, 'rb').read()
    s = data.decode('utf-8')
    if all(m in s for m in DONE):
        print('index.html: names fix already in place, sha256 %s' % sha(data))
        return 0
    for name, old, new in (('awNamesApply', H1_OLD, H1_NEW), ('aw:names listener', H2_OLD, H2_NEW)):
        if new in s:
            print('index.html: hunk %s already in place' % name)
            continue
        n = s.count(old)
        if n != 1:
            print('index.html: hunk %s found %d times, expected 1 - stopping' % (name, n))
            return 1
        s = s.replace(old, new, 1)
    missing = [m for m in DONE if m not in s]
    if missing:
        print('index.html: the names fix is not in the page after patching (%s) - stopping' % missing)
        return 1
    out = s.encode('utf-8')
    open(REL, 'wb').write(out)
    print('index.html: names fix applied, sha256 %s' % sha(out))
    return 0


if __name__ == '__main__':
    sys.exit(main())
