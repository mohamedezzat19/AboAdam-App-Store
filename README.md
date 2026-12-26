# AboAdam App Store

مركز موحد لتطبيقات AboAdam على Android.

## الموجود حالياً

- كتالوج عربي للتطبيقات مع بحث وتصنيفات وحالة التثبيت.
- فحص إصدارات GitHub لجميع التطبيقات من زر **فحص تحديثات الكل**.
- عرض التطبيقات التي لديها APK مرفق في أحدث إصدار، مع بيان المستودعات التي لم تنشر APK بعد.
- تنزيل تحديث APK للتطبيق المثبت فقط من GitHub Releases.
- فحص Package ID ورقم الإصدار قبل التثبيت.
- مقارنة شهادة توقيع APK مع التطبيق المثبت باستخدام SHA-256؛ يرفض التحديث إذا اختلف التوقيع.
- فتح مثبت Android الرسمي، مع بقاء موافقة المستخدم مطلوبة.
- دعم تنزيل APK حتى 250 MB إلى مساحة التطبيق الخاصة.

## حدود مهمة حالياً

- Android لا يسمح للتطبيق بتثبيت تحديثات التطبيقات الأخرى بصمت بالطريقة العادية؛ تظهر شاشة مثبت النظام لكل تطبيق.
- التطبيقات غير المثبتة تُفتح صفحة إصداراتها للتثبيت الأول. لن يُفعّل التثبيت التلقائي لأول مرة قبل تثبيت بصمة شهادة توقيع رسمية موثوقة لكل تطبيق في الكتالوج.
- زر فحص الكل يجمع حالة الإصدارات والملفات المتاحة؛ اختيار التطبيق يبدأ فحصه وتنزيله بشكل مستقل. لا يدّعي تثبيت جميع التطبيقات دون موافقات النظام.
- تحديث Delta غير مفعّل بعد. لن يُستخدم قبل إكمال مولّد وعميل AOD1 واختبارات إعادة بناء APK والتحقق من التوقيع.
- بعض المستودعات لا ترفق APK في أحدث Release؛ تظهر كغير متاحة للتنزيل حتى نشر ملف APK.

## قواعد التوافق والأمان

- لا تغيير لأي Package ID أو مفاتيح توقيع للمشاريع الحالية.
- لا تثبيت إذا اختلف Package ID عن الكتالوج.
- لا تحديث إذا لم يكن رقم الإصدار أعلى من المثبت.
- لا تحديث إذا اختلفت شهادة التوقيع عن شهادة التطبيق المثبت.
- لا تثبيت صامت؛ Android Package Installer هو المسؤول عن موافقة المستخدم.

## المشاريع المرتبطة

- [AboAdam Share](https://github.com/mohamedezzat19/AboAdam-share)
- [AboAdam Cast](https://github.com/mohamedezzat19/AboEzzat-Cast)
- [AboAdam Receiver](https://github.com/mohamedezzat19/AboEzzat-Receiver)
- [AboAdam VPN](https://github.com/mohamedezzat19/AboEzzat-VPN)
- [AboAdam Router](https://github.com/mohamedezzat19/AboAdam-Router)
- [AboAdam Player](https://github.com/mohamedezzat19/AboEzzat-Player)
- [AboAdam Proxy Router](https://github.com/mohamedezzat19/AboEzzat-Proxy-Router)
- [AboAdam Multi Audio](https://github.com/mohamedezzat19/AboEzzat-Multi-Audio)
- [AboAdam AutoTap](https://github.com/mohamedezzat19/AboAdam-AutoTap)

## Build

GitHub Actions runs `gradle --no-daemon assembleDebug` on every push to `main` and uploads the APK as an Actions artifact.
