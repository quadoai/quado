package com.quadrant.app.assist

import java.io.File

/** The native half of [LocalModel]: llama.cpp built into libquadollama (src/main/cpp/quado_llama.cpp). */
internal object LlamaNative {
    /** Receives each generated piece as raw bytes (a piece can end mid character); false stops generation. */
    fun interface Sink { fun piece(bytes: ByteArray): Boolean }

    /**
     * False on phones the library can't run on: 32 bit, or arm64 without the dot product instructions it is
     * built for (checked before loading, because running without them crashes instead of failing).
     * Quado then answers from the words alone, as it does with no model.
     */
    val available: Boolean by lazy {
        val fits = when (android.os.Build.SUPPORTED_ABIS.firstOrNull()) {
            "arm64-v8a" -> runCatching { File("/proc/cpuinfo").readText().contains("asimddp") }.getOrDefault(false)
            "x86_64" -> true
            else -> false
        }
        fits && runCatching { System.loadLibrary("quadollama") }.isSuccess
    }

    external fun load(path: String, nCtx: Int, threads: Int): Long
    external fun generate(handle: Long, prompt: String, maxTokens: Int, temp: Float, topK: Int, topP: Float, seed: Int, sink: Sink): Int
    external fun free(handle: Long)
}
