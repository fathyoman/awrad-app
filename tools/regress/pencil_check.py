#!/usr/bin/env python3
"""Regression check: the pencil on a dhikr card must edit THAT card's visible text in place
(no new empty text box). Usage: pencil_check.py PATH/tools/index.html [outdir]
Renders the wird tracker (iframe template) in headless Chrome, clicks the first card's pencil."""
import json, os, re, subprocess, sys, threading, http.server, socketserver, functools, tempfile
page = sys.argv[1]; out = sys.argv[2] if len(sys.argv) > 2 else '.'
s = open(page, encoding='utf-8').read()
i = s.index('<script type="text/template" id="wirdAppTemplate">')
j = s.index('</script>', i)
t = s[i:j].split('>', 1)[1].replace('__WIRD_END__', '</' + 'script>')
h = '''<!doctype html><meta charset=utf-8><body style="margin:0"><iframe id=f style="width:400px;height:820px;border:0"></iframe>
<pre id=r style="position:fixed;left:0;bottom:0;margin:0;background:#fff;color:#000;font:12px monospace;white-space:pre-wrap"></pre>
<script>var SRC=%s;window.__awNames=[];var f=document.getElementById('f');f.srcdoc=SRC;
f.onload=function(){setTimeout(function(){var d=f.contentDocument,R={};
 try{var card=d.querySelector('.card');R.cards=d.querySelectorAll('.card').length;
  var nm=card.querySelector('.name').textContent.trim();R.name=nm;
  card.querySelector('[data-act=edtext]').click();
  setTimeout(function(){var ed=d.querySelector('.aw-text-edit');
   R.editing=ed?ed.className:'NONE';R.editText=ed?ed.textContent.trim():'';
   R.emptyBoxes=Array.from(d.querySelectorAll('.aw-text-edit')).filter(function(e){return !e.textContent.trim()}).length;
   R.editsExistingText=!!ed&&ed.textContent.trim().length>0&&(R.editText===nm||R.editText.indexOf(nm)>=0||nm.indexOf(R.editText)>=0);
   document.getElementById('r').textContent='RESULT '+JSON.stringify(R);},600);
 }catch(e){document.getElementById('r').textContent='RESULT '+JSON.stringify({err:String(e)})}},2500)};</script>''' % json.dumps(t).replace('</', '<\\/')
d = tempfile.mkdtemp(); open(os.path.join(d, 'h.html'), 'w', encoding='utf-8').write(h)
class Q(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=d, **k)
    def log_message(self, *a): pass
srv = socketserver.TCPServer(('127.0.0.1', 0), Q); port = srv.server_address[1]
threading.Thread(target=srv.serve_forever, daemon=True).start()
base = ['google-chrome', '--headless=new', '--no-sandbox', '--disable-gpu', '--window-size=400,830', '--virtual-time-budget=9000']
url = 'http://127.0.0.1:%d/h.html' % port
dom = subprocess.run(base + ['--dump-dom', url], capture_output=True, text=True, timeout=90).stdout
subprocess.run(base + ['--screenshot=' + os.path.join(out, 'pencil.png'), url], capture_output=True, timeout=90)
m = re.search(r'RESULT (\{.*?\})</pre>', dom, re.S)
R = json.loads(m.group(1).replace('&quot;', '"')) if m else {'err': 'no result'}
print('pencil check:', R)
ok = R.get('cards', 0) > 0 and R.get('emptyBoxes') == 0 and R.get('editsExistingText') is True
print('PENCIL', 'PASS' if ok else 'FAIL')
sys.exit(0 if ok else 1)
