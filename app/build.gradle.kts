plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
 namespace = "com.gtf.nexora"
 compileSdk = 35
 defaultConfig { applicationId = "com.gtf.nexora"; minSdk = 23; targetSdk = 35; versionCode = 2; versionName = "1.0.2" }
}
dependencies {
 implementation("com.google.android.gms:play-services-auth:22.0.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("androidx.activity:activity-ktx:1.10.1")
}
