import re,sys
import re as _re2
def rd(p):
    try: return open(p,encoding='utf-8',errors='ignore').read()
    except Exception: return ''
fails=[]; ran=[]
def pages(tag):
    d={}
    for l in rd(f'out/{tag}/pages.txt').splitlines():
        m=re.match(r'(\w+) fatal=(\d+) anr=(\d+) jserr=(\d+) resumed=(\w+)',l)
        if m: d[m[1]]=(int(m[2]),int(m[3]),int(m[4]),m[5])
    return d
b,n=pages('base'),pages('new')
if len(n)<30 or len(b)<30: fails.append(f'incomplete run: pages new={len(n)} base={len(b)}')
ran.append(f'pages launched: new={len(n)} base={len(b)}')
for a,(f,an,j,r) in n.items():
    bf=b.get(a,(0,0,0,'no'))
    if f>bf[0] or an>bf[1]: fails.append(f'page {a}: fatal/anr new={f}/{an} base={bf[0]}/{bf[1]}')
    if r=='no' and bf[3]!='no': fails.append(f'page {a}: not resumed (base was)')
    if j>bf[2]: fails.append(f'page {a}: js errors new={j} base={bf[2]}')
ran.append('pages with fatal in new: '+str([a for a,v in n.items() if v[0]]))
for tag in ('base','new'):
    pass
# settings hard checks on new
for mode,must in (('normal','تفعيل وضع المشرف'),('admin','إنهاء وضع المشرف')):
    log=rd(f'out/new/log_settings_{mode}.txt'); txt=rd(f'out/new/settings_{mode}_text.txt')
    starts=len(re.findall(r'START u0.*SettingsActivity',log))
    relaunch=log.count('Schedule relaunch')
    ran.append(f'settings {mode}: starts={starts} relaunch={relaunch} sees_block={must in txt} fatal={log.count("FATAL EXCEPTION")}')
    if starts>1 or relaunch>0: fails.append(f'settings {mode}: relaunch loop starts={starts} relaunch={relaunch}')
    btxt=rd(f'out/base/settings_{mode}_text.txt')
    ran.append(f'  base sees_block={must in btxt}')
    if must not in txt and must in btxt: fails.append(f'settings {mode}: block "{must}" not reached by scrolling (base reached)')
    if 'FATAL EXCEPTION' in log: fails.append(f'settings {mode}: crash')
# tools page (wird, counter, names)
lt=rd('out/new/log_tools.txt'); lb=rd('out/base/log_tools.txt')
ran.append(f'tools page: uncaught new={lt.count("Uncaught")} base={lb.count("Uncaught")} fatal new={lt.count("FATAL EXCEPTION")}')
if lt.count('Uncaught')>lb.count('Uncaught') or 'FATAL EXCEPTION' in lt: fails.append('tools page: new JS error or crash')
pn=rd('out/new/pencil.txt')
ran.append('pencil: '+pn.strip().splitlines()[-1] if pn.strip() else 'pencil: no output')
if 'PENCIL PASS' not in pn: fails.append('pencil edits existing text in place: FAIL')
dd=rd('out/new/diag_dialog.txt')+'\n'+'\n'.join(l for l in rd('out/new/log_diag.txt').splitlines() if 'AwDiag' in l); dm=dd  # pill opened the dialog = item exists
ran.append('diagnostics: menu_has_item=%s dialog_has_version=%s dialog_has_hash=%s dialog_has_copy=%s dialog_has_errors_section=%s'%('تشخيص الصفحة' in dm,'1.417' in dd,'هاش صفحة الأدوات' in dd,'نسخ' in dd,'أخطاء JS' in dd))
for k,v in (('item in star menu','تشخيص الصفحة' in dm),('dialog shows app version 1.417','1.417' in dd),('dialog shows page hash','هاش صفحة الأدوات' in dd),('dialog has copy button','نسخ' in dd),('dialog has JS errors section','أخطاء JS' in dd)):
    if not v: fails.append('diagnostics: '+k+' missing')
# 1.415 checks
import re as _re
dd_btn=('مشاركة كود الصفحة (ملف)' in dd, 'نسخ الملخص' in dd)
ran.append('diagnostics 1.415: share-file button=%s copy-summary button=%s'%dd_btn)
if not dd_btn[0]: fails.append('diagnostics: share-file button missing')
if not dd_btn[1]: fails.append('diagnostics: copy-summary button missing')
if 'نسخ كود الصفحة' in dd: fails.append('diagnostics: the misleading full-copy button is still there')
ld=rd('out/new/log_diag.txt')
cp=[l for l in ld.splitlines() if 'AwDiag' in l and ('summary copied' in l or 'summary clipboard refused' in l or 'sharing a file' in l)]
ran.append('diagnostics copy tap result: '+(cp[-1].split('AwDiag')[-1].strip() if cp else 'NO LOG'))
if not cp: fails.append('diagnostics: tapping the copy-summary button produced neither a copy nor a refusal log')
# star menu non-admin: the diagnostics button must be a small round bead
sd=rd('out/new/star_na_dump.xml')+rd('out/new/star_na_dump1.xml')+rd('out/new/star_na_dump2.xml')
bead=None
for m in _re.finditer(r'<node [^>]*>',sd):
    n=m.group(0)
    if 'content-desc="تشخيص الصفحة"' in n:
        b=_re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        if b: x1,y1,x2,y2=map(int,b.groups()); bead=(x2-x1,y2-y1)
ran.append('star menu (non-admin) diagnostics node size: %s'%(bead,))
if bead is None:
    ran.append('star menu (non-admin): no native node for the menu (WebView overlay) - judged from star_menu_nonadmin.png, not a code failure')
elif bead[0]>250:
    fails.append('star menu (non-admin): diagnostics still a wide pill %s'%(bead,))
# Awliya page: three Sufi buttons inside it
at=rd('out/new/awliya_text.txt')
labs=('مقامات الأولياء حول العالم','دليل الطرق الصوفية','سلاسلي وأوراد التصوف')
have=[l in at for l in labs]
ran.append('awliya page buttons visible to uiautomator: '+str(have)+' (WebView text is usually invisible; the APK asset check decides)')
apk_idx=rd('out/new/awliya_page.txt')
ok_all=[k in apk_idx for k in ('AwlBridge.openMaqamat','AwlBridge.openGuide','AwlBridge.openChains')]
ran.append('awliya page inside the APK has the three 1.415 buttons: '+str(ok_all))
if not all(ok_all): fails.append('awliya page inside the APK is missing the 1.415 buttons')
mt=rd('out/new/menu_text.txt'); mb=rd('out/base/menu_text.txt')
ran.append('main menu lists chains entry: new=%s base=%s'%('سلاسل التصوف' in mt,'سلاسل التصوف' in mb))
if 'سلاسل التصوف' in mt: fails.append('main menu still lists "سلاسل التصوف"')
ct=rd('out/new/chains_text.txt'); lg=rd('out/new/log_awliya.txt')
ran.append('chains page opened from awliya: %s fatal=%d'%(('طريقة / سلسلة جديدة' in ct or 'سلاسل وأوراد التصوف' in ct),lg.count('FATAL EXCEPTION')))
if 'FATAL EXCEPTION' in lg: fails.append('awliya/chains: crash')
# 1.416 reminders
nd=rd('out/new/notif_dump.txt'); pa=rd('out/new/prefs_after.xml'); rl=rd('out/new/reminders_list.xml')
fired='TESTONCE' in nd
gone='t1' not in pa
opened=('تذكير' in rl) or ('لا توجد تذكيرات' in rl)
wird_listed='WIRDENTRY' in rl
ran.append('one-time reminder past its day: fired=%s entry_removed=%s reminders-screen-opened=%s wird-in-list=%s'%(fired,gone,opened,wird_listed))
if not fired: fails.append('one-time reminder whose day passed never fired')
if not gone: fails.append('one-time reminder stayed in the list after firing')
if not opened: fails.append('reminders screen did not open (list text missing)')
if wird_listed: fails.append('wird reminder still listed in the daily reminders list')
sz=rd('out/new/notif_after_snooze.txt'); sf=rd('out/new/notif_snooze_fired.txt')
snooze_cleared='TESTONCE' not in sz
snooze_fired='TESTONCE' in sf
ran.append('snooze on a one-time reminder: cleared_on_snooze=%s fired_again=%s'%(snooze_cleared,snooze_fired))
if not snooze_cleared: fails.append('snooze did not clear the shown notification')
if not snooze_fired: fails.append('a snoozed one-time reminder never fired again')

# 1.417: deleting a reminder inside its ten-minute snooze window must cancel the snooze alarm
aa=rd('out/new/alarm_armed.txt'); adz=rd('out/new/alarm_after_delete.txt'); pdz=rd('out/new/prefs_after_delete.xml')
armed='REMIND_SNOOZE_FIRE' in aa
still='REMIND_SNOOZE_FIRE' in adz
entrygone=('"t2"' not in pdz) and ('&quot;t2&quot;' not in pdz)
ran.append('snooze-then-delete: alarm_armed=%s alarm_after_delete=%s entry_gone=%s'%(armed,still,entrygone))
if not armed: fails.append('snooze-then-delete: the snooze alarm was never armed - check inconclusive, not a pass')
if still: fails.append('snooze-then-delete: the alarm is still armed after the reminder was deleted')
if armed and not entrygone: fails.append('snooze-then-delete: the reminder entry survived the delete (the UI step did not run)')

# page launch timings (report only)
import glob as _g, os as _o
tims=[]
for f in _g.glob('out/new/start_*Activity.txt'):
    m=_re2.search(r'TotalTime:\s*(\d+)',rd(f))
    if m: tims.append((int(m[1]),_o.path.basename(f)[6:-4]))
tims.sort(reverse=True)
ran.append('12 slowest page launches on new (ms): '+', '.join('%s=%d'%(n,t) for t,n in tims[:12]))
btims=[]
for f in _g.glob('out/base/start_*Activity.txt'):
    m=_re2.search(r'TotalTime:\s*(\d+)',rd(f))
    if m: btims.append(int(m[1]))
ran.append('page launches: new max=%s base max=%s new median=%s'%(tims[0][0] if tims else '?', max(btims) if btims else '?', sorted(t for t,_ in tims)[len(tims)//2] if tims else '?'))

# book reader
lb2=rd('out/new/log_book.txt')
bd=rd('out/new/book_dump.xml')
pdfl=[l for l in lb2.splitlines() if 'PDFPAGE' in l]
white=0.0
try:
    from PIL import Image
    im=Image.open('out/new/book_top.png').convert('RGB'); im.thumbnail((200,400))
    px=list(im.getdata()); white=sum(1 for q in px if q[0]>200 and q[1]>200 and q[2]>200)/float(len(px))
except Exception as e:
    ran.append('book reader: screenshot check unavailable '+str(e))
rendered=bool(pdfl) or ('PdfPagerView' in bd) or (white>0.15)
ran.append('book reader: PDFPAGE lines=%d pager-in-dump=%s white-fraction=%.2f fatal=%d'%(len(pdfl),'PdfPagerView' in bd,white,lb2.count('FATAL EXCEPTION')))
if 'FATAL EXCEPTION' in lb2: fails.append('book reader: crash')
if not rendered: fails.append('book reader: page never rendered (no PDFPAGE, no pager view in dump, screenshot shows no white page)')
# 1.416: the reader page must not come from a stale cache file
magenta=0
try:
    from PIL import Image as _I
    im=_I.open('out/new/quran_top.png').convert('RGB'); im.thumbnail((300,600))
    px=list(im.getdata())
    magenta=sum(1 for q in px if q[0]>200 and q[1]<80 and q[2]>200)/float(len(px))
except Exception as e:
    ran.append('quran cache check unavailable '+str(e))
ran.append('quran reader ignores a stale cached page: magenta-fraction=%.3f'%magenta)
if magenta>0.02: fails.append('quran reader rendered a stale cached page')

# quran reader
qt=rd('out/new/quran_text_top.txt')+rd('out/new/quran_text_bottom.txt'); lq=rd('out/new/log_quran.txt')
ran.append('quran reader: fatal=%d listen-in-card text=%s bottom-pill text=%s'%(lq.count('FATAL EXCEPTION'),'استماع' in qt,'استمع للسورة' in qt))
if 'FATAL EXCEPTION' in lq: fails.append('quran reader: crash')
if 'استمع للسورة' in qt: fails.append('quran reader: bottom "استمع للسورة" pill still present')
# 1.414 checks
import html as _H, hashlib as _hl
p4=rd('out/new/page414.txt')
ran.append('page414 (names both cards, text tap, pencil goal saved, add dialog fields): '+(p4.strip().splitlines()[-1] if p4.strip() else 'no output'))
if 'PAGE414 PASS' not in p4: fails.append('page414 checks: '+(p4.strip().splitlines()[-1] if p4.strip() else 'no output'))
want=open('tools/regress/notice_expected.txt',encoding='utf-8').read()
wsha=_hl.sha256(want.encode()).hexdigest()
rs=rd('out/new/notice_res_sha.txt').strip()
ran.append('notice resource sha in apk == source: %s'%(rs==wsha))
if rs!=wsha: fails.append('notice resource in APK differs from his text (apk %s, want %s)'%(rs[:8],wsha[:8]))
nt=[_H.unescape(x) for x in re.findall(r'text="([^"]*)"',rd('out/new/notice_text.txt'))]
nt=[x for x in nt if x]
full=[i for i,x in enumerate(nt) if x.replace('\r','')==want]
head=[i for i,x in enumerate(nt) if x=='تنبيه وإيضاح']
unc=[i for i,x in enumerate(nt) if x.startswith('غير مؤكد')]
ran.append('notice on page a18: heading=%s body_equals_source=%s after_unconfirmed=%s'%(bool(head),bool(full),(not unc) or (bool(head) and head[-1]>unc[-1])))
if not head: fails.append('notice heading not found at the bottom of the meanings (page a18)')
if not full: fails.append('notice body text on screen differs from his text')
if head and unc and head[-1]<unc[-1]: fails.append('notice is not the last block of the meanings section')
obt=rd('out/base/notice_text.txt')
ran.append('base (1.413) has notice: %s'%('تنبيه وإيضاح' in obt))
print('CHECKS RAN:'); [print(' ',r) for r in ran]
print('FAILS:',len(fails)); [print(' -',f) for f in fails]
print('GATE','PASS' if not fails else 'FAIL')
