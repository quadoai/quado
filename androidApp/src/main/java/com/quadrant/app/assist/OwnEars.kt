package com.quadrant.app.assist

import com.quadrant.ui.*

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.quadrant.core.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.abs
import com.quadrant.core.time.*

/**
 * Quado's own ears: speech turned into words inside the app, with a small offline model that
 * ships with it (assets/quado-ears, in the model pack). Nothing is sent anywhere, and nothing
 * depends on another app, which is what makes the microphone work on phones with no speech
 * recognition of their own (GrapheneOS) or with a speech app Android won't connect to.
 *
 * The model is English; other languages still go to the phone's recogniser or a speech app.
 */
object OwnEars {
    private const val ASSET = "quado-ears"
    const val RATE = 16000

    private val lock = Any()
    @Volatile private var model: Model? = null

    /**
     * For testing without speaking: a 16 kHz mono WAV at Android/data/<app>/files/ears-test.wav is
     * heard instead of the microphone, and makes Quado use its own ears. Only adb can put it there,
     * and it is only listened to while USB debugging is on (7.6.10), so a file left behind can't
     * stand in for anyone's voice.
     */
    fun testFile(context: Context): File? {
        val debugging = runCatching { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)
        if (!debugging) return null
        return context.getExternalFilesDir(null)?.let { File(it, "ears-test.wav") }?.takeIf { it.isFile }
    }

    /** True when the model is in the app and the phone's language is one it knows. */
    fun usable(context: Context): Boolean = SpeechAccess.language().lowercase().startsWith("en") && present(context)

    private fun present(context: Context): Boolean =
        runCatching { context.assets.list(ASSET)?.contains("uuid") == true }.getOrDefault(false)

    /** The model, unpacked from the app on first use (a second or two) and kept loaded. Call off the main thread. */
    fun model(context: Context): Model? = synchronized(lock) {
        model ?: runCatching { Model(unpack(context).path) }
            .onFailure { Log.w("OwnEars", "could not load the speech model: ${it.message}") }
            .getOrNull()?.also { model = it }
    }

    /** Loads the model in the background so the first tap of the mic doesn't wait for it. */
    fun warmUp(context: Context) {
        if (!usable(context) || model != null) return
        Thread { model(context.applicationContext) }.apply { isDaemon = true; start() }
    }

    private fun unpack(context: Context): File {
        val target = File(context.filesDir, ASSET)
        val want = context.assets.open("$ASSET/uuid").use { it.readBytes().decodeToString() }.trim()
        val have = File(target, "uuid").takeIf { it.exists() }?.readText()?.trim()
        if (have == want) return target
        target.deleteRecursively()
        copy(context, ASSET, target)
        return target
    }

    private fun copy(context: Context, from: String, to: File) {
        val children = context.assets.list(from).orEmpty()
        if (children.isEmpty()) {
            to.parentFile?.mkdirs()
            context.assets.open(from).use { i -> to.outputStream().use { i.copyTo(it) } }
        } else children.forEach { copy(context, "$from/$it", File(to, it)) }
    }

    /**
     * One listening: reads the microphone and hands back words as they're heard.
     * [continuous] keeps going until [Ear.stop]; otherwise it ends at the first finished
     * sentence, or after [quietMs] of hearing nothing at all.
     */
    class Ear(
        private val context: Context,
        private val continuous: Boolean,
        private val onPartial: (String) -> Unit,
        private val onFinal: (String) -> Unit,
        private val onLevel: (Float) -> Unit = {},
        private val onFail: (String) -> Unit,
        /** Also keep the sound as a WAV file (voice notes). */
        private val recordTo: File? = null,
        private val quietMs: Long = 8000,
    ) {
        private val main = Handler(Looper.getMainLooper())
        @Volatile private var running = false
        private var thread: Thread? = null
        @Volatile private var ended = false

        @SuppressLint("MissingPermission")
        fun start() {
            running = true
            thread = Thread {
                val m = model(context)
                if (m == null) { post { onFail("Quado's speech model couldn't be loaded. Try again in a moment.") }; return@Thread }
                val rec = runCatching { Recognizer(m, RATE.toFloat()) }.getOrElse { post { onFail("Speech recognition couldn't start.") }; return@Thread }
                val test = testFile(context)?.let { f -> runCatching { f.inputStream().also { it.skip(44) } }.getOrNull() }
                val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val audio = if (test != null) null else runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE)) }.getOrNull()
                if (test == null && (audio == null || audio.state != AudioRecord.STATE_INITIALIZED)) {
                    audio?.release(); rec.close()
                    post { onFail("The microphone couldn't be opened. Another app may be using it.") }
                    return@Thread
                }
                val wav = recordTo?.let { f -> runCatching { f.parentFile?.mkdirs(); FileOutputStream(f).also { it.write(ByteArray(44)) } }.getOrNull() }
                val buf = ByteArray(RATE / 5 * 2) // 200 ms
                var lastHeard = nowMillis()
                var lastPartial = ""
                runCatching { audio?.startRecording() }
                if (test != null) Log.w("OwnEars", "hearing the test recording instead of the microphone")
                try {
                    while (running) {
                        val n = if (test != null) {
                            // The test recording at speaking pace, then silence.
                            Thread.sleep(200)
                            test.read(buf, 0, buf.size).let { r -> if (r <= 0) { buf.fill(0); buf.size } else r }
                        } else audio!!.read(buf, 0, buf.size)
                        if (n < 0) { post { onFail("The microphone stopped.") }; break }
                        if (n == 0) { Thread.sleep(10); continue }
                        wav?.let { runCatching { it.write(buf, 0, n) } }
                        var peak = 0
                        var i = 0
                        while (i + 1 < n) { val v = (buf[i].toInt() and 0xff) or (buf[i + 1].toInt() shl 8); if (abs(v.toShort().toInt()) > peak) peak = abs(v.toShort().toInt()); i += 2 }
                        val level = (peak / 12000f).coerceIn(0f, 1f)
                        post { onLevel(level) }
                        if (rec.acceptWaveForm(buf, n)) {
                            val text = JSONObject(rec.result).optString("text").trim()
                            lastPartial = ""
                            if (text.isNotEmpty()) {
                                lastHeard = nowMillis()
                                post { onFinal(text) }
                                if (!continuous) break
                            }
                        } else {
                            val partial = JSONObject(rec.partialResult).optString("partial").trim()
                            if (partial.isNotEmpty() && partial != lastPartial) {
                                lastPartial = partial; lastHeard = nowMillis()
                                post { onPartial(partial) }
                            }
                        }
                        // Nothing heard for a while on a single sentence: stop rather than listen for ever.
                        if (!continuous && nowMillis() - lastHeard > quietMs) break
                    }
                    // Whatever was being said when it stopped still counts.
                    if (!ended) {
                        val tail = JSONObject(rec.finalResult).optString("text").trim()
                        tailText = tail
                        if (!quietStop) {
                            if (tail.isNotEmpty()) post { onFinal(tail) }
                            else if (!continuous) post { onFinal("") }
                        }
                    }
                } finally {
                    runCatching { audio?.stop() }
                    audio?.release()
                    runCatching { test?.close() }
                    rec.close()
                    wav?.let { runCatching { it.close() }; recordTo?.let(::writeHeader) }
                    running = false
                }
            }.apply { isDaemon = true; start() }
        }

        @Volatile private var quietStop = false
        @Volatile private var tailText = ""

        /**
         * Stops and waits (briefly) for the microphone to close: returns the words of the sentence
         * in progress instead of posting them, and the recording file is complete when it returns.
         */
        fun finish(waitMs: Long = 1500): String {
            quietStop = true
            running = false
            runCatching { thread?.join(waitMs) }
            return tailText
        }

        /** Stops listening; the words of the sentence in progress still arrive. */
        fun stop() { running = false }

        /** Stops without handing anything more back. */
        fun cancel() { ended = true; running = false }

        val isRunning: Boolean get() = running

        private fun post(block: () -> Unit) { if (!ended) main.post { if (!ended) block() } }

        private fun writeHeader(f: File) {
            val dataLen = f.length() - 44
            if (dataLen <= 0) return
            RandomAccessFile(f, "rw").use { r ->
                fun i32(v: Long) { r.write(byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte(), (v shr 16 and 0xff).toByte(), (v shr 24 and 0xff).toByte())) }
                fun i16(v: Int) { r.write(byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte())) }
                r.seek(0)
                r.write("RIFF".toByteArray()); i32(dataLen + 36); r.write("WAVE".toByteArray())
                r.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(RATE.toLong()); i32(RATE * 2L); i16(2); i16(16)
                r.write("data".toByteArray()); i32(dataLen)
            }
        }
    }
}
