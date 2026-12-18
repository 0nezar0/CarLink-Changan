# المهمة 15: زر «التالي» في CarPlay يعدّي أغنيتين، لأن الضغطة توصل الآيفون مرتين

على `release/cs75-2.5.1` بعد `15e5d440` (10147)، في كوميت لحاله. رقم البناء يقرّره صاحب المشروع.

## الشكوى
المالك: «زر التالي يعدّي أغنية ويشغّل اللي بعدها في الكاربلاي» (أحياناً).

## الدليل (سجل 20261218212158، CarPlay)
كل ضغطة من الدركسون توصل CarLink من خدمة مفاتيح السيارة (`fce key … down`). بعدها `FceWheelKeys.onKey` يرسلها: `CarPlayHostIntegration.pressMediaKey` ثم `controller.sendMediaButton`، وفي السجل `Keys: KEYCODE_MEDIA_NEXT sent to CARPLAY: ok`.

**من 00:18:42 لين 00:20:27، وشاشة CarPlay قدّام** (`Switcher … projections=[CARPLAY]`)، كل ضغطة انرسلت **مرتين** بفرق 0 إلى 10 ms:

| الوقت | CarLink (`FceWheelKeys`) | نافذة CarPlay (`CarPlayHostActivity.dispatchKeyEvent`) |
|---|---|---|
| 00:18:42.515 | `KEYCODE_MEDIA_NEXT sent to CARPLAY` | `Media: wheel key 87 -> CarPlay 4 sent=true` |
| 00:18:44.860 / .866 | NEXT | wheel key 87 |
| 00:18:47.546 / .548 | PREVIOUS | wheel key 88 |
| 00:20:10.772 / .770 | NEXT | wheel key 87 |
| 00:20:16.545 / .555 | NEXT | wheel key 87 |
| 00:20:24.625 / .631 | PREVIOUS | wheel key 88 |

- السيارة توصّل نفس الزر كـKeyEvent للنافذة اللي قدّام، فالسطر 1900 في `CarPlayHostActivity` يرسل `sendMediaButton(mediaPress)` مرة ثانية. هذا الطريق انكتب لـBYD («claimed by the CarPlay screen itself»).
- ومرة ثانية 00:19:56 (CarLink قدّام): CarLink أرسل PREVIOUS، و`DiPlay-MediaKeys: media key KEYCODE_MEDIA_PREVIOUS -> CarPlay 5 sent=true` أرسلها مرة ثانية (`CarPlayMediaKeys`).
- قبل 00:18:41 الضغطات انرسلت مرة وحدة بس. عشان كذا «أحياناً».
- **00:20:20:** السيارة نفسها أرسلت ضغطتين كاملتين بينهم 0.2 ث (الأرجح ارتداد الزر). كل وحدة انرسلت مرتين.

كل الطرق تمر من `CarPlayController.sendMediaButton(index)`. ما فيه شي يمنع نفس الزر يوصل الآيفون مرتين.

## المطلوب
1. **بوابة وحدة لكل `sendMediaButton`:** ملف جديد صغير (مثلاً `shared/.../orchestration/MediaButtonGate.kt`)، وسطر `// CarLink` في `CarPlayController.sendMediaButton` قبل `touchExecutor.execute`.
   - لو نفس الـ`index` انرسل خلال **400 ms**، لا ترسل وارجع `true`. الضغطة انخدمت، فلا يطلع للسائق «ما انرسل».
   - سجّل سطر واحد: `media button <index> already sent <n> ms ago; not sent again`. بنفس طريقة سجلات DiPlay الموجودة، و`WheelKeyLog.note` أو ما يناسب، عشان يطلع في السجل الكامل.
   - الوقت من `SystemClock.elapsedRealtime()`، أو ساعة تنحقن للاختبار.
2. **ما يتغيّر:**
   - `holdMediaButton` و`releaseMediaButton` (البحث السريع).
   - `sendTelephony`.
   - أزرار مختلفة ورا بعض (التالي ثم السابق على طول تنرسل الاثنين).
   - BYD: ضغطة وحدة من طريق النافذة تنرسل مثل الحين.
3. سطر في `docs/VENDOR_CHANGES.md` للتعديل في `CarPlayController.kt` والملف الجديد.

## ليش 400 ms
- بين الطريقين في السجل: 0 إلى 10 ms.
- ارتداد السيارة: 200 ms.
- أسرع ضغطتين مقصودتين لنفس الزر في السجل: 1.3 ث (00:17:52.4 و00:17:53.7).

## الاختبارات
`MediaButtonGateTest`، بساعة مزيّفة:
1. نفس الزر بفرق 5 ms: الأول ينرسل، والثاني لا.
2. نفس الزر بفرق 200 ms: الثاني لا (حالة 00:20:20).
3. نفس الزر بفرق 500 ms: الاثنين ينرسلون.
4. NEXT ثم PREVIOUS بفرق 5 ms: الاثنين ينرسلون.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
- في CarPlay، وشاشة CarPlay قدّام: اضغط «التالي» 10 مرات على مهل. كل ضغطة لازم تنقل أغنية وحدة بس. في السجل يطلع `already sent … not sent again` بعد أغلب الضغطات.
- نفس الشي و«السابق».
- وCarLink قدّام (الشاشة الرئيسية) والأغاني شغالة: «التالي» ينقل أغنية وحدة.
- ضغطتين سريعتين مقصودتين (حوالي نص ثانية بينهم): ينقل أغنيتين.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
