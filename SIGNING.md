# توقيع الإصدار — مرصد الذهب

التوقيع بيحصل **محليًا** على جهاز البناء، مش على GitHub Actions.

## المفتاح

- مفتاح إصدار RSA 4096، صالح لحد ٢٠٥٧-٠٢-٠١.
- ملف المفتاح: `mersad-gold-release.keystore` — **خارج المستودع** (ملف محلي/نسخة احتياطية عند المالك). المستودع عام، ومفيش فيه أي مفتاح ولا كلمة سر.
- كلمة السر: في الـvault باسم «مفتاح توقيع تطبيق مرصد الذهب — com.mersad.gold».
- `keystore.properties` مستثنى من المستودع (`.gitignore`).

بصمة الشهادة (SHA-256):

```
C7:EC:5B:36:82:8C:7F:03:81:AA:50:E1:0C:9C:90:CF:20:45:1C:58:85:D4:4B:D2:0F:8D:31:E8:2D:2E:10:3B
```

## البناء والتوقيع

```bash
./gradlew bundleRelease     # AAB موقّع (اللي بيترفع للمتجر)
./gradlew assembleRelease   # APK موقّع (للتجربة)
```

المخرجات: `app/build/outputs/bundle/release/app-release.aab` و`app/build/outputs/apk/release/app-release.apk`.

## التحقق بعد البناء

```bash
keytool -printcert -jarfile app-release.aab      # البصمة لازم تطابق اللي فوق
jarsigner -verify app-release.aab
```

## النشر

- المستودع **عام**: https://github.com/elsayed-app-support/mersad-gold
- الإصدارات على https://github.com/elsayed-app-support/mersad-gold/releases — التحميل من غير تسجيل دخول.
- كل إصدار: تاج `vX.Y.Z` + الأصول المرفقة + Release notes.

> ⚠️ أي نسخة جديدة لازم تتوقّع بنفس المفتاح. الملف من غير كلمة السر مالوش فايدة، والكلمة من غير الملف كده.
