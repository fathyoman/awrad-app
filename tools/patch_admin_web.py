#!/usr/bin/env python3
"""2.00: the admin web edits on assets/tools/index.html travel as a patch, like the rest.

Commit b082a99 put awAskNum / awAskTags and their six call sites straight into the page in
git. The page is 4.4 MB and the only write route to the branch is the web editor, so the
branch copy stays the 1.498 page and every page edit travels as a script that applies its
hunks and refuses to continue unless the result is byte for byte the reviewed page.

  base   c2655ad3...  (1.498 after patch_index_names, patch_sufi_cards, patch_wird_align)
  target dff35b06...  (the same page with the admin web edits)

The six hunks below are the exact diff of b082a99 on this file, nothing added.
"""
import hashlib
import sys

REL = 'app/src/main/assets/tools/index.html'
BASE = 'c2655ad3ffe2bde2b9da347192148d3ecbc311e1006b224ecc9fe7722548dd82'
WANT = 'dff35b06889d4121923a58981b39d9eca6f198ce79b94bf1a1da93b6524bee1f'

BLOCKS = [
    (
        "function editMeta(sectionId,index){var cards=getCards(sectionId);if(!cards||!cards[index])return;var card=ensureMeta(cards[index]);var tags=prompt('وسوم: morning,evening,night,protect,fath,heal,general',(card.tags||[]).join(','));if(tags===null)return;card.tags=tags.split(/[,\\s]+/).map(function(s){return s.trim();}).filter(Boolean);var note=prompt('ملاحظة:',card.note||'');if(note!==null)card.note=note.trim();saveData();renderAll();awRenderTodayPath();toast('تم الحفظ');}",
        "function editMeta(sectionId,index){var cards=getCards(sectionId);if(!cards||!cards[index])return;var card=ensureMeta(cards[index]);awAskTags(card.tags||[],function(tags){if(tags===null)return;card.tags=tags;var note=prompt('ملاحظة:',card.note||'');if(note!==null)card.note=note.trim();saveData();renderAll();awRenderTodayPath();toast('تم الحفظ');});}",
    ),
    (
        "window.awSitEdit=function(j){var S=SIT[sitCur],a=S.a[j];if(!a)return;var nt=prompt('تعديل نص البطاقة:',a.t);if(nt==null)return;nt=nt.replace(/^\\s+|\\s+$/g,'');if(!nt)return;var nc=prompt('العدد:',''+a.c);var o=sitCustom();o.edits=o.edits||{};o.edits[sitCur]=o.edits[sitCur]||{};o.edits[sitCur][j]={t:nt};if(nc&&+nc>0)o.edits[sitCur][j].c=+nc;sitCustomSave(o);a.t=nt;if(nc&&+nc>0){a.c=+nc;sitLeft[sitCur][j]=+nc}window.awShowSituations()};\nwindow.awSitAddCard=function(){var t=prompt('نص البطاقة الجديدة:');if(!t)return;t=t.replace(/^\\s+|\\s+$/g,'');if(!t)return;var c=prompt('العدد:','1');var x={t:t,c:(+c>0?+c:1),s:'أضيفت من وضع الإشراف'};var o=sitCustom();o.added=o.added||[];var g=null;for(var i=0;i<o.added.length;i++)if(o.added[i].i===sitCur)g=o.added[i];if(!g){g={i:sitCur,a:[]};o.added.push(g)}g.a.push(x);sitCustomSave(o);SIT[sitCur].a.push(x);sitLeft[sitCur].push(x.c);window.awShowSituations()};",
        "/* 2.00 (Fathy 81926932 + 81942485): العدد والوسوم تتختار من أزرار، مش تتكتب في prompt. */\nfunction awAskNum(title, cur, cb){\n  var wrap, done = false;\n  function close(v){ if(done) return; done = true; try{ wrap.parentNode.removeChild(wrap); }catch(e){} cb(v); }\n  try{\n    wrap = document.createElement('div');\n    wrap.id = 'awAskNum';\n    wrap.style.cssText = 'position:fixed;inset:0;background:rgba(2,6,23,.78);z-index:99999;display:flex;align-items:center;justify-content:center;padding:16px';\n    var box = document.createElement('div');\n    box.style.cssText = 'background:#0f172a;border:1px solid #334155;border-radius:16px;padding:16px;width:100%;max-width:340px;color:#e2e8f0;direction:rtl';\n    var h = document.createElement('div');\n    h.textContent = title;\n    h.style.cssText = 'font-weight:700;margin-bottom:10px;font-size:14px;line-height:1.6';\n    var inp = document.createElement('input');\n    inp.type = 'number'; inp.inputMode = 'numeric'; inp.min = '0';\n    inp.value = (cur || 0);\n    inp.style.cssText = 'width:100%;padding:10px;border-radius:10px;border:1px solid #475569;background:#020617;color:#e2e8f0;font-size:20px;text-align:center';\n    var chips = document.createElement('div');\n    chips.style.cssText = 'display:flex;flex-wrap:wrap;gap:6px;margin:10px 0';\n    [1,3,7,10,33,100].forEach(function(n){\n      var b = document.createElement('button');\n      b.type = 'button'; b.textContent = n;\n      b.style.cssText = 'padding:6px 12px;border-radius:999px;border:1px solid #475569;background:#1e293b;color:#e2e8f0;font-size:13px';\n      b.onclick = function(){ inp.value = n; };\n      chips.appendChild(b);\n    });\n    var step = document.createElement('div');\n    step.style.cssText = 'display:flex;gap:8px;margin-bottom:10px';\n    [['-',-1],['+',1]].forEach(function(p){\n      var b = document.createElement('button');\n      b.type = 'button'; b.textContent = p[0];\n      b.style.cssText = 'flex:1;padding:8px;border-radius:10px;border:1px solid #475569;background:#1e293b;color:#e2e8f0;font-size:18px';\n      b.onclick = function(){ var v = parseInt(inp.value,10); if(isNaN(v)) v = 0; inp.value = Math.max(0, v + p[1]); };\n      step.appendChild(b);\n    });\n    var row = document.createElement('div');\n    row.style.cssText = 'display:flex;gap:8px';\n    var ok = document.createElement('button');\n    ok.type = 'button'; ok.textContent = 'حفظ';\n    ok.style.cssText = 'flex:1;padding:10px;border-radius:10px;border:0;background:#059669;color:#fff;font-weight:700';\n    ok.onclick = function(){ var v = parseInt(inp.value,10); if(isNaN(v) || v < 0) v = 0; close(v); };\n    var no = document.createElement('button');\n    no.type = 'button'; no.textContent = 'إلغاء';\n    no.style.cssText = 'flex:1;padding:10px;border-radius:10px;border:1px solid #475569;background:#1e293b;color:#e2e8f0';\n    no.onclick = function(){ close(null); };\n    row.appendChild(ok); row.appendChild(no);\n    box.appendChild(h); box.appendChild(inp); box.appendChild(chips); box.appendChild(step); box.appendChild(row);\n    wrap.appendChild(box); document.body.appendChild(wrap);\n    try{ inp.focus(); inp.select(); }catch(e){}\n  }catch(e){ close(null); }\n}\nfunction awAskTags(cur, cb){\n  var ALL = [['morning','صباح'],['evening','مساء'],['night','ليل'],['protect','حفظ'],['fath','فتح'],['heal','شفاء'],['general','عام']];\n  var pick = {}; (cur||[]).forEach(function(t){ pick[t] = 1; });\n  var wrap, done = false;\n  function close(v){ if(done) return; done = true; try{ wrap.parentNode.removeChild(wrap); }catch(e){} cb(v); }\n  try{\n    wrap = document.createElement('div');\n    wrap.id = 'awAskTags';\n    wrap.style.cssText = 'position:fixed;inset:0;background:rgba(2,6,23,.78);z-index:99999;display:flex;align-items:center;justify-content:center;padding:16px';\n    var box = document.createElement('div');\n    box.style.cssText = 'background:#0f172a;border:1px solid #334155;border-radius:16px;padding:16px;width:100%;max-width:340px;color:#e2e8f0;direction:rtl';\n    var h = document.createElement('div');\n    h.textContent = 'الوسوم';\n    h.style.cssText = 'font-weight:700;margin-bottom:10px;font-size:14px';\n    var chips = document.createElement('div');\n    chips.style.cssText = 'display:flex;flex-wrap:wrap;gap:8px;margin-bottom:12px';\n    ALL.forEach(function(t){\n      var b = document.createElement('button');\n      b.type = 'button'; b.textContent = t[1];\n      var on = function(){ return !!pick[t[0]]; };\n      var paint = function(){\n        b.style.cssText = 'padding:8px 14px;border-radius:999px;border:1px solid ' + (on() ? '#059669' : '#475569') + ';background:' + (on() ? '#065f46' : '#1e293b') + ';color:#e2e8f0;font-size:13px';\n      };\n      paint();\n      b.onclick = function(){ if(pick[t[0]]) delete pick[t[0]]; else pick[t[0]] = 1; paint(); };\n      chips.appendChild(b);\n    });\n    var row = document.createElement('div');\n    row.style.cssText = 'display:flex;gap:8px';\n    var ok = document.createElement('button');\n    ok.type = 'button'; ok.textContent = 'حفظ';\n    ok.style.cssText = 'flex:1;padding:10px;border-radius:10px;border:0;background:#059669;color:#fff;font-weight:700';\n    ok.onclick = function(){ close(Object.keys(pick)); };\n    var no = document.createElement('button');\n    no.type = 'button'; no.textContent = 'إلغاء';\n    no.style.cssText = 'flex:1;padding:10px;border-radius:10px;border:1px solid #475569;background:#1e293b;color:#e2e8f0';\n    no.onclick = function(){ close(null); };\n    row.appendChild(ok); row.appendChild(no);\n    box.appendChild(h); box.appendChild(chips); box.appendChild(row);\n    wrap.appendChild(box); document.body.appendChild(wrap);\n  }catch(e){ close(null); }\n}\nwindow.awSitEdit=function(j){var S=SIT[sitCur],a=S.a[j];if(!a)return;var nt=prompt('تعديل نص البطاقة:',a.t);if(nt==null)return;nt=nt.replace(/^\\s+|\\s+$/g,'');if(!nt)return;awAskNum('العدد:',a.c||1,function(nc){if(nc===null)return;var o=sitCustom();o.edits=o.edits||{};o.edits[sitCur]=o.edits[sitCur]||{};o.edits[sitCur][j]={t:nt};if(nc>0)o.edits[sitCur][j].c=nc;sitCustomSave(o);a.t=nt;if(nc>0){a.c=nc;sitLeft[sitCur][j]=nc}window.awShowSituations();});};\nwindow.awSitAddCard=function(){var t=prompt('نص البطاقة الجديدة:');if(!t)return;t=t.replace(/^\\s+|\\s+$/g,'');if(!t)return;awAskNum('العدد:',1,function(c){if(c===null)return;var x={t:t,c:(c>0?c:1),s:'أضيفت من وضع الإشراف'};var o=sitCustom();o.added=o.added||[];var g=null;for(var i=0;i<o.added.length;i++)if(o.added[i].i===sitCur)g=o.added[i];if(!g){g={i:sitCur,a:[]};o.added.push(g)}g.a.push(x);sitCustomSave(o);SIT[sitCur].a.push(x);sitLeft[sitCur].push(x.c);window.awShowSituations();});};",
    ),
    (
        "    var msg = 'اكتب العدد الحالي'+(tg?(' (الهدف '+tg+')'):'')+':';\n    var neu = prompt(msg, String(cur));\n    if(neu===null) return;\n    neu = String(neu).replace(/[^\\d]/g,'');\n    if(neu==='') return;\n    var v = parseInt(neu,10);\n    if(isNaN(v)||v<0) v=0;\n    o[id]=v; save(o); paint(id);",
        "    awAskNum('اكتب العدد الحالي'+(tg?(' (الهدف '+tg+')'):''), cur, function(neu){\n      if(neu===null) return;\n      var v = neu|0; if(v<0) v=0;\n      o[id]=v; save(o); paint(id);\n    });",
    ),
    (
        "      var v=prompt('اكتب العدد الحالي:',String(cur)); if(v===null) return;\n      var nv=toInt(v); if(nv===null) return;\n      return mutate(cardId,id,function(a,i){ a[i].cnt=nv; });",
        "      return awAskNum('اكتب العدد الحالي:',cur,function(v){ if(v===null) return; mutate(cardId,id,function(a,i){ a[i].cnt=v; }); });",
    ),
    (
        "      var v2=prompt('اكتب العدد المطلوب (الهدف) — اتركه 0 لبدون هدف:',String(cur2)); if(v2===null) return;\n      var nv2=toInt(v2); if(nv2===null) nv2=0;\n      return mutate(cardId,id,function(a,i){ a[i].tg=nv2; });",
        "      return awAskNum('اكتب العدد المطلوب (الهدف) — 0 = بدون هدف:',cur2,function(v2){ if(v2===null) return; mutate(cardId,id,function(a,i){ a[i].tg=v2; }); });",
    ),
    (
        "    var v=prompt('العدد المطلوب:',String(cur)); if(v===null) return;\n    var nv=toInt(v); if(nv===null||nv<=0) return;\n    var tg=rd(K_TG,{}); tg[id]=nv; wr(K_TG,tg);\n    paintTarget(id,nv);\n    toast('تم حفظ العدد المطلوب ✓');",
        "    awAskNum('العدد المطلوب:',cur,function(v){\n      if(v===null||v<=0) return;\n      var tg=rd(K_TG,{}); tg[id]=v; wr(K_TG,tg);\n      paintTarget(id,v);\n      toast('تم حفظ العدد المطلوب ✓');\n    });",
    ),

]


def sha(b):
    return hashlib.sha256(b).hexdigest()


def main():
    data = open(REL, 'rb').read()
    cur = sha(data)
    if cur == WANT:
        print('index.html: admin web edits already in place')
        return 0
    if cur != BASE:
        print('index.html: unexpected file, sha %s (want base %s or target %s)'
              % (cur, BASE[:12], WANT[:12]))
        return 1
    s = data.decode('utf-8')
    for n, (old, new) in enumerate(BLOCKS, 1):
        hits = s.count(old)
        if hits != 1:
            print('index.html: hunk %d found %d times, expected 1 - stopping' % (n, hits))
            return 1
        s = s.replace(old, new, 1)
    out = s.encode('utf-8')
    got = sha(out)
    if got != WANT:
        print('index.html: patched file is %s, expected %s - stopping' % (got, WANT))
        return 1
    open(REL, 'wb').write(out)
    print('index.html: admin web edits applied, sha256 %s' % got)
    return 0


if __name__ == '__main__':
    sys.exit(main())
