# حواجز awrad-app

الهدف: أخطائي أنا (الوكيل) تتلقط قبل ما توصل تليفون حد. الملفات اللي في الفرع ده
بتضيف الحواجز اللي ينفع تتحط في الريبو نفسه. الحاجات اللي بتتحط في إعدادات جت هب
(حماية الفرع) مش في الريبو، فهي مكتوبة هنا بالظبط عشان تتفعّل بضغطة.

**مهم:** الفرع ده ما لمسش `main.yml` ولا `build.sh` ولا الترقيم ولا مفتاح النشر.
مسار النشر شغال زي ما هو بالظبط.

---

## اللي اتضاف

| الملف | بيعمل إيه |
|---|---|
| `.github/workflows/guard.yml` | تلات حواجز: `scope` (النطاق)، `content` (حاجة اختفت)، `snapshot` (نسخة محفوظة)، + زرار `rollback` |
| `tools/guard/inventory.py` | بيقرأ اللي التطبيق بيشحنه ويقارنه باللي على تليفونات الناس |
| `.github/CODEOWNERS` | كل PR محتاج مراجعة فتحي |
| `GUARDRAILS.md` | الملف ده |

---

## ١) فحص «حاجة اختفت» — `content`

بيقارن نسختك بالنسخة اللي على التليفونات دلوقتي (`app-latest` في awrad-updates):

1. ينزّل الـAPK المنشور، ويطلع منه: الصفحات، النصوص، الصوت، الصور، الأدوات، القايمة.
2. يقرا اللي الفرع بتاعك هيشحنه (بعد ما ينزّل نفس باكدج المحتوى اللي `main` بيبني منه).
3. أي حاجة موجودة في المنشور ومش موجودة عندك → **البناء يفشل**، ومكتوب اسمها في تقرير.

كمان بيفشل لو:
- صفحة بتشاور على نص/صورة/صوت مش موجود في الباكدج (الصفحة تفتح فاضية).
- Activity كانت متعرّفة في `AndroidManifest.xml` على `main` واختفت.
- مجلد كامل من الأصول اختفى، أو أكتر من ٢٪ من ملفات الأصول راحت.

التقرير الكامل بيتحفظ كـartifact اسمه `guard-report` وبيظهر في صفحة الـrun.

### لو الحذف مقصود

اكتبه في `tools/guard/allow-removed.json` في نفس الـPR، مع السبب:

```json
{
  "removed": {
    "pages":        { "a18": "اتدمجت في a20" },
    "texts":        { "text/a18/s0.txt": "نص قديم اتشال" },
    "activities":   { "OldSettingsActivity": "اتشالت" }
  }
}
```

ده بيخلي الحذف قرار مكتوب ومراجَع، مش حاجة تحصل بالغلط. الملف مش موجود دلوقتي،
وبيتبني أول مرة تحتاجها.

---

## ٢) بوابة النطاق — `scope`

أي PR لازم يقول في وصفه هو لامس إيه:

```
Scope: app/src/main/java, app/src/main/res
```

- أي ملف بره النطاق → **يفشل**.
- حذف أكتر من ٥ ملفات → يفشل، إلا لو كتبت `Allow-Deletions: 12`.
- حذف أي حاجة جوه `app/src/main/assets/` أو `app/src/main/java/` → يفشل، إلا `Allow-Removals: yes`.
- لمس أي ملف من دول → يفشل، إلا `Touch-Protected: yes`:
  `.github/workflows/` ، `.github/CODEOWNERS` ، `build.sh` ، `unpack.py` ،
  `tools/verify_apk.py` ، `tools/check_manifest.py` ، `tools/check_awliya_removed.py` ،
  `tools/make_content_pack.py` ، `tools/emu_test.sh` ، `tools/guard/` ، `AndroidManifest.xml`.

النطاق `Scope: all` مسموح، بس بيتطلب معاه `Touch-Protected: yes` لو لمس حاجة محمية.

---

## ٣) النسخة المحفوظة — `snapshot`

كل push على `main` (يعني كل merge) بيعمل tag اسمه `snap-<تاريخ>-<sha>` بيشاور على
الكوميت اللي كان قبل التغيير. الرجوع بكلمة واحدة:

```bash
git revert --no-commit <sha> && git commit -m "revert"   # يرجع التغيير
git switch -c fix-from-snap snap-20261216-0130-abc12345  # أو تفرّع من النسخة المحفوظة
```

الـtags مش بتتمسح. مفيش حد أدنى، ومش محتاج صلاحية زيادة.

---

## ٤) زرار الرجوع — `rollback`

Actions → `guard` → Run workflow → `action: rollback`.

- `confirm` فاضي = **تجربة بدون أي تغيير**، بيقولك هيحصل إيه.
- `confirm: ROLLBACK` = بينشر `apk-prev` مكان `app-latest`، وبيحفظ النسخة اللي
  كانت لايف كـ`apk-prev` الجديدة (فالرجوع نفسه ينفع يترجع).

### تحذيرين لازم تعرفهم قبل ما تستخدمه

1. **versionCode:** التطبيق بيسأل عن تحديث لو رقم النسخة أعلى. الرجوع بينزّل الرقم،
   فالتليفون اللي اتعملّه تحديث خلاص **مش هيرجع** لوحده. الزرار بينفع للتليفونات اللي
   لسه ما حدّثتش، وللتنزيل الجديد. الحل الحقيقي للرجوع الكامل: تبني الكود القديم
   برقم نسخة أعلى وتنشره.
2. **`codefp`:** لو `apk.json` بتاع النسخة اللي بترجع لها مفيهوش `codefp` (زي 2.03)،
   بوابة «الكود اتغير» في `main.yml` هتقف بـ`live-fingerprint-unreadable` وتمنع أي نشر
   بعده. يعني بعد rollback هتحتاج تحل البوابة دي (وهي أصلاً من الحاجات المعطّلة اللي
   اتقالت قبل كده).

---

## ٥) حماية `main` — الإعدادات بالظبط

Settings → Branches → Add branch protection rule، Branch name pattern: `main`

| الإعداد | القيمة | ليه |
|---|---|---|
| Require a pull request before merging | ✅ | مفيش push مباشر، لا أنا ولا أنت |
| Required approvals | 0 أو 1 (شوف تحت) | 0 = مفيش قفل لنفسك، 1 = أقوى |
| Dismiss stale approvals on new commits | ✅ | موافقة على كود قديم مش موافقة |
| Require review from Code Owners | ✅ (لو فيه مراجع تاني) | كل PR يعدّي على فتحي |
| Require status checks: `scope`, `content` | ✅ | الحاجزين بيقفلوا الدمج |
| Require branches to be up to date | ✅ | الاختبار على آخر `main` |
| Require conversation resolution | ✅ | مفيش تعليق مفتوح |
| **Do not allow bypassing the above settings** | ✅ | **ده الأهم**: أنا داخل بصلاحيتك (admin)، من غيره الحماية شكلية بالنسبة لي |
| Allow force pushes | ❌ | |
| Allow deletions | ❌ | |

### القرار اللي محتاج منك

في حساب واحد بس: لو خليت «Required approvals = 1» و«enforce_admins»، **إنت كمان**
هتتقفل، لأن جت هب مش بيسمحلك توافق على PR بتاعك. عندك اختيارين:

- **أ)** تجيب حساب تاني (حتى `fathyoman-ci`) وتخليه reviewer → approvals = 1 + Code Owners. أقوى حماية.
- **ب)** approvals = 0، والاعتماد على: ممنوع الـpush المباشر + `scope` و`content` لازم يعدّوا + الـsnapshot + زرار الرجوع. وأنا ملزم إني ما أعملش merge لـPR بتاعي.

قولي أ وله ب، وأنا أطبّقها بالـAPI.

### الأمر الجاهز (بدل الكليكات)

```bash
cat > protection.json <<'JSON'
{
  "required_status_checks": { "strict": true, "contexts": ["scope", "content"] },
  "enforce_admins": true,
  "required_pull_request_reviews": {
    "dismiss_stale_reviews": true,
    "require_code_owner_reviews": true,
    "required_approving_review_count": 1,
    "require_last_push_approval": true
  },
  "restrictions": null,
  "required_linear_history": false,
  "allow_force_pushes": false,
  "allow_deletions": false,
  "required_conversation_resolution": true
}
JSON
gh api -X PUT repos/fathyoman/awrad-app/branches/main/protection \
  -H "Accept: application/vnd.github+json" --input protection.json
```

(`gh` محتاج توكن admin. الأسماء `scope` و`content` بتظهر في القايمة بعد أول run
للـworkflow ده.)

### إيه اللي مش بيتأثر

- `main.yml` بيشتغل على `push` لـ`main`. الـmerge هو push، فالنشر شغاله زي ما هي.
- الفرع `shots` (بينشر سكرين شوتس بالقوة من `emu.yml`) **مش محمي**، وما ينفعش تحمي
  كل الفروع، وإلا الـworkflow ده هيقع.
- `awrad-updates` بره الحماية دي. المفتاح الحقيقي للنشر هو `auto-publish.json` = `false`.
  أنصح كمان بحماية `main` في `awrad-updates`، وتوكن محدود على الريبو ده بس.

---

## ٦) اختبار المحاكي قبل النشر — اللي ناقص

الهارنس موجود (`tools/emu_test.sh` + `emu.yml`) وبيلتقط سكرين شوتس بعد كل بناء،
بس **مش بيقيس نجاح/فشل**: بيصور وخلاص، والنشر بيحصل قبله في نفس الـrun.

عشان يبقى «اختبار قبل النشر» فعلاً، لازم تغيير في `main.yml`:

```yaml
  publish:
    needs: [apk, emu]     # بدل needs: apk
```

و`emu` تتنقل جوّه `main.yml` كـjob (مش workflow منفصل) وتاخد APK من الأرتيفاكت.

**تكلفة القرار:** النشر هيتأخر ~٤٠ دقيقة بعد كل merge، وأي مشكلة في المحاكي
(بيعلق كتير) هتوقف التحديثات. عشان كده ما عملتهاش من نفسي.

البديل الأخف: `emu` تشتغل على الـPR (مش بعد الدمج)، والدمج يستناها. ساعتها النشر
مش بيتأثر خالص، بس كل PR بياخد ~٤٠ دقيقة.

محتاج قرارك: أ / ب / ولا حاجة دلوقتي.

---

## ٧) نسخة احتياطية لمفتاح التوقيع

المفتاح الحالي (اللي بيوقّع كل نسخة):

```
subject : C=EG, O=Awrad, CN=Fathy Mohamed
SHA-256 : 49:7D:0C:C2:A8:33:A1:05:C4:68:25:F2:33:52:09:1D:FF:E7:8A:99:2F:39:B4:05:F0:C8:FD:FE:2E:FA:7A:6C
صالح لحد: 2054-04-14
```

البصمة دي هي هوية التطبيق. لو المفتاح اتغيّر، أندرويد بيرفض التحديث فوق النسخة
المثبتة، وكل مستخدم لازم يمسح التطبيق وينزّله من جديد.

**الوضع الحالي:** المفتاح موجود في GitHub Secrets (`KEYSTORE_BASE64` + `KEYSTORE_PASS`)،
والـSecrets مش بتتقري ولا بتتصدّر. يعني لو اتمسحوا، مفيش نسخة تانية.

**الطريقة الآمنة (وما ينفعش غيرها):**

1. لو ملف `release.jks` (أو `awrad-keys/release.jks`) لسه عندك على الجهاز، ده الأصل.
   اتأكد إنه هو:

   ```bash
   keytool -list -v -keystore release.jks -alias awrad | grep -i sha256
   ```

   لازم يطلع نفس البصمة اللي فوق.
2. اعمله نسختين مشفّرتين (7-Zip بكلمة سر قوية، أو `gpg -c`):
   - واحدة في مدير كلمات السر (1Password/Bitwarden) كـattachment.
   - واحدة على فلاشة أو درايف مش مربوط بالحساب ده.
   كلمة السر تتخزن لوحدها في مدير كلمات السر، مش مع الملف.
3. **ما تحطّهوش** في أرتيفاكت ولا في branch ولا في أي مكان في الريبو: `awrad-app` عام،
   وأرتيفاكتس الريبو العام بتتنزّل من أي حد.

**اللي محتاجه منك:** تأكيد إن الملف عندك، أو لو مش عندك — قول لي وأنا أشرح البديل
(وهو مكلف: مفتاح جديد = إعادة تثبيت يدوي لكل مستخدم).

---

## الترتيب المقترح للتفعيل

1. merge للفرع ده الأول (وهو ما بيمسش النشر).
2. اتأكد إن `guard / content` عدّى على `main` مرة.
3. فعّل حماية `main` بالإعدادات اللي فوق.
4. بعدها أي تغيير مني = فرع + PR + تقرير الحاجزين.
