## المهمة: سطر سجل يوضح مين بدأ رابط Android Auto (تشخيص فقط، بدون أي تغيير في السلوك)

### المشكلة
في سجل 2026-12-16 (carlink-full-log-20261216164916.txt)، كان Android Auto متصل ويعرض قبل أي جلسة من CarLink:
```
19:44:38.589  CarLink: process started pid=3689 proc=main uptime=36s boot=327 age=2335ms
19:44:43.097  CarLink: Android Auto engine process warmed in 735 ms
19:44:51.493  Vitals: ANDROID_AUTO +0.0 min
19:44:51.831  CarLink: Android Auto: first head unit ping sent
19:44:55.367  AapAudio: AA audio started (AUDIO)
19:44:56.721  CarLink: wake broadcast android.intent.action.BOOT_COMPLETED; start with the car on: opening Home
19:44:57.560  CarLink: start ANDROID_AUTO WIRELESS known=true (requested by home) #s12
19:45:05.049  CarLink: ANDROID_AUTO: found the phone's head unit server on HEADUNIT_SERVER; connecting through it #s12
19:45:11.203  CarLink: ANDROID_AUTO connected on HEADUNIT_SERVER in 8247 ms #s12
19:46:46.853  CarLink-AA2: engine event LINK_PING (event=summary;sent=24;replies=23;maxRttMs=359)
```
- ما فيه أي سطر `start … #sN` قبل 19:44:57. الرابط بدأ بدون جلسة من CarLink.
- عدّاد الـping متواصل من 19:44:51، يعني `#s12` ما بدأت الرابط. لقته حي وتبنّته بدون ما تدري.
- سطور المحرك قبل 19:44:55 مو موجودة في carlink.log، وسجل النظام يبدأ من 19:46:29 بس. فما نعرف مين بدأه.
- في سجل 88d8e951 نفس الوضع (جلسة فوق رابط حي) طيّح AA من الشاشة. وتصميم «مالك واحد» يعتمد على معرفة كل طرق بدء الرابط.

### المطلوب: تحقّق من الكود أولًا
اذكر كل الطرق اللي تقدر تبدأ رابط AAP في عملية `:aa`، مع الملف والسطر. اللي لقيته أنا (تأكد منها وكمّل الناقص):
- `AapService.onStartCommand`، وفيه هالأوامر:
  - `ACTION_START_WIRELESS`: من CarLink عبر `AaCommandReceiver` (`command=start_wireless`).
  - `ACTION_BT_AUTO_START`، `ACTION_NATIVE_AA_POKE`، `ACTION_NEARBY_CONNECT`، `ACTION_START_WIRELESS_SCAN`، `ACTION_START_SELF_MODE`، `ACTION_CHECK_USB`.
- `WifiAutoStartReceiver` (`AapService.kt:1462`، على `NETWORK_STATE_CHANGED_ACTION`).
- `Auto-connecting to Headunit Server at … (reusing socket)` (`AapService.kt:2822`).
- قبول اتصال من الهاتف على المنفذ 5288 (`AapService.kt:3473`، `serverSocket.accept()`).
- مصافحة البلوتوث الأصلية (`NativeAaHandshakeManager`).
- مستقبِل الإيقاظ (wake detection receiver، 18 action).
- USB.

ولكل طريقة: هل تقدر تبدأ رابط بدون أمر من CarLink؟ وهل هي مفعّلة على CS75 في الإعدادات الحالية؟

### التعديل (سطر سجل فقط)
1. **في `:aa`:** عند كل بدء محاولة رابط، اكتب سطر واحد. يكون عند بداية المصافحة (`Start Aap transport handshake`) أو عند اختيار الاتصال، والمهم يشمل كل الطرق:
   ```
   CarLink-AA2: link start origin=<carlink-command|wifi-autostart|hu-server-autoconnect|phone-inbound-5288|native-bt|bt-autostart|nearby|usb|wake|self|unknown> session=<#sN أو none> transport=<…> pid=… proc=aa
   ```
   - `session`: رقم آخر جلسة وصلت مع أمر من CarLink ولسى ما انتهت. لو ما فيه جلسة، `none`.
   - `origin` ينحمل من نقطة الدخول للمصافحة. لا تخمّنه من مكان ثاني.
   - الاتصال الوارد على 5288 يكون `phone-inbound-5288` حتى لو صار بعد إيقاظ بلوتوث. لا تنسبه للبلوتوث بالتخمين. لكن سجّل الوقائع جنبه كحقول منفصلة، مثل `lastBtPokeMsAgo=…` أو `lastAutoStart=…`، وتكون `none` لو ما صارت.
   - ضيف معرّف الاتصال (`connection=@hash`) ورقم الخيط. في سجل 20261216100908 بدأت مصافحتان على نفس الاتصال من خيطين، والسطر هذا لازم يكشف التكرار.
2. **عند نجاح المصافحة فعلًا (`CommManager.ConnectionState.HandshakeComplete`)، مو عند `onConnected()`.** (`onConnected()` يشتغل على `Connected`، يعني لما ينفتح الاتصال، وهو اللي يبدأ المصافحة. صحّحتها جلسة التنفيذ.)
   ```
   CarLink-AA2: link live origin=… session=… elapsedMs=…
   ```
3. **السطرين لازم يوصلون لـcarlink.log،** مو بس لسجل النظام، عن طريق نفس القناة اللي توصل فيها `engine event`. وتأكد إنهم يتسجلون حتى لو `:aa` بدأت قبل العملية الرئيسية.
4. **في العملية الرئيسية:** لو وصل `link live` و`session=none`، اكتب سطر واحد:
   ```
   CarLink: a live Android Auto link exists with no CarLink session (origin=…)
   ```
   وبس. لا تغيّر أي سلوك.
5. **سطر `process started`:** إذا كانت `:aa` موجودة قبل العملية الرئيسية، اذكر هذا في سطر `process started` حق `:aa`. (السطر موجود من فرع التشخيص.)

### لا تغيّر
- ولا شرط بدء، ولا ترتيب مسارات، ولا auto-start، ولا HFP، ولا الملكية.
- سطر سجل فقط، ومحمي بـ`// CarLink`، وله صف في `docs/VENDOR_CHANGES.md`.

### البناء
- ضيفه فوق `711e3c0` على `trial/aa-rfcomm-probe` (أو فرع جديد منه)، عشان نسخة وحدة تخدم الفحصين.
- **غيّر رقم البناء** (مثلًا 10134 أو لاحقة `-probe2`)، عشان رأس السجل يفرّق النسخة. نسخة الفحص الحالية رقمها 10133 نفس trial6.

### اختبارات الوحدة
1. كل نقطة دخول تكتب `origin` الصحيح.
2. `session` يطلع `none` لو ما فيه أمر من CarLink، ويطلع `#sN` الصحيح لو فيه.
3. لو بدأت جلسة CarLink بعد ما صار الرابط حي، `session` في سطر `link live` يبقى `none`، لأنه يعكس وقت البدء.

### معيار القبول (في السيارة)
إطفاء وتشغيل كامل بدون تدخل، ثم السجل يحتوي:
- سطر `link start` قبل أول ping، ومعه `origin` و`session`.
- إذا تكرر الوضع (رابط قبل الجلسة)، سطر «no CarLink session».

قل صراحة إذا ما انجرّب في السيارة.
