# المهمة 12: شريط التنقّل المفتوح بشكل بيضاوي، بين شريط الإشعارات وأسفل الشاشة بنفس المسافة

على `release/cs75-2.5.1` بعد المهمة 11. رقم البناء يقرّره صاحب المشروع.

## قرار صاحب المشروع (2026-12-18)
شريط التنقّل لما ينفتح (الأزرار الخمسة: رجوع، الرئيسية، التطبيقات، CarLink، إعدادات أندرويد) يصير:
1. **بيضاوي:** طرفاه فوق وتحت نصف دائرة.
2. **يبدأ تحت شريط الإشعارات**، ويترك **نفس المسافة من الأسفل**.
3. **ملاصق لحافة الشاشة** مثل الحين.
4. **المسافة تنحسب آلياً** من النظام، بدون رقم ثابت يخص هذه الشاشة.

وافق على محاكاة مرسومة لهذا الشكل: `docs/images/cs75-nav-bar-pill-mock.png` (المقاسات فيها تقريبية). هذا طلب شكل من صاحب المشروع، وما وراه عطل في سجل.

## الوضع الحين (الكود)
في `app/src/main/java/com/carlink/app/switcher/Cs75NavigationOverlay.kt`، الدالة `addEdge`، لما `expanded` صح:
- **الخلفية:** `GradientDrawable` أسود، و`cornerRadius = dp(12)`، و`setPadding(0, dp(4), 0, dp(4))`.
- **العرض:** `heightPixels * 0.115f`.
- **الارتفاع:** `NavigationBarReplay.stripHeight(expanded = true, …)`، يرجّع `MATCH_PARENT`، فالشريط ياخذ طول الشاشة كامل، ويدخل تحت شريط الإشعارات، ويلصق بأسفل الشاشة.
- **المكان:** `gravity = CENTER_VERTICAL or LEFT/RIGHT`، و`y = 0`.

## المطلوب

### 1. دالة نقية للمقاسات (في `NavigationBarReplay.kt` أو ملف صغير جنبه)
```kotlin
internal object NavigationBarPill {
    /** Top and bottom gap of the open bar: the system's status bar height, or 24 dp when it has none. */
    fun gap(statusBarHeight: Int, density: Float): Int =
        if (statusBarHeight > 0) statusBarHeight else (24 * density).roundToInt()

    /** The open bar's height: the real screen height less the same gap above and below, never below its width. */
    fun height(realScreenHeight: Int, gap: Int, width: Int): Int =
        maxOf(width, realScreenHeight - 2 * gap)

    /** Half the width, so each end is a half circle. */
    fun radius(width: Int): Float = width / 2f

    /** Inner padding above the first button and below the last, so no icon sits on the curve. */
    fun endPadding(width: Int, minimum: Int): Int = maxOf(minimum, (width / 4f).roundToInt())
}
```
الأسماء والمكان لك، بس خلّها نقية وقابلة للاختبار مثل `NavigationBarReplay.stripHeight`.

### 2. ارتفاع شريط الإشعارات من النظام
```kotlin
val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
val statusBarHeight = if (id > 0) service.resources.getDimensionPixelSize(id) else 0
```
- هذا الارتفاع المسجّل في النظام، فيبقى نفسه **حتى لو شريط الإشعارات مخفي**.
- **لا تستخدم insets النافذة:** تكون صفر لما الشريط مخفي، فيتغيّر شكل الشريط.

### 3. في `addEdge`، للشريط المفتوح فقط
- **الخلفية:** `cornerRadius = NavigationBarPill.radius(width)`، و`setPadding(0, endPadding, 0, endPadding)`، و`endPadding` بحد أدنى `dp(4)`.
- **الارتفاع:** `NavigationBarPill.height(realScreenHeight(manager), gap, width)` بدل `MATCH_PARENT`.
- **المكان:** يبقى `CENTER_VERTICAL` و`y = 0`، وأضف `FLAG_LAYOUT_IN_SCREEN` لنافذة الشريط المفتوح فقط، عشان التوسيط يكون على الشاشة الحقيقية كاملة. كذا تطلع المسافة فوق مثل المسافة تحت.
- **العرض:** ما يتغيّر (`heightPixels * 0.115f`)، والشريط يبقى ملاصق للحافة (بدون `x`).

### 4. ما يتغيّر
- **الشريحة المقفلة (6dp):** طولها، ومكانها، وسلوكها وقت CarPlay وAndroid Auto (`PROJECTION_EDGE_HEIGHT_FRACTION`).
- **`GestureColumn`:** السحب للفتح والقفل، وإعادة تمرير اللمس للتطبيق اللي تحت (`replay`).
- **الأزرار الخمسة:** ترتيبها، وأيقوناتها، وأفعالها (`NavigationBarButtons`).
- **إعداد الشريط والحافة اللي يظهر عليها** (`NavigationBarPreference`، `NavigationBarEdgePolicy`).
- **كل شي خارج `Cs75NavigationOverlay.kt`**، ما عدا الدالة النقية واختبارها.

## شرط صاحب المشروع: ولا أثر سلبي
- التغيير في شكل الشريط المفتوح ومقاسه فقط.
- **لا تلمس أي سلوك لمس** ولا الشريحة المقفلة.
- لو `status_bar_height` مو موجود في النظام: 24dp.
- لو الشاشة قصيرة جداً: الارتفاع ما ينزل تحت عرض الشريط.

## الاختبارات
`NavigationBarPillTest` (أو داخل `NavigationBarReplayTest`):
- `gap`: يرجّع ارتفاع النظام لما يكون > 0، و24dp لما يكون 0.
- `height`: `720 - 2*gap`، وما ينزل تحت العرض لما الشاشة قصيرة.
- `radius`: نص العرض.
- `endPadding`: ربع العرض، وما ينزل تحت الحد الأدنى.

ولو معرض اللقطات (`SwitcherEntries.kt`) يرسم الشريط المفتوح، حدّثه بنفس الخلفية والفراغ عشان اللقطة تطابق.

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
1. افتح الشريط من الحافة على الشاشة الرئيسية:
   - طرفاه نص دائرة.
   - يبدأ تحت شريط الإشعارات مباشرة، والمسافة من تحت نفسها.
   - الأزرار الخمسة كلها ظاهرة وما تلمس الانحناء.
2. نفس الشي وشريط الإشعارات مخفي: نفس الشكل والمسافات.
3. وقت Android Auto وCarPlay: الفتح والقفل بالسحب، والضغط على الخريطة جنب الحافة، كلها زي قبل.
4. صورة للشريط مفتوح لصاحب المشروع.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
