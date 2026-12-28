# راه‌اندازی ورود Google در NEXORA

این تغییرات از Firebase Authentication به‌عنوان مرجع هویت استفاده می‌کنند. رمز Google و توکن‌ها در Firestore نوشته نمی‌شوند.

## Firebase Console (الزامی)

1. پروژه `nexora-fde57` را باز کنید.
2. Authentication → Sign-in method → Google را فعال کنید و ایمیل پشتیبانی پروژه را انتخاب کنید.
3. Authentication → Settings → Authorized domains را بررسی کنید. دامنه‌های واقعی انتشار وب، از جمله `nexora-fde57.web.app` و `nexora-fde57.firebaseapp.com` را اضافه کنید؛ برای توسعه محلی در صورت نیاز `localhost` را اضافه کنید.
4. Project settings → Your apps → Android را باز کنید. مطمئن شوید package name برابر `com.gtf.nexora` است و SHA-1 و SHA-256 گواهی‌های امضای debug و release را ثبت کنید. اثرانگشت debug را با `gradle signingReport` در محیط توسعه بگیرید.
5. Google provider در Firebase باید Web OAuth client ID بسازد. مقدار Web client ID که با `.apps.googleusercontent.com` پایان می‌یابد را در Android در `app/src/main/res/values/strings.xml` و مقدار `nexora_web_client_id` قرار دهید.
6. پس از افزودن اثرانگشت‌ها، فایل `google-services.json` را از Firebase دانلود و جایگزین کنید. فایل باید برنامه `com.gtf.nexora` و OAuth clientهای Android/Web مربوط به همان پروژه را داشته باشد. فایل فعلی مخزن هنوز OAuth client ندارد.
7. برای وب، مطمئن شوید Web App در Firebase ثبت شده و مقدار `authDomain` در `web/firebase-config.js` با پروژه مطابقت دارد.

## رفتار حساب و اتصال

- ورود Google از Firebase Auth انجام می‌شود.
- اگر ایمیل قبلاً با روش ورود دیگری ثبت شده باشد، کاربر باید با روش قبلی وارد شود و Google را از بخش تنظیمات حساب متصل کند؛ UID و داده‌های حساب موجود حفظ می‌شوند.
- قطع اتصال Google نیازمند احراز هویت مجدد است و آخرین روش ورود حذف نمی‌شود.
- اتصال Google فقط با ایمیل برابر با ایمیل حساب فعلی NEXORA پذیرفته می‌شود.
- نشست‌های Firebase به‌صورت خودکار توسط SDK مدیریت می‌شوند. فهرست دستگاه‌ها، لغو نشست انتخابی و اعلان ورود جدید در این نسخه پیاده‌سازی نشده‌اند.

## تست لازم قبل از انتشار

آزمون Android و Web باید جداگانه با حساب‌های واقعی و تنظیمات OAuth نهایی انجام شود: ورود حساب جدید، ورود حساب موجود، collision با Email/Password، اتصال و قطع اتصال امن، لغو پنجره و خطای شبکه. موفقیت Build به‌تنهایی اثبات‌کننده موفقیت احراز هویت زنده نیست.
