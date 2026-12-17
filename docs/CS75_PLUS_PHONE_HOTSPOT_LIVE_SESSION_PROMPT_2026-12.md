# المهمة 8: خانة نقطة اتصال الجوال تعتمد على جلسة Android Auto الحية، مو على الاسم بس

على `release/cs75-2.5.1` بعد المهمة 7 (`0793c6c`، بناء 10142)، في كوميت لحاله. رقم البناء يقرّره صاحب المشروع.

## المشكلة
في 10142، على شاشة CS75 Plus، كانت الشاشة متصلة بنقطة اتصال جوال **Android**، وAndroid Auto شغّال عبر خادم الهاتف. ومع ذلك طلعت خانة التشخيص **تحذير الـiPhone** («هذه الشاشة على نقطة اتصال iPhone»)، ومعها زر «إصلاح» يفتح إعدادات Wi-Fi. والمفروض حسب المهمة 7 تطلع سطر معلومة بدون زر.

## الدليل
- **السجل `carlink-full-log-20261217181549` (boot=348):**
  - `#s54` و`#s55` و`#s56` كلها HEADUNIT_SERVER على wlan0، يعني على نقطة الجوال، واتصلت في 3.9–5.2 ثانية.
  - 21:13:00.98 CarLink فتح `android.settings.WIFI_SETTINGS`، وصاحب المشروع أكّد إنه ضغط زر الخانة.
  - `hardware=sun8iw17p1/exdroid`، أندرويد 9، فـ`phoneServerOnly` صح.
  - `knownPhones=phone1(IPHONE), phone2(ANDROID)`: النوعين محفوظين.
- **صورة من السيارة (21:24):** الخانة بنص الـiPhone، والشبكة باسم `car`.
- **صاحب المشروع:** نقطة اتصال الجوالين باسم واحد (`car`)، واسم الـiPhone نفسه `car`. أما جوال الـAndroid فاسمه في البلوتوث غير.

## السبب من الكود (`Checks.phoneHotspot`)
- الفحص يطابق اسم الشبكة مع أسماء الجوالات في البلوتوث بس. هنا ما طابق إلا الـiPhone، فصار النوع IPHONE وطلع تحذيره.
- الكود ما يشوف إن Android Auto متصل فعلًا عن طريق خادم الهاتف. وهذا أقوى دليل إن الشبكة نقطة جوال Android: خادم الهاتف ما يرد إلا من جوال Android، والشاشة على CS75 ما توصله إلا عبر الشبكة اللي هي متصلة فيها.
- الخلل يصير بالتأكيد لأي أحد اسم نقطة جواله الـAndroid نفس اسم جوال iPhone يعرفه CarLink. وانشاف في السيارة.

## المطلوب: تعديل وحد صغير، للعرض بس
1. **`CheckInputs`:** حقل جديد `androidAutoOnPhoneServer: Boolean = false`، وعليه تعليق قصير يقول إنه «Android Auto متصل الحين عبر خادم الهاتف».
2. **`DiagnosticsScreen`:** يحسب القيمة من `session`، اللي هو `vm.sessionState` الموجود في الشاشة:
   ```kotlin
   androidAutoOnPhoneServer = (session as? SessionState.Active)?.let {
       it.phase == SessionState.Phase.Connected &&
           it.engine == Engine.ANDROID_AUTO &&
           it.path == WirelessPath.HEADUNIT_SERVER
   } ?: false,
   ```
   (`SessionState` من `com.carlink.core.connection`، و`WirelessPath` من `com.carlink.core.settings`. `Engine` مستورد أصلًا.) `inputs` مفتاح لـ`produceState`، فالفحص يعيد الحساب لحاله لما الجلسة تتصل أو تنقطع.
3. **`Checks.evaluate`:** يمرّر القيمة لـ`phoneHotspot`.
4. **`Checks.phoneHotspot`:** معامل جديد `androidAutoOnPhoneServer: Boolean = false` في آخر القائمة. القاعدة الجديدة تنطبق **بس** لما الاسم طابق جوال (`matched` مو فاضي) و`phoneServerOnly` صح و`androidAutoOnPhoneServer` صح. وقتها: `PhoneHotspotNotice.ANDROID_PHONE_SERVER`، والحالة INFO، وبدون `fix`، مهما كان نوع الجوال اللي طابق اسمه. وغير كذا يبقى الكود الحالي بالضبط.
   ```kotlin
   val notice = when {
       phoneServerOnly && androidAutoOnPhoneServer -> PhoneHotspotNotice.ANDROID_PHONE_SERVER
       kind == PhoneKind.IPHONE -> PhoneHotspotNotice.IPHONE
       ...
   ```
   (السطر الجديد يجي بعد شرط `matched.isEmpty()`، فالاسم اللي ما يطابق يبقى PASS.)
5. **التعليق فوق الدالة:** سطر يشرح ليش. مثلًا: «A live Android Auto session through the phone's head unit server proves the joined hotspot is an Android phone's, even when its name matches an iPhone (CS75 field log, 2026-12-17: both hotspots named after the iPhone).»
6. **ما فيه نصوص جديدة.** نص المعلومة من المهمة 7 هو نفسه.

## شرط صاحب المشروع: ولا أثر سلبي
- التعديل في شاشة التشخيص بس. ما فيه قراءة جديدة للنظام، ولا لمس للاتصال أو الترتيب أو الإعدادات أو المحرك.
- القيمة الافتراضية `false`، فكل الحالات الثانية تبقى زي 10142:
  - تحذير الـiPhone لما ما فيه جلسة Android Auto على خادم الهاتف.
  - التحذير القديم على الشاشات الثانية.
  - PASS لما الاسم ما يطابق.
- لو CarPlay متصل، أو Android Auto على نقطة السيارة أو بالكيبل، ما يتغيّر شي.

## الاختبارات (`PhoneHotspotCheckTest`)
الاختبارات الحالية تبقى زي ما هي، وتضيف:
- CS75 + الاسم يطابق iPhone بس + `androidAutoOnPhoneServer=true`: INFO، بدون `fix`، و`ANDROID_PHONE_SERVER`. (هذي حالة السيارة.)
- CS75 + الاسم يطابق iPhone بس + `androidAutoOnPhoneServer=false`: WARN بنص الـiPhone، زي قبل.
- شاشة ثانية (`phoneServerOnly=false`) + `androidAutoOnPhoneServer=true` + iPhone: WARN بنص الـiPhone، زي قبل.
- CS75 + الاسم ما يطابق + `androidAutoOnPhoneServer=true`: PASS.
- CS75 + اسم يطابق جوالين بنوعين + `androidAutoOnPhoneServer=true`: INFO.
- `dev.sh test` كامل. لا ترفع رقم البناء إلا إذا طلب صاحب المشروع.

## التجربة في السيارة
1. الشاشة على نقطة جوال الـAndroid (اسمها `car`)، وAndroid Auto متصل. افتح التشخيص: سطر المعلومة، بدون تحذير وبدون زر.
2. اقطع Android Auto وافتح التشخيص وانت للحين على نفس الشبكة: يرجع تحذير الـiPhone. هذا متوقع، لأن الاسم يطابق الـiPhone وما فيه جلسة.
3. (اختياري) CarPlay على نقطة السيارة: ما فيه خانة نقطة جوال.

وقل صراحة إن أي شي ما انجرب في السيارة.
