# المهمة 16: شاشة «سجل الاتصال»: أسطر سليمة تنعرض حمراء، والنص مقصوص ومتلخبط

على `release/cs75-2.5.1`، في كوميت أو أكثر، بعد المهمة 15 أو قبلها. رقم البناء يقرّره صاحب المشروع. **ما فيه أي تغيير في الاتصال أو الصوت.**

## الدليل
- **صور المالك** (التشخيص › سجل الاتصال، بالعربي، الشاشة 1920×720):
  - أسطر `audio stats` بالأحمر.
  - بداية الأسطر الإنجليزية مقصوصة من اليسار.
  - سطر `video stats` ترتيبه متلخبط.
- **سجل 20261218212158:**
  - 51 سطر `CP E  audio stats …` كلها سليمة: `dropped=0`، و`underruns=+0`، و`playing=true`.
  - 26 سطر `Video: video stats rx=٢٨٫٨fps …` فيها أرقام عربية.

## 1. الأحمر الغلط (`app/.../diagnostics/ConnectionLog.kt`، `diPlayLevel`)
- السبب: القاعدة `"error" in lower || "failed" in lower || "exception" in lower -> 'E'`. سطر `audio stats` فيه `writeErrors=0 lastWriteError=none`، فينحسب E، وينصبغ أحمر، ويطلع له أيقونة خطأ (`isProblem`).
- المطلوب: قبل القاعدة، شيل من `lower` أي عدّاد اسمه فيه error أو failed أو exception وقيمته صفر أو none. أمثلة:
  - `writeerrors=0`
  - `lastwriteerror=none`
  - `authfailures=0`
  - `decodererrors=+0`
- نفس فكرة `COUNTER_DELTA` الموجودة. مثلاً regex: `[a-z0-9]*(error|errors|failed|failures|exception)s?=(\+?0|none)\b`.
- عدّاد قيمته **مو صفر** (`writeErrors=3`) يبقى E مثل الحين.
- **اختبارات** (`ConnectionLogTest`):
  1. سطر `audio stats` حقيقي من السجل، فيه `writeErrors=0 lastWriteError=none`: المستوى null.
  2. نفس السطر بـ`writeErrors=3`: E.
  3. `authFailures=0`: null.
  4. سطر فيه `failed` كلمة عادية (`connect failed`): E، ما تغيّر.
  5. اختبارات `wired io` و`receivecounters` الحالية تبقى ناجحة.

## 2. النص من اليمين ومقصوص (`app/.../ui/diagnostics/DiagnosticsScreen.kt`، `LogRow`)
- السبب: الوقت ملفوف بـ`ltr(time)`، بس `line.text` لا. بالعربي الفقرة تاخذ اتجاه RTL، فالسطر الإنجليزي ينصف يمين وينقص من اليسار. ولما فيه أرقام عربية، الأجزاء تنعاد ترتيبها.
- المطلوب: نص السطر دايماً LTR ومحاذي يسار، مهما كانت لغة الواجهة:
  - `style = mono.merge(TextStyle(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left))`، ويقدر يحط `ltr(...)` كمان.
  - و`Modifier.fillMaxWidth()` على الـText، عشان يلتف داخل عرض البطاقة.
  - رأس السطر (النقطة، والوقت، والمصدر) يبقى مثل ما هو.
- **التحقق:**
  - مدخل في المعرض (`GalleryEntries.kt`، نفس شاشة التشخيص) **بالعربي على 1920×720**.
  - فيه سطر `audio stats` طويل، وسطر `video stats` فيه أرقام عربية.
  - ارفع الصورة في التقرير. لازم يبان كل سطر يبدأ من اليسار، وما فيه حرف مقصوص.

## 3. الأرقام العربية في `video stats` (`vendor/diplay/shared/.../media/VideoStats.kt`)
- السبب: `"…rx=%.1ffps…".format(…)` يستخدم لغة الجهاز، فبالعربي يطلع `٢٨٫٨`. هذا يلخبط العرض، ويكسر أي بحث في السجل.
- المطلوب: `.format(Locale.US, …)` (أو `Locale.ROOT`)، بتعليق `// CarLink`، وسطر في `docs/VENDOR_CHANGES.md`.
- شيك `decodeSummary()` وأي `format` ثاني يطلع في نفس السطر.
- **ما ندوّر على كل `format` في المحركين.** بس اللي طالع في السجل بأرقام عربية: `video stats` حسب سجل 20261218212158. لو لقيت غيره في السجلات المرفقة، اذكره في التقرير بدون ما تعدّله.
- **اختبار:** `VideoStats` بـ`Locale.setDefault(Locale("ar"))` يطلع `rx=28.8fps` (أرقام إنجليزية). رجّع اللغة الأصلية بعد الاختبار.

## ما يتغيّر
أي شي في الاتصال، والصوت، والمفاتيح، ونص السجل الكامل المُصدَّر (إلا أرقام `video stats`).

`dev.sh test` أو GitHub Actions كاملة: 0 فشل.

## التجربة في السيارة
- التشخيص › سجل الاتصال › CarPlay، وCarPlay شغال:
  - أسطر `audio stats` بلون عادي، مو أحمر.
  - كل الأسطر تبدأ من اليسار وكاملة.
  - `video stats` بأرقام إنجليزية ومرتب.
- لو فيه خطأ حقيقي، يبقى أحمر.

بدون أي ذكر لأداة ذكاء اصطناعي في الكوميت. لا دمج في `main`، ولا نشر. وقل صراحة إن أي شي ما انجرب في السيارة.
