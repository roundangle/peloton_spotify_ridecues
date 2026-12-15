plugins {
    id("com.android.application")
}

android {
    namespace = "com.roundangle.ridecues"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.roundangle.ridecues"
        minSdk = 30      // the Peloton tablet runs Android 11 (API 30)
        targetSdk = 36
        versionCode = 7
        versionName = "0.4.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
}
