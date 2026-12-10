#!/usr/bin/env python3
"""2.04: صفحة الورد — الستة اللي فتحي اعتمدهم (رسالة 00:46، 11 ديسمبر 2026).

1) سلسلة الأيام: موجودة أصلاً (calcStreak + #streakNum) — الباتش بيتأكد إنها لسه موجودة.
2) ورد بالصوت: زرار 🔊 في كارت الورد بينادي AwBridge.speak (محرك TTS اللي في التطبيق،
   نفسه اللي بيقرأ تنبيه الصلاة).
3) ويجت بعدّاد النهارده: الصفحة بتدفع {d,done,total,streak} لـAwBridge.wirdToday، والويجت
   AwWidgets$Wird بيقراها من SharedPreferences.
4) تنبيه الانقطاع: بانر لو عدّى يومين أو أكتر من غير ورد — يظهر مرة واحدة لكل انقطاع،
   ومش بيرجع كل يوم (المفتاح aw_gap_notice_seen_v1 بيتشال أول ما يرجع يقرأ).
5) ترتيب بالسحب + مجلدات: الترتيب الرقمي كان موجود؛ هنا السحب بيتحوّل لترتيب محفوظ،
   والمجلدات بتتجمّع تحت عنوان (item.folder، وتتظبط من زرار 📁).
6) إحصائيات: أكتر ورد، أقل ورد، والساعة اللي بيقرأ فيها (rec.t يتسجّل من الآن).

بيرفض يكمّل لو أي نص قديم مش موجود بالظبط مرة واحدة، أو لو الناتج مش فيه التعديلات.
"""
import sys

PAGE = 'app/src/main/assets/tools/index.html'

# ── 1. ختم وقت الإتمام (لساعة القراءة في الإحصائيات) ─────────────────────────
A_STAMP = ("  if(!rec.count){ rec.count = 1; _added = 1; }\n"
           "  rec.done = true;\n")
N_STAMP = ("  if(!rec.count){ rec.count = 1; _added = 1; }\n"
           "  rec.done = true;\n"
           "  /* 2.04: وقت الإتمام — أول مرة بس، عشان إحصائية «وقت اليوم اللي بيقرأ فيه» */\n"
           "  try { if (!rec.t) rec.t = Date.now(); } catch(eT){}\n")

# ── 2. زرار السماع في كارت الورد ────────────────────────────────────────────
A_ACTIONS = ('            <div class="actions">\n'
             '              ${item.page ?')
N_ACTIONS = ('            <div class="actions">\n'
             '              ${(function(){try{return (typeof wirdGetText===\'function\' && wirdGetText(item.id)) ? \'<button type="button" class="mini-btn" data-act="listen" title="سماع الورد بالصوت">🔊</button>\' : \'\';}catch(eL){return \'\';}})()}\n'
             '              ${item.page ?')

# ── معالج زرار السماع + زرار المجلد ─────────────────────────────────────────
A_HANDLER = "  if(act === 'toggle' || act === 'complete'){"
N_HANDLER = (
    "  if(act === 'listen'){\n"
    "    /* 2.04: سماع الورد — نفس محرك الصوت اللي في التطبيق (AwBridge.speak) */\n"
    "    try {\n"
    "      var _txt = '';\n"
    "      try { _txt = wirdGetText(id) || ''; } catch(eT0){}\n"
    "      if(!_txt){\n"
    "        var _it0 = (state.items||[]).filter(function(x){ return x && x.id === id; })[0];\n"
    "        _txt = (_it0 && (_it0.text || _it0.name)) || '';\n"
    "      }\n"
    "      var _br = window.AwBridge || (window.parent && window.parent.AwBridge);\n"
    "      if(_br && typeof _br.speak === 'function' && _txt){\n"
    "        _br.speak(_txt);\n"
    "        try { showToast('🔊 بيقرأ الورد'); } catch(eT1){}\n"
    "      } else {\n"
    "        try { showToast('الصوت مش متاح على النسخة دي'); } catch(eT2){}\n"
    "      }\n"
    "    } catch(eL){}\n"
    "    return;\n"
    "  }\n"
    "\n"
    "  if(act === 'folder'){\n"
    "    /* 2.04: مجلد الورد — الاسم بيتحفظ في item.folder، والأوراد اللي ليها نفس المجلد بتتجمع */\n"
    "    try {\n"
    "      var _itf = (state.items||[]).filter(function(x){ return x && x.id === id; })[0];\n"
    "      if(!_itf) return;\n"
    "      if(typeof dlgAsk !== 'function') return;\n"
    "      dlgAsk({ title:'مجلد الورد', msg:'اكتب اسم المجلد، أو سيبها فاضية لو من غير مجلد',\n"
    "        value:(_itf.folder||''), placeholder:'مثال: أذكار الصباح', okText:'حفظ',\n"
    "        onOk:function(v){\n"
    "          _itf.folder = String(v||'').trim();\n"
    "          try { save(); } catch(eS){}\n"
    "          try { renderToday({skipEnsure:true}); } catch(eR){}\n"
    "        }});\n"
    "    } catch(eF){}\n"
    "    return;\n"
    "  }\n"
    "\n"
    "  if(act === 'toggle' || act === 'complete'){")

# ── زرار المجلد في الأزرار ───────────────────────────────────────────────────
A_FOLDERBTN = ('              <button type="button" class="mini-btn" data-act="skip" title="إخفاء اليوم فقط — يعود غدًا">🙈</button>\n')
N_FOLDERBTN = ('              <button type="button" class="mini-btn" data-act="folder" title="مجلد الورد">📁</button>\n'
               + A_FOLDERBTN)

# ── 3+4+6. حاويات تحت قائمة اليوم ───────────────────────────────────────────
A_LIST = '  <div id="todayList"></div>'
N_LIST = ('  <div id="todayList"></div>\n'
          '  <div id="awGapNotice" style="display:none"></div>\n'
          '  <div id="awStatsPanel"></div>')

# ── الدوال الجديدة قبل renderToday ──────────────────────────────────────────
A_RENDER = "function renderToday(opts){"
N_RENDER = r"""/* ══ 2.04: الستة المعتمدين في صفحة الورد (فتحي، 11 ديسمبر 2026) ══ */
/* 4) تنبيه الانقطاع: عدد الأيام اللي فاتت من غير ورد (0 = النهاردة فيه نشاط) */
function awGapDays(){
  var d = new Date();
  var n = 0;
  /* سجل فاضي = مستخدم جديد، مش منقطع: مفيش بانر */
  var _any = false;
  try {
    Object.keys(state.log || {}).forEach(function(dk){
      var _d = state.log[dk];
      if (!_d) return;
      if (Object.keys(_d).some(function(k){ var r = _d[k]; return !!(r && (r.done || (parseInt(r.count, 10) || 0) > 0)); })) _any = true;
    });
  } catch(eA){ _any = false; }
  if (!_any) return 0;
  for (var i = 0; i <= 400; i++){
    var cur = new Date(d.getFullYear(), d.getMonth(), d.getDate() - i);
    var day = state.log[todayKey(cur)];
    var active = day && Object.keys(day).some(function(k){
      var r = day[k];
      return !!(r && (r.done || (parseInt(r.count, 10) || 0) > 0));
    });
    if (active) return n;
    n++;
  }
  return n;
}
/* البانر: يظهر مرة واحدة لكل انقطاع — مش كل يوم */
function awRenderGapNotice(){
  var box = document.getElementById('awGapNotice');
  if (!box) return;
  var gap = 0;
  try { gap = awGapDays(); } catch(e){ gap = 0; }
  var seen = 0;
  try { seen = parseInt(localStorage.getItem('aw_gap_notice_seen_v1') || '0', 10) || 0; } catch(e){ seen = 0; }
  if (gap < 2) {
    try { localStorage.removeItem('aw_gap_notice_seen_v1'); } catch(e){}
    box.style.display = 'none';
    box.innerHTML = '';
    return;
  }
  if (gap === seen) { box.style.display = 'none'; return; }
  box.style.display = 'block';
  box.innerHTML = '<div style="margin:10px 0;padding:12px 14px;border-radius:14px;background:#fef3c7;'
    + 'border:1px solid #f59e0b;color:#78350f;font-size:0.92rem;line-height:1.9">'
    + '⏳ عدّى ' + gap + ' أيام من غير ورد. ابدأ النهاردة بالأخف، والباقي هيرجع لوحده.'
    + '<button type="button" id="awGapClose" style="margin-inline-start:8px;padding:4px 12px;'
    + 'border-radius:10px;border:1px solid #f59e0b;background:#fff;color:#78350f;cursor:pointer">تم</button></div>';
  var c = document.getElementById('awGapClose');
  if (c) c.onclick = function(){
    try { localStorage.setItem('aw_gap_notice_seen_v1', String(gap)); } catch(e){}
    box.style.display = 'none';
  };
}
/* 6) الإحصائيات: أكتر ورد، أقل ورد، والساعة اللي بيقرأ فيها */
function awWirdStatsData(){
  var totals = {}, hours = [], stamped = 0, i;
  for (i = 0; i < 24; i++) hours.push(0);
  var log = (state && state.log) ? state.log : {};
  Object.keys(log).forEach(function(dk){
    var day = log[dk];
    if (!day) return;
    Object.keys(day).forEach(function(id){
      var r = day[id];
      if (!r) return;
      var n = (parseInt(r.count, 10) || 0) + (r.done ? 1 : 0);
      if (n > 0) totals[id] = (totals[id] || 0) + n;
      if (r.t){
        var h = new Date(r.t).getHours();
        if (h >= 0 && h < 24) { hours[h]++; stamped++; }
      }
    });
  });
  var names = {};
  (state.items || []).forEach(function(it){ if (it && it.id) names[it.id] = it.name || it.id; });
  var arr = Object.keys(totals).map(function(id){
    return { id: id, name: names[id] || id, n: totals[id] };
  });
  arr.sort(function(a, b){ return b.n - a.n; });
  var bestHour = -1, bestHourN = 0;
  for (i = 0; i < 24; i++){ if (hours[i] > bestHourN){ bestHourN = hours[i]; bestHour = i; } }
  return { list: arr, hours: hours, stamped: stamped, bestHour: bestHour, bestHourN: bestHourN };
}
function awRenderStats(){
  var box = document.getElementById('awStatsPanel');
  if (!box) return;
  var s;
  try { s = awWirdStatsData(); } catch(e){ box.innerHTML = ''; return; }
  var L = s.list || [];
  if (!L.length){
    box.innerHTML = '<div style="margin:10px 0;padding:12px 14px;border-radius:14px;background:#f1f5f9;'
      + 'color:#475569;font-size:0.9rem">📊 لسه مفيش بيانات كفاية. أول ما تقرأ ورد، الإحصائيات هتبان هنا.</div>';
    return;
  }
  var top = L[0];
  var low = L[L.length - 1];
  var hourTxt = (s.stamped > 0 && s.bestHour >= 0)
    ? ('حوالي الساعة ' + s.bestHour + ':00 — من ' + s.stamped + ' قراءة مسجّلة')
    : 'بيتسجّل من دلوقتي — الساعة بتتحسب من أول قراءة جديدة';
  box.innerHTML = '<details style="margin:10px 0;padding:10px 14px;border-radius:14px;background:#f8fafc;'
    + 'border:1px solid #e2e8f0;color:#0f2a1f;font-size:0.9rem">'
    + '<summary style="cursor:pointer;font-weight:700;color:#0f766e">📊 إحصائيات الأوراد</summary>'
    + '<div style="margin-top:8px;line-height:2">'
    + '<div>🏆 أكتر ورد: <b>' + escapeHtml(top.name) + '</b> — ' + top.n + ' مرة</div>'
    + (L.length > 1
        ? '<div>📉 أقل ورد: <b>' + escapeHtml(low.name) + '</b> — ' + low.n + ' مرة</div>'
        : '<div>📉 أقل ورد: لسه ورد واحد بس مسجّل</div>')
    + '<div>🕰️ وقت القراءة: ' + hourTxt + '</div>'
    + '</div></details>';
}
/* 3) ويجت الشاشة الرئيسية: الصفحة بتدفع عدّاد النهارده للتطبيق */
function awPushTodayWidget(){
  try {
    var day = getDay();
    var items = (typeof wirdItemsForToday === 'function') ? wirdItemsForToday() : (state.items || []);
    items = items.filter(function(it){ return !(day[it.id] && day[it.id].skip); });
    var doneN = items.filter(function(it){ return day[it.id] && day[it.id].done; }).length;
    var br = window.AwBridge || (window.parent && window.parent.AwBridge);
    /* نفس جسر الويجت اللي التطبيق فيه (planProgress عنده نسخة «البرنامج»)،
       والويجت بيعرف مين آخر واحد دفع من مفتاح src */
    if (br && typeof br.wirdProgress === 'function'){
      br.wirdProgress(doneN, items.length);
    }
  } catch(e){}
}
/* 5) السحب لإعادة الترتيب — بيتحول لترتيب محفوظ في state.items */
var _awDragId = null;
function awWirdDragStart(e){
  try {
    var card = e.currentTarget;
    _awDragId = card && card.getAttribute('data-id');
    if (e.dataTransfer){ e.dataTransfer.effectAllowed = 'move'; try { e.dataTransfer.setData('text/plain', _awDragId || ''); } catch(eD){} }
    if (card) card.style.opacity = '0.5';
  } catch(e){}
}
function awWirdDragOver(e){
  try { e.preventDefault(); if (e.dataTransfer) e.dataTransfer.dropEffect = 'move'; } catch(e){}
}
function awWirdDragEnd(e){
  try { if (e && e.currentTarget) e.currentTarget.style.opacity = ''; } catch(e){}
  _awDragId = null;
}
function awWirdDrop(e){
  try { e.preventDefault(); } catch(e){}
  try {
    var target = e.currentTarget;
    var toId = target && target.getAttribute('data-id');
    var fromId = _awDragId;
    _awDragId = null;
    if (!fromId || !toId || fromId === toId) return;
    var items = state.items || [];
    var fi = -1, ti = -1;
    for (var i = 0; i < items.length; i++){
      if (items[i] && items[i].id === fromId) fi = i;
      if (items[i] && items[i].id === toId) ti = i;
    }
    if (fi < 0 || ti < 0) return;
    var moved = items.splice(fi, 1)[0];
    items.splice(ti, 0, moved);
    /* الأرقام اللي بتظهر في الكارت هي رقم الترتيب — نعيد ترقيمها */
    for (var k = 0; k < items.length; k++){ try { items[k].ord = k + 1; } catch(eO){} }
    try { save(); } catch(eS){}
    try { renderToday({ skipEnsure: true }); } catch(eR){}
  } catch(e){}
}

function renderToday(opts){"""

# ── السحب على الكارت ────────────────────────────────────────────────────────
A_CARD = ('<div class="card ${done ? \'done\' : \'\'} ${(typeof window._wirdSelectedId!==\'undefined\' && window._wirdSelectedId===item.id) ? \'selected\' : \'\'}" data-id="${item.id}">')
N_CARD = ('<div class="card ${done ? \'done\' : \'\'} ${(typeof window._wirdSelectedId!==\'undefined\' && window._wirdSelectedId===item.id) ? \'selected\' : \'\'}" data-id="${item.id}" draggable="true" ondragstart="awWirdDragStart(event)" ondragover="awWirdDragOver(event)" ondrop="awWirdDrop(event)" ondragend="awWirdDragEnd(event)">')

# ── ترتيب المجلدات قبل الرسم ────────────────────────────────────────────────
A_SORT = "    const _mpMap = awMonthRowMap(!!opts.forceMaps);\n    todayList.innerHTML = visible.map((item, visIdx) => {"
N_SORT = ("    const _mpMap = awMonthRowMap(!!opts.forceMaps);\n"
          "    /* 2.04: مجلدات — الأوراد اللي ليها نفس المجلد تتجمع تحت عنوان، واللي بلا مجلد في الآخر */\n"
          "    try {\n"
          "      visible = visible.slice().sort(function(a, b){\n"
          "        var fa = (a && a.folder) ? String(a.folder) : '';\n"
          "        var fb = (b && b.folder) ? String(b.folder) : '';\n"
          "        if (fa === fb) return 0;\n"
          "        if (!fa) return 1;\n"
          "        if (!fb) return -1;\n"
          "        return fa < fb ? -1 : 1;\n"
          "      });\n"
          "    } catch(eF){}\n"
          "    todayList.innerHTML = visible.map((item, visIdx) => {")

# ── عنوان المجلد جوه اللوب ──────────────────────────────────────────────────
A_HEAD = "      const targetHtml = `<span class=\"target-pill\" data-act=\"target\" title=\"تعديل الهدف\" style=\"cursor:pointer\">هدف ${Math.max(1, target||1)}</span>`;"
N_HEAD = (A_HEAD + "\n"
          "      const _fol = (item && item.folder) ? String(item.folder) : '';\n"
          "      const _prevFol = (visIdx > 0 && visible[visIdx-1]) ? ((visible[visIdx-1].folder) ? String(visible[visIdx-1].folder) : '') : '';\n"
          "      const _folHead = (_fol && _fol !== _prevFol)\n"
          "        ? `<div class=\"aw-folder-head\" style=\"margin:16px 2px 6px;font-size:0.92rem;font-weight:700;color:#0f766e\">📁 ${escapeHtml(_fol)}</div>`\n"
          "        : '';")

# ── بادئة الكارت بعنوان المجلد ──────────────────────────────────────────────
A_RET = "      return `\n        <div class=\"card "
N_RET = "      return `${_folHead}\n        <div class=\"card "

# ── نداء الإحصائيات/البانر/الويجت بعد الرسم ─────────────────────────────────
A_TAIL = ("  if (!opts.soft) {\n"
          "    try { renderWeek(); } catch(e){}\n"
          "  }\n"
          "}")
N_TAIL = ("  if (!opts.soft) {\n"
          "    try { renderWeek(); } catch(e){}\n"
          "    /* 2.04: بانر الانقطاع + الإحصائيات + عدّاد الويجت */\n"
          "    try { awRenderGapNotice(); } catch(e){}\n"
          "    try { awRenderStats(); } catch(e){}\n"
          "    try { awPushTodayWidget(); } catch(e){}\n"
          "  } else {\n"
          "    try { awPushTodayWidget(); } catch(e){}\n"
          "  }\n"
          "}")

HUNKS = [
    ('stamp', A_STAMP, N_STAMP),
    ('actions', A_ACTIONS, N_ACTIONS),
    ('handler', A_HANDLER, N_HANDLER),
    ('folderbtn', A_FOLDERBTN, N_FOLDERBTN),
    ('list', A_LIST, N_LIST),
    ('render', A_RENDER, N_RENDER),
    ('card', A_CARD, N_CARD),
    ('sort', A_SORT, N_SORT),
    ('head', A_HEAD, N_HEAD),
    ('ret', A_RET, N_RET),
    ('tail', A_TAIL, N_TAIL),
]

MUST_HAVE = [
    'function awGapDays()',
    'function awRenderGapNotice()',
    'function awWirdStatsData()',
    'function awPushTodayWidget()',
    'function awWirdDrop(e)',
    "data-act=\"listen\"",
    "data-act=\"folder\"",
    "id=\"awStatsPanel\"",
    "id=\"awGapNotice\"",
    'rec.t = Date.now()',
]


def main():
    src = open(PAGE, encoding='utf-8').read()
    out = src
    for name, old, new in HUNKS:
        n = out.count(old)
        if n != 1:
            print('REFUSED: hunk %s matched %d times' % (name, n), file=sys.stderr)
            return 1
        out = out.replace(old, new)
    missing = [m for m in MUST_HAVE if m not in out]
    if missing:
        print('REFUSED: missing after patch: %s' % missing, file=sys.stderr)
        return 1
    # calcStreak (سلسلة الأيام) لازم تفضل موجودة — البند 1 كان موجود أصلاً
    if 'function calcStreak()' not in out or 'streakNum' not in out:
        print('REFUSED: streak display disappeared', file=sys.stderr)
        return 1
    if out == src:
        print('REFUSED: nothing changed', file=sys.stderr)
        return 1
    open(PAGE, 'w', encoding='utf-8').write(out)
    print('wird 2.04 extras: %d hunks applied, %d bytes -> %d bytes' % (len(HUNKS), len(src), len(out)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
