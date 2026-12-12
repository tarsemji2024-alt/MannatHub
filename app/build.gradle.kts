plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.mannatcommunication.hub"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mannatcommunication.hub"
        minSdk = 23
        targetSdk = 34
        versionCode = 15
        versionName = "15.0"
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
            signingConfig = if (signingConfigs.getByName("release").storeFile != null)
                signingConfigs.getByName("release")
            else
                signingConfigs.getByName("debug")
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

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // All Devices
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.core:core-ktx:1.13.1")

    // सब फ़ोन में एक जैसा डेटा (Sync): Firebase
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.activity:activity-ktx:1.9.0")
    // तीनों: बारकोड स्कैनर
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.android.gms:play-services-base:18.5.0")
    // Jio: नक्शा और रोज़ का बैकग्राउंड काम
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    implementation("androidx.work:work-runtime:2.9.0")
    implementation("com.google.guava:guava:33.3.1-android")
}
