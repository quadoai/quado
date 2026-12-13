import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: keystore.properties (git-ignored) points at the keystore. Without it the
// release build falls back to the debug key so CI and fresh clones still build.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.quadrant.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.quado.app"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("quado.build").get().toInt()
        versionName = providers.gradleProperty("quado.version").get()

        // The chips phones and tablets actually have, plus the one the emulator uses. 32-bit
        // Intel ("x86") covers no real device made in a decade and cost 17 MB of engine alone.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // Quado's model engine (src/main/cpp): 64 bit only; 32 bit phones answer from the words (LlamaNative.available).
        externalNativeBuild {
            cmake {
                abiFilters += listOf("arm64-v8a", "x86_64")
                arguments += listOf("-DQUADO_LLAMA_SRC=" + rootProject.file(providers.gradleProperty("quado.llamaSrc").get()).absolutePath, "-DCMAKE_BUILD_TYPE=Release")
            }
        }
    }
    ndkVersion = "29.0.13113456"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    // The assistant's model is an install-time asset pack (:modelpack) — Play's 200 MB cap is
    // on the app itself, and the model is ~720 MB. It reads as assets/quado-core-<version>.gguf.
    assetPacks += listOf(":modelpack")
    androidResources {
        // Stored as-is: quantized weights barely compress, a plain copy at first launch is faster,
        // and openFd() (how LocalModel measures it) only works on an uncompressed asset.
        noCompress += listOf("bin", "gguf")
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystoreProps.containsKey("storeFile")) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // kotlin.time.Instant (what kotlinx-datetime 0.7 builds on) is still experimental in Kotlin 2.2.
        freeCompilerArgs += "-opt-in=kotlin.time.ExperimentalTime"
    }
    buildFeatures {
        compose = true
    }
    lint {
        // lint 31.5's bundled Kotlin analyzer can't read ML Kit's Kotlin 2.2 metadata and
        // prints scary "e:" lines; the compiler itself (2.2) is fine. Skip the vital pass.
        checkReleaseBuilds = false
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":shared"))
    // The theme, icons and screens every system shares (Phase B).
    implementation(project(":ui"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.biometric:biometric:1.1.0")
    // Google Play's checkout, used only by copies installed from Play (7.20.1, account/PlayBilling.kt).
    implementation("com.android.billingclient:billing-ktx:8.0.0")
    // Document scanning UI, provided by Play services (the scanner module downloads through Play, not this app).
    // Reading the words off a photo or screenshot of a list (imports). The reader ships inside
    // the app, so it works at once, offline, and on phones without Play services — the
    // Play-services flavour depends on a module download that can quietly never arrive.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // QR codes for linking devices (7.9): encoding only, pure Java, Apache 2.0.
    implementation("com.google.zxing:core:3.5.3")
    // Scanning a link code inside the app (2026-11-28): the camera only on that tap, frames read and dropped on the phone (Apache 2.0).
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    // PDF editing on the phone: merge, split, sign, fill forms (Apache License 2.0).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // Quado's own offline speech recogniser (model in :modelpack, assets/quado-ears).
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")

    // Home screen widgets
    implementation("androidx.glance:glance-appwidget:1.1.0")

    // Local persistence
    implementation("androidx.datastore:datastore-preferences:1.1.1")


    debugImplementation("androidx.compose.ui:ui-tooling")
}
