#!/usr/bin/env python3
"""Seeds two reminders into a copy of the app's shared_prefs file for the 1.416 gate.

One is a one-time reminder whose day has already passed (it must still fire, then remove
itself); the other is a wird reminder (it must stay out of the daily reminders list).
"""
import html
import re
import sys

src, dst = sys.argv[1], sys.argv[2]
try:
    s = open(src, encoding='utf-8').read()
except Exception:
    s = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map></map>"

notifs = ('[{"id":"t1","title":"TESTONCE","text":"one time body","mode":"clock","offset":0,'
          '"h":7,"m":0,"on":true,"page":"","date":"2020-01-01"},'
          '{"id":"wird:x","title":"WIRDENTRY","text":"wird body","mode":"clock","offset":0,'
          '"h":8,"m":0,"on":true,"page":""},'
          '{"id":"t2","title":"TESTSNOOZE","text":"snooze body","mode":"clock","offset":0,'
          '"h":9,"m":0,"on":true,"page":""}]')
val = html.escape(notifs, quote=True)

if '<string name="notifs">' in s:
    s = re.sub(r'<string name="notifs">.*?</string>',
               '<string name="notifs">%s</string>' % val, s, flags=re.S)
else:
    s = s.replace('</map>', '<string name="notifs">%s</string></map>' % val)
open(dst, 'w', encoding='utf-8').write(s)
print('seeded', dst)
