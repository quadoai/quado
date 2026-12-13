// Phase B of the iPhone port (Quado Promises Playbook): one set of screens for every system.
// - commonMain: Compose Multiplatform code the phone, the iPhone and the computer all draw: the
//   theme (colours, type, motion), Quado's icons and the parts both apps already shared. The
//   phone's screens move in here one by one; new screens are written here.
// - androidMain / desktopMain / iosMain: only what a system does its own way (where the font
//   files live, the phone's status bar colours).
// The phone app and the desktop app both depend on this; the iPhone app (Phase C) will too.
// QUADRANT_DESKTOP_ONLY=1 (machines with no Android SDK) leaves the Android half out.
val desktopOnly = System.getenv("QUADRANT_DESKTOP_ONLY") == "1"

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.android.library") apply false
}
if (!desktopOnly) apply(plugin = "com.android.library")

kotlin {
    jvmToolchain(17)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
        optIn.add("kotlin.time.ExperimentalTime")
    }

    if (!desktopOnly) androidTarget()
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            api(compose.runtime)
            api(compose.foundation)
            api(compose.material3)
            api(compose.ui)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
        }
        // Plain JVM tests for the shared text logic (checklist editing), 2026-12-06.
        val desktopTest by getting { dependencies { implementation(kotlin("test")) } }
        if (!desktopOnly) {
            androidMain.dependencies {
                implementation("androidx.core:core-ktx:1.13.1")
                implementation("androidx.activity:activity-compose:1.9.1")
            }
        }
    }
}

if (!desktopOnly) {
    extensions.configure<com.android.build.gradle.LibraryExtension>("android") {
        namespace = "com.quadrant.ui"
        compileSdk = 36
        defaultConfig { minSdk = 26 }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}
