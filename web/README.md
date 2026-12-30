# NEXORA Web Client

ظاهر حرفه‌ای شبیه تلگرام + اتصال به API واقعی پروژه NEXORA (`/v1`)

## ویژگی‌ها

- ظاهر مدرن و تاریک شبیه تلگرام
- ورود با Google Identity Services
- لیست گفتگوها
- ارسال و دریافت پیام
- Polling نزدیک به لحظه‌ای
- ریسپانسیو (موبایل و دسکتاپ)

## تنظیمات ضروری

فایل `js/config.js` را باز کنید و این دو مقدار را پر کنید:

```js
API_BASE: "https://YOUR-STAGING-WORKER-URL",
GOOGLE_CLIENT_ID: "YOUR_GOOGLE_OAUTH_WEB_CLIENT_ID",
```

- `API_BASE` همان آدرسی است که در `gradle.properties` اندروید هم استفاده می‌کنید.
- `GOOGLE_CLIENT_ID` باید **Web application** client ID باشد.

## نحوه اجرا

1. مقادیر `config.js` را تنظیم کنید.
2. فایل `index.html` را با یک سرور ساده باز کنید یا روی Cloudflare Pages دیپلوی کنید.
