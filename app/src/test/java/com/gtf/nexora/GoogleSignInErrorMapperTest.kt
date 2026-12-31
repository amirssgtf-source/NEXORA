package com.gtf.nexora

import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleSignInErrorMapperTest {
    @Test
    fun cancellationIsReportedWithoutTreatingItAsAnAccountFailure() {
        assertEquals(
            "ورود گوگل لغو شد.",
            GoogleSignInErrorMapper.message("GetCredentialCancellationException", null)
        )
    }

    @Test
    fun missingCredentialExplainsHowToContinue() {
        assertEquals(
            "حساب گوگل در دسترس نیست؛ یک حساب گوگل به دستگاه اضافه کنید و دوباره تلاش کنید.",
            GoogleSignInErrorMapper.message("NoCredentialException", null)
        )
    }

    @Test
    fun providerConfigurationErrorPointsToPackageAndSigningCertificate() {
        assertEquals(
            "تنظیمات ورود گوگل کامل نیست؛ شناسه برنامه و SHA-1 گواهی امضای همین APK را در Google Cloud بررسی کنید.",
            GoogleSignInErrorMapper.message("GetCredentialProviderConfigurationException", null)
        )
    }

    @Test
    fun unknownErrorsKeepUsefulDiagnosticText() {
        assertEquals(
            "ورود گوگل ناموفق بود (GoogleIdentityException): اتصال یا تنظیمات حساب را بررسی کنید.",
            GoogleSignInErrorMapper.message("GoogleIdentityException", null)
        )
    }
}
