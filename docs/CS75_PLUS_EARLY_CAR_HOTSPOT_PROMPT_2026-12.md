# المهمة 19: Android Auto: شغّل نقطة السيارة من أول المحاولة، مو بعد 15 ثانية

على `release/cs75-2.5.1`، كوميت واحد أو أكثر بعد المهمة 18. رقم البناء يقرّره صاحب المشروع. **التعديل في `SessionManager` و`DeviceEnvironment` بس. المهلات ما تتغيّر.**

## الدليل (ثلاث مرات، كلها بعد تشغيل السيارة، والشاشة مو متصلة بأي واي فاي)
**تنبيه:** ساعة الشاشة تقفز بعد الإقلاع (رجعت ~47 ث مرة، وتقدمت ~31 ث مرة). المدد هنا من أرقام `ms` في الأسطر، مو من فرق الأوقات.

| السجل | HEADUNIT_SERVER | تشغيل النقطة | خادم الجوال انلقى على النقطة بعد | النتيجة |
|---|---|---|---|---|
| 20261219134256 (`#s3`/`#s4`) | 15 ث بدون رد، مرتين | بعد 15 ث | ~80 ث (المحاولة الأولى على النقطة استسلمت بعد 30 ث) | اتصل بعد 103 ث |
| 20261219165902، إقلاع 371 (`#s5`) | 15 ث بدون رد | بعد ~20 ث | ما انلقى في 30 ث | `PHONE_DID_NOT_ANSWER`، **ما اتصل** |
| 20261219165902، إقلاع 372 (`#s6`) | 15 ث بدون رد | بعد ~16 ث | 21 ث | أول صورة بعد 46 ث (`first frame in 46245 ms`) |

- كل مرة: `path choice order=[HEADUNIT_SERVER, CAR_HOTSPOT, WIFI_DIRECT]`، ثم `the head unit server did not answer in 15 s; trying CAR_HOTSPOT`، ثم `blocked on CAR_HOTSPOT: [CAR_HOTSPOT_OFF]`، ثم `switching the car hotspot on`.
- الشاشة مو متصلة بأي شبكة (`stationState=DISCONNECTED`). يعني خادم الجوال ما يُلقى إلا على نقطة السيارة، والنقطة مطفية بعد كل إقلاع.
- الجوال ياخذ 20 إلى 80 ث عشان يدخل النقطة بعد ما تشتغل. فالـ15 ث الأولى ضايعة، والمحاولة على النقطة (30 ث) ما تكفي أحياناً.

## السبب (`carlink-core/.../connection/SessionManager.kt`، `begin()`)
- النقطة تنشغّل بس لما مسار CAR_HOTSPOT نفسه يبدأ ويطلع `[CAR_HOTSPOT_OFF]`. وهذا يصير بعد `SERVER_FIRST_MILLIS` (15 ث) من محاولة HEADUNIT_SERVER.

## المطلوب
1. **في `begin()`، لما المحاولة تبدأ فعلاً على `HEADUNIT_SERVER`** (بعد الـpreflight، جنب `postDelayed(onServerFirstTimeout…)`)، شغّل النقطة **مبكراً** لو كل هذي صحيحة:
   - `CAR_HOTSPOT` موجود بعد هالمسار في `paths`.
   - `environment.preflight(request, WirelessPath.CAR_HOTSPOT) == listOf(Problem.CAR_HOTSPOT_OFF)`. يعني البيانات محفوظة والمشكلة الوحيدة إن النقطة مطفية.
   - `hotspotTriedFor !== request`.
   - `!environment.liveLinkOnCarHotspot()`.
   - **الشاشة مو متصلة بأي واي فاي:** دالة جديدة في `Environment`، مثلاً `fun stationJoined(): Boolean = true`. القيمة الافتراضية `true` يعني «لا تشغّل مبكراً». في `DeviceEnvironment` تقرأ هل الواي فاي متصل بشبكة الحين.
     - **ليش:** تشغيل النقطة على Android 9 ممكن يقطع اتصال الشاشة بالواي فاي. لو الشاشة متصلة بنقطة الجوال، خادم الجوال يكون عليها، وما نبي نقطعها.
2. **التشغيل:** `environment.turnOnCarHotspot { on -> … }` بدون انتظار، وبدون ما يغيّر حالة الجلسة. المحاولة على HEADUNIT_SERVER تكمل مثل ما هي.
   - حط `hotspotTriedFor = request`، عشان ما يتشغّل مرتين.
   - سطر في السجل: `switching the car hotspot on early (this unit is on no Wi-Fi)`. ولما يرجع الرد: `car hotspot is on (early)` أو `could not switch the car hotspot on (early)`.
   - **لا** تحط `hotspotResumePending`، ولا تستدعي `begin()` من الرد. لو الجلسة انتهت أو تغيّرت قبل الرد، تجاهله (`sessionToken != token`).
3. **لما يجي دور CAR_HOTSPOT:**
   - لو النقطة اشتغلت: الـpreflight يعدّي، والمحاولة تبدأ على طول.
   - لو للحين مطفية (التشغيل المبكر فشل أو ما خلص): نفس السلوك الحالي. بس لأن `hotspotTriedFor === request`، ما يعيد يشغّلها، وتطلع `CAR_HOTSPOT_OFF` للسائق. **انتبه:** لو التشغيل المبكر للحين شغال (ما رجع الرد)، انتظر الرد بنفس طريقة `hotspotResumePending` الحالية، بدل ما تحظر الجلسة. اذكر في التقرير كيف حليتها.
4. **ما يتغيّر:** `SERVER_FIRST_MILLIS` (15 ث)، ومهلة CAR_HOTSPOT (30 ث)، وترتيب المسارات، وCarPlay، وسلوك الشاشة لما تكون متصلة بواي فاي.
- لو المحرك أو جزء ثاني يقرأ حالة النقطة وقت ما HEADUNIT_SERVER شغال، تأكد إن تشغيلها ما يقطع شي. واذكر ذلك.

## الاختبارات (`SessionManagerTest`)
1. HEADUNIT_SERVER ثم CAR_HOTSPOT، والنقطة مطفية، والبيانات محفوظة، و`stationJoined() == false`: `turnOnCarHotspot` ينادى **مرة وحدة** أول ما تبدأ المحاولة، والحالة تبقى `Active` على HEADUNIT_SERVER.
2. نفس الشي و`stationJoined() == true`: ما ينادى مبكراً. السلوك القديم (بعد 15 ث).
3. البيانات ناقصة (`[CAR_HOTSPOT_OFF, CAR_HOTSPOT_DETAILS]`): ما ينادى مبكراً.
4. التشغيل المبكر نجح، ثم مرّت الـ15 ث: CAR_HOTSPOT يبدأ على طول، و`turnOnCarHotspot` ما ينادى مرة ثانية.
5. التشغيل المبكر فشل: لما يجي CAR_HOTSPOT، `Blocked([CAR_HOTSPOT_OFF])`، وما فيه محاولة ثانية.
6. الجلسة وقفت قبل رد التشغيل: الرد ما يغيّر شي.
7. اختبارات النقطة الحالية (المهمتين 13 و13b) تبقى ناجحة.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
- شغّل السيارة والجوال قريب (Android Auto على الجوال، والشاشة مو على أي واي فاي)، **5 مرات على الأقل**.
- في السجل: `switching the car hotspot on early` بعد بداية المحاولة بثواني، و`car hotspot is on (early)`.
- المدة من `start ANDROID_AUTO` لين `connected` (من `first frame in … ms`، مو من الساعة) لازم تكون أقل من قبل (46 و103 ث)، وما فيه `PHONE_DID_NOT_ANSWER`.
- ومرة والشاشة متصلة بنقطة الجوال: ما يطلع `early`، والاتصال مثل قبل.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
