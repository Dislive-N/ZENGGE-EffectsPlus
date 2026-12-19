plugins {
    id("com.android.application")
}

android {
    namespace = "com.dislive.effectsplus"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dislive.effectsplus"
        minSdk = 23
        targetSdk = 35
        versionCode = 17
        versionName = "0.2.15"
    }

    signingConfigs {
        create("release") {
            storeFile = file("zengge-release.jks")
            storeType = "PKCS12"
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = "zengge-effectsplus"
            keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
}