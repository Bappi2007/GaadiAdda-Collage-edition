plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.gaadiadda.college.gatekeeper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gaadiadda.college.gatekeeper"
        minSdk = 26
        targetSdk = 35
        // Automatically incremented in CI via -PversionCode=<github.run_number>.
        // Same applicationId + same keystore + higher versionCode = in-place update without uninstall.
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0"
        val apiUrl = (project.findProperty("apiBaseUrl") as String?)
            ?: "https://gaadiadda-collage-edition.onrender.com/"
        buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
        // Default synthetic pilot gate/device IDs matching seed_synthetic.js
        buildConfigField("String", "DEFAULT_GATE_ID", "\"20000000-0000-4000-8000-000000000001\"")
        buildConfigField("String", "DEFAULT_DEVICE_ID", "\"30000000-0000-4000-8000-000000000001\"")
    }

    // Persistent release signing loaded from environment variables (never commit .jks/passwords).
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("GA_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("GA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("GA_KEY_ALIAS")
                keyPassword = System.getenv("GA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            val ksPath = System.getenv("GA_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("net.zetetic:sqlcipher-android:4.6.1@aar")
    implementation("androidx.sqlite:sqlite:2.4.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Offline on-device number plate OCR (bundled ML Kit model — no network or Play Services download)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    testImplementation("junit:junit:4.13.2")
}
