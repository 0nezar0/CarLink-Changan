## المهمة: حالة Wi-Fi Direct تتقلّب بسرعة، والمحرك يعيد تشغيل quiet host مع كل تقلّب (تشخيص أولًا)

### المشكلة
على CS75 Plus 2023 (Android 9)، `WIFI_P2P_STATE_CHANGED_ACTION` تتقلّب بين 1 (مطفي) و2 (شغال) كل 200–400 ms. ومع كل `state=2` يبدأ المحرك quiet host من جديد، ومع كل `state=1` يلغيه. النتيجة:
- Wi-Fi Direct ما يكمل أبد.
- السجل يمتلي، والسطور المهمة تنطرد (241 سطر في 10 ثواني).
- يمكن له علاقة بنزول الإطارات على الشاشة (18–24 fps مقابل فك 26–30) في سجل 130935. هذا مو مؤكد.

### الدليل
| السجل | الوضع | تقلّبات الحالة | «auto-starting quiet host» | «decision abandoned» |
|---|---|---|---|---|
| 20261216130935 (16:08:32–16:09:22) | متصل عبر خادم الهاتف و«Wi-Fi Direct selected» | 370 في 50 ثانية | 0 | 0 |
| 20261216183828 (21:36:24–21:36:33) | محاولة WIFI_DIRECT (`#s23`) | 94 في 9 ثواني | 48 | 51 |
| 20261216183025 | محاولات WIFI_DIRECT (`#s18`، `#s19`) | 0 | 0 | 0 |

مقطع من 183828:
```
21:36:24.113  P2P enabled, auto-starting Native AA quiet host
21:36:24.114  startNativeAaQuietHost() requested. Removing old group if any...
21:36:24.115  group identity: asking for the kept network DIRECT-YR-CarLink again ...
21:36:24.307  WIFI_P2P_STATE_CHANGED_ACTION state=1
21:36:24.309  WIFI_P2P_STATE_CHANGED_ACTION state=2
21:36:24.310  P2P enabled, auto-starting Native AA quiet host
21:36:24.315  WIFI_P2P_STATE_CHANGED_ACTION state=1
21:36:24.316  the adopt-or-create decision abandoned - the manager was stopped while it was in flight.
...
```

**المهم:** في سجل 130935 كان فيه 370 تقلّب **بدون** أي quiet host، لأن الجلسة متصلة والشرط في `WifiDirectManager.kt:303` منعه. يعني التقلّب له مصدر ثاني، وحلقة quiet host تكبّره بس. وفي سجل 183025 ما صار أي تقلّب، مع إن المسار نفسه.

من الكود (`WifiDirectManager.kt:294-325`، وأكّدتها جلسة التنفيذ):
- `state=1` يصفّر `isGroupCreatingOrCreated` و`nativeCreateRequestedAtMs`، ويلغي اللي في `handler`.
- `state=2` يبدأ `startNativeAaQuietHost()` من جديد، إذا الطلب قائم وما فيه اتصال.
- سطر «Removing old group if any» (سطر 1314) ينكتب قبل أي تحقق، فما يثبت إن `removeGroup()` انطلب فعلًا.

### الخطوة 1: تشخيص فقط، بدون تغيير السلوك
1. **من الكود:** اذكر كل نداء لـ`WifiP2pManager` يقدر يصير في `:aa`، مع الملف والسطر: `initialize`، `removeGroup`، `createGroup`، `requestGroupInfo`، `setWifiP2pChannels`، `discoverPeers`، `stopPeerDiscovery`، `cancelConnect`، ونداءات الانعكاس (reflection) مثل `setWifiP2pChannels` و`factoryReset` و`deletePersistentGroup`. وقل أي واحد منها يقدر يطفّي P2P على Android 9.
2. **سطر سجل عند كل نداء P2P فعلي، بعد التحقق وقبل النداء:**
   `WifiDirectManager: p2p call=<name> reason=<…> session=<#sN|none>`
   والنتيجة: `p2p result=<name> ok|failed(code) ms=<…>`.
3. **سطر الحالة يصير فيه وقائع قريبة، بدون استنتاج:**
   `WIFI_P2P_STATE_CHANGED_ACTION state=… lastCall=<name> lastCallMsAgo=… wifiState=… apState=… (tethering) flipsLast10s=…`
4. **سطر ملخص كل 10 ثواني** مكان السطور المكررة، إذا `flipsLast10s` فوق 10:
   `WifiDirectManager: P2P state flapping flips=… quietHostRestarts=… lastCalls=[…]`
   والسطور المفردة تنقص (أول 5 بس في كل نافذة)، عشان ما تطرد السجل.
5. **سجّل هل نظام السيارة يغيّر شي في نفس الوقت:** حالة Wi-Fi العادية، ونقطة الاتصال (`WIFI_AP_STATE_CHANGED`)، و`CONNECTIVITY_ACTION` لـ`eth1`/`wlan0`. هذا داخل نفس الـreceiver أو في receiver ثاني، للسجل فقط.
6. ابنِ نسخة برقم جديد. والتجربة: إطفاء وتشغيل، ثم WIFI_DIRECT يدويًا لمدة 30 ثانية، ثم خادم الهاتف لمدة دقيقتين، ثم تصدير.

بعدها **وقّف وأبلغني**: وش يسبق كل `state=1`؟ نداء من المحرك، أو تغيّر من النظام، أو ولا شي.

### إضافة بعد ملاحظة جلسة التنفيذ (إغلاق آخر Channel)
- على Android 9، `removeGroup()` يشيل المجموعة بس. أما إغلاق آخر `Channel` فممكن يطفّي P2P نفسه. فلازم كل واحد منهم يتسجّل في سطر منفصل.
- **حالة P2P عامة على الجهاز كله، مو خاصة بـ`:aa`.** أي `initialize()` أو `Channel.close()` في أي عملية يقدر يقلّبها. فسجّل فتح وإغلاق الـChannel في كل مكان، ومع كل سطر `pid` و`proc`:
  - `:aa`: `WifiDirectManager` (`initialize`، وإعادة التهيئة في `startNativeAaQuietHost`).
  - `carlink-core` `AaEngineAccess.withChannel` (سطر 171): يفتح Channel جديد ويسكّره مع **كل قراءة**. و`AaCommandHandler.releaseAndroidAutoGroup` يقرأ كل 200 ms لمدة تصل 4 ثواني عند الإيقاف (`POLL_MILLIS`، `GROUP_RELEASE_MILLIS`)، يعني ممكن 20 فتح وإغلاق. و`clearCarPlayLeftover` عند كل بدء.
  - `carlink-core` `WifiDirectReset.removeGroup` (من `AndroidAutoAdapter:145`، و`CarLinkViewModel:683`، و`HomeActivity:156`).
  - DiPlay `WifiP2pGroupManager` (سطر 215).
- الصيغة: `p2p channel=open|close owner=<class> pid=… proc=… openChannelsThisProcess=…`.
- هذا مرشّح مو استنتاج: سحب الـ200 ms يناسب بعض الدفعات وقت الإيقاف، لكنه ما يفسّر 370 تقلّب خلال جلسة متصلة (سجل 130935). السجل هو اللي يحسم.

### الخطوة 2: الإصلاح (بعد نتيجة الخطوة 1 بس)
حسب السبب:
- **لو نداء من المحرك هو اللي يطفّي P2P:** وقّف هالنداء أو أخّره على Android 9 في هذي الحالة.
- **لو المصدر النظام:** لازم تتوقف إعادة تشغيل quiet host مع كل `state=2`. مثلًا: بعد 3 تقلّبات خلال 5 ثواني، انتظر لين تثبت الحالة ثانيتين قبل المحاولة. ومحاولة WIFI_DIRECT تفشل بسبب واضح (`P2P_UNSTABLE`) بدل «الهاتف ما رد».
- **لو المحرك متصل عبر خادم الهاتف:** ما يحتاج يبقى طالب Wi-Fi Direct (`sessionOwnership.requested`)، ولا يتفاعل مع تقلّب P2P.

### لا تغيّر
- ترتيب المسارات، والمستمع، وHFP، والملكية.
- سلوك الأجهزة اللي حالة P2P فيها ثابتة.
- كل تعديل بـ`// CarLink`، وله صف في `docs/VENDOR_CHANGES.md`.

### معيار القبول
- **الخطوة 1:** السجل يبيّن وش يسبق كل `state=1`.
- **الخطوة 2:** في السيارة، ما يصير أكثر من 3 إعادات quiet host في الدقيقة. ومحاولة WIFI_DIRECT تنتهي بسبب واضح. وسطور AA في التصدير ما تنطرد بسبب P2P.

قل صراحة إذا ما انجرّب في السيارة.
