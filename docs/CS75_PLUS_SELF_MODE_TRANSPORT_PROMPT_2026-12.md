# المهمة 11: خانة «الاتصال» في التشخيص بالوضع الذاتي تقول «على هذا الجهاز · تشغيل ذاتي»

على `release/cs75-2.5.1` بعد المهمة 10، في كوميت لحاله. رقم البناء يقرّره صاحب المشروع.

## قرار صاحب المشروع (2026-12-18)
في الوضع الذاتي (Android Auto على نفس الجهاز اللي فيه CarLink)، خانة «الاتصال» تقول «على هذا الجهاز · تشغيل ذاتي» بدل «غير معروف بعد». نص بس. والفاصل ` · ` نفس خانة «لاسلكي · نقطة اتصال السيارة»، و«Self Mode» نفس اسم الوضع في DiAuto (`self_mode`).

## الدليل
- **لقطة شاشة من جوال على 10144 (2026-12-18 10:14):** Android Auto محلي، والحالة «متصل» من 00:25، وخانة «الاتصال» = «غير معروف بعد».
- **الكود:**
  - `LinkStateMapping.kt:96`: `shownTransport = if (selfMode) null else transport`. فالوضع الذاتي `link.transport` فيه دايم null.
  - `DiagnosticsScreen.kt`، في `ActiveSession`: خانة `carlink_diag_tile_transport` تطلع `unknown` (`carlink_diag_not_known`) لما `link.transport == null`.
  - النتيجة: «غير معروف بعد» توحي إن CarLink ينتظر يعرف، والوضع الذاتي ما له نوع اتصال أصلًا. يصير دايم، مو أحيانًا.

## المطلوب: تعديل صغير في العرض بس
1. **`DiagnosticsUi`:** حقل جديد `selfMode: Boolean = false`، وعليه تعليق: «Android Auto shown on this same device (no cable, no wireless link)».
2. **`DiagnosticsScreen`** (وين ينبني `DiagnosticsUi`، حوالي سطر 266): القيمة من `session` اللي موجود في الشاشة (`vm.sessionState`):
   ```kotlin
   val selfMode = when (val s = session) {
       is SessionState.Active -> s.request.selfMode
       is SessionState.Blocked -> s.request.selfMode
       is SessionState.Failed -> s.request.selfMode
       else -> false
   }
   ```
   ومرّرها لـ`DiagnosticsUi`.
3. **`ActiveSession`:** في خانة `carlink_diag_tile_transport` بس، لما `link.transport == null` و`ui.selfMode` صح، اعرض النص الجديد بدل `unknown`. وغير كذا يبقى كل شي زي ما هو، وخانة «المحرك» ما تتغيّر.
4. **النص الجديد:**
   - `values/`: `<string name="carlink_diag_transport_self">On this device · Self Mode</string>`
   - `values-ar/`: `<string name="carlink_diag_transport_self">على هذا الجهاز · تشغيل ذاتي</string>`
5. **ما يتغيّر:**
   - اسم الجوال («الجوال» لما ما فيه اسم).
   - خانات «حالة الاتصال» (`connectionStatusTiles`).
   - الرئيسية، وأي شاشة ثانية.
   - `LinkStateMapping` و`SessionManager`.
   - الاتصال والإعدادات والمحرك.

## شرط صاحب المشروع: ولا أثر سلبي
- عرض بس في شاشة التشخيص. ما فيه قراءة جديدة للنظام.
- على الـCS75 الوضع الذاتي ما يُستخدم، فما يتغيّر شي هناك.
- لو `session` مو Active/Blocked/Failed، القيمة false والعرض زي قبل.

## الاختبارات
- لو فيه اختبار عرض لـ`ActiveSession` أو معاينة، أضف حالة الوضع الذاتي. ولو ما فيه، ما يحتاج اختبار جديد، وقل هذا في التقرير.
- `dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة
1. على جوال: Android Auto محلي، ثم التشخيص بالعربي: خانة «الاتصال» = «على هذا الجهاز · تشغيل ذاتي».
2. على الـCS75: Android Auto عبر خادم الهاتف: الخانة زي قبل («لاسلكي · …»).

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب.
