# راه‌اندازی اندروید NEXORA

## پیش‌نیازها
Android Studio یا Gradle با JDK 17 و Android SDK Platform 35.

## تنظیم ورود Google
1. در Google Cloud Console یک OAuth Client از نوع **Web application** بسازید.
2. شناسه Web Client را برای تنظیم `GOOGLE_OAUTH_CLIENT_ID` نگه دارید.
3. برای برنامه اندروید، شناسه بسته `com.gtf.nexora` و SHA-1 امضای برنامه را در تنظیمات OAuth موردنیاز ثبت کنید.
4. از جریان Google ID Token استفاده می‌شود؛ مجوز دسترسی به صندوق پستی درخواست نمی‌شود.

## تنظیم اتصال Cloudflare
در فایل محلی `~/.gradle/gradle.properties` این دو مقدار را قرار دهید:

```properties
NEXORA_API_BASE_URL=https://YOUR-STAGING-WORKER-URL
GOOGLE_OAUTH_CLIENT_ID=YOUR_GOOGLE_OAUTH_WEB_CLIENT_ID
```

شناسه OAuth یک شناسه عمومی است؛ **Client Secret** را داخل برنامه اندروید قرار ندهید یا در GitHub ذخیره نکنید.

## پیام‌رسانی
- ورود با Google ID Token و دریافت نشست اختصاصی NEXORA.
- دریافت فهرست گفتگوها از API.
- دریافت و ارسال پیام با API اختصاصی Cloudflare.
- بدنه پیام‌ها با AES-GCM و عبارت عبور مشترک رمز می‌شود.
- این روش رمزنگاری سرتاسری کامل نیست و تأیید هویت دستگاه، توافق کلید و چرخش کلید را فراهم نمی‌کند.

## ساخت APK
در ریشه پروژه اجرا کنید: `gradle assembleDebug`
خروجی: `app/build/outputs/apk/debug/app-debug.apk`
یا گردش‌کار GitHub Actions را اجرا کنید.

## موارد باقی‌مانده
- تنظیم URL مربوط به Worker آزمایشی و شناسه Web Client.
- رابط جستجوی کاربران و ساخت گفتگوی جدید.
- اتصال Room به‌عنوان حافظه محلی.
- تحویل بلادرنگ با WebSocket احراز هویت‌شده، اعلان‌ها و آزمون‌های یکپارچه.
