plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    // kotlin.time.Instant (what kotlinx-datetime 0.7 builds on) is still experimental in Kotlin 2.2.
    compilerOptions { optIn.add("kotlin.time.ExperimentalTime") }
}

dependencies {
    implementation(project(":shared"))
    // The theme, icons and screens every system shares (Phase B).
    implementation(project(":ui"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
    // Android supplies this itself; on the desktop it is an ordinary dependency.
    implementation("org.json:json:20240303")
    // PDFs on the desktop: rendering pages, reading their text, making one from pictures.
    implementation("org.apache.pdfbox:pdfbox:3.0.3")
    // QR codes for linking devices (7.9): encoding only, pure Java, Apache 2.0.
    implementation("com.google.zxing:core:3.5.3")
    // Reading the person's own mail for Found for you (2026-11-29), with their app password: IMAP only,
    // read only. Eclipse Angus Mail (EPL 2.0 / GPL with Classpath Exception / EDL 1.0).
    implementation("org.eclipse.angus:angus-mail:2.0.3")
    // Talking to a model server running on this machine.
    implementation("io.ktor:ktor-client-cio:2.3.12")
    // Quado's own model, in process (Stage F): llama.cpp with natives for Linux, Windows and macOS in one jar.
    implementation("de.kherud:llama:4.2.0")
}

compose.desktop {
    application {
        mainClass = "com.quadrant.desktop.MainKt"
        // Light on memory (2026-11-29): a ceiling the app never needs to reach, and idle memory handed
        // back to the system after a minute instead of held for the whole session.
        jvmArgs("-Xmx1024m", "-XX:+UseG1GC", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30", "-XX:G1PeriodicGCInterval=60000")
        nativeDistributions {
            // Quado's own model ships in the installer (Stage F); the app finds it in compose.application.resources.dir.
            appResourcesRootDir.set(layout.buildDirectory.dir("model-resources"))
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Rpm, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg)
            packageName = "Quado"
            packageVersion = providers.gradleProperty("quado.version").get()
            description = "Your matrix, calendar, notes and Quado in one place"
            vendor = "Quado"
            copyright = "© 2026 Quado"
            // What the packager's own check (suggestRuntimeModules) asks for beyond the defaults,
            // so nothing a library reaches for is missing on someone else's computer (7.6.10).
            modules("java.instrument", "java.management", "java.prefs", "jdk.unsupported", "jdk.crypto.ec", "jdk.management")
            // Calendar files open in Quado on Linux, Windows and macOS (7.1.0): an invite from an
            // email lands in the running window (Handoff) and asks before it's added.
            fileAssociation(mimeType = "text/calendar", extension = "ics", description = "Calendar file")
            // The icons are the window's own mark (Logo.kt markImage), made into files once (desktopApp/icons).
            linux {
                iconFile.set(project.file("icons/quado.png"))
                menuGroup = "Office"
                appCategory = "Office"
            }
            windows {
                iconFile.set(project.file("icons/quado.ico"))
                // Never change this: it is how Windows knows a new installer updates the Quado already there.
                upgradeUuid = "9e34578c-4b83-47a4-b9da-73e0e8fcb0b3"
                menuGroup = "Quado"
                shortcut = true
                dirChooser = true
                // Installs for the person, so no administrator password is asked for.
                perUserInstall = true
            }
            macOS {
                iconFile.set(project.file("icons/quado.icns"))
                bundleID = "com.quado.app"
                dockName = "Quado"
                appCategory = "public.app-category.productivity"
                // Signed and notarized only on a Mac that has the Developer ID certificate and these
                // set (Launch guide, Mac section); without them the build is unsigned, for testing.
                System.getenv("QUADO_MAC_SIGN_ID")?.let { id ->
                    signing {
                        sign.set(true)
                        identity.set(id)
                    }
                }
                System.getenv("QUADO_NOTARY_APPLE_ID")?.let { appleId ->
                    notarization {
                        appleID.set(appleId)
                        password.set(System.getenv("QUADO_NOTARY_PASSWORD") ?: "")
                        teamID.set(System.getenv("QUADO_NOTARY_TEAM_ID") ?: "")
                    }
                }
            }
        }
    }
}
tasks.register<JavaExec>("probe") {
    mainClass.set("com.quadrant.desktop.ProbeKt")
    classpath = sourceSets["main"].runtimeClasspath
}

// The computer's copy of Quado's model: the Q8_0 GGUF beside the project (gradle.properties quado.model), so
// the installers carry it and the app never fetches one. Sync, so an older model never rides along.
val desktopModel = rootProject.file("../quado-core-${providers.gradleProperty("quado.model").get()}-q8_0.gguf")
val copyDesktopModel by tasks.registering(Sync::class) {
    from(desktopModel) { rename { "quado-core.gguf" } }
    from(rootProject.file("shared/src/jvmMain/resources/licences/NOTICE.txt"))  // the model's terms want its notice beside it
    into(layout.buildDirectory.dir("model-resources/common"))
    doFirst { require(desktopModel.exists()) { "Quado's model not found at ${desktopModel.absolutePath}" } }
}
// Windows only: the model library needs Microsoft's OpenMP runtime, which a fresh Windows lacks (the build VM did).
// Beside the project like the model (../windows-runtime, from vc_redist.x64.exe); Main.kt loads it first.
val windowsRuntime = rootProject.file("../windows-runtime/vcomp140.dll")
val copyWindowsRuntime by tasks.registering(Sync::class) {
    from(windowsRuntime)
    // The model library itself too: its own unpack to a temp folder failed on Windows; Main.kt points it here.
    from({ configurations.getByName("runtimeClasspath").filter { it.name.startsWith("llama-") }.map { zipTree(it) } }) {
        include("de/kherud/llama/Windows/x86_64/jllama.dll")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("model-resources/windows"))
    doFirst { require(!System.getProperty("os.name").startsWith("Windows") || windowsRuntime.exists()) { "vcomp140.dll not found at ${windowsRuntime.absolutePath}" } }
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(copyDesktopModel, copyWindowsRuntime) }
