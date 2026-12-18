# المهمة 13: جلسة تكمل بعد تشغيل نقطة السيارة تفقد ملكيتها، فلا يتحوّل مصدر صوت السيارة ولا تشتغل أزرار الصوت

على `release/cs75-2.5.1` بعد المهمة 12. رقم البناء يقرّره صاحب المشروع.

## المشكلة (بلاغ صاحب المشروع، 2026-12-18)
صوت Android Auto اختفى، ورفع الصوت ما له أي استجابة. ما رجع الصوت إلا بفصل الاتصال وإعادته.

## الدليل: `carlink-full-log-20261218150812` (10146، إقلاع 359)

**`#s8`:**
- 18:04:53 بدأت جلسة Android Auto (بدّلت من `#s7` CarPlay).
- 18:04:57 على HEADUNIT_SERVER، و18:05:12 ما ردّ الخادم في 15 ث، فانتقلت لـCAR_HOTSPOT.
- `blocked on CAR_HOTSPOT: [CAR_HOTSPOT_OFF]`، ثم `switching the car hotspot on`.
- 18:05:13.571 `ANDROID_AUTO stopped in 1254 ms`، ثم 18:05:13.654 `car hotspot is on; starting again`.
- 18:05:30 `ANDROID_AUTO connected on CAR_HOTSPOT in 15987 ms`.
- **بعد الاتصال ما فيه ولا سطر من هذي:** `Audio: … watching who plays sound`، `Keys: … watching the head unit's wheel-key broadcasts`، `Keys: … listening to the car's key service`، `Keys: … asked the car for source app`. ولا `BtDiag … after30s`.

**`#s9` (18:06:34، بعد فصل السائق وإعادة الاتصال):**
- اتصلت على HEADUNIT_SERVER في 3.9 ث.
- السطور الأربعة كلها طلعت، ومعها `car source null -> app`، والصوت رجع.

## السبب من الكود (`SessionManager.kt` و`Connection.kt`)
1. **الانتقال للمسار التالي:** `endAttempt("replaced by a new attempt")` ثم `running = null` و`stopEngine` (`stopping++`)، ثم `begin(…)` للمسار الجديد.
2. **`begin`:** `preflight` يرجّع `CAR_HOTSPOT_OFF`، فيصير `_state.value = SessionState.Blocked(...)` وتبدأ `turnOnCarHotspot`.
3. **انتهاء الإيقاف:** `drainAfterStop()` (حوالي سطر 1599) يستدعي `publishOwner()`. الحالة `Blocked`، و`running == null`، و`stopping == 0`، فيصير `phase = OwnerPhase.IDLE`، فـ`ownerToken = null`.
4. **بعد تشغيل النقطة:** `begin(request, paths, index, …)` مباشرة، بدون `start()`، فما فيه claim جديد، و`ownerToken` يبقى null.
5. **عند الاتصال:** `Connection.onSessionTransition` يشترط `manager.ownsSession()`، وهو `owners == null || ownerToken != null`، فيرجّع false. فما ينادى `connectedWatchers` ولا `FceWheelKeys.start`، يعني CarLink ما يطلب من السيارة مصدر `app`، وأزرار الصوت والوسائط ما توصل.
6. **أثر ثاني:** السجل المشترك يقول IDLE والجلسة شغّالة.

الحالة تصير كل ما الخادم ما يرد في 15 ث والنقطة مطفية، وهذا يصير على الـCS75 في أول تشغيل (سجل الصباح 12:45 مرّ بنفس المسار).

## المطلوب: تعديل صغير في `SessionManager`
1. **علم جديد:** `hotspotResumePending: Boolean`. يصير true لما `turnOnCarHotspot` يرجّع `trying = true`. ويرجع false أول ما يتنفّذ الـcallback، قبل `begin` أو بدونه، وفي `stopInternal` أو أي `token++`.
2. **في `publishOwner`:** إذا `s is SessionState.Blocked && hotspotResumePending`، فالـphase تكون `OwnerPhase.CONNECTING` بدل IDLE. الجلسة حيّة تنتظر النقطة، فيبقى `ownerToken` وما يقول السجل المشترك إنها فاضية.
3. **في الـcallback:** لما النقطة ما اشتغلت (`on == false`)، رجّع العلم false ثم `publishOwner()`، عشان تصير IDLE مثل قبل.
4. **ما يتغيّر:**
   - ترتيب المسارات، والـ15 ث، وتشغيل النقطة نفسه.
   - `Connection.onSessionTransition` وشرط `ownsSession()`.
   - `FceWheelKeys`، والصوت، والمحرك.
   - CarPlay، إلا إنه يستفيد من نفس التصحيح لو مرّ بنفس المسار.

## شرط صاحب المشروع: ولا أثر سلبي
- التغيير في حساب الـphase المنشورة خلال انتظار النقطة فقط.
- لو النقطة اشتغلت: الجلسة تكمل بنفس الـtoken، مثل `#s9`.
- لو ما اشتغلت: IDLE مثل قبل.
- لو السائق أوقف خلال الانتظار: `stopInternal` يرجّع العلم false والإيقاف زي قبل.

## الاختبارات (`SessionManagerTest`، مع `SessionOwners` و`MemoryOwnerStore` مثل الاختبارات الموجودة)
1. **النقطة اشتغلت:** مسار أول ما يرد، ثم CAR_HOTSPOT `Blocked [CAR_HOTSPOT_OFF]`، والمحرك يخلص إيقافه (`stopping == 0`) قبل `hotspotDone(true)`، ثم الاتصال. المتوقع:
   - `ownsSession()` = true.
   - `owners.read().phase` = CONNECTED.
   - وخلال الانتظار ما صارت IDLE.
2. **النقطة ما اشتغلت:** `hotspotDone(false)`: الـphase = IDLE، و`ownsSession()` = false (مثل قبل).
3. **إيقاف خلال الانتظار:** السائق يوقف قبل `hotspotDone`: IDLE، وما فيه استئناف بعدين.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
1. **إقلاع ونقطة السيارة مطفية والجوال على Android Auto** (أو بدّل من CarPlay لـAndroid Auto مثل 18:04). لما يمر بـ«switching the car hotspot on» ثم يتصل، لازم:
   - يطلع في السجل `asked the car for source app`.
   - يطلع الصوت.
   - رفع الصوت وخفضه يشتغل.
2. **اتصال عادي على HEADUNIT_SERVER:** زي قبل.
3. **السجل المطلوب لصاحب المشروع:** فيه `#sN` تمر بالنقطة ثم `connected`، وبعدها سطر `asked the car for source app`.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
