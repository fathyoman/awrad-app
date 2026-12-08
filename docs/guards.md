# الحراسات الستة في 2.00

الحراسات دي مش نصايح: كل واحدة كود بيشتغل في البناء، ولما تمسك حاجة البناء بيقف وما بيتنشرش
حاجة. كل واحدة ليها تقرير في `out/` بيتقرأ بعد التشغيل.

| # | الحراسة | الملف | بتوقف البناء امتى |
|---|---------|-------|--------------------|
| 1 | كل صفحة بتتقرأ وبترسم | `tools/guard_pages.py` | صفحة فيها جافاسكريبت مش بيتقرأ، أو صفحة بترسم أقل من 80% من المرجع، أو صفحة شبه فاضية |
| 2 | الأرقام قبل وبعد | `tools/guard_counts.py check` | أي رقم قل: صفحات، صفوف درج، كروت، أقسام، ملفات نص، حجم الحزمة — إلا لو القايمة سمّت الشيل |
| 3 | النسخة المرجعية المقفولة | `tools/counts_1498.json` | مش بيتكتب غير بكوميت مقصود. مكتوب من نفس الـAPK اللي كان منشور 1.498 (بصمة d2acb21b) |
| 4 | مفيش تعديل برّه القايمة | `tools/guard_scope.py` + `changes/2.00.json` | أي ملف اتغير ومش مكتوب في القايمة |
| 5 | مراجع تاني يمضي | `tools/guard_signoff.py` + `reviews/<version>.json` | مفيش توقيع، أو البصمة مش بصمة الـAPK، أو الموقّع هو اللي رفع، أو النسخة الكاملة مااتأكدتش |
| 6 | تأكيد النسخة الكاملة والرجوع بضغطة | `reviews/<version>.json` (`full_version_ok`) + `.github/workflows/rollback.yml` | النشر محتاج `full_version_ok`، والرجوع لـ1.498 من صفحة Actions |

## التشغيل محليًا

```bash
python3 tools/guard_pages.py .                 # حراسة 1
python3 tools/guard_counts.py check --apk build/awrad.apk --allow changes/2.00.json   # حراسة 2+3
python3 tools/guard_scope.py . --list changes/2.00.json                              # حراسة 4
python3 tools/guard_signoff.py --apk build/awrad.apk --review reviews/2.00.json --version 2.00
```

## المرجع

`tools/counts_1498.json` اتكتب بالأمر ده من النسخة اللي كانت منشورة:

```bash
python3 tools/guard_counts.py write --apk awrad-1498.apk --out tools/counts_1498.json
```

الأرقام اللي فيها: 254 صفحة في pages.json، 180 صف درج، 331 صفحة في pages2.json، 249 صف،
252 قسم، 330 مجلد نص (344 ملف)، 16,276 كرت معاني، 352 مدخل بصمة، 2244 ملف أصول،
63,243,970 بايت.

## إزاي تسمح بشيل

الشيل مش بيتسمح بالكلام: بيتكتب في `changes/<version>.json` تحت `removals` بنفس الاسم،
والحراسة 2 والجرد بيطبعوه سطر «مقصود». أي شيل مش مكتوب = البناء واقف.
