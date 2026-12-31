package com.gtf.nexora

internal object GoogleSignInErrorMapper {
    fun message(exceptionName: String, detail: String?): String {
        return when {
            exceptionName.contains("Cancellation", ignoreCase = true) ->
                "ورود گوگل لغو شد."
            exceptionName.contains("NoCredential", ignoreCase = true) ->
                "حساب گوگل در دسترس نیست؛ یک حساب گوگل به دستگاه اضافه کنید و دوباره تلاش کنید."
            exceptionName.contains("ProviderConfiguration", ignoreCase = true) ||
                exceptionName.contains("Unsupported", ignoreCase = true) ->
                "تنظیمات ورود گوگل کامل نیست؛ شناسه برنامه و SHA-1 گواهی امضای همین APK را در Google Cloud بررسی کنید."
            exceptionName.contains("Network", ignoreCase = true) ||
                exceptionName.contains("Timeout", ignoreCase = true) ->
                "ارتباط با سرویس گوگل برقرار نشد؛ اینترنت و دسترسی Google Play services را بررسی کنید."
            else -> {
                val suffix = detail?.takeIf { it.isNotBlank() }?.let { ": " + it.take(120) } ?: ": اتصال یا تنظیمات حساب را بررسی کنید."
                "ورود گوگل ناموفق بود (" + exceptionName + ")" + suffix
            }
        }
    }
}
