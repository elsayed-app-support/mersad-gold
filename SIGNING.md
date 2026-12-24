# توقيع الإصدار على GitHub Actions

الـworkflow `.github/workflows/release-apk.yml` بيبني APK موقّع من السورس وينشره على Release.

## الأسرار المطلوبة (Settings → Secrets and variables → Actions)

| السر | قيمته |
|---|---|
| `MERSAD_GOLD_KEYSTORE_BASE64` | ناتج `base64 -w0 mersad-gold-release.keystore` |
| `MERSAD_GOLD_STORE_PASSWORD` | كلمة سر المفتاح (في الـvault) |
| `MERSAD_GOLD_KEY_ALIAS` | `mersad-gold` |
| `MERSAD_GOLD_KEY_PASSWORD` | نفس كلمة السر |

من غير `MERSAD_GOLD_KEYSTORE_BASE64` الـworkflow بيفشل عمدًا، عشان مايطلعش APK غير موقّع بالغلط.

## التشغيل

- دفع tag: `git tag v3.0.0 && git push origin v3.0.0`
- أو يدوي: Actions → Release APK → Run workflow → اكتب `v3.0.0`

## التحقق بعد التشغيل

الـworkflow بيطبع بنفسه:
- `apksigner verify --print-certs` (بصمة الشهادة لازم تطلع `C7:EC:5B:...:10:3B`)
- `aapt dump badging` (package `com.mersad.gold`، versionCode 11، versionName 3.0.0)

## ملاحظة مهمة عن التحميل

المستودع **خاص**، فأي ملف على Release فيه **بيحتاج تسجيل دخول** بحساب عنده صلاحية على المستودع.
لو المطلوب لينك تحميل من غير تسجيل دخول، لازم نسخة من الـAPK تكون في مستودع عام
(مستودع للتنزيل فقط، من غير سورس) أو على GitHub Pages من مستودع عام.
