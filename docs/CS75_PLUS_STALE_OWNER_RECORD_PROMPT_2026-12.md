## المهمة: سجل الجلسة من إقلاع سابق يرفض Android Auto بعد تشغيل السيارة

### المشكلة
بعد ما تطفي السيارة وتشغّلها بسرعة بعد اتصال Android Auto، المحرك يرفض كل محاولة لمدة تقارب 150 ثانية:
```
start_wireless refused: live link on HEADUNIT_SERVER held by engine pid=3898 #s18
ANDROID_AUTO start refused by the engine: ...; ignored, the running session stays #s18
#s18 ended: refused by the engine (state=Active)
```
`pid=3898` عملية `:aa` من **الإقلاع اللي قبل**، وما عادت موجودة.

### الدليل (سجل `carlink-full-log-20261217134058`، بناء 10139)
- عملية `:aa` بـ`pid=3898` انشأت 16:31:24، وعمرها من الإقلاع `elapsedMs=109747`، يعني إقلاعها حوالي 16:29:34.
- عملية `:aa` الحالية `pid=4949`: عند 16:35:29 كان `elapsedMs=102508`، يعني إقلاعها حوالي 16:33:47. **فهم إقلاعين مختلفين.**
- **22 رفض** (`#s15`–`#s36`)، من 16:36:44 (حوالي 177 ثانية من الإقلاع الجديد) لين 16:39:04.
- أول محاولة بعدها (`#s37`، 16:39:17) اتصلت في 4693 ms. **المدة بين أول رفض وأول نجاح حوالي 150 ثانية، وهي بالضبط `STALE_MILLIS`.**

### السبب من الكود (`carlink-core/.../connection/SessionOwners.kt`)
- `OwnerRecord` محفوظ في ملف (`FileOwnerStore`، `locks/session-owner`)، فيبقى بعد إعادة التشغيل.
- `clock` هو «الوقت من الإقلاع» (`elapsedRealtime`)، ويرجع صفر مع كل إقلاع.
- `linkLive(r) = r.enginePid > 0 && fresh(r.linkBeat) && pidAlive(r.enginePid)`، و`fresh(beat) = beat in 1..now && now - beat <= STALE_MILLIS`.
- **اللي يصير:**
  1. آخر `linkBeat` من الإقلاع القديم (حوالي 177 ثانية) يبقى في الملف.
  2. في الإقلاع الجديد يكون `now < beat`، فـ`fresh` يطلع false.
  3. لكن لما `now` يوصل للرقم المحفوظ، يصير `fresh` صح لمدة 150 ثانية.
  4. و`pidAlive(3898)` يطلع صح، لأن رقم العملية انعاد استخدامه لعملية ثانية في الإقلاع الجديد.
  5. فـ`refusal()` يرفض، و`claimAutomatic` و`live()` و`liveSession()` و`liveLinkOn()` كلهم يقرون السجل القديم كأنه حي.
- **نفس الخلل يطال `ownerPid` و`beat`:** مالك من إقلاع سابق ممكن يطلع «حي» بنفس الطريقة، فيتجاهل `claimAutomatic` البدء التلقائي (`Ignored`).
- هذا **خلل يبيّن الكود إنه بيصير**، وموجود في السجل. مو «ممكن يصير».

### المطلوب: تعديل وحد صغير في `SessionOwners`
1. **حقل جديد في `OwnerRecord`:** `bootId: String = ""`. أضفه في `encode()`، وفي `decode()` بنفس الطريقة المتسامحة.
2. **معرّف الإقلاع:** `SessionOwners` ياخذ `bootId: () -> String` (مثل `clock`). وفي `SharedOwner.create` يكون:
   - `/proc/sys/kernel/random/boot_id` (يتغيّر مع كل إقلاع للنواة، وأي تطبيق يقدر يقراه).
   - وإذا ما انقرأ: `"count:" + Settings.Global.BOOT_COUNT`.
   - وإذا ما انقرأ هذا بعد: سلسلة فاضية، والسلوك يبقى زي اليوم.
   - اقراه **مرة وحدة لكل عملية**، وخزّنه.
3. **تطبيع السجل في مكان واحد:**
   - غلّف كل `store.update` داخل `SessionOwners` بدالة خاصة. إذا `current` مو فاضي و`r.bootId != current`، يصير السجل `fromEarlierBoot`. ويشمل هذا السجل القديم اللي `bootId` فيه فاضي، لأن التثبيت الجديد أصلًا يقتل كل العمليات.
   - السجل `fromEarlierBoot` يتحوّل إلى:
     ```
     r.copy(bootId = current, token = "", ownerPid = 0, phase = IDLE, beat = 0,
            enginePid = 0, linkPath = "", linkBeat = 0, source = "", lastReleasedPid = 0)
     ```
   - **يبقى:** `seq` (عشان أرقام `#sN` ما تتكرر)، و`session`، و`pausedAt`. والإيقاف ينمسح أو يبقى حسب قاعدة إيقاف السائق مع التشغيلة (المهمة 2)، مو هنا.
   - **سطر سجل مرة وحدة** لما ينكتب التطبيع:
     `owner record from an earlier boot cleared (was: <phase> on <path>, engine pid=<n>, owner pid=<n>, #s<N>)`
   - و`read()` يستخدم نفس الدالة، عشان أي قراءة تشوف السجل المطبّع.
   - **كل كتابة جديدة** (`started`، و`publish`، و`engineLink`، و`beat`، و`engineBeat`، و`adopt`، و`setPaused`، و`setSource`) تحمل `bootId = current`.
4. **ما يتغيّر:**
   - `STALE_MILLIS` و`BEAT_MILLIS`.
   - قواعد `refusal` و`claimAutomatic` و`adopt` داخل نفس الإقلاع.
   - التوكن وترقيم الجلسات.
   - `pidAlive`. ما فيه حاجة نغيّره: بعد التطبيع ما فيه رقم عملية من إقلاع قديم ينفحص.

### الاختبارات (`MemoryOwnerStore`)
- **السيناريو من السجل:** سجل فيه `enginePid=3898`، و`linkBeat=177_000`، و`bootId="A"`. الإقلاع الجديد `bootId="B"`، و`now=177_000`، و`pidAlive` يرجع true دايمًا. المطلوب:
  - `refusal()` يرجع null.
  - `claimAutomatic` يرجع `Started`.
  - `liveLinkOn` يرجع false.
  - السطر ينكتب مرة وحدة.
- **نفس السيناريو بنفس الإقلاع** (`bootId="A"`): السلوك الحالي ما تغيّر، والرفض قائم.
- **مالك من إقلاع سابق** (`ownerPid` و`beat` و`phase=CONNECTED`): ما يمنع البدء التلقائي.
- `seq` يبقى بعد التطبيع، والرقم الجاي `seq + 1`.
- `pausedAt` ما يتغيّر هنا.
- `bootId` فاضي في الإقلاع الحالي (ما انقرأ): السلوك زي اليوم بالضبط.
- `decode` لملف قديم بدون `bootId`: ما يطيح.
- `dev.sh test` كامل.

### التجربة في السيارة
1. اتصل Android Auto عبر خادم الهاتف، وخلّه شغّال دقيقة.
2. طفّ السيارة، وشغّلها **على طول**.
3. **المتوقع:**
   - سطر `owner record from an earlier boot cleared`.
   - **ما فيه ولا** `start_wireless refused: live link ... held by engine pid=`.
   - Android Auto يتصل من أول محاولة لما يكون خادم الهاتف متاح.
4. صدّر السجل.

وقل صراحة إن أي شي ما انجرب في السيارة.
