plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.nutbot.auto"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.nutbot.auto"
        minSdk = 26          // Android 8+ (Android 10 par bhi chalega)
        targetSdk = 29
        versionCode = 2
        versionName = "1.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
