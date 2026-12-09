#!/usr/bin/env python3
"""2.00: put back the two silsila cards the 1.494 build dropped.

assets/tools/index.html carried two wrappers around awShowSufi that appended a card to the
top of the silsila view: "مقامات الأولياء حول العالم" (AwBridge.openMaqamat) and
"الطرق الصوفية في العالم" (AwBridge.openSufi). Both bridge methods still exist in
ToolsActivity (852 openSufi, 884 openMaqamat), so only the page lost them. This puts the
exact 1.485 wrappers back, after the awShowSufi definition, and refuses to continue unless
the result is the page this script was written against.

The page is edited by more than one hand, so the script checks the page for the two cards
instead of pinning a base sha: if both card titles are already in it, it leaves the page
alone; otherwise it inserts the block before </body> and refuses to continue unless both
titles are in the result.
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'
DONE = ('مقامات الأولياء حول العالم</span>', 'الطرق الصوفية في العالم</span>')

BLOCK = 'window.awShowSufi=(function(o){return function(){o();try{var c=document.getElementById(\'awToolContent\');if(c)c.insertAdjacentHTML(\'afterbegin\',\'<button onclick="AwBridge.openMaqamat()" style="width:100%;text-align:right;position:relative;overflow:hidden;border-radius:24px;padding:18px;margin-bottom:14px;background:radial-gradient(120% 140% at 85% 0%,rgba(230,195,106,.25),transparent 55%),linear-gradient(155deg,#14463b,#0a2622 62%,#10261f);border:1px solid rgba(230,195,106,.55);box-shadow:0 10px 26px rgba(0,0,0,.45);display:flex;align-items:center;gap:14px"><span style="flex:none;width:52px;height:52px;border-radius:16px;display:flex;align-items:center;justify-content:center;background:linear-gradient(160deg,rgba(230,195,106,.3),rgba(230,195,106,.08));border:1px solid rgba(230,195,106,.5)"><svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#f3dc9a" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H4z"/><path d="M20 5h-6a3 3 0 0 0-3 3"/><path d="M20 5v13h-7"/></svg></span><span><span style="display:block;font-size:19px;font-weight:800;color:#f6e3a6">مقامات الأولياء حول العالم</span><span style="display:block;font-size:12px;color:#a9d3c2;margin-top:3px">مقامات وأضرحة بالصور، اضغط للفتح</span></span></button>\')}catch(e){}}})(window.awShowSufi);\nwindow.awShowSufi=(function(o){return function(){o();try{var c=document.getElementById(\'awToolContent\');if(c)c.insertAdjacentHTML(\'afterbegin\',\'<button onclick="AwBridge.openSufi()" style="width:100%;text-align:right;position:relative;overflow:hidden;border-radius:24px;padding:18px;margin-bottom:14px;background:radial-gradient(120% 140% at 85% 0%,rgba(230,195,106,.25),transparent 55%),linear-gradient(155deg,#14463b,#0a2622 62%,#10261f);border:1px solid rgba(230,195,106,.55);box-shadow:0 10px 26px rgba(0,0,0,.45);display:flex;align-items:center;gap:14px"><span style="flex:none;width:52px;height:52px;border-radius:16px;display:flex;align-items:center;justify-content:center;background:linear-gradient(160deg,rgba(230,195,106,.3),rgba(230,195,106,.08));border:1px solid rgba(230,195,106,.5)"><svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#f3dc9a" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H4z"/><path d="M20 5h-6a3 3 0 0 0-3 3"/><path d="M20 5v13h-7"/></svg></span><span><span style="display:block;font-size:19px;font-weight:800;color:#f6e3a6">الطرق الصوفية في العالم</span><span style="display:block;font-size:12px;color:#a9d3c2;margin-top:3px">دليل جامع بالصور، اضغط للفتح</span></span></button>\')}catch(e){}}})(window.awShowSufi);'

MARK = 'window.awShowSufi = function(){'


def sha(b):
    return hashlib.sha256(b).hexdigest()


def close_of(s, i):
    """Index just after the brace that closes the function body starting at the '{' of i."""
    depth = 0
    q = None
    while i < len(s):
        ch = s[i]
        if q:
            if ch == '\\':
                i += 2
                continue
            if ch == q:
                q = None
        elif ch in ('"', "'", '`'):
            q = ch
        elif ch == '{':
            depth += 1
        elif ch == '}':
            depth -= 1
            if depth == 0:
                return i + 1
        i += 1
    return -1


def main():
    data = open(REL, 'rb').read()
    s = data.decode('utf-8')
    if all(m in s for m in DONE):
        print('index.html: silsila cards already restored, sha256 %s' % sha(data))
        return 0
    k = s.rfind('</body>')
    if k < 0:
        print('index.html: no </body> - stopping')
        return 1
    # a separate script at the end of the page: awShowSufi is defined by then, and nothing
    # already inside an IIFE is disturbed
    out = (s[:k] + '<script>\n' + BLOCK + '\n</script>\n' + s[k:]).encode('utf-8')
    got = sha(out)
    missing = [m for m in DONE if m not in out.decode('utf-8')]
    if missing:
        print('index.html: the two cards are not in the page after patching (%s) - stopping' % missing)
        return 1
    open(REL, 'wb').write(out)
    print('index.html: two silsila cards restored, sha256 %s' % got)
    return 0


if __name__ == '__main__':
    sys.exit(main())
