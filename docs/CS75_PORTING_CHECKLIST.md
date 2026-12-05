# قائمة تعديلات CarLink شانجان CS75 Plus لنقلها إلى نسخة المطور الجديدة

أُعدّت في 5 ديسمبر 2026 من مقارنة `main` في `0nezar0/CarLink-Changan` (`37075c41`، نسخة 2.0.1) مع
`v1.0.18` من المطور الأصلي `F-e-n-y-x/CarLink`. الفرق: **529 ملف**، منها 46 ملف في المحركين.

القائمة تصف **ما هو موجود في الكود الآن**، لا تاريخ التجارب. التعديلات اللي جربتها ثم شلتها
مذكورة في القسم الأخير حتى لا تُنقل بالغلط.

طريقة الاستخدام: لكل بند مربع ☐. علّمه لما تنقله وتجربه. الـ commits بين القوسين للرجوع لها
(`git show <hash>`).

---

## ⚠️ قبل كل شي: ملاحظتان

1. **نص ضائع في `CHANGELOG.md` و `docs/VENDOR_CHANGES.md` (تم إصلاحه).** في `d97787a9` و `bb9bb9b6`
   (30 نوفمبر) انكتبت نسخة مختصرة من الملفين مكانهم، فضاعت سجلات v1.7.1 إلى v1.1 وحوالي 125 صف
   من ربوط المحركين. رجعت في فرع `fix/restore-truncated-docs` (`8224bde0`)، وهو مدموج في
   `merge/upstream-fixes`. ادمجه في `main` قبل النقل، لأن `VENDOR_CHANGES.md` هو دليل ربوط المحركين.
2. **فرع `merge/upstream-fixes`** فيه إصلاحات المطور (CommManager و ping و USB وأزرار Coagent)
   مع فرعك حق CarPlay. لو بنيت على 1.0.19، أغلب هذي بتكون فيها أصلاً. الخاص فيك منه هو
   تعديلا `AndroidMediaSink` (المكالمات كصوت أغاني: `d50b9fd5` و `661785e3`).

---

## 1. هوية السيارة والإعدادات الافتراضية

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | إدخال **Changan CS75 Plus 2023** في قائمة الماركات (`CHANGAN_CS75_PLUS`)، وشانجان العامة ترجع للسلوك العادي مع ترحيل مرة واحدة | `settings/CarBrand.kt`, `docs/CS75_PLUS_CHANGES.md` §1-§3 | v1.6.x |
| ☐ | شعار شانجان في الإعدادات وعلى زر "الرجوع للسيارة" في CarPlay، لـ CS75 Plus وشانجان العادية | `connection/CarPlayCarButton.kt`, `docs/CHANGAN_LOGO.md` | `57df450f` |
| ☐ | **عرض CarPlay وكثافة شاشة Android Auto على تلقائي** لـ CS75 Plus (بدل 400 mm و 200 dpi) مع ترحيل مرة واحدة. يحتاج ربط في DiPlay: القيمة 0 تعني تلقائي | `settings/Cs75ProjectionDefaults.kt`, DiPlay `AirPlayDisplaySettings.kt` و `AirPlayPersistence.kt` | `4071ca3b` (2.0.0) |
| ☐ | HEVC شغال دائماً في CS75 Plus إلا إذا السائق طفّاه. الاختيار اليدوي يغلب "تلقائي" | `settings/HevcChoice.kt` | `b130929c`, `0749a8f2` |
| ☐ | سؤال HEVC (نعم/لا) مرة وحدة للسيارات الثانية، مع ملاحظة الشاشة السوداء | `ui/HevcPrompt.kt` | `f212477e` |
| ☐ | مفتاح HEVC سريع في لوحة الفقاعة العائمة | `ui/switcher/SwitcherPanel.kt` | `5f645584` |
| ☐ | **سؤال أول تشغيل**: "هل سيارتك شانجان CS75 Plus 2023؟". يظهر بعد التثبيت وبعد مسح البيانات. "نعم" تشغّل شريط التنقل وإخفاء شريط الحالة وتفتح إعدادات إمكانية الوصول | `ui/Cs75FirstLaunchPrompt.kt` | `2bc505ae`, `df1efa13` |
| ☐ | الصوت عبر بلوتوث السيارة افتراضي للكل (ترحيل مرة وحدة) | `settings/BluetoothAudioDefaultMigration.kt` | v1.6.5 |
| ☐ | الوضع الداكن افتراضي لشاشات CarLink (ترحيل مرة وحدة) | `ui/DarkThemeDefaultMigration.kt` | v1.6.5 |
| ☐ | نقطة اتصال السيارة: التشغيل التلقائي مفعّل افتراضياً | `UnifiedSettings.kt` | `1f3516d0` |

## 2. شريط التنقل وشريط الحالة (واجهة السيارة)

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **شريط التنقل** فوق CarPlay و Android Auto: مفعّل افتراضياً لكل السيارات، و"Off" الصريح يُحفظ. اختيار الحافة (يمين أو يسار أو الاثنين، الافتراضي الاثنين). شريط السحب 6 dp، والحافة غير المستخدمة ما تلتقط اللمس | `switcher/Cs75NavigationOverlay.kt` (462 سطر), `res/values/carlink_cs75_navigation.xml` | `97a848f1`, `c0762da9`, `bb9bb9b6`, `4ee8ecef` |
| ☐ | أيقونة CarLink في الشريط تفتح الشاشة الرئيسية (`getLaunchIntentForPackage`)، والزر اللي جنبها يفتح إعدادات أندرويد | `Cs75NavigationOverlay.kt` | `e5d64693` |
| ☐ | زر **رجوع** في الشريط يرسل Back لـ Android Auto بنفس مسار المفتاح المتعلَّم. ولو الجوال للحين ما يستقبل، يرجع لـ Back النظام. يحتاج ربط في DiAuto | `Cs75NavigationOverlay.kt`, DiAuto `HeadUnitIntent.kt` (`NavigationBarBackIntent`), `AapBroadcastReceiver.kt`, `CommManager.sendBackKeyToProjection`, `aap/ProjectionKeyPolicy.kt` | `389eec83`, `31349412` |
| ☐ | إرجاع سحب شريط التنقل أثناء الإسقاط، وشيل إعداد الهامش العلوي | | `e26ad7dd` |
| ☐ | **إخفاء شريط حالة السيارة** (FceSystemUI): Off، أو كل التطبيقات ما عدا الشاشة الرئيسية، أو تطبيقات مختارة. يشتغل عن طريق خدمة إمكانية الوصول والبث الخاص بالسيارة | `switcher/FceBarAccessibilityService.kt`, `switcher/FceSystemBar.kt`, `settings/HideCarStatusBarMode.kt`, `switcher/InstalledAppsActivity.kt`, `ui/settings/LaunchableApps.kt`, `AndroidManifest.xml` | `1f3516d0`, §4-§6 في `CS75_PLUS_CHANGES.md` |
| ☐ | أيقونات أكبر في قائمة التطبيقات المثبتة | `InstalledAppsActivity.kt` | `622dba9d` |
| ☐ | إخفاء شريط الحالة **داخل CarLink فقط** (immersive sticky، تجريبي). مخفي في قسم شانجان | `ui/AppImmersiveStatusBar.kt` | `897de494`, `63b48526` |
| ☐ | قسم **إعدادات شانجان** في الإعدادات، و**مزايا إضافية** لباقي السيارات: إخفاء شريط السيارة مع منتقي التطبيقات وحالة إمكانية الوصول، واختصار إعدادات إمكانية الوصول (يظهر بدون ماركة، ومخفي في CS75 Plus لأن عنده قسمه) | `ui/settings/SettingsChangan.kt`, `SettingsPages.kt` | `b8d82ee1`, `c8d51a05`, `76c43259`, `6620bea7` |

## 3. اللغة والترجمة

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **منتقي اللغة** (الإعدادات › عام › اللغة)، يشمل شاشات CarPlay و Android Auto. على Android 13+ يستخدم لغة التطبيق من النظام، وعلى الأقدم يلف الـ context | `settings/AppLanguage.kt`, DiPlay `AppLocale.kt`, DiAuto `utils/LocaleHelper.kt` | `63c36c0e` |
| ☐ | **العربية كاملة** (RTL) لكل شاشات CarLink وعناصر تحكم المحركين | كل `values-ar/` (38 ملف، والمطور ما عنده عربي لـ CarLink) | `2cf44b81`, `48206503` |
| ☐ | "إظهار الإعدادات المتقدمة" مترجمة لكل اللغات (ar, de, es, fr, hu, it, ms, pt, tr, zh-CN) | `carlink-core/res/values*/carlink_advanced_settings.xml`, `settings/AdvancedSettings.kt` | `8ef88a60` |
| ☐ | نصوص DiPlay الناقصة في de/fr/hu/ms/pt (42 نص لكل لغة) مع اختبار `SettingsTranslationsTest` | | `535debbd` |
| ☐ | عنوان "الماركات الشائعة" محايد في كل اللغات | | `0061b3f8`, `759e7e96` |

## 4. Android Auto: الاتصال (مهم، يحتاج تجربة على السيارة)

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **بحث موحد عن خادم الوحدة الرئيسية** (5277) في كل طرق الاتصال اللاسلكية. "Head unit server" و "Native Android Auto" ما عادوا خيارات منفصلة، مع ترحيل للإعداد المحفوظ وللنسخ الاحتياطية. لو بلوتوث الشاشة ما يصلح أو الطريق المختار ما يبدأ، يتصل عن طريق الخادم وحده | DiAuto `aap/AapService.kt` (`startDiscovery`, `serverOnly`), `connection/NetworkDiscovery.kt`, `aap/HeadUnitServerProbePolicy.kt`, `connection/aa/AaSessionSettings.kt` | `15e1b682` (2.0.1)، قسم v2.0.1 في `VENDOR_CHANGES.md` |
| ☐ | عنوان الجوال اللي يكتبه السائق يُجرَّب في كل الطرق اللاسلكية، بس إذا كان على الشبكة المحلية | `NetworkDiscovery.kt` | 2.0.1 |
| ☐ | **الخادم العالق يفشل فوراً** في كل الطرق، مع رسالة "أوقف الخادم وشغّله على الجوال" | `connection/aa/AaSessionTracker.kt`, `diagnostics/` | `6e5a5d95`, `a2dc3961`, `7d86361c` |
| ☐ | إعادة التهيئة ما تقطع مسح الخادم أثناء التسليم، وما يعيد تسليح وضع تسلّح قبل لحظات | DiAuto `aap/WirelessReinitPolicy.kt` | `a102dc94` |
| ☐ | إعادة تسليح مستمع 5288 ومستمعات البلوتوث لما تموت (بنفس الـ cooldown) | DiAuto `connection/AaListenerRecoveryPolicy.kt`, `AapService.kt` | `d77e8a75`, `7df70152` |
| ☐ | زر "فتح إعدادات Android Auto" يظهر بس إذا الشاشة فيها Android Auto أصلي | | `6ed4bbfd` |
| ☐ | **تنظيف جلسة CommManager** (`cancelChildren` بدل `cancel`). انحذف عندك في `113c4010`، وموجود في فرع `fix/upstream-aa-usb-ports`، وعند المطور في `884ccc77` | DiAuto `connection/CommManager.kt` | `97d4661c` |

## 5. البلوتوث وصوت المكالمات في Android Auto (يحتاج تجربة على السيارة)

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **إرجاع رابط المكالمات (HFP) لبلوتوث السيارة** بعد إيقاظ الجوال بالبلوتوث، حتى أثناء جلسة شغالة. محاولات استرجاع بعد 2 و6 و15 ثانية، وتتخطى المصافحة والتسليم والمكالمة | DiAuto `aap/HandsFreeRestorePolicy.kt`, `utils/BluetoothHelper.kt`, `AapService.kt` | `5b7de704`, `3eae56b1`, `5c9ea2f0` |
| ☐ | لو جوال ثاني ماسك رابط المكالمات، ينتظر بدل ما ياخذه | | `d251a2d1` |
| ☐ | **ما ياخذ روابط بلوتوث الجوال الموجودة** عشان يوقظه. يفتح إيقاظ بس إذا ما فيه رابط مكالمات ولا رابط ثاني | DiAuto `aap/BluetoothWakePolicy.kt`, `NativeAaHandshakeManager.kt` | `6b64ac21`, `0111abf3` |
| ☐ | **تصنيف الجوال بالبلوتوث** حسب طريقة v1.6.5: ما يخمّن أندرويد من سجلات SDP العامة، ويسأل إذا ما هو متأكد. والمطور غيّر هذا في `0b89bd22` | `detect/PhoneClassifier.kt`, `detect/PhonesRepository.kt` | `38f96a2e`, `c799327f`, `f037b216` |
| ☐ | أزرار الوسائط تبقى لجلسة Android Auto (تجربة تسليمها لمشغّل السيارة **انشالت**) | `AapService.kt` | `5fdabaa3` |

## 6. CarPlay

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **IPv4 فقط** على نقطة اتصال السيارة، ونقطة اتصال الآيفون، وSame Wi-Fi، لكل الشاشات. تغيّر IPv6 ما يعيد التشغيل، والـ sockets تربط على `0.0.0.0` بدل `::`. ومعه بطاقة "IPv4 فقط / إجباري" في التشخيص | DiPlay (عدة ملفات), `diagnostics/` | `9601606e`, `ee9356b0`, `4447c29b` |
| ☐ | Same Wi-Fi: مرحلة الربط تنتظر 30 ثانية، وتوقّف الربط يعيد نفس الطريق بدل ما يعيد ضبط Wi-Fi Direct | `SessionManager.kt` / StallPlaybook | `f4a70060` |
| ☐ | تعديلات SafeArea و LiveVideoMeter و VideoDecodeQueue | DiPlay `airplay/SafeArea.kt`, `media/LiveVideoMeter.kt`, `media/VideoDecodeQueue.kt` | `1a73e880` (مزامنة v1.6.6) |
| ☐ | **المكالمات كصوت أغاني** ما تمر على فحوصات الأغاني: التوقف، وإعادة التشغيل، وضبط التزامن | DiPlay `media/AndroidMediaSink.kt` | `d50b9fd5`, `661785e3` (فرعا اليوم) |
| ☐ | شيل `targetSdk = 37` من مكتبة DiPlay `:shared` | DiPlay `shared/build.gradle` | `9d7620fa` |

## 7. الأداء والصورة

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **Lite mode** (Off / تلقائي / دائماً) للمعالجات الضعيفة: 30 fps بنفس الدقة، مع مراقب يفعّله تلقائياً للجلسة الجاية لما المحلل يتأخر | `settings/LiteMode.kt`, `connection/LiteModeMonitor.kt`, `docs/LOW_END_PERFORMANCE.md`, DiAuto `decoder/VideoDecoder.kt` | `34332d6d` |
| ☐ | تذكّر مفاتيح سطح الفيديو اللي فعّلها CarLink في المحركين (`direct_video_output` و `view-mode`) عشان تنطفي لما يطفي Lite mode | `connection/VideoSurfaceMemory.kt` | `1a73e880` |

## 8. التشخيص والسجلات

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **QR للسجل الكامل**: يفتح السجل على الجوال من نفس الشبكة بدون إنترنت، والرابط مع التوكن هو المفتاح الوحيد. وإخفاء كلمات المرور والأسماء والأرقام التسلسلية من النسخ | `ui/diagnostics/FullLogQr.kt`, `diagnostics/FullLogOnPhone.kt` | `531c1a24`, `b5e04e86` |
| ☐ | **حالة الاتصال المباشرة** (فيديو وصوت وWi-Fi) في التشخيص، مع لقطة من عملية `:aa` للعملية الرئيسية | `diagnostics/ConnectionStatus.kt`, `app/diagnostics/ConnectionStatusCollector.kt`, `diagnostics/AaMediaSnapshotStore.kt`, DiAuto `HostMediaSnapshot.kt` | `1a73e880` |
| ☐ | تسمية انقطاع الجلسة صح ("انقطع الاتصال أثناء الجلسة")، وتسجيل إعادة تشغيل عملية المحرك (pid جديد) | `AaSessionTracker.kt` | `6e5a5d95`, `39fc1fef` |
| ☐ | تقارير GitHub والإبلاغ عن مشكلة تروح لـ `0nezar0/carlink-releases` بدل مستودع المطور | `GitHubIssueReport.kt`, `ReportProblem.kt`, `ConnectionLog.kt` | |

## 9. التحديث داخل التطبيق والإصدارات

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | **تثبيت يدوي احتياطي** لما الشاشة تمنع PackageInstaller بصمت: الملف يبقى في Downloads/CarLink والحوار يعرض طريقة التثبيت | `update/UpdateInstaller.kt`, `update/UpdateFiles.kt`, `ui/update/UpdateDialog.kt` | `b82bdccb` |
| ☐ | التحديث من مستودعك `0nezar0/carlink-releases` (`ReleaseRepo.OWNER_REPO`) بدل مستودع المطور، واسم الملف `CarLink-CS75Plus2023-vX.Y.apk` مع `.sha256`، والمفتاح المثبّت حقك | `update/ReleaseInfo.kt`, `UpdateController.kt`, `AppVersion.kt` | |
| ☐ | الإصدار من Gradle properties (`carlink.versionName` و `carlink.versionCode` و `carlink.versionNameSuffix`) بدل `versionName` الثابت. ترقيم CS75 (10041 → 10094) لازم يظل **أكبر** من ترقيم المطور عشان التحديث يمشي | `app/build.gradle.kts` | |

## 10. CI والأدوات

| ☐ | التعديل | الملفات | المرجع |
|---|---|---|---|
| ☐ | بناء موقّع على Actions مع ملفات CarPlay MFi والمفتاح من الـ secrets، وفحص المُوقِّع، بدون رفع APK موقّع | `.github/workflows/build.yml` | `02b8a980`, `33517c39`, `f5340517` |
| ☐ | اختبارات الوحدات عند الطلب، وكاش Robolectric لكل job مع إعادة المحاولة | `.github/workflows/test.yml`, `scripts/ci/robolectric.sh` | `a631b0f1`, `239dea24`, `6f3c2dde` |
| ☐ | لقطات المعرض عربي وإنجليزي | `.github/workflows/screenshots.yml` | `1ffa5354`, `2d45846e` |
| ☐ | إيقاف إسناد Claude في الـ commits | `.claude/` | `acdc5993` |

## 11. التوثيق

| ☐ | الملف | ملاحظة |
|---|---|---|
| ☐ | `docs/CS75_PLUS_CHANGES.md` | السجل الكامل للتغييرات بالعربي (760 سطر) |
| ☐ | `docs/CS75_PLUS_COMBINED_NOTES_2026-11-30.md`, `docs/CS75_PLUS_V1.7.21_NOTES.md` | ملاحظات المشروع |
| ☐ | `docs/CHANGAN_LOGO.md`, `docs/changan/`, `docs/images/` | الشعار وصور إعداد نقطة الاتصال |
| ☐ | `docs/VENDOR_CHANGES.md` | الأقسام من "CarLink v1.7.8" فما بعد خاصة فيك. كل ربط `// CarLink` في المحركين لازم يكون له سطر |
| ☐ | `README.md` | أدوار المستودعات ورابط الموقع |

---

## ❌ لا تنقلها: تعديلات انشالت أو انرفضت

| التعديل | ليش |
|---|---|
| خيار اتصال "Native Android Auto" المنفصل (v1.7.25) و"Head unit server" كخيار | اندمجوا في البحث الموحد في 2.0.1 |
| فحص IPv4/IPv6 التلقائي (v1.6.6) | انشال في v1.7.8، والآن IPv4 إجباري |
| تجارب الاتصال v1.7.3 إلى v1.7.5 (fallback توقف الصورة، و30 ثانية، وlink-settling) | رجعت في v1.7.6، وما انرجع منها إلا IPv4 وSame Wi-Fi 30 ثانية |
| تسليم أزرار الوسائط لمشغّل بلوتوث السيارة (`1e32b834`) | انشالت في v1.7.35 |
| حماية الإيقاظ بعد ثلاث إخفاقات (v1.7.23 إلى v1.7.26) | انشالت في v1.7.32 |
| إعداد الهامش العلوي | انشال (`e26ad7dd`) |

---

## طريقة النقل المقترحة لما تطلع 1.0.19

1. اعمل فرع من `v1.0.19` حق المطور.
2. انقل بالترتيب: **1 و 3 و 10** (هوية وترجمة وCI، ما تأثر على الاتصال) ← **2** (الأشرطة) ←
   **8 و 9** ← **7** ← **6** ← **4 و 5** (الاتصال والبلوتوث، الأخطر).
3. قبل كل بند في المحركين، شيّك إذا المطور حل نفس المشكلة بطريقته في 1.0.19 (مثل
   `CommManager` وتصنيف البلوتوث).
4. جرّب البنود 4 و5 و6 على السيارة قبل أي إصدار.
