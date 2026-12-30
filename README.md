<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/carlink-box-mark-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/carlink-box-mark-light.svg">
  <img alt="CarLink Box Lite logo" src="docs/assets/carlink-box-mark-light.svg" width="130">
</picture>

# CarLink Box Lite

**CarPlay and Android Auto in one app, for older car head units with Android 4.4 and newer.**

**CarPlay و Android Auto في تطبيق واحد، لشاشات السيارات القديمة من أندرويد 4.4 وأحدث.**

[![Android](https://img.shields.io/badge/Android-4.4%2B-3DDC84?logo=android&logoColor=white)](#requirements)
[![Languages](https://img.shields.io/badge/languages-11-8A2BE2)](#features)

[Features](#features) · [Requirements](#requirements) · [Install](#install) · [Contact](#contact) · [Credits](#credits) · [العربية](#العربية) · [简体中文](README.zh-CN.md)

</div>

This branch is **CarLink Box Lite**, for older head units: the look and options of the official app, as far as the hardware allows, on Android 4.4 and newer. If your head unit has Android 7.1 or newer, the [official edition](https://github.com/0nezar0/carlink-releases/releases) suits it better.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/home-en.png" alt="Home"></td>
    <td width="50%"><img src="docs/screenshots/settings-en.png" alt="Settings"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/changan-en.png" alt="Features for Changan and similar cars"></td>
    <td><img src="docs/screenshots/android-auto-en.png" alt="Waiting for Android Auto"></td>
  </tr>
</table>

The pictures come from the app's tests on a computer, not from a car.

## Features

- **CarPlay and Android Auto in one app**, by cable or wirelessly, with automatic phone detection.
- **Adapters:** AutoKit (such as the Carlinkit CPC200) without its own app, and AI Box.
- **Wireless ways:** the same Wi-Fi (or a wired network), the car hotspot and Wi-Fi Direct. Automatic picks between them.
- **Android Auto head unit server:** when “Start head unit server” is on in the phone's Android Auto developer settings and both are on the same network, CarLink Box Lite also connects through it, without Bluetooth.
- **Floating panel:** change phone, dimmer and interface size, with a custom size in percent.
- **Music:** can start again when the phone returns or after the voice assistant (optional), and is lowered during directions.
- **Changan and similar cars:** hides the floating status bar on systems that support it, and a navigation bar opens with a swipe from the screen's edge on any car. Both need the Accessibility permission.
- **Steering-wheel keys**, day and night, settings backup, a diagnostics screen and a report.
- **Android Auto on the screen itself**, without a phone, if the Android Auto app is installed there.
- **11 languages.**

## Requirements

- **The display:** Android 4.4 or newer on an ARM processor, 32 or 64 bit. Some head units show a newer Android number than they really have.
- **The phone:** an iPhone (CarPlay) or an Android phone (Android Auto), with a data cable, or Bluetooth and Wi-Fi.

Some features depend on the head unit's Android version and hardware, so not everything works on every old unit. **The cable is the safest start.**

## Install

1. Copy the APK to the head unit, not the phone, and install it. Allow unknown sources if asked.
2. Open CarLink Box Lite and answer the first-run questions.
3. Plug the phone in, or pick CarLink from the phone's Bluetooth list for wireless.

The package is `com.carlink.app.legacy`, so it installs beside the official edition.

## CarPlay notice

This is **not an Apple- or Google-certified product**. Ready-made APKs carry an experimental CarPlay accessory identity recovered from public firmware, and there is no guarantee that CarPlay keeps working after an iOS update. This source does not contain those files; a build without them cannot authenticate CarPlay.

## Contact

Report a problem in [GitHub issues](https://github.com/0nezar0/carlink-releases/issues). Say which Android version, head unit, phone and way of connecting you use, and look through the diagnostic report before you attach it.

## Credits

- [CarLink](https://github.com/F-e-n-y-x/CarLink) by **F-e-n-y-x**: the base of the official edition, and of parts of this one.
- [DiPlay Legacy](https://github.com/chery-coder/DiPlay-Legacy-Android) by **chery-coder**: the engine that runs on old Android.
- [DiPlay](https://github.com/shihabal3amri/DiPlay) and [DiAuto](https://github.com/shihabal3amri/DiAuto) by **shihabal3amri**, [xcertplay](https://github.com/shilapi/xcertplay) and [Open Headunit](https://github.com/michaelreid/OpenHeadunit).

## Licence

The CarPlay engine is under the [GNU GPL-3.0](LICENSE). The Android Auto receiver and the code from CarLink are under the [GNU AGPL-3.0](docs/licenses/DiAuto-AGPL-3.0.txt). All notices are in [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md); keep them when you share changes.

CarPlay is a trademark of Apple Inc. and Android Auto is a trademark of Google LLC. This project has no connection with either company.

## For developers

`:mobile` is the app. Run `./gradlew :mobile:assembleDebug` to build it, and `./gradlew :common:testDebugUnitTest :shared:testDebugUnitTest` for its tests. Changes to the engine are listed in [docs/VENDOR_CHANGES.md](docs/VENDOR_CHANGES.md).

---

<div dir="rtl">

## العربية

هذا الفرع هو **CarLink Box Lite** للشاشات القديمة: نفس شكل التطبيق الرسمي وخياراته قدر الإمكان، ويشتغل على أندرويد 4.4 وأحدث. إذا شاشتك أندرويد 7.1 أو أحدث، فالأنسب لك [النسخة الرسمية](https://github.com/0nezar0/carlink-releases/releases).

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/home-ar.png" alt="الشاشة الرئيسية"></td>
    <td width="50%"><img src="docs/screenshots/settings-ar.png" alt="الإعدادات"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/changan-ar.png" alt="مزايا شانجان ومثيلاتها"></td>
    <td><img src="docs/screenshots/android-auto-ar.png" alt="شاشة انتظار Android Auto"></td>
  </tr>
</table>

الصور من اختبارات التطبيق على الكمبيوتر، مو من السيارة.

### الميزات

- **CarPlay و Android Auto في تطبيق واحد:** بالسلك أو لاسلكياً، والتطبيق يعرف نوع الجوال لحاله.
- **القطع:** AutoKit (مثل Carlinkit CPC200) بدون تطبيقها، و AI Box.
- **طرق الاتصال اللاسلكي:** نفس الواي فاي (أو الشبكة السلكية)، ونقطة اتصال السيارة، و Wi-Fi Direct، والتلقائي يختار بينها.
- **خادم الوحدة الرئيسية لـ Android Auto:** إذا كان «Start head unit server» شغّال في الجوال والاثنين على نفس الشبكة، يتصل عن طريقه أيضًا بدون بلوتوث.
- **النافذة العائمة:** تبديل الجوال، والتعتيم، وحجم الواجهة مع حجم مخصص بالنسبة المئوية.
- **الموسيقى:** ترجع تشتغل إذا رجع الجوال أو بعد المساعد الصوتي (اختياري)، وتنخفض وقت إرشادات الطريق.
- **شانجان ومثيلاتها:** إخفاء شريط الحالة العائم في الأنظمة اللي تدعمه، وشريط تنقّل يفتح بالسحب من حافة الشاشة على أي سيارة. الاثنين يحتاجون إذن إمكانية الوصول.
- **أزرار المقود**، ووضع الليل والنهار، والنسخ الاحتياطي للإعدادات، وشاشة تشخيص وتقرير.
- **Android Auto على الشاشة نفسها** بدون جوال، إذا كان تطبيق Android Auto مثبتاً عليها.
- **11 لغة.**

### المتطلبات

- **الشاشة:** أندرويد 4.4 أو أحدث بمعالج ARM (32 أو 64 بت). بعض الشاشات تعرض رقم أندرويد أحدث من الحقيقي.
- **الجوال:** آيفون لـ CarPlay أو جوال أندرويد لـ Android Auto، بسلك ينقل البيانات، أو بالبلوتوث والواي فاي.

بعض الميزات تعتمد على إصدار الشاشة وقطعها، فما كل شاشة قديمة يشتغل عليها كل شيء. **السلك أضمن بداية.**

### التثبيت

1. انقل ملف APK إلى شاشة السيارة (مو الجوال) وثبّته، واسمح بالتثبيت من مصادر غير معروفة إذا طلبت الشاشة.
2. افتح CarLink Box Lite وجاوب على أسئلة أول تشغيل.
3. وصّل الجوال بالسلك، أو اختره من بلوتوث الجوال للاتصال اللاسلكي.

اسم الحزمة `com.carlink.app.legacy`، فتقدر تثبّته بجانب النسخة الرسمية.

### تنبيه CarPlay

التطبيق **غير معتمد من Apple أو Google**. نسخ APK الجاهزة فيها هوية ملحق تجريبية لـ CarPlay مستخرجة من برنامج ثابت منشور، وما فيه ضمان أن CarPlay يستمر بعد تحديثات iOS. الكود هنا ما يحتوي هذه الملفات، والبناء منه بدونها ما يشغّل مصادقة CarPlay.

### التواصل

للإبلاغ عن مشكلة: [مسائل GitHub](https://github.com/0nezar0/carlink-releases/issues). اذكر إصدار أندرويد ونوع الشاشة والجوال وطريقة الاتصال، وراجع تقرير التشخيص قبل إرفاقه.

### شكر وتقدير

- [CarLink](https://github.com/F-e-n-y-x/CarLink) للمطوّر **F-e-n-y-x**: أساس النسخة الرسمية، ومنه أجزاء من هذه النسخة.
- [DiPlay Legacy](https://github.com/chery-coder/DiPlay-Legacy-Android) للمطوّر **chery-coder**: المحرّك اللي يخلّي التطبيق يشتغل على الأندرويد القديم.
- [DiPlay](https://github.com/shihabal3amri/DiPlay) و[DiAuto](https://github.com/shihabal3amri/DiAuto) للمطوّر **shihabal3amri**، و[xcertplay](https://github.com/shilapi/xcertplay)، و[Open Headunit](https://github.com/michaelreid/OpenHeadunit).

### الرخصة

محرّك CarPlay برخصة [GNU GPL-3.0](LICENSE)، ومستقبِل Android Auto والأجزاء المأخوذة من CarLink برخصة [GNU AGPL-3.0](docs/licenses/DiAuto-AGPL-3.0.txt). كل الإشعارات في [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md)، فحافظ عليها إذا نشرت تعديلاتك.

CarPlay علامة تجارية لشركة Apple Inc.، و Android Auto علامة تجارية لشركة Google LLC. لا علاقة لهذا المشروع بأي من الشركتين.

</div>
