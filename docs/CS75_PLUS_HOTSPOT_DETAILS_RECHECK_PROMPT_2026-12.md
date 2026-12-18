# المهمة 14: بعد ما CarLink يشغّل نقطة السيارة، يعيد فحص بياناتها كم مرة قبل ما يوقف على «CAR_HOTSPOT_DETAILS»

على `release/cs75-2.5.1` بعد `15e5d440` (10147)، في كوميت لحاله. رقم البناء يقرّره صاحب المشروع.

## الدليل (سجلين من السيارة)
- **سجل 20261218202708، `#s2`:**
  - 23:14:50 خادم الجوال ما رد في 15 ث. انحظرت على `[CAR_HOTSPOT_OFF]`، وCarLink شغّل النقطة.
  - 23:14:52.120 النقطة اشتغلت (apState=13).
  - 23:14:52.149 «car hotspot is on; starting again».
  - 23:14:52.183 مباشرة: `blocked on CAR_HOTSPOT: [CAR_HOTSPOT_DETAILS]`.
  - وقفت 20 ث بدون أي محاولة لين «settings changed» (23:15:12).
  - بعدها بدأت من HEADUNIT_SERVER مرة ثانية (15 ث ثانية)، وما اتصلت إلا 23:15:34 على CAR_HOTSPOT. المجموع 61 ث، والصورة كانت ممكن تطلع قبلها بحوالي 35 ث.
- **سجل 20261217045725، `#s6`:** نفس التسلسل بالضبط (07:56:17).
- في 10 تشغيلات ثانية من نفس المسار («car hotspot is on; starting again») ما صار الانحظار وراح CAR_HOTSPOT على طول.
- بعدها بثواني محرك Android Auto قرأ اسم النقطة وكلمة سرها بدون مشكلة (`SoftApCredentials: The hotspot came up`).

## السبب على الأغلب (من الكود)
- ما فيه بيانات نقطة محفوظة، فـ`WirelessPolicy.hotspotUsable()` يعتمد على `wifi.systemHotspot`.
- `WifiEnvironmentReader.read()` يقرأها بـ`HotspotConfigReader.getSystemHotspotConfig()` بعد 30 إلى 70 ms من ما النقطة صارت «on».
- الأرجح إن النظام ما يرجّع الإعداد بهالسرعة، فترجع `null` ويطلع `CAR_HOTSPOT_DETAILS`.
- ما فيه شي يعيد الفحص بعدها. الحالة تبقى `Blocked` لين يتغيّر إعداد أو راديو.

## المطلوب (`SessionManager`)
1. **في callback `turnOnCarHotspot`** (السطر اللي فيه `if (on) begin(...)`): لو `on` = true، شيك `environment.preflight(request, paths[index])` قبل `begin`.
   - لو رجعت **بالضبط** `listOf(Problem.CAR_HOTSPOT_DETAILS)`: لا تستدعي `begin`. خلّ `hotspotResumePending = true`، وسجّل `note("car hotspot is on but its details are not readable yet; checking again in 1 s (n/5)")`، وعيد الفحص بعد ثانية بـ`main.postDelayed`.
   - **أقصى عدد 5 مرات** (حوالي 5 ث). بعدها ارجع لـ`begin(...)` مثل الحين، فتطلع `Blocked [CAR_HOTSPOT_DETAILS]` بنفس الشكل الحالي.
   - أي نتيجة ثانية (فاضية أو مشاكل ثانية): `begin(...)` على طول زي الحين.
2. **كل إعادة فحص:** أول شي `if (sessionToken != token) return` ثم تأكد إن الحالة للحين `Blocked`. نفس شروط الـcallback الحالي.
3. **إلغاء:** لو الجلسة توقفت أو انبدلت أثناء الانتظار، ما يصير شي. العلامة تنمسح من الأماكن الحالية (stopInternal، letGo، …).
4. **ما يتغيّر:** `DevicePreflight` و`WirelessPolicy` و`HotspotConfigReader` ونصوص الواجهة.

## الاختبارات (`SessionManagerTest`)
1. **AA تلقائي، النقطة مطفية:** بعد `hotspotDone(true)`، الـpreflight يرجّع `[CAR_HOTSPOT_DETAILS]` مرتين ثم فاضي. المتوقع:
   - تبدأ محاولة على CAR_HOTSPOT بعد ثانيتين.
   - ما فيه سطر `blocked on CAR_HOTSPOT: [CAR_HOTSPOT_DETAILS]`.
   - خلال الانتظار `owners.read().phase` = CONNECTING و`ownsSession()` = true.
2. **دايم `[CAR_HOTSPOT_DETAILS]`:** بعد 5 إعادات تنتهي `Blocked [CAR_HOTSPOT_DETAILS]` مثل الحين، والعلامة false.
3. **`stop()` أثناء الانتظار:** ما تبدأ أي محاولة بعده.
4. اختبارات المهمة 13 و13ب تبقى ناجحة.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
ما نقدر نسببها عمداً (صارت مرتين من 12). نراقبها في السجلات اليومية:
- لو ظهر «details are not readable yet» وبعده اتصال على CAR_HOTSPOT، فالإصلاح اشتغل.
- لو بعد 5 مرات ما زالت محظورة، يكون السبب شي ثاني غير التوقيت، ونرجع له.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
