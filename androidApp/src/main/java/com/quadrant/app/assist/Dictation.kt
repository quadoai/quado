package com.quadrant.app.assist

import com.quadrant.ui.*

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.quadrant.core.Log

/**
 * Speaking to Quado.
 *
 * The recognition runs **on the phone** — `createOnDeviceSpeechRecognizer`, which uses the
 * language pack the phone already has and never opens a connection. That matters here more
 * than it would elsewhere: Quado's whole promise is that what you tell it stays where you said
 * it, and audio is the easiest thing in the world to send somewhere by accident.
 *
 * Where the phone has no on-device recogniser (it arrived in Android 12, and the pack has to
 * be present), this says so rather than quietly sending the audio somewhere else, unless the
 * person turned on Settings → Quado → Use the phone's speech service. See [SpeechAccess].
 */
class Dictation(private val context: Context) {

    interface Listener {
        /** Words so far, changing as they are heard. */
        fun onPartial(text: String)
        /** The finished sentence. */
        fun onFinal(text: String)
        /** Stopped, with a line to show when something went wrong. */
        fun onStopped(message: String?)
        /** Listening has to happen in the speech app's own screen: launch [intent] for a result. */
        fun onUseScreen(intent: Intent) { onStopped("Speech isn't available just now.") }
    }

    private var recognizer: SpeechRecognizer? = null
    private var ear: OwnEars.Ear? = null

    val hasPermission: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** True when this phone can listen without sending the audio anywhere. */
    val availableOnDevice: Boolean get() = SpeechAccess.onDeviceAvailable(context)

    private var asking = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Set when listening stopped because a speech app exists but isn't allowed yet: ask, don't lecture. */
    var needsAllow = false
        private set

    fun start(listener: Listener) {
        stop()
        if (!hasPermission) { listener.onStopped("Quado needs permission to use the microphone."); return }
        val ticket = ++asking
        needsAllow = false
        SpeechAccess.check(context) { state ->
            if (ticket != asking) return@check
            // A speech app without its own microphone permission hears nothing, whichever way it's asked.
            if (state == SpeechAccess.State.SERVICE && !SpeechAccess.serviceMicAllowed(context)) { listener.onStopped(SpeechAccess.askServiceMic(context)); return@check }
            needsAllow = state == SpeechAccess.State.NONE
            when (state) {
                SpeechAccess.State.NONE, SpeechAccess.State.MISSING, SpeechAccess.State.DOWNLOADING -> listener.onStopped(SpeechAccess.explain(state))
                SpeechAccess.State.OWN -> listenOwn(listener)
                SpeechAccess.State.SERVICE -> {
                    val screen = SpeechAccess.speechActivity(context)
                    if (screen != null && SpeechAccess.serviceSilent(context)) listener.onUseScreen(screen) else begin(listener, state)
                }
                else -> begin(listener, state)
            }
        }
    }

    /** Quado's own ears: the words as they're heard, the sentence when it's done. */
    private fun listenOwn(listener: Listener) {
        Log.w("Dictation", "listening with OWN")
        val ticket = asking
        var heard = ""
        val e = OwnEars.Ear(
            context, continuous = false,
            onPartial = { if (ticket == asking) { heard = it; listener.onPartial(com.quadrant.core.assist.SpokenNumbers.tidy(it)) } },
            onFinal = { text ->
                if (ticket != asking) return@Ear
                ear = null
                val words = text.ifBlank { heard }
                if (words.isBlank()) listener.onStopped(null) else listener.onFinal(com.quadrant.core.assist.SpokenNumbers.tidy(words))
            },
            onFail = { msg -> if (ticket == asking) { ear = null; listener.onStopped(msg) } },
        )
        ear = e
        e.start()
    }

    private fun begin(listener: Listener, state: SpeechAccess.State) {
        if (state == SpeechAccess.State.OWN) { listenOwn(listener); return }
        val engine = SpeechAccess.create(context, state)
        if (engine == null) { listener.onStopped("Speech isn't available just now."); return }
        recognizer = engine
        val ticket = asking
        Log.w("Dictation", "listening with $state")
        // A recogniser that takes the request and then says nothing at all, not even an error,
        // would leave "Listening…" up for ever: give it a few seconds to show it's alive.
        var answered = false
        main.postDelayed({
            if (ticket != asking || answered) return@postDelayed
            stop()
            if (state == SpeechAccess.State.SERVICE) {
                SpeechAccess.markServiceSilent(context)
                SpeechAccess.speechActivity(context)?.let(listener::onUseScreen) ?: listener.onStopped(SpeechAccess.silentText(context, state))
                return@postDelayed
            }
            if (!SpeechAccess.markOnDeviceSilent(context)) { listener.onStopped(SpeechAccess.SLOW); return@postDelayed }
            when {
                OwnEars.usable(context) -> listenOwn(listener)
                SpeechAccess.serviceExists(context) && SpeechAccess.allowService -> begin(listener, SpeechAccess.State.SERVICE)
                SpeechAccess.serviceExists(context) -> { needsAllow = true; listener.onStopped(null) }
                else -> listener.onStopped(SpeechAccess.silentText(context, state))
            }
        }, if (state == SpeechAccess.State.SERVICE) SpeechAccess.SERVICE_ANSWER_MS else SpeechAccess.ANSWER_MS)
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                answered = true
                Log.w("Dictation", "ready ($state)")
                if (state == SpeechAccess.State.SERVICE) SpeechAccess.serviceAnswered(context) else SpeechAccess.onDeviceAnswered(context)
            }
            override fun onBeginningOfSpeech() { answered = true }
            override fun onRmsChanged(rmsdB: Float) { answered = true }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                answered = true
                said(partialResults)?.let(listener::onPartial)
            }

            override fun onResults(results: Bundle?) {
                answered = true
                val text = said(results)
                if (text.isNullOrBlank()) listener.onStopped(null) else listener.onFinal(text)
                stop()
            }

            override fun onError(error: Int) {
                answered = true
                if (ticket != asking) return
                stop()
                val lang = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                Log.w("Dictation", "recogniser error $error in state $state")
                // The phone said it could listen by itself and then couldn't: a speech app on it is next.
                val broken = state != SpeechAccess.State.SERVICE && SpeechAccess.isBroken(error)
                val fallBack = broken && SpeechAccess.serviceExists(context)
                when {
                    broken && OwnEars.usable(context) -> listenOwn(listener)
                    fallBack && SpeechAccess.allowService -> begin(listener, SpeechAccess.State.SERVICE)
                    fallBack -> { needsAllow = true; listener.onStopped(null) }
                    lang -> {
                        // Checking again asks Android to fetch the pack (Android 13 and later).
                        SpeechAccess.check(context) {}
                        listener.onStopped(SpeechAccess.languageMissing())
                    }
                    else -> listener.onStopped(SpeechAccess.errorText(error, state))
                }
            }

            private fun said(bundle: Bundle?): String? =
                bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(com.quadrant.core.assist.SpokenNumbers::tidy)
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { engine.startListening(intent) }
            .onFailure { Log.w("Dictation", "could not start: ${it.message}"); listener.onStopped(null) }
    }

    fun stop() {
        asking++
        ear?.cancel(); ear = null
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
