## المهمة: بعد الإقلاع يبدأ Android Auto على WIFI_DIRECT بدل خادم الهاتف، فتتأخر الصورة 90 ثانية

### المشكلة
على CS75 Plus 2023 (Android 9)، الاتصال الوحيد اللي يشتغل هو خادم الهاتف (head unit server، TCP 5277)، ويتصل في 3–5 ثواني. لكن البدء التلقائي بعد الإقلاع بدأ مرتين على WIFI_DIRECT، والصورة ما طلعت إلا بعد 90 ثانية من بدء العملية.
النسخة: v2.5.1-trial6 (10133).

### الدليل (carlink-full-log-20261216130935.txt)
```
16:06:46.219  CarLink: process started pid=3585 proc=main uptime=28s boot=325 age=810ms
16:07:00.438  CarLink: start ANDROID_AUTO WIRELESS known=true (requested by home) #s5
16:07:00.650  CarLink-SystemWifi: car hotspot config: unsupported Android 28
16:07:04.851  CarLink: ANDROID_AUTO starting on WIFI_DIRECT (attempt 1) #s5
16:07:26.558  CarLink: ANDROID_AUTO failed: PHONE_DID_NOT_ANSWER (the phone did not answer in 30 s: unlock it and check that its Bluetooth is on) #s5
16:07:38.321  CarLink: start ANDROID_AUTO WIRELESS known=true (requested by auto) #s6
16:07:39.750  CarLink: ANDROID_AUTO starting on WIFI_DIRECT (attempt 1) #s6
16:08:11.941  CarLink: ANDROID_AUTO: found the phone's head unit server on WIFI_DIRECT; connecting through it #s6
16:08:16.762  CarLink: ANDROID_AUTO connected via phone's head unit server in 7395 ms (Wi-Fi Direct selected; P2P not verified) #s6
```
- آخر اتصال ناجح قبل هذا الإقلاع كان `connected on HEADUNIT_SERVER in 5188 ms #s4` (13:27:46، سجل 20261216103148). فالمفروض `PathMemory.lastWorking` = HEADUNIT_SERVER.
- السجل ما فيه سطر `the head unit server did not answer in 15 s` ولا `missed 2 starts in a row`. يعني الخادم ما انشال من الذاكرة بسبب `headUnitServerMissed`.
- الخادم كان موجود ومتاح، لأن المحرك لقاه بنفسه بعد 32 ثانية داخل محاولة WIFI_DIRECT.

### الفرضية (من قراءة الكود، ولازم تتأكد)
`DeviceEnvironment.wirelessPaths` يحط الخادم أول بس إذا `WirelessPolicy.canProbeHeadUnitServer` = true، و`preflight(request, HEADUNIT_SERVER)` فاضي، و`lastWorking == HEADUNIT_SERVER`.
- مع AUTOMATIC، الشرط `canProbeHeadUnitServer` = `wifi.joinedNetworks > 0 || wifi.carHotspotOn == true`.
- على Android 9، قراءة نقطة الاتصال ما تشتغل («car hotspot config: unsupported Android 28»). و`CarHotspotTruth.decide` ما يعطي true إلا إذا فيه اتصال حي على CAR_HOTSPOT، وهذا ما يكون موجود عند الإقلاع.
- فإذا الشاشة ما كانت متصلة بأي شبكة Wi-Fi، الشرط يطلع false، ويرجع `candidates`. وهذي ما فيها HEADUNIT_SERVER، لأن `automatic()` ما يضيفه، فما يجي أول.

### الخطوة 1: تحقّق وأبلغني قبل أي تعديل
1. أكّد من الكود السبب الفعلي. أي شرط بالضبط منع الخادم يكون أول عند 16:07:04 و16:07:39؟ هل هو `canProbeHeadUnitServer`، أو `preflight(server)`، أو `lastWorking`، أو `nativeBlocked`؟
2. ما قيمة `CarHotspotStatus.isEnabled` على Android 28: null أو false؟ وما ناتج `CarHotspotTruth.decide` بدون اتصال حي؟
3. على أي شبكة لقى المحرك خادم الهاتف عند 16:08:11؟ نقطة اتصال السيارة، أو شبكة الهاتف، أو P2P؟ (`NetworkDiscovery` في `vendor/diauto`.)
4. ليش في سجل 20261216100908 (13:04:57) بدأ HEADUNIT_SERVER أول، وهنا لا؟ وش اللي اختلف في المدخلات؟
5. إذا السبب ما يطلع بشكل مؤكد من الكود، أضف **سطر سجل واحد فقط** عند اختيار المسارات، وبدون أي تغيير في السلوك:
   `CarLink: path choice engine=… lastWorking=… joinedNetworks=… carHotspotOn=… canProbeServer=… serverPreflight=[…] nativeBlocked=… paths=[…]`
   وابنِ نسخة تشخيص، ونوقف هنا لين يجي سجل السيارة.

### الخطوة 2: الإصلاح، بعد تأكيد السبب فقط
- الهدف: إذا آخر مسار نجح لهذا الهاتف هو HEADUNIT_SERVER، يبدأ البدء التلقائي فيه بعد الإقلاع، حتى لو قراءة نقطة الاتصال غير معروفة على Android 9.
- القراءة غير المعروفة (null أو unsupported) ما تنحسب «مطفية». بس `false` مؤكدة هي اللي تمنع.
- محاولة الخادم الأولى تبقى زي ما هي: 15 ثانية، وبعدها المسارات العادية، وعدّاد `headUnitServerMissed` يبقى على حاله.
- تعديل صغير ومستقل. لا تغيّر `automatic()` لكل الأجهزة، ولا ترتيب CarPlay.

### لا تكسر
- CarPlay وترتيب مساراته.
- الأجهزة اللي تقرأ نقطة الاتصال صح (Android 10 وفوق): السلوك نفسه.
- الهاتف اللي آخر مسار نجح له WIFI_DIRECT أو CAR_HOTSPOT: السلوك نفسه.
- إذا الخادم ما رد في 15 ثانية، يكمل على المسارات العادية زي اليوم.
- الاختيار اليدوي لمسار معيّن يبقى محترم.

### اختبارات الوحدة
1. Android 9، القراءة null، ومافيه شبكة مربوطة، و`lastWorking`=HEADUNIT_SERVER: المسارات تبدأ بـHEADUNIT_SERVER.
2. القراءة `false` مؤكدة، ونفس الباقي: السلوك الحالي.
3. `lastWorking`=WIFI_DIRECT: السلوك الحالي.
4. CarPlay: بدون تغيير.
5. فشل الخادم أول مرة، ثم المسار التالي: العدّاد يزيد مرة وحدة بس.

### معيار القبول (في السيارة)
- إطفاء وتشغيل كامل بدون تدخل: أول سطر `starting on` يكون `HEADUNIT_SERVER`، والصورة تطلع خلال 20 ثانية من `Home shown`.
- قل صراحة إذا ما انجرّب في السيارة.
