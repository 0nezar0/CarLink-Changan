# المهمة 10: تنظيف أسطر (شكل بس، بدون أي تغيير سلوك)

على `release/cs75-2.5.1` بعد 10144 (`c992263`). **ما يحتاج رقم بناء جديد ولا APK**، إلا إذا طلب صاحب المشروع. ينضم للبناء الجاي.

## ليش
فحص الفرع كامل (`094228b..c992263`) طلّع مشكلتين في الشكل بس:
- سطر فاضي زايد في التوثيق.
- أربع أسطر طويلة (أكثر من 140 حرف) انضافت في مهام هالفرع.

`git diff --check` نظيف، وما فيه خلل منطقي. هذا ترتيب، مو إصلاح.

## الكوميت 1: سطر فاضي زايد في `docs/VENDOR_CHANGES.md`
- قبل `### Advanced diagnostics (trial 7)` (حوالي سطر 506–507) فيه سطرين فاضيين. احذف واحد بس، عشان يصير سطر فاضي واحد بين الفقرة اللي قبله والعنوان.
- لا تغيّر أي نص ثاني في الملف.
- رسالة مثل: `Drop a doubled blank line in VENDOR_CHANGES`.

## الكوميت 2: تقسيم الأسطر الطويلة اللي أضافتها مهام الفرع
قسّم هالأربع بس على أكثر من سطر، **بنفس المنطق حرفيًا**:
1. `app/src/main/java/com/carlink/app/diagnostics/Checks.kt` (حوالي سطر 276، في `phoneHotspot`):
   ```kotlin
   val matched = if (ssid == null) emptyList() else phones.filter { it.first.isNotBlank() && it.first.trim().equals(ssid, ignoreCase = true) }
   ```
2. و3. `app/src/main/java/com/carlink/app/ui/diagnostics/DiagnosticsScreen.kt` (حوالي سطر 537 و548، في `connectionStatusTiles`): السطرين اللي يبدأون بـ`if (ConnectionStatusTiles.ratesStopped(status?.staleReadingAgeMs)) paused else video?...`.
4. `carlink-core/src/main/java/com/carlink/core/settings/CarLinkPreferences.kt` (حوالي سطر 109):
   ```kotlin
   if (com.carlink.core.connection.DriverPauseBoot.newBoot(pausedBoot, pausedElapsed, boot, android.os.SystemClock.elapsedRealtime())) {
   ```
   ممكن تقسّم المعاملات على أسطر. ولو `DriverPauseBoot` و`SystemClock` ينستوردون بدون تعارض أسماء، ممكن تستوردهم.

**الشروط:**
- لا تغيّر أي شرط، ولا ترتيب، ولا اسم، ولا قيمة. بس فواصل أسطر ومسافات بادئة، بنفس أسلوب الملف.
- الأسطر الطويلة الثانية اللي كانت في `DiagnosticsScreen.kt` قبل الفرع (`094228b`) **لا تلمسها**.
- لا تلمس `vendor/`.
- رسالة مثل: `Wrap the long lines the CS75 tasks added`.

## التحقق
- `git diff --check` نظيف.
- `git diff -w` بعد الكوميت 2 يبيّن فواصل أسطر بس، ولو فيه استيراد يبيّن سطر الاستيراد.
- اختبارات GitHub Actions أو `dev.sh test` كاملة: نفس العدد، و0 فشل.
- بدون أي ذكر لأداة ذكاء اصطناعي في الكوميتات. لا دمج في `main`، ولا نشر.

## التقرير
رقمي الكوميتين، ونتيجة الاختبارات، وأي سطر ما قدرت تقسّمه وليش.
