#!/usr/bin/env python3
"""2.04: جسر النسخة الاحتياطية لبيانات صفحات الأدوات (localStorage).

قرار فتحي، 11 ديسمبر 2026: النسخة الاحتياطية تشيل localStorage كـJSON، والاستعادة تطبّقه
أول ما الصفحة تفتح — الطريقة بالجافاسكريبت، مش بملفات leveldb.

السكريبت بيحط بلوك واحد في أول <head> بتاع المستند الرئيسي (الصفحة في git لازم تفضل
بايتات 1.498، فالتعديل بيسافر باتش زي باقي تعديلات الصفحة). البلوك بيعمل حاجتين:
1. لو فيه صورة مستعادة من نسخة احتياطية (AwStore.pending)، بيكتب مفاتيحها في localStorage
   وبينادي AwStore.applied — قبل أي كود تاني في الصفحة.
2. بيبعت صورة من localStorage لـAwStore.save عند إخفاء الصفحة وكل 10 ثواني، فالنسخة
   الاحتياطية بتاخد آخر حالة.

بيرفض يكمّل لو رأس المستند مش موجود بالظبط مرة واحدة أو لو البلوك اتحط مرتين.
"""
import hashlib
import sys

PAGE = 'app/src/main/assets/tools/index.html'
HEAD = '<!DOCTYPE html>\n<html lang="ar" dir="rtl" class="dark">\n<head>\n'

BLOCK = """<script>
/* 2.04: جسر النسخة الاحتياطية لبيانات صفحات الأدوات (localStorage) */
(function(){
  try{
    if (window.AwStore && window.AwStore.pending) {
      var p = AwStore.pending();
      if (p) {
        var o = JSON.parse(p);
        for (var k in o) {
          if (Object.prototype.hasOwnProperty.call(o, k)) {
            try { localStorage.setItem(k, o[k]); } catch(e){}
          }
        }
        AwStore.applied();
      }
    }
  }catch(e){}
  function push(){
    try{
      if (!window.AwStore) return;
      var o = {};
      for (var i = 0; i < localStorage.length; i++) {
        var k = localStorage.key(i);
        o[k] = localStorage.getItem(k);
      }
      AwStore.save(JSON.stringify(o));
    }catch(e){}
  }
  window.addEventListener('pagehide', push);
  document.addEventListener('visibilitychange', function(){
    if (document.visibilityState === 'hidden') push();
  });
  setInterval(push, 10000);
  push();
})();
</script>
"""


def main():
    page = open(PAGE, encoding='utf-8').read()
    before = hashlib.sha256(page.encode('utf-8')).hexdigest()
    if 'AwStore.pending' in page:
        print('FAIL: the webstore bridge is already in the page')
        sys.exit(1)
    if page.count(HEAD) != 1:
        print('FAIL: the page head is not where it was (found %d)' % page.count(HEAD))
        sys.exit(1)
    page = page.replace(HEAD, HEAD + BLOCK, 1)
    for ok, msg in ((page.count('AwStore.save(') == 1, 'push side present once'),
                    (page.count('AwStore.pending') == 2, 'restore side present once'),
                    (page.count('<!DOCTYPE html>') >= 1, 'the document is still a document')):
        if not ok:
            print('FAIL: ' + msg)
            sys.exit(1)
    open(PAGE, 'w', encoding='utf-8').write(page)
    after = hashlib.sha256(page.encode('utf-8')).hexdigest()
    print('webstore 2.04 patch: page %s -> %s' % (before[:12], after[:12]))
    return 0


if __name__ == '__main__':
    sys.exit(main())
