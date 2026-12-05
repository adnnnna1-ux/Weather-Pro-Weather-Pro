# Weather Pro — الطقس السينمائي

تطبيق طقس Android أصلي بواجهة عربية RTL ومؤثرات جوية متحركة، يعتمد على Google Weather API.

## المزايا
- حالة الطقس الحالية ودرجة الحرارة المحسوسة.
- توقعات ساعية ويومية.
- الرطوبة والرياح ومؤشر UV واحتمال الهطول.
- مشاهد Canvas متحركة للشمس والسحب والمطر والليل.
- تحديد الموقع من الهاتف.

## المتطلبات
- Android Studio حديث
- JDK 17
- Android SDK 35
- مفتاح Google Maps Platform Weather API مع تفعيل Weather API

## إعداد المفتاح
1. أنشئ ملفًا محليًا باسم `local.properties` في جذر المشروع.
2. أضف السطر `weatherApiKey=YOUR_GOOGLE_WEATHER_API_KEY`.
3. لا ترفع `local.properties` أو المفتاح إلى GitHub.
4. قيّد المفتاح من Google Cloud Console. للإنتاج التجاري يفضّل تمرير طلبات API عبر backend لحماية المفتاح.

## البناء
افتح المشروع في Android Studio، نفّذ Gradle Sync، ثم Build > Build APK(s).
مسار APK المتوقع: `app/build/outputs/apk/debug/app-debug.apk`.

## توثيق Google
- https://developers.google.com/maps/documentation/weather/
- https://developers.google.com/maps/documentation/weather/get-api-key
