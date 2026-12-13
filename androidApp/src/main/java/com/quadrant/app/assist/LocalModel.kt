package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import com.quadrant.core.assist.jsonComplete

/**
 * The model behind Quado. It arrives as assets/quado-core-<version>.gguf — from the install-time asset
 * pack (:modelpack) on Play, or inside the universal APK for direct installs; either way it
 * reads through `context.assets` — and is unpacked once into app storage, because llama.cpp
 * needs a real file path. There is no way to swap it from inside the app: Quado is one
 * assistant, and this is it.
 *
 * Runs entirely on the phone: nothing typed into Quado leaves the device.
 */
object LocalModel {
    private const val TAG = "LocalModel"
    private const val PREFIX = "quado-core-"

    @Volatile private var engine = 0L

    /** The bundled model's file name: its version is in the name, so a new model is always unpacked (two exports can be the same size). */
    private fun assetName(context: Context): String? =
        runCatching { context.assets.list("")?.firstOrNull { it.startsWith(PREFIX) && it.endsWith(".gguf") } }.getOrNull()

    private fun file(context: Context): File? =
        assetName(context)?.let { File(File(context.filesDir, "models").apply { mkdirs() }, it) }

    /** True once the bundled model has been unpacked and this phone can run it. */
    fun isReady(context: Context): Boolean {
        if (!LlamaNative.available) return false
        val f = file(context) ?: return false
        return f.exists() && f.length() == assetSize(context)
    }

    private fun assetSize(context: Context): Long =
        runCatching { context.assets.openFd(assetName(context)!!).use { it.length } }.getOrElse { -1L }

    /**
     * Unpacks the bundled model into app storage if it isn't there yet (an update ships a new
     * name). Safe to call every launch.
     */
    suspend fun ensureUnpacked(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!LlamaNative.available) return@withContext false
        if (isReady(context)) return@withContext true
        // One copy at a time (7.6.10): the app and the widget starting together would otherwise
        // each clear the other's half written file and copy the model twice.
        unpacking.withLock {
            if (isReady(context)) return@withLock true
            val name = assetName(context) ?: return@withLock false
            val target = file(context) ?: return@withLock false
            val tmp = File(target.parentFile, "$name.part")
            runCatching {
                // Earlier models (and the old .task) are not kept beside the new one.
                release()
                target.parentFile?.listFiles()?.filter { it.name != name }?.forEach { it.deleteRecursively() }
                // Not enough room: say so at once instead of filling the phone and failing at the end.
                val need = assetSize(context) + (64L shl 20)
                if ((target.parentFile?.usableSpace ?: 0L) + target.length() < need) {
                    Log.w(TAG, "not enough free space to unpack the model"); return@withLock false
                }
                context.assets.open(name).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
                if (tmp.length() != assetSize(context)) { tmp.delete(); return@withLock false }
                target.delete()
                tmp.renameTo(target)
                Log.i(TAG, "model unpacked (${target.length() / 1048576} MB)")
                true
            }.getOrElse { tmp.delete(); Log.w(TAG, "unpack failed: ${it.message}"); false }
        }
    }

    private val unpacking = kotlinx.coroutines.sync.Mutex()

    private val working = kotlinx.coroutines.sync.Mutex()
    private var seed = 1

    /**
     * Runs [prompt] through the model and returns the raw text. Throws if the model fails to
     * load. Generation streams and stops the moment one complete JSON value has been
     * produced, so a chatty or looping model can't burn the whole context window.
     */
    suspend fun generate(context: Context, prompt: String): String = working.withLock {
        // A run can leave the context in a bad state; one clean retry costs a second and saves the answer.
        runCatching { once(context, prompt) }.getOrElse {
            Log.w(TAG, "generate failed, reloading: ${it.message}")
            release()
            once(context, prompt)
        }
    }

    private suspend fun once(context: Context, prompt: String): String = withContext(Dispatchers.IO) {
        check(LlamaNative.available) { "this phone can't run the model" }
        val handle = synchronized(this@LocalModel) {
            if (engine == 0L) {
                val path = file(context)?.absolutePath ?: error("no model")
                // Two to four threads: the big cores; more only fight over them.
                engine = LlamaNative.load(path, 2048, Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            }
            engine.also { check(it != 0L) { "model failed to load" } }
        }
        // The model's chat markers keep it on task; a low temperature keeps the JSON tidy.
        val wrapped = "<start_of_turn>user\n$prompt<end_of_turn>\n<start_of_turn>model\n"
        val bytes = ByteArrayOutputStream()
        // Bounded, and stoppable at every token: a stuck generation can never hold the lock for good.
        val deadline = System.currentTimeMillis() + 90_000
        val job = coroutineContext[kotlinx.coroutines.Job]
        var timedOut = false
        val n = LlamaNative.generate(handle, wrapped, 512, 0.1f, 40, 0.95f, seed++) { piece ->
            bytes.write(piece)
            timedOut = System.currentTimeMillis() > deadline
            !timedOut && job?.isActive != false && !jsonComplete(bytes.toString(Charsets.UTF_8))
        }
        check(n >= 0) { "generation failed ($n)" }
        if (timedOut) throw IllegalStateException("timed out")
        // Time and length only, never the words (Gate 4 reads these on the phone).
        Log.i(TAG, "answered in ${System.currentTimeMillis() - (deadline - 90_000)} ms, $n pieces")
        bytes.toString(Charsets.UTF_8)
    }

    fun release() {
        synchronized(this) { if (engine != 0L) LlamaNative.free(engine); engine = 0L }
    }

    // ---- cache ----

    /** Everything the engine wrote next to the model (weight caches) plus the app's cache dir. */
    private fun cacheFiles(context: Context): List<File> {
        // The model itself and an unpack in progress (".part") are not cache.
        val current = assetName(context)
        val models = File(context.filesDir, "models").listFiles().orEmpty().filter { it.name != current && !it.name.endsWith(".part") }
        val cache = context.cacheDir.listFiles().orEmpty()
        return models + cache
    }

    fun cacheBytes(context: Context): Long = cacheFiles(context).sumOf { it.walkBottomUp().filter { f -> f.isFile }.sumOf { f -> f.length() } }

    /** Frees the space the engine took over time. The model itself stays; it is rebuilt on the next question. */
    /** Returns bytes freed, or -1 when a question is being answered right now (try again after). */
    suspend fun clearCache(context: Context): Long = withContext(Dispatchers.IO) {
        if (!working.tryLock()) return@withContext -1L
        try {
            val before = cacheBytes(context)
            release()
            cacheFiles(context).forEach { it.deleteRecursively() }
            before - cacheBytes(context)
        } finally { working.unlock() }
    }
}
