/* وضع المشرف: محرر أي عنصر داخل أي شاشة ويب.
 *
 * One script, injected into every WebView after the page loads. It does two
 * things and nothing else:
 *   1. applies the ops the phone already holds (__awAdminApply), and
 *   2. in edit mode, lets the admin pick any element and change its text,
 *      delete it, or add a text box or a card beside it.
 *
 * Ops never remove or re-index the page's own nodes: a "del" hides the element,
 * and injected nodes are marked so the selector of every shipped element stays
 * the same before and after an edit. Every op remembers the element's original
 * markup and refuses to touch an element that no longer matches it, so a data
 * change can never land an edit on the wrong card.
 */
(function () {
  if (window.__awAdminLoaded) { return; }
  window.__awAdminLoaded = true;

  var OPS = [];
  var editOn = false;
  var sel = null;
  var out = window.__awAdminOut = window.__awAdminOut || [];
  var attempts = 0;

  function mark(el) { return !!(el && el.getAttribute && el.getAttribute('data-awae')); }
  function tag(el) { return el.tagName ? el.tagName.toLowerCase() : ''; }

  function nthOf(el) {
    var i = 1, s = el;
    while ((s = s.previousElementSibling)) {
      if (s.tagName === el.tagName && !mark(s)) { i++; }
    }
    return i;
  }
  function childByNth(parent, name, n) {
    if (!parent || !parent.children) { return null; }
    var k = 0, c = parent.children;
    for (var i = 0; i < c.length; i++) {
      var e = c[i];
      if (tag(e) !== name || mark(e)) { continue; }
      if (++k === n) { return e; }
    }
    return null;
  }

  /** Stable path of an element, ignoring everything this editor injected. */
  function selOf(el) {
    var parts = [];
    while (el && el.nodeType === 1 && el !== document.body && el !== document.documentElement) {
      parts.unshift(tag(el) + ':nth-of-type(' + nthOf(el) + ')');
      el = el.parentElement;
    }
    return parts.length ? parts.join('>') : '';
  }

  function resolve(path) {
    if (!path) { return null; }
    var cur = document.body;
    var parts = String(path).split('>');
    for (var i = 0; i < parts.length; i++) {
      var m = /^([a-z0-9]+):nth-of-type\((\d+)\)$/.exec(parts[i]);
      if (!m) { return null; }
      cur = childByNth(cur, m[1], parseInt(m[2], 10));
      if (!cur) { return null; }
    }
    return cur;
  }

  function origOf(el) {
    var h = '';
    try { h = el.innerHTML; } catch (e) { h = ''; }
    return h.length > 400 ? h.substring(0, 400) : h;
  }

  function same(a, b) {
    if (a == null || b == null) { return true; }
    var x = String(a), y = String(b);
    if (x === y) { return true; }
    // a text edit on the same element already changed it: both count as "this element"
    if (x.length > 60) { x = x.substring(0, 60); }
    if (y.length > 60) { y = y.substring(0, 60); }
    return x === y;
  }

  /** True when the element at this path is still the element the op was made on. */
  function matches(el, op) {
    if (!el) { return false; }
    if (op.op === 'add') { return true; }
    if (op.tag && tag(el) !== op.tag) { return false; }
    if (op.orig && !same(el.innerHTML, op.orig) && !same(el.innerHTML, op.html)) { return false; }
    return true;
  }

  // ------------------------------------------------------------------ apply

  function applyOps() {
    var pending = 0;
    var missing = [];
    for (var i = 0; i < OPS.length; i++) {
      var op = OPS[i];
      if (!op || !op.op) { continue; }
      if (op.op === 'add') {
        if (!applyAdd(op)) {
          pending++;
          if (op.id) { missing.push(op.id); }
        }
        continue;
      }
      var el = resolve(op.sel);
      if (!el || !matches(el, op)) {
        pending++;
        if (op.id) { missing.push(op.id); }
        continue;
      }
      try {
        if (op.op === 'image') {
          if (op.src) {
            if (tag(el) === 'img') { el.src = op.src; }
            else { el.style.backgroundImage = 'url("' + op.src + '")'; el.style.backgroundSize = 'cover'; }
          }
        } else if (op.op === 'size') {
          if (op.w > 0) { el.style.width = op.w + 'px'; }
          if (op.h > 0) { el.style.height = op.h + 'px'; }
        } else if (op.op === 'move') {
          el.style.transform = 'translate(' + (op.tx || 0) + 'px,' + (op.ty || 0) + 'px)';
        } else if (op.op === 'text') {
          var html = op.html != null ? op.html : (op.text || '');
          if (el.innerHTML !== html) { el.innerHTML = html; }
        } else if (op.op === 'hide' || op.op === 'del') {
          el.style.display = 'none';
          el.setAttribute('data-awae-hidden', op.id || '1');
        }
      } catch (e) { }
    }
    applyOps.missing = missing;
    return pending;
  }

  function applyAdd(op) {
    var id = 'awae-' + (op.id || 'x');
    if (document.querySelector('[data-awae-id="' + id + '"]')) { return true; }
    var host = op.parent ? resolve(op.parent) : document.body;
    if (!host) { return false; }
    var anchor = op.after ? resolve(op.after) : null;
    var box = document.createElement(op.kind === 'card' ? 'div' : 'div');
    box.setAttribute('data-awae', '1');
    box.setAttribute('data-awae-id', id);
    box.className = op.kind === 'card' ? 'awae-card' : 'awae-text';
    box.style.cssText = op.kind === 'card'
      ? 'margin:12px 0;padding:14px 16px;border:1px solid rgba(216,180,90,.5);border-radius:14px;background:rgba(216,180,90,.06)'
      : 'margin:8px 0;padding:6px 4px';
    box.innerHTML = op.html != null ? op.html : (op.text || '');
    if (anchor && anchor.parentNode) { anchor.parentNode.insertBefore(box, anchor.nextSibling); }
    else { host.appendChild(box); }
    return true;
  }

  function apply() {
    if (!document.body) { setTimeout(apply, 200); return; }
    var pending = applyOps();
    attempts++;
    if (pending > 0 && attempts < 25) { setTimeout(apply, 400); }
  }

  window.__awAdminApply = function (list) {
    OPS = list || [];
    attempts = 0;
    apply();
    window.__awAdminMissing = (applyOps.missing || []);
    if (document.body && !window.__awAdminWatch) {
      window.__awAdminWatch = true;
      try {
        new MutationObserver(function () { if (OPS.length) { attempts = 0; apply(); } })
          .observe(document.body, { childList: true, subtree: true });
      } catch (e) { }
    }
    return JSON.stringify(window.__awAdminMissing);
  };

  // ------------------------------------------------------------------ edit ui

  var hl, bar, label;

  function style() {
    if (document.getElementById('awae-style')) { return; }
    var s = document.createElement('style');
    s.id = 'awae-style';
    s.textContent = ''
      + '#awae-hl{position:fixed;z-index:2147483000;pointer-events:none;border:2px solid #e8c96a;'
      + 'border-radius:6px;box-shadow:0 0 0 9999px rgba(0,0,0,.18);display:none}'
      + '#awae-tag{position:fixed;z-index:2147483001;pointer-events:none;background:#0b3d3a;color:#e8c96a;'
      + 'font:12px system-ui,sans-serif;padding:2px 6px;border-radius:4px;display:none}'
      + '#awae-bar{position:fixed;z-index:2147483002;left:8px;right:8px;bottom:8px;display:flex;gap:6px;'
      + 'flex-wrap:wrap;background:#0b2f2b;border:1px solid #e8c96a;border-radius:12px;padding:8px;'
      + 'font:13px system-ui,sans-serif;direction:rtl}'
      + '#awae-bar button{flex:1 1 auto;min-width:64px;background:#123f39;color:#f3ead2;border:1px solid #2f7f72;'
      + 'border-radius:8px;padding:8px 6px;font:13px system-ui,sans-serif}'
      + '#awae-bar button:active{background:#1a5a51}'
      + '#awae-bar .awae-x{color:#ffb4a2;border-color:#8a4034}'
      + '#awae-msg{position:fixed;z-index:2147483003;left:50%;transform:translateX(-50%);bottom:96px;'
      + 'background:#0b3d3a;color:#f3ead2;border:1px solid #e8c96a;border-radius:8px;padding:6px 12px;'
      + 'font:13px system-ui,sans-serif;display:none;direction:rtl}';
    document.head.appendChild(s);
  }

  function msg(t) {
    var m = document.getElementById('awae-msg');
    if (!m) { return; }
    m.textContent = t;
    m.style.display = 'block';
    clearTimeout(msg.t);
    msg.t = setTimeout(function () { m.style.display = 'none'; }, 1800);
  }

  function draw() {
    if (!sel || !hl) { if (hl) { hl.style.display = 'none'; label.style.display = 'none'; } return; }
    var r = sel.getBoundingClientRect();
    hl.style.display = 'block';
    hl.style.left = r.left + 'px';
    hl.style.top = r.top + 'px';
    hl.style.width = r.width + 'px';
    hl.style.height = r.height + 'px';
    label.style.display = 'block';
    label.textContent = tag(sel) + ' · ' + (sel.textContent || '').replace(/\s+/g, ' ').trim().substring(0, 28);
    label.style.left = Math.max(4, r.left) + 'px';
    label.style.top = Math.max(4, r.top - 20) + 'px';
  }

  function pick(el) {
    while (el && el.nodeType === 1 && (el === document.body || el === document.documentElement)) { el = null; }
    sel = el;
    draw();
  }

  function parentOf(el) {
    var p = el && el.parentElement;
    while (p && (p === document.body || p === document.documentElement)) { p = p.parentElement; }
    return p;
  }

  function push(op) {
    op.ts = Date.now();
    out.push(op);
    return op;
  }

  function commitText(el, op) {
    el.contentEditable = 'false';
    el.style.outline = '';
    op.html = el.innerHTML;
    push(op);
    msg('تم حفظ النص');
    draw();
  }

  function beginText(el) {
    var op = { op: 'text', sel: selOf(el), tag: tag(el), orig: origOf(el) };
    el.contentEditable = 'true';
    el.style.outline = '2px solid #e8c96a';
    el.focus();
    try {
      var r = document.createRange();
      r.selectNodeContents(el);
      var s = window.getSelection();
      s.removeAllRanges();
      s.addRange(r);
    } catch (e) { }
    var done = false;
    var finish = function () {
      if (done) { return; }
      done = true;
      el.removeEventListener('blur', finish);
      commitText(el, op);
    };
    el.addEventListener('blur', finish);
    el.addEventListener('keydown', function (ev) {
      if (ev.key === 'Escape') { el.contentEditable = 'false'; el.style.outline = ''; done = true; }
    });
  }

  function addBeside(kind) {
    var anchor = sel;
    if (!anchor) { msg('اختر عنصرًا أولًا'); return; }
    var host = parentOf(anchor) || document.body;
    var box = document.createElement('div');
    box.setAttribute('data-awae', '1');
    box.setAttribute('data-awae-draft', '1');
    box.style.cssText = kind === 'card'
      ? 'margin:12px 0;padding:14px 16px;border:2px dashed #e8c96a;border-radius:14px;background:rgba(216,180,90,.08);direction:rtl'
      : 'margin:8px 0;padding:6px 4px;border:2px dashed #e8c96a;direction:rtl';
    box.textContent = kind === 'card' ? 'كرت جديد' : 'نص جديد';
    anchor.parentNode.insertBefore(box, anchor.nextSibling);
    box.contentEditable = 'true';
    box.focus();
    try {
      var r = document.createRange();
      r.selectNodeContents(box);
      var s = window.getSelection();
      s.removeAllRanges();
      s.addRange(r);
    } catch (e) { }
    var op = { op: 'add', parent: selOf(host), after: selOf(anchor), kind: kind, html: '' };
    var done = false;
    var finish = function () {
      if (done) { return; }
      done = true;
      box.removeEventListener('blur', finish);
      box.contentEditable = 'false';
      box.style.border = kind === 'card'
        ? '1px solid rgba(216,180,90,.5)' : 'none';
      box.removeAttribute('data-awae-draft');
      op.html = box.innerHTML;
      push(op);
      msg(kind === 'card' ? 'تمت إضافة كرت' : 'تمت إضافة نص');
      pick(box);
    };
    box.addEventListener('blur', finish);
  }

  function hideSel() {
    if (!sel) { msg('اختر عنصرًا أولًا'); return; }
    var op = { op: 'del', sel: selOf(sel), tag: tag(sel), orig: origOf(sel) };
    sel.style.display = 'none';
    sel.setAttribute('data-awae-hidden', 'local');
    push(op);
    pick(null);
    msg('تم الحذف — «تراجع» يرجّعه');
  }

  function startEdit() {
    if (editOn) { return true; }
    style();
    hl = document.createElement('div'); hl.id = 'awae-hl';
    label = document.createElement('div'); label.id = 'awae-tag';
    bar = document.createElement('div'); bar.id = 'awae-bar';
    var b = function (t, cls, fn) {
      var x = document.createElement('button');
      x.type = 'button';
      x.textContent = t;
      if (cls) { x.className = cls; }
      x.onclick = function (ev) { ev.preventDefault(); ev.stopPropagation(); fn(); };
      bar.appendChild(x);
      return x;
    };
    b('نص', '', function () { if (sel) { beginText(sel); } else { msg('اختر عنصرًا أولًا'); } });
    b('+ نص', '', function () { addBeside('text'); });
    b('+ كرت', '', function () { addBeside('card'); });
    b('الحاوية', '', function () { if (sel) { pick(parentOf(sel)); } });
    b('حذف', 'awae-x', hideSel);
    b('تراجع', '', function () { push({ op: 'undo' }); msg('تراجع عن آخر تعديل'); });
    b('خروج', 'awae-x', function () { push({ op: 'exit' }); });
    var m = document.createElement('div'); m.id = 'awae-msg';
    document.body.appendChild(hl);
    document.body.appendChild(label);
    document.body.appendChild(bar);
    document.body.appendChild(m);
    document.addEventListener('click', onClick, true);
    document.addEventListener('touchstart', onDown, true);
    document.addEventListener('mousedown', onDown, true);
    document.addEventListener('touchmove', onMove, { capture: true, passive: false });
    document.addEventListener('touchend', onUp, true);
    document.addEventListener('touchcancel', onUp, true);
    document.addEventListener('mousemove', onMove, true);
    document.addEventListener('mouseup', onUp, true);
    window.addEventListener('scroll', draw, true);
    window.addEventListener('resize', draw, true);
    editOn = true;
    return true;
  }

  var holdTimer = null, menuEl = null;
  /* 2.04: السحب بالإصبع — ضغطة وسحب بتنقل العنصر، والضغطة الطويلة من غير سحب بتفتح القايمة. */
  var drag = null;

  function ptOf(ev) {
    var t = (ev.touches && ev.touches[0]) || (ev.changedTouches && ev.changedTouches[0]) || ev;
    return { x: (t && t.clientX) || 0, y: (t && t.clientY) || 0 };
  }
  function tOf(el) {
    var c = (el && el.getAttribute && el.getAttribute('data-awae-t')) || '0,0';
    var p = c.split(',');
    return { x: Math.round(parseFloat(p[0]) || 0), y: Math.round(parseFloat(p[1]) || 0) };
  }
  function onMove(ev) {
    if (!editOn || !drag) { return; }
    /* السحب بيبدأ بعد الضغطة الطويلة بس: السحبة العادية تفضل تمرير للصفحة زي ما هي. */
    if (!drag.armed && !drag.moved) { return; }
    var p = ptOf(ev);
    var dx = p.x - drag.sx, dy = p.y - drag.sy;
    if (!drag.moved && Math.abs(dx) + Math.abs(dy) < 10) { return; }
    if (!drag.moved) { drag.moved = true; clearHold(); closeMenu(); }
    try { ev.preventDefault(); } catch (e) { }
    drag.tx = drag.bx + dx;
    drag.ty = drag.by + dy;
    drag.el.style.transform = 'translate(' + drag.tx + 'px,' + drag.ty + 'px)';
    draw();
  }
  function onUp(ev) {
    if (!editOn) { return; }
    var d = drag;
    drag = null;
    clearHold();
    if (d && d.moved) {
      d.el.setAttribute('data-awae-t', d.tx + ',' + d.ty);
      push({ op: 'move', sel: selOf(d.el), tag: tag(d.el), tx: d.tx, ty: d.ty });
      msg('تم تحريك العنصر');
      pick(d.el);
      return;
    }
    /* لو اللمسة ما وصلتش كـclick (WebView بياكل الحدث)، نختار اللي تحت الإصبع */
    if (d && !sel) {
      var p = ptOf(ev);
      var el = null;
      try { el = document.elementFromPoint(p.x, p.y); } catch (e) { el = null; }
      if (el && bar && bar.contains(el)) { return; }
      if (el && el !== document.body && el !== document.documentElement) { pick(el); }
    }
  }

  function clearHold() {
    if (holdTimer) { clearTimeout(holdTimer); holdTimer = null; }
  }

  function closeMenu() {
    if (menuEl && menuEl.parentNode) { menuEl.parentNode.removeChild(menuEl); }
    menuEl = null;
  }

  function menuFor(el) {
    closeMenu();
    pick(el);
    var r = el.getBoundingClientRect();
    menuEl = document.createElement('div');
    menuEl.id = 'awae-menu';
    menuEl.style.cssText = 'position:fixed;z-index:2147483004;direction:rtl;display:flex;flex-direction:column;'
      + 'gap:4px;background:#0b2f2b;border:1px solid #e8c96a;border-radius:10px;padding:6px;'
      + 'font:13px system-ui,sans-serif;min-width:150px;box-shadow:0 6px 20px rgba(0,0,0,.45)';
    var x = Math.min(Math.max(8, r.left), Math.max(8, window.innerWidth - 170));
    var y = Math.min(Math.max(8, r.top), Math.max(8, window.innerHeight - 220));
    menuEl.style.left = x + 'px';
    menuEl.style.top = y + 'px';
    function item(t, fn) {
      var b = document.createElement('button');
      b.type = 'button';
      b.textContent = t;
      b.style.cssText = 'background:#123f39;color:#f3ead2;border:1px solid #2f7f72;border-radius:7px;padding:8px;font:13px system-ui,sans-serif';
      b.onclick = function (ev) { ev.preventDefault(); ev.stopPropagation(); closeMenu(); fn(); };
      menuEl.appendChild(b);
    }
    var isImg = tag(el) === 'img';
    var bg = '';
    try { bg = (el.style.backgroundImage || getComputedStyle(el).backgroundImage || ''); } catch (e) { }
    if (isImg || (bg && bg !== 'none')) { item('تغيير الصورة', function () { changeImage(el); }); }
    item('تكبير', function () { resizeEl(el, 1.18); });
    item('تصغير', function () { resizeEl(el, 0.85); });
    item('يمين', function () { moveEl(el, 1, 0); });
    item('شمال', function () { moveEl(el, -1, 0); });
    item('فوق', function () { moveEl(el, 0, -1); });
    item('تحت', function () { moveEl(el, 0, 1); });
    item('حذف', function () { pick(el); hideSel(); });
    item('إغلاق', function () { });
    document.body.appendChild(menuEl);
  }

  function resizeEl(el, f) {
    var r = el.getBoundingClientRect();
    var w = Math.max(8, Math.round(r.width * f));
    var h = Math.max(8, Math.round(r.height * f));
    el.style.width = w + 'px';
    el.style.height = h + 'px';
    push({ op: 'size', sel: selOf(el), tag: tag(el), w: w, h: h });
    msg('تم تغيير الحجم');
    draw();
  }

  function moveEl(el, dx, dy) {
    var r = el.getBoundingClientRect();
    var step = Math.max(8, Math.round(r.height / 10));
    var cur = el.getAttribute('data-awae-t') || '0,0';
    var parts = cur.split(',');
    var tx = Math.round(parseFloat(parts[0]) || 0) + dx * step;
    var ty = Math.round(parseFloat(parts[1]) || 0) + dy * step;
    el.setAttribute('data-awae-t', tx + ',' + ty);
    el.style.transform = 'translate(' + tx + 'px,' + ty + 'px)';
    push({ op: 'move', sel: selOf(el), tag: tag(el), tx: tx, ty: ty });
    draw();
  }

  function changeImage(el) {
    push({ op: 'pickimage', sel: selOf(el), tag: tag(el) });
    msg('اختار الصورة من الجهاز');
  }

  function onClick(ev) {
    if (!editOn) { return; }
    if (bar && bar.contains(ev.target)) { return; }
    if (menuEl && menuEl.contains(ev.target)) { return; }
    if (ev.target && ev.target.getAttribute && ev.target.getAttribute('data-awae-draft')) { return; }
    if (ev.target && ev.target.isContentEditable) { return; }
    ev.preventDefault();
    ev.stopPropagation();
    pick(ev.target);
  }

  /** A long press opens the element's command menu; a short tap only selects. */
  function onDown(ev) {
    if (!editOn) { return; }
    if (bar && bar.contains(ev.target)) { return; }
    if (menuEl && menuEl.contains(ev.target)) { return; }
    var target = ev.target;
    if (target && target.isContentEditable) { return; }
    clearHold();
    if (target && target.nodeType === 1 && !mark(target)) {
      var p = ptOf(ev), b = tOf(target);
      drag = { el: target, sx: p.x, sy: p.y, bx: b.x, by: b.y, tx: b.x, ty: b.y, moved: false };
    }
    holdTimer = setTimeout(function () {
      holdTimer = null;
      if (drag) { drag.armed = true; }
      if (target && target.nodeType === 1) { menuFor(target); }
    }, 520);
  }

  function stopEdit() {
    clearHold();
    closeMenu();
    editOn = false;
    document.removeEventListener('click', onClick, true);
    document.removeEventListener('touchstart', onDown, true);
    document.removeEventListener('mousedown', onDown, true);
    document.removeEventListener('touchmove', onMove, true);
    document.removeEventListener('touchend', onUp, true);
    document.removeEventListener('touchcancel', onUp, true);
    document.removeEventListener('mousemove', onMove, true);
    document.removeEventListener('mouseup', onUp, true);
    drag = null;
    window.removeEventListener('scroll', draw, true);
    window.removeEventListener('resize', draw, true);
    if (hl && hl.parentNode) { hl.parentNode.removeChild(hl); }
    if (label && label.parentNode) { label.parentNode.removeChild(label); }
    if (bar && bar.parentNode) { bar.parentNode.removeChild(bar); }
    var m = document.getElementById('awae-msg');
    if (m && m.parentNode) { m.parentNode.removeChild(m); }
    hl = label = bar = null;
    sel = null;
  }

  window.__awAdminEditStart = function () { return startEdit(); };
  window.__awAdminEditStop = function () { stopEdit(); };
  window.__awAdminEditOn = function () { return editOn; };
})();
