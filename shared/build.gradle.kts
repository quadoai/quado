plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

// Phase A of the iPhone port (Quado Promises Playbook): `shared` is Kotlin Multiplatform.
// - commonMain: plain Kotlin every platform runs, the iPhone included. Almost everything lives
//   here (Quado, the data model, dates, JSON, locks, licence keys, sync merging). New code goes here.
// - jvmMain: only true platform pieces for Android and the desktop: JCA crypto (core.crypto),
//   files (QuadoChatStore, locked note files), sockets and HTTP (Lan, WebDavRemote), bundled
//   licence texts, and the JVM's week and Hijri calendars.
// - appleMain: the iPhone's versions (CommonCrypto and Security, NSCalendar). The iPhone's
//   files, Wi-Fi sync and WebDAV come with the iosApp in Phase C.
// The iOS targets compile on Linux too (klibs only); linking the app framework needs the Mac.
// jvmTest/CryptoCompatTest proves old backups, locked notes and keys still open; commonTest/
// CrossPlatformCryptoTest proves the Apple code opens what the JVM sealed (run it on the Mac).
kotlin {
    jvmToolchain(17)
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    jvm()
    // The iPhone app links Quado's engine as one static framework, QuadoCore (built on the Mac).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { t ->
        t.binaries.framework { baseName = "QuadoCore"; isStatic = true }
    }
    // Not shipped: the Intel Mac VM can't run iPhone code (no Simulator there), but it runs this
    // target's tests, which go through the same appleMain code (CommonCrypto, Security, NSCalendar)
    // the iPhone uses. `./gradlew :shared:macosX64Test` on the Mac.
    macosX64()

    sourceSets {
        all {
            // kotlin.time.Instant and Clock (what kotlinx-datetime 0.7 builds on) are still marked
            // experimental in Kotlin 2.2.
            languageSettings.optIn("kotlin.time.ExperimentalTime")
            // @ObjCName renames the few names Objective-C reserves (YES, NO, NULL) in the iPhone header.
            languageSettings.optIn("kotlin.experimental.ExperimentalObjCName")
        }
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
            // Dates and times on every platform (java.time is JVM only). `api` because the apps
            // receive these types from shared code.
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            // Parsing for the org.json stand in (core.json).
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmMain.dependencies {
            // Android ships org.json in the platform, so it is only needed to compile against here;
            // the desktop shell pulls the real artifact in at runtime.
            compileOnly("org.json:json:20240303")
        }
    }
}
