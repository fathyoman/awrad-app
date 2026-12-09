#!/usr/bin/env python3
"""2.00: put the names fix into assets/tools/index.html at build time.

The page is 4.4 MB. The only write route to the branch is the GitHub editor, which
cannot carry a file that size, so the branch keeps the 1.498 page and the fix travels
as this script. It applies the two hunks of commit 9bea479 and then refuses to go on
unless the result is byte for byte the page that was reviewed:

  base   a0f5136...  (1.498, what the branch carries)
  target 68dd61e1... (the page with the names fix)

Anything else stops the build. A patch that cannot prove its result is not a patch.
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'
BASE = 'a0f513623d64a4320fb99e4d71d782d0178c7fd5fe8e657f75db018976990985'
WANT = '68dd61e16e621b02cbaa86b8cc7472fb4298df1b6dc01aecc23f6cb6c5a08fc9'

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
    cur = sha(data)
    if cur == WANT:
        print('index.html: names fix already in place')
        return 0
    if cur != BASE:
        print('index.html: unexpected file, sha %s (want base %s or target %s)' % (cur, BASE[:12], WANT[:12]))
        return 1
    s = data.decode('utf-8')
    for name, old, new in (('awNamesApply', H1_OLD, H1_NEW), ('aw:names listener', H2_OLD, H2_NEW)):
        n = s.count(old)
        if n != 1:
            print('index.html: hunk %s found %d times, expected 1 - stopping' % (name, n))
            return 1
        s = s.replace(old, new, 1)
    out = s.encode('utf-8')
    got = sha(out)
    if got != WANT:
        print('index.html: patched file is %s, expected %s - stopping' % (got, WANT))
        return 1
    open(REL, 'wb').write(out)
    print('index.html: names fix applied, sha256 %s' % got)
    return 0


if __name__ == '__main__':
    sys.exit(main())
