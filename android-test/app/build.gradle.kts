plugins {
    id("com.android.application")
}

android {
    namespace = "ro.fmf.test"
    compileSdk = 37

    defaultConfig {
        applicationId = "ro.fmf.test"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "test"
    }
}
