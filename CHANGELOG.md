# Changelog

CarLink's releases, newest first. Versions follow `major.minor.patch`; each one is a release on
[GitHub](https://github.com/0nezar0/carlink-releases/releases) with its APK. The text under each version
is what the in-app update popup shows.

## [Unreleased]

بناء 10216 من 2.5.4 (تجريبي، مبني على 10215).

- **رجوع الصوت بعد الراديو:** إذا رحت للراديو أو مشغّل السيارة وسط الجلسة، وبعدها شغّلت الموسيقى من الجوال، يرجع الصوت للجوال وترجع أزرار المقود تتحكم فيه. قبل كان الصوت والأزرار يبقون عند السيارة (سجل السيارة 2026-12-27).
- **تصغير واجهة AI Box (تجريبي):** لما تختار دقة 1440p من إعدادات AI Box، تنطلب فعلًا حتى على شاشة أصغر، فتطلع الواجهة أصغر. تحتاج شاشة تفك H.265، وإذا ما تدعمه تبقى على 1080p. الاتصال المباشر ما يتغير.
- **أسماء أحجام AI Box:** تطلع معها النسبة، عشان يوضح أن «صغير» هو 100%، نفس حجم المباشر.
- **السجل:** يكتب متى الجوال وقّف الأغنية أو غيّرها (بدون اسمها)، عشان نعرف سبب التوقف بعد «التالي».
- لم يُجرّب على السيارة بعد.

بناء 10215 من 2.5.4 (تجريبي، مبني على 10214).

- **إعدادات CarPlay خاصة بـAI Box:** في إعدادات القطع، قسم AI Box: حجم CarPlay، وصوت المكالمات، ومستوى الميكروفون. كل واحد يبقى مثل المباشر لين تختار له قيمة للقطعة، والمباشر وAutoKit ما يتغيرون.
- **لوحة AI Box العائمة في CarPlay:** نفس لوحة القطعة في أندرويد أوتو: الليلي والنهاري (يتطبق على طول)، والحجم مع «طبّق الآن»، والتعتيم، والرئيسية، وقطع الاتصال.
- لم يُجرّب على السيارة بعد.

بناء 10214 من 2.5.4 (تجريبي، مبني على 10213).

- **سؤال «هل هذا AI Box؟»:** «نعم، AI Box» صار يعيد اتصال أندرويد أوتو مرة وحدة عشان تتطبق إعدادات القطعة على طول. قبل كان الطلب يُتجاهل لأن الجلسة شغالة.
- **التعرف على القطعة:** اختيارك للقطعة صار مربوط بالجلسة نفسها، فما ينتقل لجوال ينشبك بعدها، وما ينحفظ إلا جهاز بمعرّف القطعة. والقطعة تنعرف بنفس البصمة قبل وبعد ما تبدّل وضعها على USB إذا بقي رقمها التسلسلي واسمها نفسهم. الأجهزة المحفوظة من 10213 يُسأل عنها مرة ثانية.
- **إعدادات المباشر:** بعد جلسة القطعة، الإعدادات المتقدمة تعرض قيم المباشر وتحفظ تعديلك عليها، بدل ما ترجع القيم القديمة. وحجم AutoKit التلقائي ما عاد ياخذ حجم AI Box.
- **لوحة عائمة خاصة بـAI Box:** وقت أندرويد أوتو عبر القطعة، الزر العائم يفتح لوحة القطعة مثل AutoKit: الليلي والنهاري (يتطبق على طول)، والحجم مع «طبّق الآن»، والتعتيم، والرئيسية، وقطع الاتصال. كلها للقطعة، وما تغيّر إعدادات المباشر، ما عدا التعتيم فهو للشاشة كلها. ولها زر تشغيل خاص في إعدادات القطع، قسم AI Box.
- لم يُجرّب على السيارة بعد.

بناء 10213 من 2.5.4 (تجريبي، مبني على 10212).

- **حجم الأيقونات في AI Box:** شيلنا تجربة الكثافة الثابتة (160 ثم 120 DPI) اللي كانت تنرسل للقطعة لما تنشغل من زر القطعة في الرئيسية.
- **إعدادات خاصة بقطعة AI Box في وضع أندرويد:** في إعدادات القطع، قسم AI Box، صارت للقطعة إعدادات Android Auto خاصة فيها ومنفصلة عن الاتصال المباشر: حجم الواجهة (صغير، متوسط، كبير، كبير جداً، ومخصص من 50% إلى 300%، والافتراضي مخصص 75%)، والدقة (الافتراضي مثل المباشر)، ومستوى الوسائط ومستوى التنقل، ومستوى الميكروفون ومصدره، وإلغاء الصدى وكتم الضوضاء والتضخيم التلقائي للميكروفون. تغيير إعداد القطعة ما يغيّر إعداد المباشر، والعكس. تنطبق عند تشغيل القطعة من زر القطعة في الرئيسية، أو عند الاتصال التلقائي بعد تأكيد الجهاز مرة واحدة (عند أول اتصال تلقائي لجهاز USB بمعرّف Google 18d1 غير محفوظ يظهر سؤال على الشاشة: «نعم، AI Box» يحفظه كقطعة و«لا، جوال» يحفظه كجوال ويبقى مباشر وما يسأل عنه مرة ثانية، وتجاهله يبقيه مباشر لهذه الجلسة ويسأل المرة الجاية، وفي قسم AI Box زر لنسيان الأجهزة المحفوظة) (يحفظ التطبيق بصمة SHA-256 محلية غير خام من معرّف USB والرقم التسلسلي واسم المصنّع والمنتج بدون تخزين الرقم التسلسلي نفسه). أي جهاز غير معروف أو بدون رقم تسلسلي مقروء يبقى على إعدادات المباشر لحماية جوالات Pixel، ومع كل جلسة USB يُسجَّل سطر box identity ومعلومات المصنّع والمنتج ورقم تسلسلي مخفي (آخر 4 خانات كحد أقصى) لتأكيد معرّف شركة القطعة من سجل السيارة. وتغيير الحجم يحتاج إعادة اتصال، مثل المباشر. لم تُجرّب على السيارة بعد.
- **سجل الكثافة:** سطر `CarLink: display density` لكل جلسة Android Auto صار يقول إذا استُخدمت إعدادات القطعة أو إعدادات المباشر (`settings=box` أو `settings=direct`)، ومعه إعداد الحجم والكثافة اللي انرسلت.
- **الصوت مع كاميرا الريوس والراديو:** CarLink ما عاد ياخذ الصوت وقت كاميرا الريوس أو الراديو، وينتظر لين يشغّل السائق الموسيقى من الجوال. وفي أندرويد أوتو، الرجوع لصوت بلوتوث السيارة صار يتبع نفس القاعدة، فإذا كان الراديو شغّال ما يرجع له وينتظر موسيقى الجوال.
- **التشغيل بعد مساعد Google:** صار خيار في الإعدادات > الصوت، ومقفول افتراضياً.
- **أزرار الدركسون:** توصل لأندرويد أوتو حتى لو كان «توجيه أزرار الوسائط» على «أبداً».

بناء 10212 من 2.5.4 (اختبار خاص لقيمة 120 DPI).

- سجل 10211 في السيارة أثبت أن القيمة الأصلية 160 DPI، وأن تثبيتها على 160 لم يغير حجم الأيقونات. اختبار قيمة 120 للقطعة AI Box عند اختيارها يدويًا على CS75 Plus، مع إبقاء المباشر وAutoKit وCarPlay دون تغيير. لم تُجرّب قيمة 120 على السيارة بعد.

بناء 10211 من 2.5.4 (تجربة خاصة مبنية على 10209 المعتمدة).

- اختبار كثافة عرض Android Auto للقطعة AI Box بقيمة 160 DPI عند اختيار اتصال القطعة يدويًا على CS75 Plus. لا تغيير في الاتصال المباشر أو AutoKit أو CarPlay. لم يُجرّب على السيارة بعد.

بناء 10209 من 2.5.3 (تجريبي، مبني مباشرة من 10208).

- **عودة USB أثناء بدء Android Auto:** تمديد مهلة غياب جهاز USB من 3.5 إلى 20 ثانية قبل ظهور أول صورة، حسب سجل 10208 الذي أظهر عودة القطعة بعد 5–6 ثوانٍ. بعد ظهور الصورة تبقى مهلة الفصل 1.2 ثانية، وCarPlay والاتصال اللاسلكي والصوت بدون تغيير. اجتاز الإصلاح الاختبار #148، ولم يُجرّب على السيارة بعد.

- **أولوية الاتصال التلقائي:** USB أولًا، ثم نقطة السيارة، ثم الشبكة المشتركة الجاهزة، ثم Wi-Fi Direct. خادم الهاتف يبقى متاحًا داخل مسارات Android Auto ومعه مسار TCP الاحتياطي.
- **منع مزاحمة القطعة:** فحص أجهزة USB المعروفة قبل أي بدء لاسلكي تلقائي لكلا المحركين، وحجز مؤقت حتى يثبت غياب الجهاز لمدة 20 ثانية عند إعادة التعرف عليه. اختيار مسار يدوي يبقى كما هو. لا تغيير في محرك الصوت أو الصورة أو توقيع APK.
- **AutoKit:** إذا بدأت جلسة لاسلكية تلقائية قبل ظهور القطعة، تنتظر القطعة انتهاء إيقاف المحرك السابق قبل الفتح. لم يُجرّب على السيارة.

- **تنظيف الكود:** حذف الاستيرادات والثابت غير المستخدم والأسطر الفارغة الزائدة، بدون تغيير سلوك التطبيق (eaf06c9a).

**السجل الكامل**
- **سرعة صورة قطعة AutoKit صارت في السجل:** كل 5 ثواني وقت الجلسة سطر فيه كم صورة وصلت من القطعة، وكم انعرضت، وكم انرمت، وكم انتظرت صورة كاملة، وكم وصلت والشاشة مخفية. وملخص أول السجل يكتب متوسط الصور في الثانية لكل جلسة. عدّادات بس: الاتصال والصورة ما تغيّروا.
- **سرعة صورة AI Box في Android Auto صارت في الملخص:** ملخص أول السجل يكتب لآخر جلسة Android Auto عن طريق القطعة متوسط الصور المعروضة في الثانية، والواصلة، والمرمية، من أسطر محرك Android Auto نفسه. قراءة بس: الاتصال والصورة ما تغيّروا.
- **جلسات القطعة صارت مثل الاتصال المباشر:** ملخص أول السجل يكتب آخر جلسة Android Auto وآخر جلسة CarPlay عن طريق القطعة، كل وحدة لحالها، وفيها نوع الاتصال، والصورة، ومفكّك الصورة، ووقت أول صورة، وكيف انتهت.
- **عدد جلسات القطعة صار صحيح:** كان الملخص يقرأ آخر 400 سطر بس، فيقول جلستين واليوم فيه ثلاثين.
- **قطعة AI Box صارت في الملخص بعد:** عدد جلساتها، وآخر جلسة Android Auto وآخر جلسة CarPlay كل وحدة لحالها، مثل قطعة AutoKit.

**تحسينات منقولة من CarLink 1.1.0 للمطوّر F-e-n-y-x**

شكراً للمطوّر F-e-n-y-x على هذي التعديلات. المصدر: https://github.com/F-e-n-y-x/CarLink

- **حفظ الموقع أخف على ذاكرة الشاشة:** كان Android Auto يحفظ موقع السيارة مع كل تغيّر، يعني كل ثانية تقريباً وأنت تمشي. الحين يحفظه أول مرة، وبعدها كل 10 دقائق أو 10 كيلو. الموقع اللي يوصل للجوال ما تغيّر (من CarLink للمطوّر F-e-n-y-x).
- **أمان أكثر:** التطبيقات الثانية على الشاشة ما عادت تقدر ترسل ضغطات أزرار لشاشة Android Auto مباشرة. أزرار الدركسون تدخل من طريق ثاني ما تغيّر (من CarLink للمطوّر F-e-n-y-x).
- **خصوصية السجل من المصدر:** الموقع، وأسماء الشوارع، والمتصلين، والأغاني، واسم الآيفون ما عادت تنكتب في السجل أصلاً، بدل ما تنخفي وقت التصدير بس. النجوم والباركود مثل ما هي، وخطوات الاتصال والأخطاء باقية في السجل (من CarLink للمطوّر F-e-n-y-x).
- **أيقونات شاشة BYD الأمامية:** تبدّلت صور أسهم الملاحة بصور برخصة Apache 2.0، بدل الصور القديمة اللي رخصتها غير تجارية. نفس الأسماء والمقاس، وما تأثر على شانجان. ما انجرّبت على سيارة BYD (من CarLink للمطوّر F-e-n-y-x).

**للتجربة**
1. شغّل Android Auto عن طريق القطعة، وبعدها CarPlay.
2. صدّر السجل الكامل، وشوف قسم «Last session facts» في أوله.
3. جرّب أزرار الدركسون في Android Auto: التالي، والسابق، والمساعد الصوتي.
4. شغّل الملاحة في Android Auto، وتأكد إن الموقع يتحرك معك عادي.

الاتصال والصورة ما تغيّروا. هذي التغييرات ما انجرّبت في السيارة للحين.

## [2.5.3] - 2026-12-24 (test)

نسخة تجريبية للاختبار على CS75 Plus 2023 (رقم البناء 10195).

**الجديد**
- **زر «الرئيسية» في نافذة الزر العائم للقطعة:** جنب «قطع الاتصال»، يرجعك لشاشة CarLink Box والقطعة تبقى متصلة.
- **«طبّق الآن»** صار يقول إن القطعة ترجع خلال 30 ثانية تقريباً.
- **الاسم داخل التطبيق:** النصوص اللي كانت تقول CarLink صارت تقول CarLink Box، مثل «فتح CarLink Box». الاسم اللي يشوفه الجوال يبقى CarLink.

**إصلاحات**
- **عند تشغيل السيارة ما تتغطّى شاشة القطعة:** كانت الشاشة الرئيسية تنفتح فوق صورة القطعة بعد ثواني من تشغيل السيارة، أو لما يتصل بلوتوث الجوال، وتضطر تدخل للقطعة بنفسك. الحين تبقى الرئيسية خلف القطعة.
- **السجل الكامل:** صار يحفظ آخر 8000 سطر من أحداث التطبيق بدل 400، فجلسات القطعة من بداية اليوم ما تنقطع من السجل.
- **إعدادات القطعة:** انحذف خيار «اسم شبكة القطعة» لأنه ما كان له فايدة.
- **ملف التحديث:** صار اسمه CarLinkBox-CS75Plus2023-vX.Y.Z.apk، والتطبيق يقبل الاسم القديم بعد، فالتحديثات توصل بالاسمين.

**للتجربة**
1. شغّل السيارة والقطعة موصولة، وتأكد إن صورة القطعة تبقى قدامك وما تطلع الرئيسية فوقها.
2. جرّب زر «الرئيسية» في النافذة، وارجع للقطعة.
3. آخر اليوم صدّر السجل الكامل وأرسله، وفيه جلسات الآيفون كلها.

هذي التغييرات ما انجرّبت في السيارة للحين.

## [2.5.2] - 2026-12-23 (test)

نسخة تجريبية للاختبار على CS75 Plus 2023 (رقم البناء 10192). التطبيق صار اسمه **CarLink Box**، وفيه دعم قطع CarPlay و Android Auto اللاسلكية.

**الجديد**
- **الاسم والأيقونة:** CarLink Box بأيقونة جديدة. مجلد التحديثات والسجلات صار «CarLink Box». والاسم اللي يشوفه الجوال يبقى CarLink.
- **دعم القطع:** تبويب جديد في الإعدادات لقطعة AutoKit وقطعة AI Box: التشغيل، والصورة، وصوت المكالمات، واسم شبكة القطعة، وإصدار برنامجها.
- **زر عائم للقطعة:** فيه الوضع الليلي والنهاري، والحجم، والتعتيم، وقطع الاتصال.
- **«طبّق الآن» للحجم:** تغيّر حجم واجهة CarPlay أو Android Auto عبر القطعة، وتضغط «طبّق الآن»، فتعيد القطعة التشغيل وترجع خلال 15 ثانية تقريباً بالحجم الجديد، بدون ما تطفي الشاشة.
- **الحجم التلقائي:** حجم الواجهة عبر القطعة يتبع حجم CarPlay و Android Auto المباشر.

**إصلاحات صورة CarPlay عبر القطعة**
- ما تعلّق الصورة لما ترجع تفتح القطعة بعد قطع الاتصال.
- الصورة ترجع على صورة كاملة بس، وفك الصورة يتجهّز بنفس إعدادات CarPlay المباشر، ويتنظّف مع كل صورة كاملة، فالتكسّر يختفي بنفسه خلال ثواني.

**للتجربة**
1. شغّل CarPlay عن طريق القطعة، ولاحظ إذا طلع تكسّر وكم يبقى.
2. غيّر الحجم من الزر العائم واضغط «طبّق الآن»، وتأكد إن القطعة ترجع والواجهة تنفتح لحالها.
3. صدّر السجل الكامل وأرسله.

بعض هذي التغييرات ما انجرّبت في السيارة للحين.

## [CS75 Plus 2023 v2.0.5] - 2026-12-08 (test)

Test build from `main` (merge of `trial/2.0.4-bt-direct`), versionCode 10098. Everything from v2.0.4 stays; v2.0.4 itself was only a local test build and was never published, so its changes (quieter status-bar hiding, the update re-check before install, the version-code guard in GitHub Actions) arrive with this release. All of the changes below were tried in the car on the CS75 Plus.

- Settings › Sound plays: the default is Through CarLink again, as before v1.6.5. Under that option the text now says that if the steering-wheel buttons do not work, you press the Bluetooth button on the steering wheel. A choice already saved in Settings, and the value an earlier version stored for you, are kept: only installs that never stored a value start on Through CarLink. The one-shot migration that switched everybody to Bluetooth no longer changes anything. The CS75 Plus notice in Settings › Car brand no longer says that sound defaults to Bluetooth.
- Android Auto: going back to CarLink's Home during a session no longer leaves the video decoder writing to a closed screen. The decoder is also detached from that screen in the same step, so a late frame cannot rebuild it after it has been stopped.
- Navigation bar: a touch on the closed edge strip that is not an open swipe is replayed along the path your finger took (with its intermediate points, and a rest before a drag), instead of a straight line, so a drag inside CarPlay or Android Auto behaves like a drag. During projection the closed strip is shorter (70% of the screen height, centred). On Android 7.1 the replay sends a plain swipe instead of the two-part stroke that needs Android 8.
- Bluetooth: CarLink now checks which Bluetooth profiles (A2DP, HFP, AVRCP) this screen supports before asking for them, and no longer requests a profile the screen does not have. Late answers are ignored, and a replaced connection to the Bluetooth service is closed. The log has new lines with the state of each profile and whether the session has them (BtDiag), for finding Bluetooth problems.
- Wi-Fi Direct: when the screen does not support it, the option is hidden from the connection choices, and choosing it elsewhere explains that this screen has no Wi-Fi Direct. A Wi-Fi Direct connection is no longer counted as working when the answer came from the phone's head unit server instead.
- Other changes since v2.0.3 that are already in v2.0.4: hiding the car's status bar sends far fewer commands; a downloaded update is checked again before it is installed.

## [CS75 Plus 2023 v2.0.4] - 2026-12-06 (test)

Test build from `trial/2.0.4` (based on `trial/2.0.2`), versionCode 10097. Everything from v2.0.3 stays.

- Hiding the car's status bar is much quieter. Before, CarLink sent the hide command twice every half second without stopping (about 14,400 times an hour) and wrote a log line each time. Now it sends hide when the app in front changes, again after 0.3, 1 and 2 seconds, and then only every 5 seconds as a safety net. When the car puts the bar back while the same app stays in front, CarLink notices the bar's window and hides it again at once.
- The log only says when the bar is hidden or shown, when the car puts it back, and, when it is shown again, how many repeats were sent while it was hidden. The hide settings are kept in memory instead of being read again each time.
- A downloaded update stays in Downloads/CarLink, and is checked again (checksum and signer) right before it is installed, in case the file was changed after the first check. If it no longer matches, the install is cancelled, the file is deleted, and you can check for the update again.
- GitHub Actions now stops a release build when the internal version number was not raised above the latest published release, so an update cannot go out with the same number as the one already on the screen.
- To check in the car: the bar should stay hidden in CarPlay and Android Auto. If it comes back and stays for up to 5 seconds, send the log: the lines "FceSystemUI bar window visible/gone" show whether CarLink can see the bar. After a CarPlay or Android Auto session, a waiting update should still install, and the file should stay in Downloads.

## [CS75 Plus 2023 v2.0.3] - 2026-12-05 (test)

Test build from `trial/2.0.2`, versionCode 10096. Everything from v2.0.2 stays.

- Android Auto through the phone's head unit server: when the server takes the connection and then stays silent, CarLink starts again by itself, up to two times, before it shows the "head unit server is stuck" screen. Before, it gave up on the first silence, and the driver had to press Retry two or three times. Self Mode still shows the screen at once. This is a connection change and still needs a test on the CS75 Plus.

## [CS75 Plus 2023 v2.0.2] - 2026-12-05 (test)

Test build from `trial/2.0.2`, versionCode 10095. Everything from v2.0.1 stays.

- A USB reset that fails half-way no longer leaves its USB library resources behind, and two silent start-up failures are now written to the log.
- Android Auto answers the phone's keep-alive check correctly, and sends one receipt per video or audio message instead of sometimes two.
- Android Auto closes the link to the phone properly again after you leave it and come back (this fix was lost when the 1.0.18 connection code was restored).
- On Changan/Oshan units with the ChinaTSP voice assistant (Coagent firmware), the steering-wheel Previous, Next and voice keys work in Android Auto, and CarPlay and Android Auto follow the headlights for day and night. Units with a SETTING_SCREEN_ILL headlight setting follow it too. Other cars are unchanged.
- CarPlay: a wireless session that is hidden behind another screen but still receives sound or picture is no longer dropped by the handoff timeout.
- CarPlay music: a music track the car takes no sound from is noticed and rebuilt, and a track the car refused to start plays again when the sound comes back to it.
- CarPlay by cable: a restart waits up to 20 s for the previous connection to clean up and then offers Retry instead of waiting forever, and the USB link's data runs at audio priority.
- CarPlay calls played as media are kept out of the music checks, so the other side does not hear an echo.

These are connection changes and still need a test on the CS75 Plus: Android Auto (leave it and come back several times) and CarPlay (music and a call).

## [CS75 Plus 2023 v2.0.1] - 2026-12-04 (test)

Test build from `trial/2.0.1-r2`, versionCode 10094. Everything from v2.0.0 stays.

- Android Auto connection choices: **Head unit server** and **Native Android Auto** are no longer separate choices. A saved Head unit server choice becomes Automatic and a saved Native Android Auto choice becomes Car hotspot, including in restored backups.
- Every wireless Android Auto connection now also looks for the phone's head unit server (Android Auto developer settings, "Start head unit server") and uses it when it answers. This now includes the former Native Android Auto choice.
- When this screen's Bluetooth cannot be used, or the chosen wireless route cannot start, Android Auto connects through the head unit server alone. This needs a Wi-Fi network both are on, or the car hotspot. The car hotspot counts even when Wi-Fi is off.
- The phone's address typed in the settings is now tried on every wireless route, but only when it is on this screen's local network.
- If the phone's head unit server was found but never answered, CarLink says to stop and start it on the phone, instead of "the phone did not answer".
- Extra features: with no car brand selected, the tab now shows the accessibility settings shortcut that the car status-bar controls need. On the Changan CS75 Plus these controls stay in the Changan settings.

These are connection changes and still need a test on the CS75 Plus.

## [CS75 Plus 2023 v2.0.0] - 2026-12-03

Stable release from `release/2.0.0`, versionCode 10092. It contains everything from v1.7.36, the test builds since v1.6.5, and the change below. The release notes for users are in `docs/releases/v2.0.0.md`.

- Changan CS75 Plus 2023 display: CarPlay width and Android Auto pixel density are now Automatic by default, calculated for the screen. They were 400 mm and 200 dpi. Drivers who still have those former defaults move to Automatic once. Any other value is kept, and the manual options stay in the advanced display settings.

## [CS75 Plus 2023 v1.7.36] - 2026-12-03 (test)

Test build from `trial/1.7.35`, versionCode 10090. Everything from v1.7.35 stays.

- Languages: Settings › Show advanced settings is now translated in every supported language (Arabic, German, Spanish, French, Hungarian, Italian, Malay, Portuguese, Turkish and Simplified Chinese). It used to show English in all of them. This covers the titles, descriptions and choices, including the audio-stream and size options.
- No change to connections, Bluetooth, audio routing or signing.

## [CS75 Plus 2023 v1.7.35] - 2026-12-02 (test)

Test build from v1.7.34, versionCode 10089. GitHub Actions builds the signed test APK from `trial/1.7.35`.

- Android Auto over a wireless method (Automatic, Car hotspot, Same Wi-Fi, Wi-Fi Direct, Native): CarLink no longer takes the phone's existing Bluetooth links to wake it. It opens a Bluetooth wake only when the phone has neither a hands-free link nor another Bluetooth link to this screen. If the Bluetooth state cannot be read, CarLink does not wake the phone. If the phone connects during the first wake attempt, the second attempt is skipped. When the head unit server probe is on, CarLink first gives the head unit server and the phone's own Android Auto connection up to 6 seconds. The Head unit server method and USB are unchanged.
- Navigation bar Back while Android Auto is still connecting: if the phone cannot receive Back yet, the bar uses Android's own Back instead of doing nothing.
- Bluetooth music controls: Android Auto keeps its own media controls, as before. A trial that let the car's Bluetooth player handle the previous and next track buttons was taken out again.

## [CS75 Plus 2023 v1.7.34] - 2026-12-02 (test)

Test build from v1.7.33, versionCode 10088.

- Android Auto call audio: after the first Bluetooth wake, the screen's own hands-free connection is now restored even when it was not connected before the wake or its state could not be read. Calls go through the car again on the first connection. The restore stops as soon as the phone is connected.
- When another phone already holds the car's hands-free connection, CarLink waits instead of taking it.

## [CS75 Plus 2023 v1.7.33] - 2026-12-02 (test)

Test build from v1.7.32, versionCode 10087. Code cleanup only, with no change in behaviour.

## [CS75 Plus 2023 v1.7.32] - 2026-12-02 (test)

Test build of the v1.7.27 Bluetooth fix (first built as v1.7.27, versionCode 10085), versionCode 10086. Versions 1.7.28 to 1.7.31 were not released.

- Android Auto call audio: after a Bluetooth wake, CarLink gives the phone's hands-free call link back to the car's own Bluetooth, also during a session that is already running.
- The optional failure-based wake protection from v1.7.23 to v1.7.26 is removed. The 2, 6 and 15 second restore attempts stay.

## [CS75 Plus 2023 v1.7.27] - 2026-12-01 (test)

Test build from the published v1.7.26 source, versionCode 10080.

- Navigation bar, available for every car profile: choose right, left, or both swipe edges (both by default). A standard per-car switch hides the bar in both CarPlay and Android Auto by default; the user can turn it off to show the bar while testing.
- Android Auto: the navigation-bar Back button sends a Back down/up pair through the same `CommManager.sendKey` path as the learned physical Back mapping. The learned hardware/system Back rule remains unchanged; CarPlay and Back outside Android Auto retain their existing behavior.
- Keep the 6 dp inactive-edge capture area and pass-through gesture handling.
- No changes to HFP, media audio, connection engines, IPv4 policy, or signing configuration.

## [CS75 Plus 2023 v1.7.26] - 2026-11-30 (test)

Test build from the latest successful `trial/1.7.25` line, versionCode 10079. Retains the Native Android Auto connection option introduced in v1.7.25.

- Navigation bar: choose the left, right, or both swipe edges; both remains the default. The inactive edge no longer captures touches, and the gesture strip is reduced from 8 dp to 6 dp.
- Android Auto: Back from the navigation bar and system Back during active projection send Back to the phone through the existing learned-key path. Outside projection, Back keeps its existing exit behavior.
- Bluetooth HFP: preserve the approved 2/6/15-second restore attempts; skip restoration during handshake, connection handoff, calls, or Bluetooth poke. Unreadable state is not a confirmed failure. Optional protection requires three confirmed failures and expires after 24 hours; manual connect and existing escalation remain available.
- No change to CarPlay, media audio, connection engines, IPv4 policy, or signing configuration.

## [CS75 Plus 2023 v1.7.25] - 2026-11-30 (test)

Test build from the latest successful `trial/1.7.24` line, versionCode 10078.

- Android Auto: add a sixth, independent Native connection choice. It uses DiAuto's native Bluetooth handshake over the car's own hotspot, without Wi-Fi Direct or the phone's optional head unit server (TCP 5277). The hotspot path is experimental and must be tested on the CS75 Plus.
- CarPlay and the existing five connection methods keep their current behavior.

## [CS75 Plus 2023 v1.7.24] - 2026-11-30 (test)

Test build from `trial/1.7.23`, versionCode 10077. Builds on v1.7.23.

- DiPlay: remove the deprecated `targetSdk = 37` declaration from the `:shared` library. The app modules keep their own target SDK 37; no runtime behavior is intended to change.

## [CS75 Plus 2023 v1.7.23] - 2026-11-30 (test)

Test build from the latest successful `trial/1.7.22` line, versionCode 10076.

- Navigation bar: select left, right, or both swipe edges; both remains the default. The hidden swipe strip is reduced from 8 dp to 6 dp, and the unused edge has no touch-capture overlay.
- Android Auto: Back from the navigation bar and system Back during an active projection send Back to the phone, using the same key event path as a learned physical Back key. Back outside Android Auto is unchanged.
- Bluetooth HFP: keep the approved 2/6/15-second restore attempts. Optional wake protection is off by default, ignores unreadable results, requires three confirmed failures after an actual reconnect request, and expires after 24 hours. Manual Connect and the existing escalation rules remain available.
- No change to CarPlay, IPv4 policy, Bluetooth media routing, signing, or the connection engines.

## [CS75 Plus 2023 v1.7.22] - 2026-11-30 (test)

Test build from `trial/1.7.22`, versionCode 10075. Based on v1.7.21.

- Bluetooth phone detection no longer guesses Android from ambiguous hands-free or generic SDP records. Android Auto and iPhone names and their specific service identifiers remain supported; ambiguous devices stay unclassified until the driver selects a type.
- No change to Bluetooth music routing.


## [CS75 Plus 2023 v1.7.20] - 2026-11-30 (test)

Test build from `trial/1.7.20`, versionCode 10073. Based on v1.7.19; intended to check Android Auto over the car hotspot after a `PHONE_DID_NOT_ANSWER` report (`bt=NONE`).

- Restore the v1.7.16 Bluetooth hands-free recovery after a successful Android Auto wake poke, and avoid leaving a lost wireless listener dormant when wireless starts again.
- Re-arm the network discovery listener when the wireless engine is already marked active but its listener is no longer accepting.
- On Automatic, Car hotspot, Same Wi-Fi, and Wi-Fi Direct, also try the phone's Android Auto head unit server when both devices share a network; if it is not found, continue with the selected wireless connection. Keep an in-flight server handover alive during a same-route Bluetooth re-arm.
- Extra features: expose the vehicle notification-bar hide controls for other selected car profiles, with an app picker and accessibility status. On non-Changan head units, the vehicle must support the same system-bar command.

This is a diagnostic test build; the reported phone-no-response case still needs a real connection attempt on the CS75 Plus.

## [CS75 Plus 2023 v1.7.18] - 2026-11-29 (test)

Test build from branch `trial/1.7.18`, versionCode 10071. It installs over v1.7.17 (10070) and earlier builds, and keeps your settings.

- Android Auto: if the Native AA Bluetooth listener was closed after a handoff or lost by the car's Bluetooth stack, starting wireless again now re-arms the listener instead of silently keeping the manager that can no longer accept a phone. An active or connecting session is left alone, and a listener just armed moments earlier is not restarted.
- CarPlay over the car's hotspot remains on the v1.6.5 IPv4-only path. IPv6 is not advertised or bound on that hotspot, preventing the CS75 Plus from stalling after the phone joins.

## [CS75 Plus 2023 v1.7.16] - 2026-11-29 (test)

Test build from branch `trial/1.7.16`, versionCode 10069. It installs over v1.7.15 (10068) and earlier builds, and keeps your settings. It includes the v1.7.15 fixes, including Android Auto head unit server recovery and the full-log QR.

- Navigation bar (Changan CS75 Plus): the CarLink icon opens CarLink's launcher (Home) again, as it did before v1.7.15 (`getLaunchIntentForPackage`). It no longer opens CarLink's Settings. The button next to it still opens Android's own settings. Its TalkBack label is the app name again.

## [CS75 Plus 2023 v1.7.15] - 2026-11-29 (test)

Test build from branch `trial/1.7.15` (started from `fix/aa-probe-abort` on top of v1.7.14), versionCode 10068. It installs over v1.7.14 (10067) and every earlier build, and keeps your settings. Everything from v1.7.14 stays (the settings button only where the screen has Android Auto of its own, the car-side listener re-arm, the fast stop on a stuck head unit server, QR for the full log).

- Navigation bar (Changan CS75 Plus): the CarLink icon in the bar now opens CarLink's Settings, the same screen as the car tile in CarPlay and Android Auto, and Back from it returns to a running projection. It used to open CarLink's Home screen. The button next to it still opens Android's own settings. Its label (for TalkBack) now reads "CarLink settings", translated in every language.
- Android Auto, head unit server on a car whose Bluetooth drops the Android Auto listener at once: a start no longer re-initialises the wireless engine three times in half a second. Each of those re-initialisations cancelled the sweep for the phone's head unit server after it had already connected, leaving the server holding a connection nobody followed through, and the next attempt then failed with "the head unit server took the connection and never answered". A start now reuses what the engine armed a moment earlier, and a sweep in flight is left to finish.

## [CS75 Plus 2023 v1.7.14] - 2026-11-28 (test)

Test build from branch `trial/1.7.14` (started from `fix/aa-server-recovery`, `d77e8a75`, on top of v1.7.13), versionCode 10067. It installs over v1.7.13 (10066) and every earlier build, and keeps your settings. Everything from v1.7.13 stays (the stuck head unit server fails at once on every wireless path, QR for the full log, and the mid-session drop wording).

- Android Auto, a stuck or stopped head unit server: the “Open Android Auto settings” button is shown only when this head unit has Google’s Android Auto (installed and able to run a car session). On a screen without it, such as the CS75 Plus, the button is hidden — it only opened the car’s Android Auto app, which is not there. The steps now say to Stop and Start the head unit server on the phone, and Try again stays.
- The same rule already applied to “Run Android Auto on this screen” on Home and to the matching switch in Settings; those were left unchanged.
- Android Auto: after a drop, the car now rebuilds its own wireless listener (port 5288) if that listener has died, and reopens Bluetooth listeners that the car’s stack dropped, with the same cooldown DiAuto already uses. A start that found the engine already armed used to skip that repair. If the phone’s head unit server is the one that is stuck, the message is unchanged (only the phone can fix it), and the car waits longer before probing it again instead of retrying every 2 seconds.

## [CS75 Plus 2023 v1.7.13] - 2026-11-28 (test)

Test build from branch `trial/1.7.13` (started from `fix/aa-no-native`, `a2dc3961`, on top of v1.7.12), versionCode 10066. It installs over v1.7.12 (10065) and every earlier build, and keeps your settings. Everything from v1.7.12 stays (the Head unit server method already stopped at once when the phone's server was stuck, QR for the full log, and the mid-session drop wording).

- Android Auto, Automatic / Wi-Fi Direct / car hotspot / Same Wi-Fi: when the phone's head unit server takes the connection and never answers, CarLink now stops at once and says to Stop and Start it, just as it already does on the Head unit server method. v1.7.12 only did this on that method; on the other wireless methods a start through the server was retried as "the connection dropped" for 40-60 s. This head unit has no built-in Android Auto — CarLink is the only one, and that connection is the session.

## [CS75 Plus 2023 v1.7.12] - 2026-11-28 (test)

Test build from branch `trial/1.7.12` (started from `fix/aa-engine-restart`, `cf4a15c4`, on top of v1.7.11), versionCode 10065. It installs over v1.7.11 (10064) and every earlier build, and keeps your settings. Everything from v1.7.11 stays (QR for the full log) and v1.7.10 (Android Auto session cleanup so the phone's head unit server stays usable after exit).

- Android Auto, Head unit server: when the phone's head unit server takes the connection and never answers (it is still held by an earlier connection), CarLink now stops at once and says to Stop and Start it in Android Auto's developer settings, instead of retrying "the connection dropped" for 40-60 s. This also applies in Self mode.
- Diagnostics: a wireless Android Auto session that drops after the picture came now says "the connection to the phone dropped during the session" with the engine's last error, instead of "the engine restarted" (the engine process had not restarted).
- Languages: German, French, Hungarian, Malay and Portuguese now have all the DiPlay settings texts that were still in English (42 strings each: cluster player and background, car brand badge, call voice level, long-press seek, screen-shape fit and others), and Malay uses one form, "(uji kaji)", for experimental titles. The translation tests cover these languages and nothing is ignored any more.
- Diagnostics: if Android Auto's engine process really is killed and starts again under a session, the log says so ("engine process restarted under the session", with the process ids). The next car log should tell a process restart from a dropped link.

## [CS75 Plus 2023 v1.7.11] - 2026-11-28 (test)

Test build from branch `trial/1.7.11` (started from v1.7.10, `266200d9`, plus the QR-for-the-full-log work on `feat/qr-full-log`, `b5e04e86`), versionCode 10064. It installs over v1.7.10 (10063) and every earlier build, and keeps your settings. Everything from v1.7.10 stays (Android Auto session cleanup so the phone's head unit server stays usable after exit) and v1.7.9 (the Same Wi-Fi 30 s linking wait) and v1.7.8 (IPv4 only on the car hotspot, an iPhone's Personal Hotspot and Same Wi-Fi).

- New: Diagnostics › **QR for the full log**. The whole log (the same text as Copy full log) opens on your phone by scanning one QR code, with Copy and Download on the page; no internet needed. The phone must be on the same network as this screen: the car hotspot, the same Wi-Fi, or the iPhone's Personal Hotspot. Without a camera, type the link written under the QR code; it opens the log directly. The page stops after 10 minutes without use or when the sheet closes. Without a network the sheet says how to join one, and Report on GitHub (short QR code) and Copy full log still work.
- Privacy: Copy full log and the phone page now hide saved Wi-Fi and hotspot passwords, owners' names in phone names and serial numbers, as the GitHub report already did.

## [CS75 Plus 2023 v1.7.10] - 2026-11-28 (test)

Test build from branch `trial/1.7.10` (started from v1.7.9, `cb3e344f`, plus the Android Auto session-cleanup fix `97d4661c`), versionCode 10063. It installs over v1.7.9 (10062) and every earlier build, and keeps your settings. Everything from v1.7.9 stays (the Same Wi-Fi 30 s linking wait) and v1.7.8 (IPv4 only on the car hotspot, an iPhone's Personal Hotspot and Same Wi-Fi).

- Fix: Android Auto stopped connecting after the first session until the phone's head unit server was stopped and started again by hand. After the first time CarLink closed its Android Auto service, the connection manager could no longer run its own clean-up for the rest of the process, so a later session did not say goodbye to the phone and left its connection to the head unit server open; the phone's server stays bound to such a connection and answers nobody. It cleans up in every session now. (This fix was in v1.7.3 and was lost when v1.7.6 went back to the older connection code.)
- Fix: when the phone's head unit server is found first but takes the connection and never answers, CarLink goes back to waiting and wakes the phone over Bluetooth again after a few seconds, instead of waiting for the step's time limit.

## [CS75 Plus 2023 v1.7.9] - 2026-11-28 (test)

Test build from branch `trial/1.7.9` (started from v1.7.8, `1a6cecc6`, plus the Same Wi-Fi linking fix `f4a70060`), versionCode 10062. It installs over v1.7.8 (10061) and every earlier build, and keeps your settings. Everything from v1.7.8 stays (IPv4 only on the car hotspot, an iPhone's Personal Hotspot and Same Wi-Fi). This build restores the v1.7.5 Same Wi-Fi linking wait that v1.7.6 dropped when it went back to the pre-1.7.x connection code.

- Fix: on Same Wi-Fi, the linking phase now waits 30 s for the iPhone's first connection (it was 15–20 s, which could cut the run before DiPlay's own 30 s first-TCP limit and restart the whole connection). A linking stall retries the same path; it no longer says it resets Wi-Fi Direct (there is none on Same Wi-Fi or the car hotspot).

## [CS75 Plus 2023 v1.7.8] - 2026-11-28 (test)

Test build from branch `trial/1.7.8` (started from v1.7.7, `df1efa13`), versionCode 10061. It installs over v1.7.7 (10060) and every earlier build, and keeps your settings. IPv4 only on the car hotspot, an iPhone's Personal Hotspot and Same Wi-Fi was already the rule in v1.7.6/v1.7.7; this build closes the last places where IPv6 could still matter. Wi-Fi Direct is unchanged.

- Fix: on an iPhone's Personal Hotspot and on Same Wi-Fi (existing Wi-Fi), an IPv6 address appearing, rotating or disappearing on the link no longer counts as a link change, so it cannot restart the run. The host, the host list and the link comparison now see the IPv4 addresses only, and an IPv6-only link is not attached until IPv4 arrives.
- Change: the unused v1.6.6 automatic IPv4/IPv6 probe is removed from the wireless start path (the dual-stack listeners, the picture-stall fallback and the per-screen memory are no longer wired in). IPv4 is forced for every screen, not decided.
- Diagnostics › IP family now says so: «IPv4 only», reason «Forced», with the time of the last wireless session that applied it (before, the card stayed empty because nothing was recorded since v1.7.6).
- Fix: when an IPv4-only session has no IPv4 session address, the picture, audio, timing, event and keep-alive sockets bind `0.0.0.0` instead of the IPv6 wildcard `::`.

## [CS75 Plus 2023 v1.7.7] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10060. It installs over v1.7.6 (10059) and every earlier build, and keeps your settings. The connection code is the same as v1.7.6; only the first-run question below is new.

- First-run CS75 question: «هل سيارتك شانجان CS75 Plus 2023؟» (نعم / لا) now also appears after the app's data is cleared (it only appeared on a first install, so a build updated over an older one never asked again). It is shown once, kept by the stored answer flag `cs75_first_launch_prompt_done`, and never on an update of a build already in use.
- نعم now switches on both Changan features explicitly (the navigation bar, the car status-bar hide: all apps except the car's home screen, and the experimental in-CarLink status-bar hide), then offers Android's Accessibility settings when CarLink's Accessibility service is off, since both features need it. لا leaves them as they were.

## [CS75 Plus 2023 v1.7.6] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10059. It installs over v1.7.5 (10058) and every earlier build, and keeps your settings. The connection code goes back to what it was before the 1.7.x connection changes; only the IPv4 lock for an iPhone's Personal Hotspot stays.

- Reverted: the Android Auto reconnect-after-exit change (v1.7.3), the CarPlay picture-stall fallback and media-socket change (v1.7.4), and the path-aware stall playbook, 30 s Same Wi-Fi linking deadline, link-settling in `ExistingWifiManager` and the family-clear marker (v1.7.5).
- Kept: wireless CarPlay over an iPhone's Personal Hotspot runs the same IPv4-only path as the car's own hotspot (no IPv6 in Bonjour, in the iAP2 hosts, on a listener or in a remembered family).
- IPv4 only on the car hotspot too, on every car and head unit, as in v1.6.5: the automatic IPv4/IPv6 decision added in v1.6.6 is switched off.
- Not touched: the manual install fallback for updates, the navigation-bar and status-bar changes, the Bluetooth fixes.

## [CS75 Plus 2023 v1.7.5] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10058. It installs over v1.7.4 (10057), v1.7.3 (10056) and every earlier build, and keeps your settings. Includes everything from the v1.7.4 trial, plus the iPhone Personal Hotspot changes below.

- Fix: wireless CarPlay over an iPhone's Personal Hotspot now runs the same IPv4-only path as the car's own hotspot: no IPv6 address in Bonjour, in the phone's address list or on a listener, and a family remembered by an earlier build (IPv6) is cleared once. The v1.7.4 field report ended with "the iPhone did not connect" twice in a row.
- Fix: on Same Wi-Fi and the car hotspot, a linking timeout now just tries again; it no longer says it resets Wi-Fi Direct (there is none on those paths). Same Wi-Fi waits 30 s for the iPhone's first connection (it was 20 s, which cut the run 10 s before the engine's own 30 s limit and restarted the whole connection).
- Fix: a link-local IPv6 address appearing or changing on the iPhone's hotspot no longer restarts the run, and a changed link is checked again after 1.5 s before restarting.
- Removed: the v1.7.4 fallback that remembered IPv4 after an IPv6 picture stall on Same Wi-Fi (Same Wi-Fi no longer uses IPv6).

## [CS75 Plus 2023 v1.7.4] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10057. It installs over v1.7.3 (10056), v1.7.2 (10055) and every earlier build, and keeps your settings. Includes everything from the v1.7.3 trial (the manual install fallback for updates and the Android Auto reconnect fix), plus the iPhone Personal Hotspot fix below.

- Fix: wireless CarPlay over an iPhone's Personal Hotspot (the head unit joins the iPhone's own Wi-Fi) could stall at the picture. After the connection was set up, the screen, timing and event ports were bound to `::`, which on some head units accepts IPv6 only, so the iPhone's IPv4 connections never arrived. On existing Wi-Fi an IPv4 session now binds those ports to its IPv4 address (the way the car hotspot already did). If an existing-Wi-Fi run uses an IPv6 address and the first picture does not come within 25 s of the first connection, CarLink remembers IPv4 and restarts on it. Wi-Fi Direct and the Changan car-hotspot choice (IPv4 only, IPv6 added only when the head unit clearly runs it) are unchanged. Ported from upstream pull request F-e-n-y-x/CarLink#104.

## [CS75 Plus 2023 v1.7.3] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10056. It installs over v1.7.2 (10055), v1.7.1 (10054) and every earlier build, and keeps your settings. Includes everything from the v1.7.2 trial (the manual install fallback for updates), plus the Android Auto fixes below.

- Fix: Android Auto sometimes would not connect after leaving it and coming back, until the head unit server was stopped and started again on the phone (Car hotspot and Same Wi-Fi). After the first time CarLink closed its Android Auto service, the connection manager could no longer run its own clean-up for the rest of the process, so a later session did not say goodbye to the phone and kept its connection to the phone's head unit server open until the next dial had already been accepted. It cleans up in every session now.
- Fix: when the phone's head unit server is found first but takes the connection and never answers, CarLink goes back to waiting and wakes the phone over Bluetooth again after a few seconds, instead of waiting for the step's time limit. A Bluetooth route that has already answered, and a running session, are not touched.

## [CS75 Plus 2023 v1.7.2] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10055. It installs over v1.7.1 (10054), v1.7.0 (10053) and every earlier build, and keeps your settings. Includes everything from the v1.7.1 trial, plus the update fix below.

- Updates: manual install fallback. Some head units (the Changan CS75 Plus among them) block the automatic install silently, so pressing download did nothing after the file was checked. The checked APK stays in Downloads/CarLink and the update dialog now shows its full path with an **Install manually** (تثبيت يدوي) button while Android's install screen is up or never appears, when the install fails or is cancelled, and while CarLink waits for "Install unknown apps". The button opens the APK with Android's installer or a file manager (the file is shared as a content:// link by CarLink's own file provider); if no app takes it, the folder is opened, and the path stays on screen. The automatic install is still tried first. A file that fails its checks is still deleted.

## [CS75 Plus 2023 v1.7.1] - 2026-11-27 (test)

Test build from branch `trial/1.7.1`, versionCode 10054. It installs over v1.7.0 (10053), v1.6.9 (10052) and every earlier build, and keeps your settings. Includes everything from the v1.7.0 trial, plus the settings and logo changes below.

- The Changan logo (the same small Settings badge and the same CarPlay back-to-car icon as CS75 Plus) now also appears when the regular Changan brand is selected.
- Experimental: hide the status bar (notification bar) inside CarLink only, with a swipe from the top to show it briefly (immersive sticky). The switch is in Extra features (مزايا إضافية) for cars other than CS75 Plus, marked تجريبي / Experimental, and defaults to off; an explicit choice is kept. It does not appear in the Changan settings section, because that car already has the broadcast hide. It does not hide the bar in other apps. The Changan CS75 Plus broadcast hide is unchanged.
- The navigation bar (شريط التنقل) is on by default for every car, including the edge swipe during CarPlay and Android Auto. It still needs CarLink's accessibility service. A switch you already turned off stays off, also after you choose a different car.
- The navigation-bar switch moved out of Settings › Car. When the CS75 Plus brand is selected it is in the Changan section; for every other car it is in a new Extra features section (مزايا إضافية). Both of those sections sit right after General, so the tab is in the same place regardless of brand. The preference itself is unchanged: on by default for every car, including CS75 Plus, and an explicit Off stays off.
- Changan CS75 Plus: hiding the car's notification bar is now on by default (all apps except the car's home screen), with no question asked. An existing choice, including an explicit Off, is kept.
- Other cars: a one-time Yes/No question (نعم / لا) asks whether to turn on HEVC video for a sharper CarPlay picture. The text says where to turn it off if the screen goes black (Settings › Show advanced › Display › Efficient video (HEVC)). Yes turns it on, No turns it off.
- HEVC on the floating bubble: the quick-settings panel that opens from the bubble has an HEVC tile. It flips the same setting as Settings › Display › Efficient video (HEVC) and a toast says it applies from the next connection.
- Your HEVC choice now sticks: Automatic picture no longer turns HEVC back on after you turned it off (Settings, the bubble tile, or No in the question). It can still turn it off for safety on units that cannot decode it.
- Changan CS75 Plus: HEVC stays on. No picture policy, safety fallback or earlier failed attempt turns it off there; only your own Off does.
- "Switch the car hotspot on" (Settings › Connection) is on by default for every car; a choice you already made is kept.
- Removed the Top margin setting (الهامش العلوي / اختبار الهوامش): the 48 px gap at the top of CarLink, CarPlay and Android Auto. Hiding the car's notification bar is enough to keep that bar from covering the picture, so the display is now full screen (zero margins). A leftover on-value from an earlier version is ignored and the old preference keys are dropped, so an update always starts with no margins. The setting is gone from Settings › Car, the CS75 section, and the car-brand notes. The status-bar hide option is unchanged. Android system safe-drawing insets on CarLink's own screens, and the layout insets the engines use for video crop or a turning screen, are unchanged.
- Fix: a swipe from the left or right edge during CarPlay or Android Auto again opens the navigation bar, so you can go back. v1.6.6 (and the v1.6.7 trial) removed those edge strips while a session was on screen, to let taps reach the picture; that also blocked the swipe. The strips stay up now. A tap, long press or vertical drag on the edge is still handed to CarPlay or Android Auto underneath.
- Installed apps (from the navigation bar): app icons are larger and easier to tap on the car screen (104 dp, about twice the old 48 dp). The grid cells are wider (200 dp, was 112 dp), so a typical landscape head unit still shows several columns, and the labels stay readable.
- Bluetooth: after connecting through CarLink, the phone kept the car as "media only (no phone)" until its Bluetooth was turned off and on. The Android Auto wake poke opens a connection to the phone's hands-free record, which pushes the car's own hands-free (calls) link off the phone's single slot, and nothing reconnected it afterwards. Now, once the poke lets go and no handshake, handoff or call is in progress, CarLink asks the car's own hands-free client to reconnect the phone (up to 3 tries at 2, 6 and 15 s), and stops as soon as the link is back. Only on screens with their own hands-free; never for an iPhone. The log says `asked this unit's hands-free client to reconnect` / `hands-free link ... is up after the poke`.
- Bluetooth calls, second step: the v1.6.7 test showed the car still "media only (no phone)", so the reconnect did not bring the link back on the CS75 Plus 2023. CarLink now records whether giving the calls link back works on this screen. Where it has failed once, a phone that is already connected to the screen is no longer woken over its calls record at all, so the car keeps its calls link (a phone with no connection is still woken). The log line `asked this unit's hands-free client to reconnect` now also shows the stack's priority for the phone, and `hands-free restore verdict for this unit is now …` says what was learned. If Android Auto then does not start for an already connected phone, turning the phone's Bluetooth off and on once starts it with calls kept.
- First pairing: the "Android or iPhone" question came back with v1.6.6, which took in upstream CarLink 1.0.18's change "Take a Bluetooth phone for Android only when it offers Android Auto's service" (0b89bd22): from then on an Android phone counted as Android only if it published Android Auto's own Bluetooth record, which a Xiaomi 14T Pro does not, so the screen asked. v1.6.5's reading is back (a phone whose records hold more than media streaming and no iPhone record is Android), and an Android default name (Xiaomi, Redmi, POCO, Galaxy/SM-, Pixel, OnePlus, HONOR, OPPO CPH, realme RMX…) or Bluetooth Object Push, which no iPhone has, also counts. An iPhone's record or name still decides first. Records sent while the phone is still pairing are used, a second query goes out after 5 s if needed, a later thinner answer never turns a found kind back to unknown, and a phone paired from the car's Bluetooth settings is remembered when its records arrive. When the question still appears (nothing tells them apart), neither iPhone nor Android is shown as the default answer. The pairing log says `pairing: N Bluetooth records -> KIND`.

## [CS75 Plus 2023 v1.6.6] - 2026-11-26 (test)

Private test build from branch `release/1.6.6-clean`, versionCode 10049. It installs over every earlier build, including the private trials up to 10048 and the public v1.6.5 (10041). Based on upstream CarLink 1.0.18.

- Wireless CarPlay on the car's own hotspot now picks the address family by itself, with no setting. Before anything is advertised, CarLink probes the access-point interface. IPv6 is used only when it is clearly usable: a non-tentative, non-deprecated global/ULA address that binds and answers a local connect, IPv6 not disabled on the interface, and (when readable) a non-link-local IPv6 route on it. A link-local address alone never counts. Otherwise the path is exactly v1.6.5's IPv4-only path (A records only, listeners on the AP IPv4, 0x4301 IPv4 only).
- When IPv6 is usable: dual stack with IPv4 first and one separate listener per IPv6 address (never a `::` listener). Bonjour and 0x4301 list the addresses that really have a listener (upstream 1.0.18 rules).
- Automatic fallback: a dual-stack session that gets no AirPlay TCP, or no first picture within 25 s, remembers the screen as IPv4-only and restarts at once on IPv4 only.
- The CS75 Plus 2023 car profile stays on the IPv4-only path whatever the probe sees.
- Diagnostics has a new section «IP family (car hotspot)».
- Navigation bar (Back, Home, Installed apps, CarLink, Android settings) and an optional 48 px top margin, both in Settings › Car for every brand (each car keeps its own choice). The bar opens by swiping inward from the left or right edge. The thin edge strips let taps through and only take a horizontal swipe; they switch off while CarPlay or Android Auto is on screen. The Changan section also shows the top margin switch, using the same CS75 Plus value.
- Installed apps: lists the apps that can be opened; a tap opens the app, a long press opens its Android app info.
- Connection settings: a car hotspot notice and a button that opens Android's hotspot settings.
- About: one card credits CarLink by F-e-n-y-x, the CS75 Plus edition by Nezar Alhazmi, and shows the version; all texts are translated.
- Includes everything from v1.6.5.


## [CS75 Plus 2023 v1.6.5] - 2026-11-21

Public release, versionCode 10041. It installs over CS75 Plus 2023 v1.6.
Settings › About › Check for updates offers this version on the stable channel.

- The CS75 Plus 48 px top-margin switch (اختبار الهوامش / الهامش العلوي) is now off by default when that car is selected. A one-shot migration (keyed on versionCode 10041) turns it off for existing CS75 users if the stored on-value only came from the old first-launch default (top margin on together with hide-in-all-apps-except-launcher). An explicit Yes on the old margins dialog, or a custom hide mode, is left as it was. You can still turn the margin on in Settings.
- When you select the CS75 Plus entry (first launch Yes, the brand list, or setup), the follow-up dialog is no longer the top-margin question. It now explains hiding the car's notification/status bar, with Turn on or Skip, and writes the existing CS75 bar-hide setting (all apps except the home screen, or off). The first-launch question «Is your car a Changan / CS75 Plus?» is unchanged. First-launch Yes no longer turns the top margin or bar hide on by itself.
- The «hide in apps I pick» list was only showing a few apps on the car (Settings, FceLauncher, Radio, plus CarLink) because it queried launchers with MATCH_DEFAULT_ONLY — activities that declare MAIN/LAUNCHER but not CATEGORY_DEFAULT were dropped. It now lists all launchable user and system apps (MAIN+LAUNCHER union packages with a launch intent), with labels, icons, and a search box when the list is long. Foreground detection for that mode also watches window changes, not only window-state events.
- CarLink's own screens now use dark mode by default, for every user and every car. Fresh installs start in dark. A one-shot migration (keyed on versionCode 10041) switches existing users only when the theme was still the untouched old default (Follow the car, never saved). An explicit Light — or an explicit Follow the car / Dark choice — is left as it was.
- Settings › Sound plays (تشغيل الصوت) now defaults to the car's Bluetooth, for every user and every car, for both CarPlay and Android Auto. Fresh installs start on Bluetooth. A one-shot migration (keyed on versionCode 10041) switches existing users only when the setting was never saved. An explicit "Through CarLink" (or an already saved Bluetooth) choice is left as it was.
- The notice under Settings › Car brand (ماركة السيارة) for the CS75 Plus entry now matches this behaviour: the margin test is off by default, choosing the car asks about hiding the notification bar, the per-app list is complete, sound defaults to Bluetooth, and CarPlay 400 mm / HEVC and Android Auto 200 DPI still apply.
- The error/bug report screen (QR code and links) now opens a new issue on this build's repository (https://github.com/0nezar0/carlink-releases/issues/new), with the version, screen, error and log excerpt prefilled, instead of the upstream CarLink issues. The Android Auto engine's support QR/link is pointed there too. Diagnostics are not sent automatically. The in-app contact/support address on About and the report screen is configured in the app.
- Includes everything from v1.6.4: IPv4-only CarPlay on the car hotspot, and the rest of the CS75 work.

## [CS75 Plus 2023 v1.6.4] - 2026-11-21

Pre-release (test version), versionCode 10040. It installs over CS75 Plus 2023 v1.6 and v1.6.3.
Turn on Settings › About › Get test versions (الحصول على نسخ تجريبية) to be offered this update from inside the app.

- Fix: on the car's own hotspot, an IPv6 (link-local) address on the access-point interface could conflict with AirPlay and Bonjour, so the iPhone received the Wi-Fi credentials but never opened CarPlay over Wi-Fi. This path is now IPv4-only: Bonjour advertises A records only (no AAAA), every AirPlay listener binds the AP IPv4 address (never `::` or IPv6), iAP2 0x4301 lists only that IPv4, IPv6 addresses on the AP are ignored, and a remembered or flipped address family is not used. Interface selection never takes a mobile-data iface (`rmnet*`, `ccmni*`) and prefers the AP IPv4 on `wlan0` / `softap` / `ap0`. Shared Wi-Fi is unchanged. Logs include `family=IPv4 forced` and `hotspot interface selected iface=… ipv4=…`.
- Includes everything from v1.6.3: attaching the car hotspot with the shared-network path and the saved AirPlay identity; the CS75 Settings category; RTL title isolates; the CS75 Plus brand, hide modes, defaults, Picture bind fix, and first-launch question.

## [CS75 Plus 2023 v1.6.3] - 2026-11-21

Pre-release (test version), versionCode 10039. It installs over CS75 Plus 2023 v1.6, v1.6.1 and v1.6.2.
Turn on Settings › About › Get test versions (الحصول على نسخ تجريبية) to be offered this update from inside the app.

- Fix: wireless CarPlay over the car's own hotspot could pass Bluetooth and then stall at Linking (الربط) — the iPhone received the Wi-Fi credentials but never opened AirPlay TCP — while the same phone on a shared Wi-Fi network worked. After the car hotspot is up, CarPlay now attaches to that access-point interface with the same shared-network path: the same address listing, Bonjour/mDNS, listeners, and the saved AirPlay receiver identity (not the AP MAC). The car hotspot also always publishes IPv4 first, so a family remembered from a previous shared-Wi-Fi session cannot advertise IPv6 on an IPv4 SoftAP.
- Includes everything from v1.6.2: the CS75 Settings category (first, above Connection) and RTL title isolates; the CS75 Plus brand entry and migration; hide modes and the Accessibility notice; CS75-only 48 px top margin and defaults (CarPlay 400 mm, HEVC, Android Auto 200 DPI); the car-hotspot Picture bind fix; and the one-time first-launch question after a fresh install.

## [CS75 Plus 2023 v1.6.2] - 2026-11-21

Pre-release (test version), versionCode 10038. It installs over CS75 Plus 2023 v1.6 and v1.6.1.
Turn on Settings › About › Get test versions (الحصول على نسخ تجريبية) to be offered this update from inside the app.

- Settings layout: the CS75 block is no longer a full-width card pinned above the two-pane Settings screen (that card blocked scrolling). It is now a normal category in the left list, first, above Connection (الاتصال), shown only when the CS75 Plus brand is selected. Its content — hide modes, accessibility notice, app picker, and top margin — appears in the same scrollable right pane as the other categories, on phone portrait and head-unit landscape.
- Arabic titles that mix in «CS75 Plus 2023-2022» now wrap the Latin part in Unicode isolates (FSI/PDI) so the order stays correct in RTL. This applies to the category title, the car-list entry, and the first-launch question.
- Includes everything from v1.6.1: the CS75 Plus brand entry and the one-time migration from generic Changan; hide modes and the Accessibility notice; CS75-only 48 px top margin and defaults (CarPlay 400 mm, HEVC, Android Auto 200 DPI); the car-hotspot CarPlay Picture bind fix; and the one-time first-launch question after a fresh install.

## [CS75 Plus 2023 v1.6.1] - 2026-11-21

Pre-release (test version), versionCode 10037. It installs over CS75 Plus 2023 v1.6.
Turn on Settings › About › Get test versions (الحصول على نسخ تجريبية) to be offered this update from inside the app.

- New entry in the car brand list: **Changan / CS75 Plus 2022-2023 only** (شانجان /CS75 Plus 2023-2022 فقط). All CS75-specific behaviour — the top margin, CarPlay logo, 30 fps Automatic cap, and status-bar hide — applies only to this entry. Generic Changan now behaves like any other brand.
- If you already had Changan selected, this update moves that choice once to the new CS75 Plus entry, so your current setup keeps its CS75 behaviour.
- A dedicated section at the top of Settings, titled **اعدادات خاصة لشانجان /CS75 Plus 2023-2022 فقط**, appears only when that CS75 entry is selected.
- Status-bar hide has three options: Off; hide in all apps except the car's home screen; or hide only in apps you tick (✔). CarPlay and Android Auto are always hidden in both on modes.
- A visible notice and a button to turn on the Accessibility permission for CarLink, and a status showing whether it is on, because both hide modes need it to see the open app.
- When the CS75 Plus entry is selected (and once on the Changan → CS75 migration), CarPlay defaults to a 400 mm reported width (`cp_width` / mm400), HEVC on (`cp_hevc`), and Android Auto defaults to 200 DPI (`aa_dpi`). Values you already set are not overwritten. Other brands, including generic Changan, keep their usual defaults. The existing 48 px top margin remains available only on this entry.
- A full Arabic notes file of this work is in `docs/CS75_PLUS_CHANGES.md`.
- Fix: on the car's own Wi-Fi hotspot, wireless CarPlay could reach the last connection step (Picture) and never show the iPhone's screen, while Android Auto on the same hotspot worked. The AirPlay screen, timing, event, keep-alive and audio ports were bound only to IPv6 (`::`). Android treats that as IPv6-only, but a car hotspot session is usually IPv4, so the picture socket never accepted the phone. Those ports now bind the same address as the control session.
- On the first launch after a fresh install, a one-time dialog asks in Arabic: «هل سيارتك شانجان /CS75 Plus 2023-2022؟» (نعم / لا). Yes selects the CS75 Plus entry and applies its defaults (48 px top margin, status-bar hide except the car's home screen, CarPlay 400 mm, HEVC, Android Auto 200 DPI). No closes it and leaves the normal setup. It is not shown again, and not shown when updating from an earlier build (including a migrated generic Changan choice).


## [CS75 Plus 2023 v1.6] - 2026-11-20

versionCode 10036. It installs over CS75 Plus 2023 v1.5, v1.4 and v1.2.

- The Changan trademark notice in Settings › About no longer describes the app as a private
  build that is not for distribution. It still says the name and logo are used only to identify
  the car, and that CarLink has no official connection with the company.

## [CS75 Plus 2023 v1.5] - 2026-11-20

Pre-release (test version), versionCode 10035. It installs over CS75 Plus 2023 v1.4 and v1.2.
Turn on Settings › About › Get test versions to be offered this update from inside the app.

- Silent install (ADB) is removed. Updates install only through Android's PackageInstaller
  (Settings › About › Check for updates). The "Silent install (ADB)" switch and "Test connection"
  row in Settings › About are gone.

## [CS75 Plus 2023 v1.4] - 2026-11-20

Pre-release (test version), versionCode 10034. It installs over CS75 Plus 2023 v1.2 and v1.3.
Turn on Settings › About › Get test versions to be offered this update from inside the app.

- Settings › Connection › Connection status (and Settings › Diagnostics) shows live figures for
  the current session, refreshed about once a second while connected: connection type and wireless
  method, phone name, video (resolution, frame rate, codec, decoder, incoming fps, dropped and late
  frames, decode latency, bitrate), audio streams and buffer, Wi-Fi band, link speed and signal
  when wireless, session uptime and reconnect count. Anything the engines do not expose is shown
  as unavailable.

- Settings › General › Language also offers Spanish, Portuguese, French, Italian, German, Malay,
  Turkish, Simplified Chinese and Hungarian, each shown in its own name, with System default
  still following the head unit. The choice is included in Settings › General › Back up / Restore.

## [CS75 Plus 2023 v1.3] - 2026-11-19

- Silent install (ADB): Settings › About › "Silent install (ADB)", on by default. A checked update
  installs with no install screen through the head unit's own adb on 127.0.0.1:5555 (never another
  host), using the adb key CarLink already has for CarPlay's VPN consent, and CarLink opens again by
  itself. The APK is copied to /data/local/tmp, its SHA-256 checked again there, then
  `pm install -r` (never a downgrade). Needs USB debugging and adb on port 5555, and approving
  "Allow USB debugging" once with "Always allow"; "Test connection" asks for that approval and
  shows the adb port properties. If adb is off, not approved or the install fails, Android's
  installer is used and the popup says why. Every check before installing is unchanged.

## [CS75 Plus 2023 v1.2] - 2026-11-19

Test release, versionCode 10032, to try the in-app update from v1.1 (Settings › About › Check
for updates). Same features as v1.1.

## [CS75 Plus 2023 v1.1] - 2026-11-19

Private Changan build, versionCode 10031. It installs over CS75 Plus 2023 v1.0 and keeps the
settings.

- Updates work for this build: Settings › About › Check for updates (and the automatic check)
  look at this build's own releases (`0nezar0/carlink-releases`, a public repo with only the release notes and APKs, tags `vX.Y`, asset
  `CarLink-CS75Plus2023-vX.Y.apk` with its `.sha256`), never at upstream CarLink. The download
  is installed only when its checksum matches, its package is `com.carlink.app.hudtest`, its
  versionCode is higher and it is signed with this build's key.
- The update APK is saved in Downloads/CarLink (next to the full reports) as
  `CarLink-CS75Plus2023-vX.Y.apk` and installed from there; CarLink asks for storage access once
  on Android 9 (without it, CarLink's own Downloads/CarLink). The checked APK stays there after
  installing; older update APKs are removed, reports are never touched.
- If the releases can't be read (a private repository answers "not found"), the check says so
  instead of "You're up to date".
- Updated from CarLink **1.0.17** by F-e-n-y-x (`1d37e9ac`, 2026-11-18; the previous base was
  1.0.16, `0be1cdee`): Connection method › Head unit server, lower music during CarPlay
  directions, bigger interface sizes with Extra large, HEVC for CarPlay with Picture on
  Automatic, the CarPlay engine's hardening against malformed data from the phone, and the
  fixes listed under 1.0.17 below. Every Changan addition is kept.
- Screen margins are now one switch, Settings › Display › **Top margin** (الهامش العلوي), still
  Changan only. On: 48 px at the top of CarPlay, Android Auto and CarLink's own screens
  together; the other edges stay at zero. Off: no margins anywhere. CarLink's screens change at
  once, CarPlay and Android Auto from the next connection.
- Choosing Changan still asks whether to turn it on (Yes / No), with shorter, clearer text.
- The separate CarPlay, Android Auto and CarLink-screen margin rows and the "Reset to Changan
  margins" button are gone. An update turns the switch on when any top margin was on before,
  otherwise off; left, right and bottom margins are dropped.
- CarPlay's back-to-car button no longer shows a car brand's logo: every car, and no brand,
  gets the default car icon (CarLink's icon), a BYD head unit included, which showed the BYD
  logo before. Only Changan keeps the Changan logo.
- Changan appears as a name only in the car brand list; its logo stays on CarPlay's
  back-to-car button and in Settings › Car.
- Android Auto developer settings use CarLink 1.0.17's wording, with Arabic.
- A fresh install starts with no car brand and no margins until you choose.
  Upgrades keep their saved settings.
- Lite mode: turning it off now turns its video surfaces back off; while it is on, CarLink's
  own effects stay simple (Visual effects on Automatic); Settings says when it needs Picture on
  Automatic and when Auto has turned it on. The picture's resolution and quality are never
  lowered.
- Clearer names: Picture › Light is now "Low resolution" (دقة منخفضة) and Visual effects ›
  Lite is now "Simple" (بسيط), so only Lite mode is called "خفيف". Changing Lab › Video
  surface for Android Auto now sets Picture to Custom, like CarPlay's Direct video output.
## [1.0.18] - 2026-11-23

- UI polish from a full-app check: the floating ball's "Wireless · Wi-Fi Direct" badge has its own row
  and no longer wraps, and "Extra large" is no longer cut to "Extra" on a phone; the long failure screens
  fit a car screen; Report a problem gives its details more room (the header's close button replaces
  Cancel); the paused card in Settings › Connection stacks on a phone; setup no longer shows the
  plugged-in phone twice; "0.3 s" and "Phone · CarPlay" no longer break mid-value.
- Fixed: wireless CarPlay started again right after a stop could sit on "Linking over Wi-Fi" for
  10 s and fail once before connecting. When the iPhone joins the car's Wi-Fi but does not open
  CarPlay within 3 s, CarLink now asks it to start once more.
- The floating ball no longer reconnects by itself when a size cannot change live (a CarPlay width wider than
  the one the session started with): it saves the size and offers **Reconnect with the new size**.
- New Lab option for CarPlay calls over USB, "Calls at phone-call rate": calls and their microphone
  use 8-32 kHz audio as stock CarPlay stereos do, for stereos where the other person hears you
  choppy or robotic.
- The floating switcher has a Custom size, in percent for both CarPlay and Android Auto (100% is
  Small), with −10, −5, +5 and +10 steps and no 250 mm limit. It is saved as Settings' Custom size
  and applies live where the session can (#83).
- Joying (QZD) stereos: CarPlay and Android Auto directions and the voice assistant now play on the
  streams the stereo treats as navigation and voice, so they mix over music instead of being muted
  with it; CarPlay calls use the stereo's call stream when its settings name one.
- Fixed: CarPlay directions over USB sounded like a phone call (#83). The iPhone picked 8 kHz audio
  for them; CarLink now asks for a higher rate. If directions go silent on your stereo, turn off
  Settings › Sound & voice › Show advanced › Clear navigation voice over USB.
- CarPlay's "Screen width reported to iPhone" (Advanced) now has 10 mm steps from 120 to 200 mm,
  so a size between the Large and Medium presets can be picked (#83).
- Navigation volume now goes up to +12 dB (Settings › Sound & voice), for CarPlay and Android Auto;
  boosted sound has its loudest peaks softened instead of clipped (#83).
- Fixed: on a phone, Home's dial no longer cuts off the connection step ("Reaching phone",
  "Phone answered") under the CarPlay or Android Auto name while connecting.
- Fixed: the delete button next to each phone in Home's Phones list is as large as the other car
  buttons (76 dp on a head unit), so it is easier to hit while parked.
- The head unit's Back button now goes back inside Android Auto instead of opening the menu to
  leave it (#72), also on Android 13 and later. Turn it off in Settings › Car › Back button goes back in Android Auto; the
  two-finger swipe from the left edge still opens the menu. Home stays the system's.
- Android Auto's audio buffer and audio queue can be set under Settings › Sound & voice › Show
  advanced (smaller = less music delay, larger = less stutter; from the next connection). Defaults
  are unchanged (#86).
- FYT and Joying stereos: with Day and night on Automatic, CarPlay and Android Auto turn dark when
  the car's lights come on, following the stereo's own light signal.
- The stereo's voice key can open Siri or Google Assistant during a session: CarLink now answers the
  voice-command request Joying stereos send (pick CarLink when the stereo asks which app to use).
  With no session it passes the press on to the screen's own assistant.
- FYT and Joying stereos: when the car is switched on, CarLink connects the last phone as soon as
  Bluetooth is back, even if the previous drive ended only minutes ago (the stop rules still apply).
- FYT and Joying stereos: Driving side starts from the side the stereo reports, until you choose one.
- Fixed: steering-wheel media buttons can be learned during Android Auto (Settings › Car ›
  Steering-wheel buttons › Learn), and keys the stereo sends as media buttons are learned too (#81,
  thanks @dorsi90).
- Updated the Android Auto engine (DiAuto, upstream a5340bb39). Fixed: wireless Android Auto stopped
  answering the phone after the car's Bluetooth dropped its listeners (for example after a phone was
  unpaired) until the app was restarted.
- Fixed: wireless Android Auto could stay waiting when the phone was already on this screen's
  Bluetooth hands-free link before Android Auto started listening; the phone is now woken over it.
- Fixed: on a BYD split screen, a wireless Android Auto picture that no longer fits its window is
  reconnected for the new window instead of staying stretched.
- Fixed: the Android Auto picture after returning from another app recovers on a real keyframe
  (upstream's version of the earlier fix), and the system bar margin is kept on the first
  connection after the app starts.
- Fixed: BYD head-up display, cluster guidance and turn card no longer go blank during a merge
  without a side (upstream DiAuto PR #88).

- FYT stereos: an iPhone plugged in while CarLink is open is now found (the firmware sends the
  plug-in only to its own Car Link app). When a session starts, CarLink asks FYT's Car Link app to
  let go of the phone, becomes the stereo's audio source so the steering-wheel media buttons and
  the knob reach CarPlay or Android Auto, and hides FYT's floating button until the session ends.
- Joying/QZD stereos (com.car.service, e.g. QCM6125): CarLink takes the stereo's audio source while
  a session runs, so the radio stops and the steering-wheel media buttons reach CarPlay or Android
  Auto, and hands the previous source back when the session ends.
- Fixed: wireless CarPlay over the car's own hotspot stalled at "Picture" on head units whose hotspot
  has no IPv6 (#93, thanks @0nezar0). On the car hotspot CarLink now offers and listens on IPv4 only,
  and the log says whether the hotspot interface carries IPv6.

- Updated the CarPlay engine (DiPlay, 2026-11-22): wireless CarPlay keeps working when one of the
  screen's addresses cannot take a connection, a screen without Wi-Fi Direct no longer retries it,
  silent Bluetooth links are retried on adapters that already carried data, and fixes for music
  skips and the wired music clock.

- Fixed: an iPhone with a custom Bluetooth name could be taken for an Android phone and get Android
  Auto instead of CarPlay (#89, #90). CarLink now treats a phone as Android only when it offers
  Android Auto's own Bluetooth service, and asks otherwise.
- Fixed: wireless CarPlay could restart every 10 to 20 s during navigation, when the iPhone sent a
  burst of route updates at once (upstream DiPlay fix).
- Fixed: a late close from a replaced CarPlay video stream no longer ends the running session
  (thanks @buckydajunior).
- New: CarPlay's Same Wi-Fi can reach the router over a wired network (a USB Ethernet adapter) instead
  of this screen's Wi-Fi (#87). Settings › Connection, with Same Wi-Fi chosen and Show advanced on:
  Over a wired network (Ethernet). The iPhone still joins the Wi-Fi.
- Fixed: wireless CarPlay music no longer gets extra silence after a Wi-Fi hiccup that already
  stalled it; lost music is filled in only while the sound is still playing.
- Fixed: wireless CarPlay over some car hotspots timed out on every attempt because the iPhone
  chose an address the car could not answer; CarLink now offers the hotspot's IPv4 address instead.

## [1.0.17] - 2026-11-18

- New: Connection method › Head unit server, a backup for wireless Android Auto when Bluetooth or
  Wi-Fi Direct fails (#70). This screen joins the phone's hotspot; turn on "Start head unit server"
  in Android Auto's developer settings first (again after every phone restart). If the server gets
  stuck, Home says how to restart it.
- New: music turns down while a CarPlay direction speaks, CarPlay's own music and other apps on the
  screen alike (#83). Settings › Sound & voice › Lower music during directions, on by default.
- New: Interface size › Extra large, and all sizes are bigger: the old Small was too small to use
  (#83). On a phone or tablet held upright, Android Auto stops at the largest size that keeps its
  full layout, and the floating switcher says so.
- New: Ford in the car brand list (#33).
- Better: with Picture on Automatic, CarPlay uses HEVC (sharper at the same data rate) where the
  screen's decoder handles it, and falls back to H.264 on a screen where HEVC shows no picture.
- Better: Report a problem says when the same report was already sent, and offers the update first
  when a newer CarLink is out.
- Fixed: Android Auto on a phone or tablet held upright: the map could be tapped but not dragged at
  the larger sizes.
- Fixed: a phone or tablet set to the BYD brand kept Android Auto's music on the phone.
- Fixed: a wired Android Auto phone whose USB link blinked ended in "unplug and plug in again";
  CarLink now restarts the link itself. Changing the size no longer reconnects after such a blink.
- Fixed: wireless was refused on a stereo whose Bluetooth module started after CarLink, until
  CarLink was restarted (thanks @pphan93). With only iPhones known, CarPlay no longer waits for
  Android Auto's engine to warm up (thanks @pphan93).
- Fixed: wireless Android Auto stopped listening for the phone after a Bluetooth error.
- Fixed: a stereo's wake signal no longer covers a running CarPlay or Android Auto picture with
  Home; Autochips quick-boot stereos start CarLink on wake; the Android Auto exit menu no longer
  crashes when the session ends (thanks @0nezar0, #84).
- Security: the CarPlay engine is hardened against malformed data from the phone (DiPlay
  fixes), and Android Auto's message parser is updated (CVE-2024-7254, thanks @0nezar0).

## [1.0.16] - 2026-11-12

- New: change the interface size (Small, Medium, Large) from the floating switcher, live, in
  both CarPlay and Android Auto on a phone or tablet: no reconnect.
- New: Settings › Screen type (Automatic, Car stereo, Phone or tablet). Choose by hand if CarPlay
  shows black bars or the picture turns when it shouldn't.
- Fixed: head units with a 4G modem or a battery reading were taken for a phone, so CarPlay got a
  square picture with black bars and ignored the safe area (#33, #65). The turning layout is now
  used only with a real motion sensor and auto-rotate on.
- Fixed: CarPlay and Android Auto now look the same size side by side on a phone or tablet, and
  the floating switcher is no longer oversized while Android Auto runs. Large is a little larger.
- New: sharper Android Auto on tablets whose decoder carries it (2560x1440 HEVC).
- New Sound settings: CarPlay audio delay, sound and microphone levels, "Call audio plays as"
  Media for head units that play calls too quietly, resume music after connecting, and a call
  audio test in Diagnostics.
- New: setup asks how big CarPlay and Android Auto should look; Home names the step a
  connection failed on and offers Forget and re-pair; settings can be backed up and restored.
- New: the floating switcher has quick toggles for night mode, a screen dimmer and the stereo's
  launcher.
- Faster: CarPlay and Android Auto restart sooner over USB, and a wired CarPlay start that is
  stuck for 8 s resets the iPhone's USB once.
- Fixed: Android Auto over Wi-Fi Direct no longer waits up to 2 minutes when the screen reports
  "busy" (#40); its Wi-Fi Direct group is kept across a restart.
- Fixed: wireless CarPlay offers every hotspot address (#42), keeps its Wi-Fi link when the
  iPhone closes Bluetooth, and plays out-of-order audio packets in order.
- Better bug reports: the scanned report carries a failure summary.
- Settings › About can offer test versions (off by default).

## [1.0.15] - 2026-11-10

- Fixed: on Android 17, Home kept saying "Permissions needed" for wireless CarPlay, because its
  Allow button never asked for the new Local network permission (#38). Wireless Android Auto now
  asks for it on Android 17 too.
- Fixed: on a phone or tablet used as the screen, turning it no longer drops CarPlay to Home
  for 10-50 s; CarPlay turns with the screen.
- Fixed: CarPlay could lag behind touches on fast screens; it now runs at 60 fps where the
  hardware carries it.
- Fixed: on a phone or tablet used as the screen, Android Auto drew a phone-sized layout with
  oversized icons; it is now laid out like a car display, as CarPlay is.
- New: on a phone or tablet used as the screen, Android Auto now turns with the screen without
  reconnecting (it used to reconnect, and sometimes failed to).
- Faster and lighter on low-end head units: CarPlay uses far less video memory, Android Auto's
  buffers are smaller, and the app starts a little faster. On units with 1.5 GB of memory or
  less, CarPlay is capped at 1280x720, Android Auto uses direct video output, its engine is not
  kept running in the background, and the floating switcher starts off (Settings can turn it on).
- Fixed: when this screen cannot set up its Wi-Fi Direct link, Android Auto now says so and
  tries the next connection instead of "your phone didn't answer" (#40).
- Fixed: a green CarPlay screen on phones such as the Huawei P20 Lite (#26).
- New: CarLink now runs on Intel (x86) head units such as FYT/SYU SC9853i stereos (thanks
  j0hann3sk).
- Fixed, from DiPlay: wired CarPlay could stall when the iPhone repeated its first link message;
  the call microphone could stay silent after it failed to restart; the CarPlay picture could be
  lost after leaving split screen or closing a video; music now plays at the car's own sample
  rate; Bluetooth wake retries; and safer handling of malformed data from the phone.

## [1.0.14] - 2026-11-10

- New: Settings › Connection › Show advanced › "Switch the car hotspot on". When wireless needs
  the stereo's hotspot and it is off, CarLink switches it on and connects (#36). It needs
  "Modify system settings" for CarLink; some stereos only allow it with debugging approved.
- Fixed: an iPhone could be taken for an Android phone and sent to Android Auto every time,
  for example after pairing with a custom name or on stereos with a Bluetooth module. Home now
  asks when it isn't sure (thanks pphan93).
- Fixed: wireless Android Auto said "Wireless isn't available on this stereo yet" on some
  stereos without a real Bluetooth module (thanks pphan93).
- Fixed: CarLink closed with an error when the phone disconnected on some Android 15 tablets
  (thanks MrKeltron).
- Fixed: a crash on Android 8 when a CarPlay connection ended right as it started (thanks
  j0hann3sk).

## [1.0.13] - 2026-11-07

- Fixed: Android Auto on a screen that can rotate still showed a portrait picture after turning
  the screen to landscape (1.0.11's fix never triggered). CarLink now reconnects in the new
  orientation.
- Fixed: wireless CarPlay through a stereo's Bluetooth module was blocked with "choose an iPhone",
  although the iPhone pairs with the module, not with Android.
- Fixed: on stereos that turn Wi-Fi off while their hotspot is on, the car hotspot connection
  was blocked with "Wi-Fi is off".
- Wired CarPlay no longer stays on "Getting CarPlay ready" on head units that miss the iPhone
  reconnecting in CarPlay mode (from DiPlay).
- Android Auto ends a corrupted connection at once instead of after a long freeze (from
  open-headunit).

## [1.0.12] - 2026-11-06

- New (experimental): wireless CarPlay on FYT stereos whose Bluetooth is a separate module. Turn
  on Settings › "Use the stereo's Bluetooth module" and disable the stereo's own "Car Link" app
  (com.syu.carlink) first. If it doesn't connect, please share the log from Diagnostics.

## [1.0.11] - 2026-11-06

- Fixed: Android Auto on a screen that can rotate (a tablet or phone used as the display) was
  stretched and could not be tapped correctly after turning the screen. Now CarLink reconnects
  in the new orientation a moment after the screen turns.
- Fixed: a crash in Android Auto on head units that report no Bluetooth service.

## [1.0.10] - 2026-11-05

- Fixed: CarLink could not be installed ("App not installed", "duplicate permissions") on a
  screen that also has the Open Headunit app.
- Stereos without Wi-Fi Direct: CarLink notices it, stops retrying Wi-Fi Direct and uses the
  screen's hotspot instead. If the hotspot is off, Home says so right away.
- Stereos with a Bluetooth module that has no service CarLink can reach: Home now says up front
  that wireless CarPlay isn't available, instead of retrying every 30 seconds.
- Diagnostics: the log now shows each start-up and phone Bluetooth signal the screen sends, to
  find out why CarLink doesn't open by itself on some head units.

## [1.0.9] - 2026-11-04

- Fixed: 1.0.8 closed right after opening on Android 7 head units. If CarLink 1.0.8 does not open
  on your stereo, download and install this version by hand; your settings are kept.
- Fixed: when CarLink was missing a permission, wireless CarPlay kept retrying several times a
  second instead of waiting for you to allow it.

## [1.0.8] - 2026-11-04

- Stereos with an external Bluetooth module: wireless Android Auto and CarPlay can now go through
  the stereo's module. It is detected and turned on automatically. Tap the Bluetooth chip on Home
  to choose between the module and the screen's own Bluetooth.
- Two phones at once: when an iPhone and an Android phone both try to connect, Home asks which one
  to use instead of guessing.
- Phone list: a delete icon on each phone (forgets and unpairs it), an "Add a new phone" row, and
  phones with the same name told apart.
- A failure on Home shows a QR code: scan it with your phone to open a ready-filled GitHub issue
  with the details and log.
- Faster starts: wireless Android Auto and CarPlay, re-plugged USB phones, and quicker recovery
  when a wired iPhone drops and comes back.
- Android Auto on this screen (experimental, Settings › Connection, Show advanced) where Android
  Auto is installed and allows it.
- iPhone charging over USB (Settings › Connection, Show advanced): offer less current if wired
  CarPlay drops after a few seconds.
- Diagnostics names more problems: another projection or mirroring app, the stereo's clock, low
  storage, another VPN, the stereo joined to the phone's own hotspot, and Unisoc UMS512 chips.
- A phone that is no longer paired no longer blocks every automatic start.
- Faster CarPlay encryption on Android 7.1-8.1, CarPlay and Android Auto engine fixes.

## [1.0.7] - 2026-10-27

- Wireless CarPlay: a stuck start or an iPhone that left is noticed in seconds, and a slow first
  join is no longer cut off early.
- Turning on Location, Bluetooth or Wi-Fi from quick settings retries a blocked start right away.
- Smoother CarPlay on slow head units (wired picture path runs ahead of other work).
- Stereos with an external Bluetooth/Wi-Fi module: Home says "plug in your phone" up front.
- iPads and iPods are no longer treated as iPhones (iPadOS has no CarPlay).
- Android Auto engine fixes from open-headunit: steadier USB and wireless handshakes, fewer
  broken frames after a stride change or GL context loss, and better 5 GHz fallback.
- CarPlay engine updated to the latest DiPlay.
- "Report a problem" now names the phone and session, shows a timeline and settings, hides
  serials and MAC addresses, and can copy the full log.


<!-- more -->

## [1.0.6] - 2026-10-20

- Faster connections: USB Android Auto in about 1.3 s (was 3.2 s), wireless Android Auto in about 3 s.
- Fixed an Android Auto video glitch where the map and app bar broke up for a moment.
- A phone that was already plugged in, or still in an old Android Auto session, now connects
  without unplugging it.
- The USB permission prompt no longer comes back on every plug once "Always" was ticked.
- Setup: "Allow all" goes through every permission, asks for everything up front, shows the real
  problem with a one-tap fix, and has "Use another phone".
- Home asks for a missing Wi-Fi password right there, and offers hotspot settings or Wi-Fi Direct
  when the car hotspot is off.
- The car hotspot name and password are filled in from the stereo and can be changed in Settings.
- Tapping CarLink's tile in Android Auto or CarPlay opens CarLink's Settings; the phone stays
  connected and Return goes back.
- A plugged-in phone stays on the cable; CarLink no longer starts wireless for it.
- Slow head units get Direct video output and a lighter CarPlay picture automatically.
- CarPlay shows CarLink's icon instead of BYD's on other car brands.
- Root mode for rooted stereos (Settings › Connection, Show advanced): no permission popups, and
  Wi-Fi low-latency mode while a phone is connected.

## [1.0.5] - 2026-10-20

- USB Android Auto opens its screen again without "display over other apps" (broken since 1.0.3).
- A phone that was already plugged in when CarLink opened now connects, for CarPlay and Android Auto.
- Unplugging a phone clears its "Allow" or error screen, and plugging it in again after Disconnect
  connects it.
- The VPN "Allow" button for wired CarPlay works.
- Wireless Android Auto 17.8: CarLink completes the hands-free Bluetooth link the phone now
  requires before it starts.
- Steering-wheel buttons: Settings › Car › Steering-wheel buttons lets you press a button and use
  it for the voice assistant, answering or ending a call, play/pause, next or previous, in both
  CarPlay and Android Auto.
- Android Auto keeps its full layout with media controls on short screens when the screen density
  is automatic, and offers a widescreen layout option for ultrawide screens.
- After a CarPlay call ends, music and navigation sound come back reliably.
- If Android loses a phone's pairing, Home says so and opens Bluetooth settings to pair again.
- A warning when the stereo's own phone link may take the microphone during a call.

## [1.0.4] - 2026-10-19

- CarPlay on iOS 27 with sound but a black screen: CarLink now offers "Direct video output" (also in
  Settings › Display › Advanced) and can turn it on and reconnect in one tap.
- Wireless Android Auto on stereos whose Bluetooth is a separate module (FYT, ZLink and similar),
  as an experimental option under Settings › Connection › Show advanced.
- CarLink opens when the car's ignition wakes the stereo, not only after a full reboot.
- Android 17: Android Auto keeps its sound and microphone when it starts while another app is open.
- Both engines updated (CarPlay engine DiPlay 0.2.21, Android Auto engine DiAuto 0.3.12): wired
  CarPlay retries by itself, music controls respond on time again, steadier Wi-Fi Direct, and
  exiting Android Auto on the phone no longer reconnects it.

## [1.0.3] - 2026-10-19

- CarLink no longer refuses to connect when "Display over other apps" isn't allowed. That
  permission is only needed for the floating switcher, which falls back to an in-app prompt.
- Motorcycles: Indian two-wheeler makes (Hero, Honda, TVS, Bajaj, Royal Enfield and more) in the
  brand picker.
- Shared logs and GitHub reports leave out routine screen switches, so the useful lines fit.

## [1.0.2] - 2026-10-15

- Faster and smoother on low-end stereos: CarLink now also checks the graphics chip and CPU speed,
  so stereos with a weak GPU get the lighter look automatically (cold start about 35% faster on a
  test setup like a Unisoc UIS8581A stereo).
- Pre-compiled start-up code for a quicker first launch.
- The connecting animations redraw without rebuilding the screen.
- On stereos with little memory and no Android phone set up, the Android Auto engine is no longer
  started in advance, saving memory.

## [1.0.1] - 2026-10-15

- Stereos whose Bluetooth is a separate module (common on FYT and similar units) are now
  recognised. CarLink says plainly that wireless isn't available there yet and to use a USB
  cable, instead of asking you to re-pair, and Diagnostics shows what it found.
- Report on GitHub: one tap in Diagnostics, or on a failed connection, opens a new issue with
  the error, device details and the relevant log lines already filled in.
- CarPlay engine updated (DiPlay 0.2.19): H.264 video on stereos without a hardware HEVC
  decoder, steadier music, clearer Bluetooth errors.
- The CarPlay menu matches CarLink's light or dark theme, has larger buttons and no longer shows
  settings CarLink manages for you.
- Passwords are now removed from shared logs as well as addresses.

## [1.0.0] - 2026-10-10

The first public release of CarLink: CarPlay and Android Auto in one app for Android car
stereos, tablets and phones used as the car's display.

- Plug in or connect your phone: an iPhone gets CarPlay, an Android phone gets Android Auto.
  CarLink tells them apart by itself.
- Works over USB and wirelessly. Wireless connections use Wi-Fi Direct by default, with no router
  or hotspot needed; the car's own hotspot and the same Wi-Fi network are options.
- One Home screen with one status and one action, a step-by-step view while connecting, and a
  plain-language explanation with a one-tap fix when something is wrong.
- Settings shared by both engines (picture, interface size, day and night, driving side, sound,
  connection method), plus every engine option under Show advanced.
- A floating switcher over CarPlay and Android Auto to change phones or return to CarLink.
- First-time setup that walks through permissions, your car's brand (popular makes sold in India,
  and more; BYD adds its DiLink extras) and pairing your phone.
- Diagnostics with device checks and a shareable connection log.
- Large, glanceable controls on car screens; phone and tablet sizes elsewhere; dark and light.
  A lighter look for slow head units.
- A 16 MB download that starts quickly on low-end stereos.
- Updates itself from GitHub Releases: it asks before downloading and checks every download
  before installing it.

CarPlay is experimental and not Apple-certified: it may stop working after an iOS update.
