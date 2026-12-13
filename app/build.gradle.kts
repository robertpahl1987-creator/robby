plugins {
    id("com.android.application")
}

android {
    namespace = "de.robby.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "de.robby.app"
        minSdk = 26          // Android 8+
        targetSdk = 34
        // Wird von GitHub bei jedem Bau hochgezählt (für Updates ohne Deinstallation)
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()
        versionCode = 100 + run
        versionName = "1.0.$run"
    }

    // Fester Schlüssel, damit Updates sich über die alte Version installieren lassen
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Sprachmodell nicht komprimieren (schneller entpacken)
    androidResources { noCompress += listOf("mdl", "fst", "int", "conf", "mat", "carpa") }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Offline-Spracherkennung (Vosk, Apache-2.0)
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
