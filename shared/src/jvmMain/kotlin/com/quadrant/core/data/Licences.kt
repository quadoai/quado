package com.quadrant.core.data

/**
 * What Quado is built from that it didn't make itself, and the terms each comes under — the
 * Open-source licences page on both apps.
 *
 * Closed source doesn't lift other people's terms: the model's terms must travel with every
 * copy (with a "Notice" file — `licences/NOTICE.txt`), the Apache libraries want their licence
 * text, the fonts want the OFL. The texts are resources beside this file. This page and the
 * Terms are the only places a supplier's name appears in the app; the licence texts name them
 * and must be shown as written.
 */
object Licences {

    enum class Where { BOTH, PHONE, DESKTOP }

    class Entry(
        val name: String,
        /** What it does for Quado, in a few words. */
        val role: String,
        val licence: String,
        /** Resource under `licences/`, or null when the terms are linked rather than bundled. */
        val text: String?,
        val where: Where,
        val link: String = "",
    )

    val all = listOf(
        Entry(
            "Gemma 3 1B (modified: fine tuned for Quado by Dubsar LLC)", "The model Quado's assistant runs on, on this device",
            "Gemma Terms of Use", "gemma-terms.txt", Where.BOTH, "ai.google.dev/gemma/terms",
        ),
        Entry(
            "Gemma Prohibited Use Policy", "What the model may not be used for (part of its terms)",
            "Use restrictions", "gemma-prohibited-use.txt", Where.BOTH, "ai.google.dev/gemma/prohibited_use_policy",
        ),
        Entry("Space Grotesk, Space Mono, Outfit, Nunito, Lora", "The typefaces", "SIL Open Font License 1.1", "ofl-1.1.txt", Where.BOTH),
        Entry("Kotlin and kotlinx (coroutines, serialization, datetime, atomicfu)", "The language and its libraries", "Apache License 2.0", "apache-2.0.txt", Where.BOTH),
        Entry(
            "AndroidX and Jetpack (Compose, Glance, DataStore, Lifecycle, Activity, Biometric, WorkManager, Room and their supporting libraries)",
            "The screens, widgets and storage", "Apache License 2.0", "apache-2.0.txt", Where.PHONE,
        ),
        Entry("llama.cpp and ggml", "Runs the model on this device", "MIT License", "mit.txt", Where.BOTH),
        Entry("java-llama.cpp", "Connects the model to the desktop app", "MIT License", "mit.txt", Where.DESKTOP),
        Entry("Microsoft Visual C++ runtime (vcomp140.dll)", "Lets the model use every processor core on Windows", "Microsoft Software License Terms (redistributable)", null, Where.DESKTOP, "visualstudio.microsoft.com/license-terms"),
        Entry("Guava, Okio, JSR-305 annotations, J2ObjC annotations, javax.inject", "Supporting libraries", "Apache License 2.0", "apache-2.0.txt", Where.PHONE),
        Entry("Protocol Buffers", "Supporting library", "BSD 3-Clause License", "bsd-3-protobuf.txt", Where.PHONE),
        Entry("Checker Framework qualifiers, Animal Sniffer annotations", "Supporting annotations", "MIT License", "mit.txt", Where.PHONE),
        Entry(
            "ML Kit: text recognition", "Reading the words on a picture or a scanned page",
            "Google's terms (not open source)", null, Where.PHONE, "developers.google.com/ml-kit/terms",
        ),
        Entry(
            "Compose Multiplatform, Skiko, JetBrains Runtime API, Ktor, JSpecify",
            "The desktop app's windows and drawing", "Apache License 2.0", "apache-2.0.txt", Where.DESKTOP,
        ),
        Entry("Skia (inside Skiko)", "Drawing on the desktop", "BSD 3-Clause License", null, Where.DESKTOP, "skia.org/docs/dev/contrib/license"),
        Entry("Eclipse Angus Mail and Jakarta Mail", "Reading your mail for Found for you on the desktop, only when you connect an account", "Eclipse Distribution License 1.0 (chosen from EPL 2.0, GPL 2.0 with Classpath Exception, or EDL 1.0)", "edl-1.0.txt", Where.DESKTOP),
        Entry("Apache PDFBox", "Reading, showing, making, merging, splitting, signing and filling PDFs on the desktop", "Apache License 2.0", "apache-2.0.txt", Where.DESKTOP),
        Entry("Vosk speech recognition and its small English model (Alpha Cephei)", "Turning speech into words on the phone when it has no recogniser of its own", "Apache License 2.0", "apache-2.0.txt", Where.PHONE),
        Entry("Java Native Access (JNA)", "Supporting library for the speech recogniser", "Apache License 2.0", "apache-2.0.txt", Where.PHONE),
        Entry("PdfBox-Android (Tom Roush, a port of Apache PDFBox)", "Merging, splitting, signing and filling PDFs on the phone", "Apache License 2.0", "apache-2.0.txt", Where.PHONE),
        Entry("SLF4J API", "Logging plumbing for the desktop libraries", "MIT License", "mit.txt", Where.DESKTOP),
        Entry("JSON in Java (org.json)", "Reading and writing your data file", "Public domain", null, Where.DESKTOP, "github.com/stleary/JSON-java"),
        Entry(
            "Java runtime (OpenJDK)", "Runs the desktop app; bundled inside it",
            "GPL v2 with the Classpath Exception", null, Where.DESKTOP,
            "the runtime's own legal folder, installed beside the app (lib/runtime/legal)",
        ),
    )

    /** The entries that apply to one app. */
    fun forPhone() = all.filter { it.where != Where.DESKTOP }
    fun forDesktop() = all.filter { it.where != Where.PHONE }

    /** A bundled licence text, or null if it isn't one of ours. */
    fun text(file: String): String? =
        Licences::class.java.getResourceAsStream("/licences/$file")?.use { it.readBytes().decodeToString() }

    /** The notice the model's terms require to accompany every copy. */
    fun notice(): String = text("NOTICE.txt").orEmpty()
}
