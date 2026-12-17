## المهمة: رسالة صحيحة لما يفشل Android Auto اللاسلكي على CS75 Plus

### قرار صاحب المشروع (2026-12-17)
رسالة «unlock it and check that its Bluetooth is on» تتصحّح على هالشاشة. التعديل للنص بس، وما يتغيّر أي سلوك.

### المشكلة
- لما الهاتف ما يرد خلال 30 ثانية، يطلع `PHONE_DID_NOT_ANSWER` بالرسالة: «the phone did not answer in 30 s: unlock it and check that its Bluetooth is on» (`StallPlaybook.kt:134`). والواجهة تعرض نفس المعنى (`Notices.kt:67` و`carlink_notice_retry_bluetooth`، و`HomeScreen.kt:870` و`carlink_home_error_no_answer_*`، و`FailureSteps.kt`، و`PhoneHealthCard.kt:202`).
- **على CS75 Plus الرسالة غلط.** بلوتوث الهاتف والشاشة شغّالين. اللي صاير إن مكدّس البلوتوث في الشاشة يسكّر مستمع Android Auto بعد ما يسجّله، فما فيه هاتف يقدر يتصل عبره.
- على هالشاشة Android Auto ما يتصل إلا عبر خادم الهاتف. فالسائق محتاج يتأكد من خادم الهاتف، مو من البلوتوث.

### الدليل
- الفحص الرباعي في إقلاعين (337 و341): المعرّف العشوائي يبقى مفتوح بالطريقتين، ومعرّف AA ينسكّر خلال 0–1 ms بالطريقتين مع `channel=3`.
- سجل `20261217045725`: `#s4` فشلت بـ`PHONE_DID_NOT_ANSWER` ورسالة البلوتوث، والمستمع سقط 28 مرة في نفس الوقت.

### المطلوب: تعديل وحد صغير، بعد كوميت الخطوة 2 (ترتيب المسارات)
1. **الشرط:**
   - نفس دالة البصمة اللي انضافت في الخطوة 2 (مثلًا `HeadUnitQuirks.aaNativeBluetoothRefused()`: `sun8iw17p1` و`exdroid` وAPI 28).
   - و`engine == ANDROID_AUTO`، والاتصال لاسلكي، والسبب `PHONE_DID_NOT_ANSWER`.
   - **لا تضيف كاشف ولا فحص جديد.**
2. **الرسالة على هالشاشة بدل رسالة البلوتوث:**
   - **إنجليزي:** «This head unit connects Android Auto only through the phone's head unit server; its Bluetooth refuses Android Auto's wireless service. Check that the head unit server is running on the phone and that the phone is on the car's hotspot or the same Wi-Fi.»
   - **عربي** في `values-ar/`: «هذه الشاشة توصل Android Auto عبر خادم الهاتف فقط، لأن بلوتوثها يرفض خدمة Android Auto اللاسلكية. تأكد إن خادم الهاتف شغّال على الهاتف، وإن الهاتف متصل بنقطة اتصال السيارة أو بنفس الواي فاي.»
   - **العنوان:** مثل الحالي («الهاتف ما رد»). النص بس يتغيّر.
   - البادئة `carlink_`.
   - طبّقها في كل مكان يعرض `PHONE_DID_NOT_ANSWER` لـAndroid Auto: `Notices`، و`HomeScreen`، و`FailureSteps`، و`PhoneHealthCard`. وأيضًا نص سطر السجل في `StallPlaybook` (مثلًا: «…did not answer in 30 s: this unit connects Android Auto only through the phone's head unit server»).
   - **السبب (`FailureReason`) يبقى `PHONE_DID_NOT_ANSWER`**، عشان الإحصائيات والتاريخ ما يتغيّرون.
3. **ما يتغيّر:**
   - الشاشات الثانية.
   - CarPlay ورسالته الخاصة بالـiPhone.
   - USB.
   - مدد الانتظار والـNUDGE.
   - ترتيب المسارات.
   - المستمع.

### الاختبارات
- بالبصمة + Android Auto لاسلكي + `PHONE_DID_NOT_ANSWER`: الرسالة الجديدة، في كل الأماكن.
- بدون البصمة: الرسالة القديمة.
- CarPlay على نفس البصمة: رسالته ما تتغيّر.
- الترجمة العربية موجودة. والاتجاه من اليمين لليسار سليم في المعاينة.
- `dev.sh test` كامل. ابنِ مع الخطوة 2 وتعديل إيقاف السائق في نفس البناء، بس كل واحد في كوميت لحاله. وما فيه نشر.

### التجربة في السيارة
1. نقطة اتصال الهاتف مطفية، وواي فاي الهاتف مطفي (عشان يفشل كل شي)، ثم اتصال Android Auto.
2. بعد ما يفشل، تطلع الرسالة الجديدة بالعربي في الرئيسية وفي التشخيص.

بعدها **وقّف وأبلغني**. وقل صراحة إن أي شي ما انجرب في السيارة.
