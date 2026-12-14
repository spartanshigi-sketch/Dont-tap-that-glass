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
        versionCode = 5
        versionName = "2.2"
    }

    // Chiave fissa: ogni nuova versione si installa sopra la precedente senza perdere la lista.
    signingConfigs {
        create("sulpezzo") {
            storeFile = file("sulpezzo.keystore")
            storePassword = "sulpezzo"
            keyAlias = "sulpezzo"
            keyPassword = "sulpezzo"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sulpezzo")
        }
    }

    // La compilazione su GitHub non si deve fermare per avvisi di lint.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
