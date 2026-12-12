plugins {
    id("com.android.application")
}

android {
    namespace = "ro.festmesh"
    compileSdk = 37

    defaultConfig {
        applicationId = "ro.festmesh"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }
}

dependencies {
    // teste pe JVM pentru protocol/ si crypto/ (fara telefon): ./gradlew testDebugUnitTest
    testImplementation("junit:junit:4.13.2")
}
