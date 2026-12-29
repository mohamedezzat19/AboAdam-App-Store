# AboAdam App Store

مركز موحد لتطبيقات AboAdam على Android.

## الموجود حالياً

- كتالوج التطبيقات مع البحث والتصنيفات وحالة التثبيت.
- فلتر مستقل للتطبيقات المخفية، مع إخفائها وإظهارها من صفحة التفاصيل أو الإعدادات.
- صفحة تفاصيل ثابتة ومنظمة تعرض الإصدار المثبّت والإصدار المتاح أو آخر إصدار منشور.
- فحص إصدارات GitHub لجميع التطبيقات من زر **فحص تحديثات الكل**.
- قراءة آخر 100 إصدار منشور، واستبعاد إصدارات Debug/Dev/Test وملفات APK التجريبية.
- اختيار APK المتوافق مع معمارية الجهاز عندما تكون ملفات APK مقسمة حسب ABI.
- مقارنة versionCode عند توفره، أو مقارنة versionName/tag؛ وإذا تعذر التأكد لا يعلن المتجر أن التطبيق محدث.
- تنزيل APK من GitHub Releases مع التحقق من Package ID ورقم الإصدار وبصمة SHA-256 عند توفرها.
- مقارنة شهادة توقيع APK مع التطبيق المثبت باستخدام SHA-256؛ عند اختلافها يظهر خيار واضح لحذف التطبيق القديم وتثبيت الجديد بعد موافقة المستخدم، مع تحذير من فقدان بيانات التطبيق القديم.
- فتح مثبت Android الرسمي، مع بقاء موافقة المستخدم مطلوبة.
- دعم تنزيل APK حتى 250 MB إلى مساحة التطبيق الخاصة.
- تنزيلات مستقلة لكل تطبيق عبر WorkManager؛ بدء تنزيل تطبيق آخر لا يلغي السابق، ولكل مهمة إشعار تقدم مستقل وإشعار اكتمال مستقل وإلغاء وإعادة محاولة، مع تشغيل عدة تنزيلات بالتوازي ووضع الباقي في قائمة انتظار مستمرة.
- يمكن بدء أكثر من تحديث من نافذة «فحص تحديثات الكل» دون إغلاق نتيجة الفحص بعد اختيار التطبيق الأول.
- إشعارات تحديث الإصدارات مصدرها Firebase فقط؛ تم تعطيل عامل الفحص المحلي القديم نهائيًا لمنع ظهور إشعارين لنفس الإصدار، مع تنظيف الإشعارات القديمة المكررة عند فتح المتجر.
- زر «تحديث» في إشعار Android يفحص الإصدار ويبدأ مسار التحديث مباشرة دون فتح واجهة المتجر؛ يظل تأكيد تنزيل الإصدار ومثبت Android الرسمي ظاهرين لحماية المستخدم.

## حدود مهمة حالياً

- Android لا يسمح للتطبيق بتثبيت تحديثات التطبيقات الأخرى بصمت بالطريقة العادية؛ تظهر شاشة مثبت النظام لكل تطبيق.
- التثبيت الأول يتحقق من Package ID، ويستخدم بصمة الناشر وSHA-256 من ملف update.json عندما يوفرها الإصدار (مثل AboAdam VPN). بقية التطبيقات التي لا تنشر بصمة موثوقة تحتاج إضافتها قبل اكتمال حماية التثبيت الأول من إعادة توقيع APK.
- زر فحص الكل يجمع حالة الإصدارات والملفات المتاحة؛ اختيار التطبيق يبدأ فحصه وتنزيله بشكل مستقل. لا يدّعي تثبيت جميع التطبيقات دون موافقات النظام.
- تحديث Delta غير مفعّل بعد. لن يُستخدم قبل إكمال مولّد وعميل AOD1 واختبارات إعادة بناء APK والتحقق من التوقيع.
- بعض المستودعات لا ترفق APK في أحدث Release؛ تظهر كغير متاحة للتنزيل حتى نشر ملف APK.

## قواعد التوافق والأمان

- لا تغيير لأي Package ID أو مفاتيح توقيع للمشاريع الحالية.
- لا تثبيت إذا اختلف Package ID عن الكتالوج.
- لا تحديث إذا لم يكن رقم الإصدار أعلى من المثبت.
- لا يتم استبدال تطبيق بتوقيع مختلف كتحديث عادي؛ لا يُزال التطبيق القديم إلا بعد موافقة المستخدم الصريحة على الحذف وإعادة التثبيت، وقد تفقد بياناته.
- لا تثبيت صامت؛ Android Package Installer هو المسؤول عن موافقة المستخدم.
- تنبيهات الإصدارات الفورية تعتمد على Firebase Cloud Messaging وWorker مستقل. يجب نشر تحديث ملف Worker على Cloudflare حتى تدخل فلترة الإصدارات المستقرة حيز التنفيذ.
- دفع الكود إلى main يبني APK كـ Artifact فقط؛ نشر GitHub Release يتطلب Tag يبدأ بـ v أو تشغيل Workflow يدويًا مع اختيار publish_release.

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


### Notification update flow

- Tapping **تحديث** on a Firebase update alert dismisses that alert (and any matching legacy local-polling alert) immediately.
- The notification action shows a minimal indeterminate loading spinner while release metadata and APK integrity are checked, then queues the download directly without opening the store-branded confirmation dialog.
- The normal Android package installer remains responsible for the final installation confirmation.
