package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.quadrant.core.Log
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import com.quadrant.core.time.*

/**
 * Listening for a long time: a lecture, a meeting, a voice note.
 *
 * Speech is turned into words by the phone's own on-device recogniser, the same one Quado's
 * microphone uses, so the audio never leaves the phone (unless the person chose the phone's
 * speech service in Settings; see [SpeechAccess]). A recogniser hears one stretch of
 * speech and stops; this keeps it going, one stretch after another, and strings the words
 * together until [stop].
 *
 * When [recordTo] is given (voice notes), the sound is also kept as a WAV file: on Android 13
 * and later the app reads the microphone itself and hands the same sound to the recogniser,
 * so both happen at once. Where that isn't possible the words are still written; the
 * recording is simply skipped, and [Result.recorded] says so.
 */
class Listening(private val context: Context) {

    interface Listener {
        /** Everything heard so far, plus the words still being heard. */
        fun onText(settled: String, hearing: String)
        /** How loud it is, 0..1, for the animation. */
        fun onLevel(level: Float)
        fun onProblem(message: String)
    }

    data class Result(val text: String, val recorded: File?, val millis: Long)

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    /** Quado's own ears, when the phone has no recogniser that answers. */
    private var ear: OwnEars.Ear? = null
    private var earFile: File? = null
    private var listener: Listener? = null
    private val settled = StringBuilder()
    @Volatile private var running = false
    private var startedAt = 0L

    // Reading the microphone ourselves (Android 13+), for recording alongside the words.
    private var record: AudioRecord? = null
    private var pump: Thread? = null
    private var wav: File? = null
    private var pipeWrite: ParcelFileDescriptor.AutoCloseOutputStream? = null
    private var ownAudio = false
    /** One unbroken session that reports each stretch as it ends (Android 13+), until it proves unsupported. */
    private var segmented = Build.VERSION.SDK_INT >= 33
    private var heardThisSession = false
    /** Starts that have been asked for; a check that answers late for an older one is ignored. */
    private var ticket = 0
    /** Recogniser failures in a row with nothing heard: past a few, it isn't going to work. */
    private var failures = 0
    /** The recogniser has shown it is alive since this start; later stretches aren't watched. */
    private var answeredOnce = false

    val available: Boolean get() = SpeechAccess.onDeviceAvailable(context)

    /** True while the words come from a speech app rather than the phone itself. */
    val usingService: Boolean get() = how == SpeechAccess.State.SERVICE

    private var how = SpeechAccess.State.ON_DEVICE

    /** Set when listening stopped because a speech app exists but isn't allowed yet. */
    var needsAllow = false
        private set

    fun start(listener: Listener, recordTo: File? = null) {
        stop()
        this.listener = listener
        settled.clear()
        running = true
        startedAt = nowMillis()
        needsAllow = false
        failures = 0
        answeredOnce = false
        val mine = ++ticket
        SpeechAccess.check(context) { state ->
            if (!running || mine != ticket) return@check
            needsAllow = state == SpeechAccess.State.NONE
            if (state == SpeechAccess.State.NONE || state == SpeechAccess.State.MISSING || state == SpeechAccess.State.DOWNLOADING) {
                listener.onProblem(SpeechAccess.explain(state))
                running = false
                return@check
            }
            if (state == SpeechAccess.State.SERVICE && !SpeechAccess.serviceMicAllowed(context)) {
                running = false
                listener.onProblem(SpeechAccess.askServiceMic(context))
                return@check
            }
            if (state == SpeechAccess.State.SERVICE && SpeechAccess.serviceSilent(context)) {
                running = false
                listener.onProblem("Your phone's speech app won't listen for long stretches on this phone. Quado's microphone still works: tap it and speak a sentence at a time.")
                return@check
            }
            how = state
            if (state == SpeechAccess.State.OWN) { listenOwn(recordTo); return@check }
            ownAudio = recordTo != null && Build.VERSION.SDK_INT >= 33 && startOwnAudio(recordTo)
            next()
        }
    }

    /** Quado's own ears for the whole session: they keep going until [stop], and record when asked. */
    private fun listenOwn(recordTo: File?) {
        earFile = recordTo
        val e = OwnEars.Ear(
            context, continuous = true,
            onPartial = { listener?.onText(settled.toString().trim(), it) },
            onFinal = { keep(it) },
            onLevel = { listener?.onLevel(it) },
            onFail = { msg -> running = false; listener?.onProblem(msg) },
            recordTo = recordTo,
        )
        ear = e
        e.start()
    }

    /** Stops listening and hands back everything heard. */
    fun stop(): Result {
        running = false
        ticket++
        ear?.let { e ->
            ear = null
            val tail = e.finish()
            if (tail.isNotBlank()) keep(tail)
            val f = earFile?.takeIf { it.length() > 44 + RATE / 2 }
            earFile = null
            val text = settled.toString().trim()
            return Result(text, f, if (startedAt == 0L) 0 else nowMillis() - startedAt)
        }
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        val file = stopOwnAudio()
        val text = settled.toString().trim()
        return Result(text, file, if (startedAt == 0L) 0 else nowMillis() - startedAt)
    }

    /** One stretch of listening; when it ends, the next begins. */
    private fun next() {
        if (!running) return
        heardThisSession = false
        runCatching { recognizer?.destroy() }
        val engine = SpeechAccess.create(context, how)
        if (engine == null) { listener?.onProblem("Speech isn't available just now."); running = false; return }
        recognizer = engine
        // A recogniser that never answers at all (not even an error) is caught here, once per start.
        var answered = answeredOnce
        val mine = ticket
        if (!answered) main.postDelayed({
            if (!running || mine != ticket || answered || recognizer !== engine) return@postDelayed
            Log.w("Listening", "recogniser never answered in state $how")
            runCatching { engine.destroy() }; recognizer = null
            if (how == SpeechAccess.State.SERVICE) {
                SpeechAccess.markServiceSilent(context)
                running = false
                listener?.onProblem(
                    if (SpeechAccess.speechActivity(context) != null) "Your phone's speech app won't listen for long stretches on this phone. Quado's microphone still works: tap it and speak a sentence at a time."
                    else SpeechAccess.silentText(context, how),
                )
                return@postDelayed
            }
            if (!SpeechAccess.markOnDeviceSilent(context)) { running = false; listener?.onProblem(SpeechAccess.SLOW); return@postDelayed }
            when {
                SpeechAccess.serviceExists(context) && SpeechAccess.allowService -> { how = SpeechAccess.State.SERVICE; next() }
                SpeechAccess.serviceExists(context) -> { needsAllow = true; running = false; listener?.onProblem("") }
                else -> { running = false; listener?.onProblem(SpeechAccess.silentText(context, how)) }
            }
        }, if (how == SpeechAccess.State.SERVICE) SpeechAccess.SERVICE_ANSWER_MS else SpeechAccess.ANSWER_MS)
        fun alive() {
            if (!answeredOnce) { if (how == SpeechAccess.State.SERVICE) SpeechAccess.serviceAnswered(context) else SpeechAccess.onDeviceAnswered(context) }
            answered = true; answeredOnce = true
        }
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { alive() }
            override fun onBeginningOfSpeech() { alive() }
            override fun onRmsChanged(rmsdB: Float) { alive(); if (!ownAudio) listener?.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                alive()
                words(partialResults)?.let { listener?.onText(settled.toString().trim(), it) }
            }
            override fun onSegmentResults(segmentResults: Bundle) { heardThisSession = true; failures = 0; keep(words(segmentResults)) }
            override fun onEndOfSegmentedSession() { main.postDelayed({ next() }, 50) }
            override fun onResults(results: Bundle?) {
                alive()
                failures = 0
                keep(words(results))
                main.postDelayed({ next() }, 50)
            }
            override fun onError(error: Int) {
                alive()
                if (!running) return
                val lang = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                Log.w("Listening", "recogniser error $error in state $how")
                // The phone said it could listen by itself and then couldn't, before hearing a word:
                // a speech app on the phone is next.
                val fallBack = how != SpeechAccess.State.SERVICE && settled.isEmpty() && !heardThisSession &&
                    error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT && SpeechAccess.isBroken(error) && SpeechAccess.serviceExists(context)
                when {
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { listener?.onProblem("Quado needs permission to use the microphone."); running = false }
                    fallBack && SpeechAccess.allowService -> { how = SpeechAccess.State.SERVICE; main.postDelayed({ next() }, 120) }
                    fallBack -> { needsAllow = true; running = false; listener?.onProblem("") }
                    // No pack for this language here, but a speech app the person allowed may have one.
                    lang && how != SpeechAccess.State.SERVICE && SpeechAccess.allowService && SpeechAccess.serviceExists(context) -> {
                        how = SpeechAccess.State.SERVICE
                        main.postDelayed({ next() }, 120)
                    }
                    lang -> {
                        SpeechAccess.check(context) {}
                        listener?.onProblem(SpeechAccess.languageMissing()); running = false
                    }
                    // Silence, a cough, a pause between thoughts: just listen again.
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> main.postDelayed({ next() }, 120)
                    else -> {
                        // A recogniser that can't do one long session says so straight away: use stretches instead.
                        if (segmented && !ownAudio && !heardThisSession && (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_SERVER || error == 15 /* cannot check support */)) {
                            Log.w("Listening", "segmented session refused ($error); listening in stretches")
                            segmented = false
                        }
                        if (ownAudio && error == SpeechRecognizer.ERROR_CLIENT) {
                            // The recogniser wouldn't take our sound: carry on with the words alone.
                            Log.w("Listening", "own audio refused; words only")
                            stopOwnAudio(); ownAudio = false
                        }
                        // A real failure, again and again with nothing heard: say so instead of spinning.
                        failures++
                        if (failures >= 5) {
                            listener?.onProblem(SpeechAccess.errorText(error, how) ?: "Speech recognition stopped unexpectedly. Try again.")
                            running = false
                        } else main.postDelayed({ next() }, 200L * failures)
                    }
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Long pauses are part of a lecture; don't end the stretch on every breath.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000)
            if (Build.VERSION.SDK_INT >= 33 && !ownAudio && segmented) {
                // One session for the whole talk: the recogniser cuts it into stretches at pauses
                // and hands each back, without stopping the microphone in between.
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500)
            }
            if (Build.VERSION.SDK_INT >= 33 && ownAudio) {
                newPipe()?.let { read ->
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                }
            }
        }
        runCatching { engine.startListening(intent) }.onFailure {
            Log.w("Listening", "could not start: ${it.message}")
            main.postDelayed({ next() }, 400)
        }
    }

    private fun keep(words: String?) {
        if (words.isNullOrBlank()) return
        val w = com.quadrant.core.assist.SpokenNumbers.tidy(words)
        if (settled.isNotEmpty()) settled.append(if (settled.last() in ".!?") " " else ". ")
        settled.append(w)
        listener?.onText(settled.toString().trim(), "")
    }

    private fun words(b: Bundle?): String? = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    // ---- our own microphone, for recording ----

    private fun newPipe(): ParcelFileDescriptor? = runCatching {
        val (read, write) = ParcelFileDescriptor.createPipe()
        runCatching { pipeWrite?.close() }
        pipeWrite = ParcelFileDescriptor.AutoCloseOutputStream(write)
        read
    }.getOrNull()

    @android.annotation.SuppressLint("MissingPermission")
    private fun startOwnAudio(file: File): Boolean = runCatching {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        file.parentFile?.mkdirs()
        val out = FileOutputStream(file)
        out.write(ByteArray(44)) // header, written properly at the end
        record = rec; wav = file
        rec.startRecording()
        pump = Thread {
            val buf = ShortArray(RATE / 10)
            val bytes = ByteArray(buf.size * 2)
            while (running && record != null) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) { Log.w("Listening", "microphone read failed ($n)"); break }
                if (n == 0) { Thread.sleep(10); continue }
                var peak = 0
                for (i in 0 until n) {
                    val v = buf[i].toInt()
                    bytes[i * 2] = (v and 0xff).toByte(); bytes[i * 2 + 1] = (v shr 8 and 0xff).toByte()
                    if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
                }
                runCatching { out.write(bytes, 0, n * 2) }
                runCatching { pipeWrite?.write(bytes, 0, n * 2) }
                val level = (peak / 12000f).coerceIn(0f, 1f)
                main.post { listener?.onLevel(level) }
            }
            runCatching { out.close() }
        }.also { it.start() }
        true
    }.getOrElse { Log.w("Listening", "no own audio: ${it.message}"); false }

    private fun stopOwnAudio(): File? {
        val rec = record ?: return null
        record = null
        runCatching { rec.stop() }
        runCatching { pump?.join(500) }
        runCatching { rec.release() }
        runCatching { pipeWrite?.close() }
        pipeWrite = null
        val f = wav ?: return null
        wav = null
        return runCatching { writeHeader(f); f }.getOrNull()?.takeIf { it.length() > 44 + RATE / 2 }
    }

    private fun writeHeader(f: File) {
        val dataLen = f.length() - 44
        RandomAccessFile(f, "rw").use { r ->
            fun i32(v: Long) { r.write(byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte(), (v shr 16 and 0xff).toByte(), (v shr 24 and 0xff).toByte())) }
            fun i16(v: Int) { r.write(byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte())) }
            r.seek(0)
            r.write("RIFF".toByteArray()); i32(dataLen + 36); r.write("WAVE".toByteArray())
            r.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(RATE.toLong()); i32(RATE * 2L); i16(2); i16(16)
            r.write("data".toByteArray()); i32(dataLen)
        }
    }

    companion object {
        const val RATE = 16000
    }
}
