# كاشف الشطرنج — Chess Vision

تطبيق أندرويد حديث مبني بـ **Kotlin** و **Jetpack Compose (Material 3)** لتحليل رقعة الشطرنج من الشاشة في الوقت الفعلي، مع واجهة شبه شفافة وتراكب مرئي غير معيق للمس.

Android application built with **Kotlin** and **Jetpack Compose (Material 3)** for continuous on-screen chessboard detection, external engine evaluation, and a semi-transparent pass-through move overlay.

---

## المزايا الرئيسية / Key Features

- **قراءة الرقعة من الشاشة**: خدمة وصول (`ChessAccessibilityService`) مع قراءة هرمية العناصر (`AccessibilityBoardParser`) والتقاط الشاشة الاحتياطي (`ScreenCaptureBoardAnalyzer`) لنظام Android 11+.
- **التحليل عبر محركات خارجية**: الاتصال بـ **Stockfish Online API** و **Lichess Cloud Eval** عبر Retrofit و Moshi مع شريط تقييم حي (`EvaluationBar`).
- **تراكب مرئي شبه شفاف**: عرض أفضل نقلة ومربعات التمييز بشفافية متوسطة ونافذة عائمة قابلة للسحب دون حجب الرقعة (`ChessOverlayManager`).
- **الحركة المتحركة وسجل النقلات**: تحريك سلس للقطع (`Animatable`)، سجل نقلات تفاعلي بصيغة SAN للتنقل بين الأدوار، وتحليل تفاعلي كامل داخل التطبيق.
- **دعم 5 لغات كاملة**: العربية (RTL)، الإنجليزية، الفرنسية، الروسية، والصينية المبسطة.

---

## هيكل المشروع / Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt               # نقطة الدخول وإعداد الواجهة الشفافة ووضع الحافة للحافة
├── chess/                        # محرك قواعد الشطرنج، التمثيل FEN/SAN، وحالات الواجهة
├── data/                         # حفظ التفضيلات (DataStore) وإدارة اللغات (LocaleHelper)
├── network/                      # عملاء Retrofit و Moshi لـ Stockfish Online و Lichess Cloud
├── overlay/                      # إدارة نافذة التراكب الشفافة ولوحة التحكم العائمة
├── service/                      # ChessAccessibilityService و ChessForegroundService
├── ui/                           # شاشات Compose (الرئيسية، مختبر التحليل، الإعدادات) والرقعة المتحركة
└── vision/                       # محلل شجرة الوصول ومحلل التدرج اللوني للقطات الشاشة
```

---

## متطلبات البناء وإنشاء ملف APK / Building & Generating APK

### 1. المتطلبات الأساسية
- **Android Studio** (Meerkat / Narwhal أو أحدث) أو **JDK 21+** (مطلوب لتوافق Android SDK 36 وRobolectric) مع **Gradle 9.3.1**.
- نظام Android SDK (`compileSdk = 36`, `minSdk = 24`, `targetSdk = 36`).

### 2. إعداد مفتاح التصحيح (عند الاستنساخ من GitHub)
يستخدم البناء التجريبي (`debug`) الملف `debug.keystore` في المجلد الرئيسي (مستبعد من GitHub لأسباب أمنية). لتوليده محلياً قبل البناء:

```bash
keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

### 3. إنشاء ملف التثبيت APK
من سطر الأوامر (باستخدام Gradle Wrapper المضمّن):
```bash
./gradlew :app:assembleDebug
```
سيتم إنشاء ملف التثبيت في المسار:
```text
app/build/outputs/apk/debug/app-debug.apk
```
أو عبر **Android Studio**:
`Build > Build App Bundle(s) / APK(s) > Build APK(s)`

### 4. بناء نسخة الإصدار الموقّعة (Release APK)
اضبط متغيرات البيئة التالية ثم شغّل `./gradlew :app:assembleRelease`:
- `KEYSTORE_PATH`: مسار ملف مفتاح التوقيع (`.jks`)
- `STORE_PASSWORD`: كلمة مرور المخزن
- `KEY_PASSWORD`: كلمة مرور المفتاح (`keyAlias = "upload"`)

### 5. تشغيل الاختبارات
```bash
./gradlew :app:testDebugUnitTest
```

---

## التثبيت والتشغيل على الهاتف / Installing on Android Device

1. انقل ملف `app-debug.apk` إلى الهاتف وافتحه لتثبيت التطبيق (فعّل خيار **التثبيت من مصادر غير معروفة** عند الطلب).
2. افتح تطبيق **كاشف الشطرنج**.
3. امنح الأذونات المطلوبة من تبويب **لوحة التحكم (Dashboard)**:
   - **الظهور فوق التطبيقات الأخرى** (`Display over other apps`).
   - **خدمة إمكانية الوصول** (`Accessibility Service > كاشف الشطرنج`) لقراءة الرقعة تلقائياً.
   - **الإشعارات** (على Android 13+) لإبقاء خدمة الخلفية مستقرة.
