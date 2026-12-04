#!/usr/bin/env python3
"""1.414 page checks in headless Chrome (wird tracker template): name-by-division gives one card per
matched name (target = weight); tapping the text does nothing; the pencil edits the goal and saves it;
the add dialog has the bigger box, once/every-day, reminder time and picture button, and saves them.
Usage: page414_check.py PATH/tools/index.html [outdir]"""
import json, os, re, subprocess, sys, threading, http.server, socketserver, tempfile
page = sys.argv[1]; out = sys.argv[2] if len(sys.argv) > 2 else '.'
s = open(page, encoding='utf-8').read()
i = s.index('<script type="text/template" id="wirdAppTemplate">')
j = s.index('</script>', i)
t = s[i:j].split('>', 1)[1].replace('__WIRD_END__', '</' + 'script>')
h = '''<!doctype html><meta charset=utf-8><body style="margin:0"><iframe id=f style="width:400px;height:820px;border:0"></iframe>
<pre id=r style="position:fixed;left:0;bottom:0;margin:0;background:#fff;color:#000;font:11px monospace;white-space:pre-wrap;max-width:400px"></pre>
<script>var SRC=%s;window.__awNames=[{n:'الجبار',v:206},{n:'الرؤوف',v:286}];
window.AwBridge={calls:[],wirdRemind:function(){this.calls.push(['remind'].concat([].slice.call(arguments)));return 'ok'},wirdRemindClear:function(){},hjPerm:function(){return 'granted'}};
var f=document.getElementById('f');f.srcdoc=SRC;var R={};
function done(){document.getElementById('r').textContent='RESULT '+JSON.stringify(R)}
f.onload=function(){setTimeout(function(){try{
 var d=f.contentDocument,w=f.contentWindow;
 var nd=w.eval('state').items.filter(function(x){return /^w_name_div/.test(x.id)});
 R.nameItems=nd.map(function(x){return x.name+'|'+x.target});
 R.nameCardsShown=Array.from(d.querySelectorAll('.card .name')).filter(function(e){return e.textContent.indexOf('اسمك بالتقسيم')>=0}).length;
 /* tap text does nothing */
 var c0=d.querySelector('.card'); var nm=c0.querySelector('.name');
 var cnt0=c0.querySelector('input.count').value;
 nm.click();
 R.dialogOpenAfterTextTap=d.getElementById('dlg').classList.contains('open');
 R.countChangedByTextTap=(d.querySelector('.card input.count').value!==cnt0);
 /* pencil edits the goal */
 var card=Array.from(d.querySelectorAll('.card')).filter(function(c){return c.querySelector('.name').textContent.indexOf('اسمك بالتقسيم')>=0})[0];
 var id=card.dataset.id;
 card.querySelector('[data-act=edtext]').click();
 setTimeout(function(){
  var pill=card.querySelector('.target-pill'); R.pillEditable=!!pill&&pill.isContentEditable;
  R.textEditable=!!card.querySelector('.name[contenteditable]');
  pill.focus(); pill.textContent='٧'; pill.blur();
  setTimeout(function(){
   var it=w.eval('state').items.find(function(x){return x.id===id});
   R.goalSaved=it.target; R.goalPersisted=JSON.parse(w.localStorage.getItem('wird_tracker_v2')).items.find(function(x){return x.id===id}).target;
   R.editingClosed=!d.querySelector('.aw-text-edit');
   /* add dialog */
   d.getElementById('addBtn').click();
   setTimeout(function(){
    var ta=d.getElementById('awAddName'); R.addBox=!!ta&&ta.tagName==='TEXTAREA'&&ta.getBoundingClientRect().height>=100;
    R.addOnce=!!d.querySelector('input[name=awAddRepeat][value=once]');
    R.addRemind=!!d.getElementById('awAddRemChk')&&!!d.getElementById('awAddRemTime');
    R.addImg=!!d.getElementById('awAddImgBtn');
    R.addStillHasPicks=d.querySelectorAll('#dlgField button').length>=6;
    ta.value='ذكر تجربة 414';
    d.querySelector('input[name=awAddRepeat][value=once]').checked=true;
    d.getElementById('awAddRemChk').checked=true; d.getElementById('awAddRemTime').value='09:30';
    d.getElementById('dlgOk').click();
    setTimeout(function(){
     var ni=w.eval('state').items.find(function(x){return x.name==='ذكر تجربة 414'});
     R.addedOnce=!!(ni&&ni.once); R.addedRemind=ni?ni.remind:null;
     R.bridgeCalls=window.AwBridge.calls.length;
     R.shownToday=!!Array.from(d.querySelectorAll('.card .name')).filter(function(e){return e.textContent.indexOf('ذكر تجربة 414')>=0})[0];
     done();
    },700);
   },700);
  },600);
 },700);
}catch(e){R.err=String(e);done()}},3500)};</script>''' % json.dumps(t).replace('</', '<\\/')
d = tempfile.mkdtemp(); open(os.path.join(d, 'h.html'), 'w', encoding='utf-8').write(h)
class Q(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=d, **k)
    def log_message(self, *a): pass
srv = socketserver.TCPServer(('127.0.0.1', 0), Q); port = srv.server_address[1]
threading.Thread(target=srv.serve_forever, daemon=True).start()
base = ['google-chrome', '--headless=new', '--no-sandbox', '--disable-gpu', '--window-size=400,830', '--virtual-time-budget=14000']
url = 'http://127.0.0.1:%d/h.html' % port
dom = subprocess.run(base + ['--dump-dom', url], capture_output=True, text=True, timeout=120).stdout
m = re.search(r'RESULT (\{.*?\})</pre>', dom, re.S)
import html as H
R = json.loads(H.unescape(m.group(1))) if m else {'err': 'no result'}
print('page414 check:', json.dumps(R, ensure_ascii=False))
fails = []
def need(k, ok):
    if not ok: fails.append(k)
need('name division: two cards', R.get('nameItems') == ['اسمك بالتقسيم: الجبار|206', 'اسمك بالتقسيم: الرؤوف|286'])
need('name division: both cards shown', R.get('nameCardsShown') == 2)
need('tap on text: no dialog', R.get('dialogOpenAfterTextTap') is False)
need('tap on text: count unchanged', R.get('countChangedByTextTap') is False)
need('pencil: goal editable in place', R.get('pillEditable') is True and R.get('textEditable') is True)
need('pencil: goal saved', R.get('goalSaved') == 7 and R.get('goalPersisted') == 7)
need('pencil: edit mode closed', R.get('editingClosed') is True)
need('add dialog: bigger box', R.get('addBox') is True)
need('add dialog: once/every day', R.get('addOnce') is True)
need('add dialog: reminder time', R.get('addRemind') is True)
need('add dialog: picture button', R.get('addImg') is True)
need('add dialog: name pickers kept', R.get('addStillHasPicks') is True)
need('add dialog: saves once + reminder + notifies app', R.get('addedOnce') is True and R.get('addedRemind') == '09:30' and (R.get('bridgeCalls') or 0) >= 1)
need('add dialog: new wird shown today', R.get('shownToday') is True)
print('PAGE414', 'PASS' if not fails else 'FAIL ' + '; '.join(fails))
sys.exit(1 if fails else 0)
