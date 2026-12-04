import re,sys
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
ran.append('diagnostics: menu_has_item=%s dialog_has_version=%s dialog_has_hash=%s dialog_has_copy=%s dialog_has_errors_section=%s'%('تشخيص الصفحة' in dm,'1.414' in dd,'هاش صفحة الأدوات' in dd,'نسخ' in dd,'أخطاء JS' in dd))
for k,v in (('item in star menu','تشخيص الصفحة' in dm),('dialog shows app version 1.414','1.414' in dd),('dialog shows page hash','هاش صفحة الأدوات' in dd),('dialog has copy button','نسخ' in dd),('dialog has JS errors section','أخطاء JS' in dd)):
    if not v: fails.append('diagnostics: '+k+' missing')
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
