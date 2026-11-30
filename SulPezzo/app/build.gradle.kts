plugins {
    id("com.android.application")
}

android {
    namespace = "com.sulpezzo.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sulpezzo.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // App personale: la release è firmata con la chiave di debug così si installa subito.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
