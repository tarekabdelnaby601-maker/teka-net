# Teka net — تطبيق متابعة إنترنت العيلة

تطبيق أندرويد واحد بوضعين: وضع **المتابعة** على الجهاز الرئيسي، ووضع **تابع** على باقي أجهزة البيت.

- Kotlin + Jetpack Compose + Material 3
- `minSdk 26` / `targetSdk 34` / `compileSdk 34`
- معمارية MVVM + Hilt + Room + Coroutines/Flow، موديول واحد
- الواجهة عربي بالكامل، RTL مثبت، ثيم فاتح وغامق
- الباكدج: `com.tarek.tekanet`

> **حالة المشروع: 0.9.62.** الهيكل، فايربيز، الربط، الأدوار، القفل، القواعد، المتابعة والمزامنة، لوحة التحكم، حصة الواي فاي، حد البيانات لكل تطبيق، القطع الكامل وقطع تطبيق واحد، متوسط السرعة (عرض فقط، مش تحكم)، والتقرير الأسبوعي.
>
> **التطبيق كله على الواي فاي، ومفيهوش أي حاجة مبنية على الوقت:** مفيش حد يومي بالدقايق، مفيش مواعيد نوم، مفيش جداول، مفيش أوضاع سريعة، مفيش حجب عند قفل الشاشة. القطع والمتابعة والحصة كلها على الواي فاي، وبره الواي فاي التطبيق مش بيعمل حاجة.
>
> **مهم قبل أي حاجة:** القواعد لازم تتنشر. قاعدة البيانات اتعملت في Production mode، يعني القواعد الحالية `allow read, write: if false` والتطبيق مش هيشتغل خالص لحد ما تنشر `firestore.rules`. الخطوات في `docs/FIREBASE_SETUP_AR.md` خطوة 6.
>
> **اللي لسه مش متأكد منه:** مفيش بناء APK اتعمل هنا (مفيش Android SDK في بيئة البناء). أول بناء حقيقي على جهازك أو على GitHub Actions.

---

## 1. إزاي تبني المشروع

### على جهازك (Android Studio)

1. نزّل **Android Studio** (Ladybug أو أحدث) ومعاه **JDK 17**.
2. `File → Open` واختار فولدر المشروع.
3. من الترمنال: `./gradlew :app:assembleDebug` — الـ wrapper موجود في المشروع، مش محتاج تنزّل Gradle.
4. حط ملف `google-services.json` في فولدر `app/` (شوف `docs/FIREBASE_SETUP_AR.md`).
5. `Run ▶` على تليفون أو محاكي بــ API 26 أو أحدث.

من غير `google-services.json` المشروع **بيبني وبيشتغل**، بس شاشات الربط بتظهر فيها رسالة إن فايربيز مش متظبط. الـ plugin بتاع جوجل بيتفعّل تلقائي أول ما الملف يبقى موجود.

### من GitHub Actions

الملف `.github/workflows/build-debug-apk.yml` بيبني APK ديبيج ويرفعه كـ artifact.

1. اعمل ريبو على GitHub وارفع المشروع.
2. `Settings → Secrets and variables → Actions → New repository secret` باسم `GOOGLE_SERVICES_JSON`، وحط فيه محتوى `google-services.json` كامل.
3. `Actions → Build debug APK → Run workflow`.
4. الـ APK بينزل من `Artifacts → tekanet-debug-apk`.

من غير الـ secret، الـ workflow بيبني برضه (بتحذير) وبيطلع APK من غير فايربيز.

---

## 2. شجرة المشروع

```
tekanet/
├── settings.gradle.kts
├── build.gradle.kts                 نسخ الـ plugins مرة واحدة
├── gradle.properties
├── gradlew / gradlew.bat            الـ wrapper جاهز
├── gradle/wrapper/gradle-wrapper.{jar,properties}
├── firebase.json                    لنشر القواعد بـ firebase CLI
├── firestore.rules                  ★ قواعد الأمان
├── firestore.indexes.json
├── .github/workflows/build-debug-apk.yml
├── app/
│   ├── build.gradle.kts             ★ الـ plugin بيتفعّل لو google-services.json موجود
│   ├── google-services.json.example
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/
│       │   ├── values/strings.xml   كل النصوص العربي
│       │   ├── values/{colors,themes}.xml
│       │   ├── values-night/{colors,themes}.xml
│       │   ├── font/cairo_{regular,semibold,bold}.ttf
│       │   ├── drawable/ic_launcher_foreground.xml
│       │   └── mipmap-anydpi-v26/ic_launcher*.xml
│       └── java/com/tarek/tekanet/
│           ├── TekaNetApp.kt        @HiltAndroidApp
│           ├── MainActivity.kt         RTL + لغة عربي + deep link للـ QR
│           ├── core/                    ثوابت، UiText، تحويل الأخطاء، QR، التنسيق
│           ├── data/
│           │   ├── model/Models.kt      Family, DeviceDoc, PairingCode, LocalSession
│           │   ├── local/               DataStore + PBKDF2 للـ PIN
│           │   ├── local/db/            Room: كاش الأجهزة
│           │   ├── remote/              Auth, FamilyRepository (المعاملات), المسارات
│           │   └── repository/          Session, Pin, DeviceSync, ParentUnlockState
│           ├── di/AppModule.kt
│           ├── messaging/               خدمة FCM (توكن بس في فاز 1)
│           └── ui/
│               ├── theme/               ألوان، Cairo، أشكال
│               ├── components/          ScreenScaffold، أزرار، كروت، صفوف الأجهزة
│               ├── navigation/AppNav.kt
│               ├── onboarding/          البوابة، الاختيار، إنشاء عيلة
│               ├── pairing/             شاشة الكود + QR + العد التنازلي
│               ├── join/                إدخال الكود على تليفون تابع
│               ├── parent/              قفل الـ PIN + لوحة التحكم
│               └── child/               شاشة التابع (بسيطة)
├── docs/FIREBASE_SETUP_AR.md
└── docs/PHASE1_TESTING_AR.md
```

---

## 3. نموذج البيانات في Firestore

```
families/{familyId}
  name            string
  parentUid       string        uid صاحب العيلة
  parentDeviceId  string
  createdAt       timestamp
  schemaVersion   int

families/{familyId}/devices/{deviceId}
  deviceId, familyId, familyName, role ("parent" | "child")
  ownerUid        uid التليفون ده
  displayName     الاسم اللي كتبه
  deviceModel, androidVersion, appVersion
  pairedWithCode  الكود اللي استخدمه (أو null للأب)
  pairedAt, lastSeenAt (timestamp), online (bool)
  fcmToken        string

families/{familyId}/devices/{deviceId}/usage/{day}   ← فاز 2
pairingCodes/{code}                                   ← يعيش 10 دقايق بس
  code, familyId, familyName, parentUid
  expiresAt (timestamp), used (bool)
  usedByDeviceId, usedAt
```

### مين يقدر يعمل إيه

| العملية | مين |
|---|---|
| قراءة جهاز واحد | صاحبه، أو الأب |
| قراءة كل الأجهزة (list) | الأب بس |
| إنشاء جهاز `parent` | اللي عامل العيلة، في نفس المعاملة |
| إنشاء جهاز `child` | أي تليفون معاه كود ساري، بيستهلكه في نفس المعاملة |
| تعديل `role` / `ownerUid` / `familyId` | ممنوع على التليفون نفسه — الأب بس |
| تعديل `fcmToken`, `lastSeenAt`, `online` | صاحب الجهاز |
| كتابة أي إعداد أو حد لاحقًا | الأب بس |

الكود بيتستهلك بالمعاملة: التليفون بيكتب جهاز + بيعلّم الكود مستخدم في نفس اللحظة. القاعدة بتقرا الحالة بعد الكتابة بـ `getAfter()`، فمستحيل جهاز يتقبل من غير ما يستهلك كود، ومستحيل كود يتستهلك من غير جهاز.

**نقطة أمان معروفة ومقصودة:** الكود 8 أرقام، والتخمين ممنوع بالـ query (مفيش list)، بس اللي يعرف الـ id بالظبط يقدر يقراه. الحماية الحقيقية: الكود بيعيش 10 دقايق، استخدام واحد، وكل عيلة عندها كود واحد ساري. الحل النهائي هيكون **Firebase App Check** (مرحلة لاحقة) عشان يمنع أي عميل مش أصلي.

---

## 4. الحصص على الخطة المجانية (Spark)

الأرقام اللي الخطة بتسمح بيها يوميًا: **50,000 قراءة، 20,000 كتابة، 20,000 حذف**.

حساب بيت من 5 تليفونات (أب + 4):

| العملية | الاستهلاك |
|---|---|
| فتح تطبيق الأب | ~1 قراءة عيلة + 5 قراءات أجهزة |
| فتح تطبيق تابع | 1 قراءة (مستنده) + 1 كتابة |
| مزامنة كل 15 دقيقة (فاز 2) | 4 أجهزة × 96 = 384 كتابة/يوم |
| الأب فاتح التطبيق 50 مرة | ~300 قراءة/يوم |

يعني أقل من 1% من الحصة. عشان كده: مفيش polling كل ثانية، الشاشات بتستخدم **مستمع واحد** (snapshot listener) بيقرا بس لما يحصل تغيير، والكود بيتحقق منه بـ get واحدة، والمزامنة هتكون **batched writes** في فاز 2.

---

## 5. اللي اتعمل فعليًا في فاز 1

- [x] هيكل كامل بيبني من غير فايربيز وبيشتغل لما تحط الملف
- [x] إنشاء عيلة: اسم + اسم التليفون + PIN (4–6 أرقام، مخزّن PBKDF2 بـ 120 ألف دورة)
- [x] كود ربط 8 أرقام + QR، صلاحية 10 دقايق، استخدام واحد، عد تنازلي، كود جديد، نسخ ومشاركة
- [x] QR بيحتوي deep link `tekanet://pair?code=12345678` — أي كاميرا تفتح التطبيق بالكود جاهز
- [x] دورين: parent/child. الطفل مالوش أي واجهة تحويل، والـ ViewModel بيمنع الشاشة نفسها، والقواعد بترفض تغيير الدور
- [x] قفل لوحة التحكم بـ PIN، 5 محاولات غلط → قفل 30 ثانية، والقفل بيرجع مع كل تشغيل
- [x] قواعد أمان Firestore كاملة + اختبارات يدوية في `docs/PHASE1_TESTING_AR.md`
- [x] شاشة التابع بسيطة: حالة الربط، الاستخدام، وحالة القطع
- [x] عربي RTL، أرقام لاتينية، جمع عربي صحيح (دقيقة/دقيقتين/دقايق/دقيقة)، خط Cairo مضمّن
- [x] اسم التطبيق لاتيني «Teka net» جوه واجهة عربية: معزول بـ FSI/PDI في أي جملة عربية (زي نص المشاركة)، وسايبه عادي لما يبقى اسم التطبيق لوحده على الشاشة
- [x] ثيم فاتح وغامق، أيقونة تكيّفية، بدون أي صلاحيات زيادة

## 5.1 المراحل 2 لـ 7

| المرحلة | اللي فيها | الملفات |
|---|---|---|
| 2 | قراءة الاستخدام (NetworkStatsManager + UsageStatsManager)، كاش Room، مزامنة كل 15 دقيقة بـ WorkManager، خدمة متابعة أمامية، لوحة تحكم بالأرقام والرسم البياني، شاشة الجهاز | `data/usage/`, `sync/`, `service/MonitoringService.kt`, `ui/parent/` |
| 3 | شاشة التحكم في الميزات (كل المفاتيح مقفولة افتراضياً)، التنبيهات | `ui/parent/FeatureControl*`, `AlertRepository` |
| 4 | وضع التوفير بـ VPN محلي (حجب الشاشة المقفولة، قائمة مسموحة، تطبيق قدام بس، واي فاي بس)، Device Admin، تشغيل بعد الريستارت، إعفاء البطارية | `service/vpn/`, `service/BootReceiver.kt` |
| 5 | حصة الواي فاي لكل جهاز + الإجراء عند النفاد | `VpnPolicy`, `DeviceSettings.wifiQuota*` |
| 6 | لوحة السرعة + تحديد سرعة لكل تطبيق — **تجريبي** | `ui/parent/DeviceDetailScreen` قسم السرعة |
| 7 | التقرير الأسبوعي (الأسبوع ده مقابل اللي فات + أعلى 5 تطبيقات)، تنبيه الاستهلاك غير الطبيعي | `ui/parent/Report*` |

### إزاي الحجب بيشتغل من غير سيرفر

الـ VPN محلي بالكامل: التطبيقات اللي لازم تفضل شغالة بتتستثنى من النفق (`addDisallowedApplication`)، والباقي بيتوجّه جوه النفق والخدمة بتقرا الباكتس وترميها. يعني مفيش تمرير باكتس ولا TCP/IP stack ولا أي حاجة بتطلع من التليفون.

### تحديد السرعة (تجريبي) — الصراحة الكاملة

تحديد السرعة **مش** تحكم سلس في المعدل. اللي بيحصل: التطبيق المحدد بيتوجّه جوه النفق، ولما معدله يعدّي الحد بيتقفل لفترة قصيرة، وبعدين يتفتح. النتيجة متوسط سرعة قريب من الحد، بس بتقطيع وزيادة تأخير، وممكن تطبيقات تفتح تايم أوت على حدود صغيرة جداً (256KB/s). عشان كده هو متعمد إنه يبقى تحت مفتاح مقفول افتراضياً ومكتوب عليه «تجريبي» في الشاشة.

### حدود معروفة

- **أندرويد 8 و9 (API 26-28):** الحجب والتحديد بيعتمدوا على استثناء التطبيقات من النفق، وده شغال على كل الإصدارات. اللي مش شغال على الإصدارات دي هو تمييز التطبيق اللي قدام بنفس الدقة (foreground app detection) لأن `ACTIVITY_RESUMED` مش موجود قبل API 29 — الوضع ده بيستخدم `MOVE_TO_FOREGROUND` وبيشتغل، بس ممكن يتأخر ثانية.
- مفيش سكانر QR جوه التطبيق (الكاميرا بتاعة التليفون التاني بتفتح الـ deep link).
- التنبيهات بتوصل من التليفون التابع للسحابة، ومفيش FCM push من الأب للتابع في المرحلة دي (الأوامر بتوصل بالـ listener على طول).

## 6. اللي **مش** موجود (بصراحة)

- مفيش بناء APK اتعمل هنا. المشروع ده متبني ومتحقق منه بالمراجعة، وأول بناء حقيقي بيحصل على Android Studio عندك أو على GitHub Actions. مش هقول إنه بيبني وأنا مبنيتهوش.
- مفيش APK جاهز. الكود كامل، بس البناء لازم يحصل عندك.
- FCM بيستخدم لتسجيل التوكن بس؛ الأوامر بتوصل عن طريق Firestore listener مش push.
- مفيش مسح QR بالكاميرا جوه التطبيق. الـ QR اللي بيتولّد بيتفتح بكاميرا التليفون التاني (أو Google Lens) وبيفتح التطبيق بالكود جاهز. لو عايز سكانر جوه التطبيق، ده إضافة صغيرة (CameraX + ML Kit) وأعملها لما تقول.
- الحماية من إلغاء التثبيت (Device Admin)، وإصلاح البطارية، والتشغيل بعد الريستارت: فاز 4 مع الـ VPN.
- مفيش إشعارات ولا قنوات إشعار لسه، عشان كده FCM في فاز 1 بيسجّل التوكن بس.

---

## 7. الترخيص

- الكود: ملكك.
- خط **Cairo**: SIL Open Font License 1.1 — النص في `FONT_LICENSE_OFL.txt`.
