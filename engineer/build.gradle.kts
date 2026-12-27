plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.mannatcommunication.engineer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mannatcommunication.engineer"
        minSdk = 23
        targetSdk = 34
        versionCode = 8
        versionName = "6.2"
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_FILE")
                ?: listOf(
                    file("../mannat_release.jks"),
                    file("mannat_release.jks"),
                    file(System.getProperty("user.home") + "/.android/mannat_release.jks")
                ).firstOrNull { it.exists() }?.absolutePath
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "mannat123"
                keyAlias = System.getenv("KEY_ALIAS") ?: "mannat"
                keyPassword = System.getenv("KEY_PASSWORD") ?: "mannat123"
            }
        }
        // बिल्ड (debug) भी वही पक्की key इस्तेमाल करे, ताकि WSL / GitHub कहीं से भी बनी APK पुरानी के ऊपर इंस्टॉल हो
        // (key फ़ाइल ~/.android/mannat_release.jks न हो तो पुरानी debug key ही चलती है)
        getByName("debug") {
            val rel = getByName("release")
            if (rel.storeFile != null) {
                storeFile = rel.storeFile
                storePassword = rel.storePassword
                keyAlias = rel.keyAlias
                keyPassword = rel.keyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources {
            excludes += listOf(
                "/META-INF/*.version",
                "/META-INF/{AL2.0,LGPL2.1}",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    // लॉगिन + डेटा: Firebase
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    // All Devices: बारकोड स्कैनर
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.android.gms:play-services-base:18.5.0")
    // लगातार चलने वाला स्कैनर
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
}
