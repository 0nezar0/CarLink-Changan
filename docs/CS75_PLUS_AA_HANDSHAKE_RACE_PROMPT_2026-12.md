# المهمة 18: Android Auto: مصافحتين على نفس الاتصال في نفس اللحظة

على `release/cs75-2.5.1`، كوميت واحد أو أكثر بعد المهمة 17. رقم البناء يقرّره صاحب المشروع. **التعديل في `CommManager` بس.**

## الدليل (سجل 20261219115053، بناء 10149)
- 14:48:17 `#s2`: الجوال انلقى على `HEADUNIT_SERVER` بعد 1.1 ث.
- **14:48:20.536:** سطرين `link start origin=hu-server-autoconnect` على **نفس الاتصال** `@af1f783`، من خيطين مختلفين (293 و239).
  - واحد استلم رد النسخة.
  - الثاني قرأ بايتات غلط: `Invalid cleartext handshake header`، ثم `SSL performHandshake failed`.
- بعدها الجوال سكت (14:48:22: `peer accepted … sent nothing`؛ 14:48:36: ret=-1). المالك قفل خادم الوحدة الرئيسية في الجوال وشغّله، واتصل 14:49:21.
- **ملاحظة المالك:** كان مثبّت التطبيق على الجوال ومتصل ذاتياً، وهذا ممكن أثّر على سكوت الخادم. فسكوت الخادم **ما نحسبه** على هذا الخطأ. **المصافحتين على نفس المقبس** خطأ في كود الشاشة نفسها، ما له علاقة بالجوال.
- أول مرة تطلع في كل السجلات.

## السبب (`vendor/diauto/.../connection/CommManager.kt`، `startHandshake()`)
```kotlin
if (_connectionState.value is ConnectionState.StartingTransport) return@withContext
try {
    if (_connectionState.value is ConnectionState.Connected) {
        _connectionState.emit(ConnectionState.StartingTransport)
```
- الفحص والتغيير **مو خطوة وحدة**. مستدعيين على `Dispatchers.IO` في نفس اللحظة يعدّون الفحص الاثنين، ويبدأون مصافحة على نفس المقبس.
- المستدعيين:
  - `AapService` (`serviceScope.launch { commManager.startHandshake() }`).
  - `AapProjectionActivity` (الاحتياط لما الحالة `Connected`).
- في السجل، النشاط اشتغل 14:48:19.5 قبل ما مصافحة الخدمة تبدأ (20.5).

## المطلوب
- بدّل الفحص والتغيير بخطوة ذرّية وحدة، بتعليق `// CarLink`:
  ```kotlin
  if (!_connectionState.compareAndSet(ConnectionState.Connected, ConnectionState.StartingTransport)) {
      // ثاني مستدعي، أو الحالة مو Connected
      ...
  }
  ```
  - `Connected` و`StartingTransport` كائنات (`object`)، فـ`compareAndSet` يشتغل عليها.
  - أو `Mutex`، لو `compareAndSet` ما يناسب. اذكر ليش.
- **المستدعي الخسران:**
  - لو الحالة `StartingTransport` (أحد ثاني بدأ): يرجع بدون شي، ويكتب **سطر واحد** في السجل، مثلاً `handshake already starting; second caller ignored`.
  - لو الحالة شي ثاني (مو `Connected`): نفس السلوك الحالي، `Error("Starting handshake without connection")`. **لا تغيّره.**
- باقي `startHandshake()` (إنشاء `AapTransport`، والتشخيص، والأخطاء، و`noteHandshakeOutcome`) **ما يتغيّر**.
- سطر في `docs/VENDOR_CHANGES.md` (فيه صفوف `CommManager` قبل).

## الاختبارات (جنب `CommManagerDestroyTest`)
1. الحالة `Connected`، واستدعاء `startHandshake()` مرتين في نفس الوقت (مثلاً `CountDownLatch` أو `async` على خيطين، والنقل وهمي ويتأخر شوي): **مصافحة وحدة** بس على النقل.
2. الثاني يرجع بدون ما يحط `Error`، والحالة النهائية من المصافحة الأولى.
3. الحالة `Disconnected`: نفس السلوك الحالي (`Error`).
- لو `CommManager` صعب ينبني في اختبار، طلّع الخطوة الذرّية لدالة صغيرة (مثلاً `tryBeginHandshake(): Boolean`) واختبرها هي. اذكر ذلك.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## ما يتغيّر
ترتيب طرق الاتصال، والمهلات، و«starting again»، وتشغيل نقطة السيارة، وCarPlay.

## التجربة في السيارة
- Android Auto على `HEADUNIT_SERVER`: اقطع الاتصال من الشاشة ورجّعه **5 مرات على الأقل**.
- في السجل: ما فيه سطرين `link start` بنفس رقم الاتصال، ولا `Invalid cleartext handshake header`.
- لو طلع سطر `second caller ignored`: معناه السباق صار وانمنع.
- **بدون** التطبيق مثبّت ومتصل ذاتياً على الجوال، عشان ما نخلط الأسباب.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
