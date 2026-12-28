# HIND VIDEO AI (v7)

مشروع Android Studio محدث ومطابق لبيئة البناء الحالية (`compileSdk = 34` / `build-tools;34.0.0`) مع:
- فحص وجود `gradle-wrapper.jar` قبل تشغيل `./gradlew` لتجنب السقوط الصامت في المشاريع المستوردة.
- طباعة آخر 120 سطراً من `klencod-gradle.log` حتى في حال قص اللوق أو فشل البناء.
- معاينة فيديو حية عبر ExoPlayer ومقارنة قبل/بعد وحساب فرق حقيقي (L1 / PSNR تقريبي).
- تصدير MP4 عبر Media3 Transformer وحفظ في المعرض عبر MediaStore.

- المطور: Mohanad Al-Aidi
- الاستوديو: HIND GAME STUDIO
- بدون API Key أو اشتراك مدفوع.
