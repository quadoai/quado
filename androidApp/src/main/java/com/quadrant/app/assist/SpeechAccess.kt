package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.quadrant.core.Log
import java.util.Locale

/**
 * Whether this phone can turn speech into words, and how.
 *
 * Quado listens on the phone itself whenever it can. Some phones can, but haven't downloaded
 * the speech pack for the language yet: then Android is asked to fetch it. Some can't at all:
 * then the person may choose, in Settings, to let the phone's own speech service do it, which
 * can send the sound to that service. Without that choice, Quado doesn't listen.
 */
object SpeechAccess {

    /** NONE: a speech app exists but isn't allowed. MISSING: the phone has no speech recognition at all. */
    /** OWN: Quado's own offline recogniser ([OwnEars]), used when the phone has none that answers. */
    enum class State { ON_DEVICE, DOWNLOADING, SERVICE, NONE, MISSING, OWN }

    /** Settings → Quado → Use the phone's speech service. Kept in step by MainActivity. */
    @Volatile var allowService: Boolean = false

    /** Saves that setting; MainActivity points it at the repository. */
    var saveAllow: (Boolean) -> Unit = {}

    /** Turns the speech app on from wherever Quado asked, and remembers it. */
    fun allow() { allowService = true; saveAllow(true) }

    /**
     * After a refusal: true when Android won't ask again ("Don't allow" twice, or "don't ask
     * again"), so the only way back is the app's page in the phone's settings.
     */
    fun micBlocked(context: Context): Boolean {
        var c: Context? = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val activity = c as? android.app.Activity ?: return false
        return !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, android.Manifest.permission.RECORD_AUDIO)
    }

    /** Opens Quado's page in the phone's settings, where the microphone can be allowed. */
    fun openAppSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** What to say when the microphone was refused; opens the settings page when it has to. */
    fun refused(context: Context): String =
        if (micBlocked(context)) {
            openAppSettings(context)
            "The microphone is switched off for Quado. On the page that just opened, tap Permissions, then Microphone, then Allow."
        } else "Quado can't listen without the microphone."

    /** The recognition intent's language: the phone's own. */
    fun language(): String = Locale.getDefault().toLanguageTag()

    /** True when some app on the phone can turn speech into words (Google's, or one the person installed). */
    fun serviceExists(context: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /**
     * The speech app to use: the one chosen in the phone's settings, or else the only one there.
     * GrapheneOS and some other phones have no default until the person picks one (and may have
     * nowhere to pick it), so a speech app they installed would otherwise never be asked.
     */
    fun serviceComponent(context: Context): android.content.ComponentName? = runCatching {
        val installed = context.packageManager.queryIntentServices(Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0)
            .mapNotNull { it.serviceInfo?.let { si -> android.content.ComponentName(si.packageName, si.name) } }
        // The chosen one only while it's still installed; an app removed since leaves a stale name behind.
        val chosen = android.provider.Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
            ?.takeIf { it.isNotBlank() }?.let { android.content.ComponentName.unflattenFromString(it) }
            ?.takeIf { it in installed }
        chosen ?: installed.firstOrNull()
    }.getOrNull()

    fun onDeviceAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !onDeviceSilent(context) &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

    /**
     * How long a recogniser gets to say it is listening. Some phones (GrapheneOS among them)
     * report an on-device recogniser that takes the request and then never answers, neither
     * words nor an error: past this, it isn't going to.
     */
    const val ANSWER_MS = 6000L

    /** A speech app may be loading its model the first time, so it gets longer. */
    const val SERVICE_ANSWER_MS = 8000L

    private fun prefs(context: Context) = context.getSharedPreferences("speech", Context.MODE_PRIVATE)

    /**
     * True once the phone's own recogniser was asked and stayed silent, having never answered
     * on this phone: it is skipped from then on. One that has worked before is only ever slow.
     */
    fun onDeviceSilent(context: Context): Boolean = prefs(context).let { it.getBoolean("onDeviceSilent", false) && !it.getBoolean("onDeviceWorked", false) }

    /** Whether the phone's own recogniser has ever answered here. */
    fun onDeviceWorked(context: Context): Boolean = prefs(context).getBoolean("onDeviceWorked", false)

    fun onDeviceAnswered(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean("onDeviceWorked", false) || p.contains("onDeviceSilent")) p.edit().putBoolean("onDeviceWorked", true).remove("onDeviceSilent").apply()
    }

    /** Marks the recogniser silent, unless it has answered before; returns whether it did. */
    fun markOnDeviceSilent(context: Context): Boolean {
        if (onDeviceWorked(context)) { Log.w("SpeechAccess", "on-device recogniser slow to answer this time"); return false }
        Log.w("SpeechAccess", "on-device recogniser never answered; using the speech app from now on")
        prefs(context).edit().putBoolean("onDeviceSilent", true).apply()
        return true
    }

    /** What to say when a recogniser that works was slow to start. */
    const val SLOW = "Speech recognition didn't start in time. Tap the microphone to try again."

    /**
     * The speech app's own "speak now" screen, for when Android won't connect Quado to its
     * service (seen on GrapheneOS: the session is opened and the app is never started). Prefers
     * the chosen speech app's screen; null when nothing on the phone offers one.
     */
    fun speechActivity(context: Context): Intent? {
        val base = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language())
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        val pm = context.packageManager
        val found = runCatching { pm.queryIntentActivities(base, 0) }.getOrDefault(emptyList())
        if (found.isEmpty()) return null
        val pkg = serviceComponent(context)?.packageName
        val pick = found.firstOrNull { it.activityInfo.packageName == pkg } ?: found.first()
        return base.setClassName(pick.activityInfo.packageName, pick.activityInfo.name)
    }

    /**
     * Whether the speech app itself may use the microphone. It records the sound, not Quado, and
     * a speech app without that permission opens, hears nothing and hands back nothing (an "only
     * this time" grant lapses, which is how one speech app lost it).
     */
    fun serviceMicAllowed(context: Context): Boolean {
        val pkg = serviceComponent(context)?.packageName ?: return true
        return runCatching { context.packageManager.checkPermission(android.Manifest.permission.RECORD_AUDIO, pkg) == android.content.pm.PackageManager.PERMISSION_GRANTED }.getOrDefault(true)
    }

    /** Opens the speech app's own page in the phone's settings, and says what to tap there. */
    fun askServiceMic(context: Context): String {
        val pkg = serviceComponent(context)?.packageName
        if (pkg != null) runCatching {
            context.startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        return "Your phone's speech app isn't allowed to use the microphone, so it can't hear you. On the page that just opened, tap Permissions, then Microphone, then Allow while using the app."
    }

    /** True when the speech app's service was asked before and never answered: use its screen. */
    fun serviceSilent(context: Context): Boolean =
        serviceComponent(context)?.flattenToString()?.let { it == prefs(context).getString("serviceSilent", null) } ?: false

    fun markServiceSilent(context: Context) {
        val c = serviceComponent(context)?.flattenToString() ?: return
        if (prefs(context).getString("serviceWorked", null) == c) { Log.w("SpeechAccess", "speech service slow to answer this time"); return }
        Log.w("SpeechAccess", "speech service $c never answered; using its own screen from now on")
        prefs(context).edit().putString("serviceSilent", c).apply()
    }

    /** The service answered after all: forget that it once didn't. */
    fun serviceAnswered(context: Context) {
        val c = serviceComponent(context)?.flattenToString()
        val p = prefs(context)
        if (p.contains("serviceSilent") || p.getString("serviceWorked", null) != c) p.edit().remove("serviceSilent").putString("serviceWorked", c).apply()
    }

    /** What to say when a recogniser never answered. */
    fun silentText(context: Context, state: State): String =
        if (state == State.SERVICE) "Your phone's speech app didn't answer. Open it once to finish setting it up, then try again."
        else "This phone's speech recognition didn't answer. Install a speech recognition app, then try again."

    /**
     * Works out how this phone can listen and calls [done] on the main thread. On Android 13
     * and later it checks the language is installed for on-device use, and starts the download
     * when it isn't.
     */
    fun check(context: Context, allowService: Boolean = this.allowService, done: (State) -> Unit) {
        val report: (State) -> Unit = { st ->
            Log.w("SpeechAccess", "state=$st onDevice=${onDeviceAvailable(context)} service=${serviceComponent(context)} allowed=$allowService")
            done(st)
        }
        checkInner(context, allowService, report)
    }

    /**
     * True when a recogniser error means "this one can't do it", not silence or a cough: then a
     * speech app on the phone is the next thing to try.
     */
    fun isBroken(error: Int): Boolean = error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
        error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && error != SpeechRecognizer.ERROR_RECOGNIZER_BUSY

    private fun checkInner(context: Context, allowService: Boolean, done: (State) -> Unit) {
        if (OwnEars.testFile(context) != null && OwnEars.usable(context)) { done(State.OWN); return }
        val exists = serviceExists(context)
        val serviceOk = allowService && exists
        // Without a recogniser of the phone's own, Quado listens with its own ears; another app's
        // speech service only for a language those ears don't know, and only when it was chosen.
        val fallback = when { OwnEars.usable(context) -> State.OWN; serviceOk -> State.SERVICE; exists -> State.NONE; else -> State.MISSING }
        if (!onDeviceAvailable(context)) { done(fallback); return }
        if (Build.VERSION.SDK_INT < 33) { done(State.ON_DEVICE); return }
        val recognizer = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
            ?: run { done(fallback); return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language())
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        val lang = language().lowercase()
        fun has(list: List<String>) = list.any { it.lowercase() == lang || it.lowercase().substringBefore('-') == lang.substringBefore('-') }
        runCatching {
            recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    val state = when {
                        has(support.installedOnDeviceLanguages) -> State.ON_DEVICE
                        has(support.pendingOnDeviceLanguages) -> if (OwnEars.usable(context)) State.OWN else State.DOWNLOADING
                        has(support.supportedOnDeviceLanguages) -> {
                            // Supported but not here yet: ask Android to fetch it.
                            runCatching { recognizer.triggerModelDownload(intent) }.onFailure { Log.w("SpeechAccess", "download: ${it.message}") }
                            // While the phone fetches its pack, Quado's own ears can listen.
                            if (OwnEars.usable(context)) State.OWN else State.DOWNLOADING
                        }
                        // The check can come back empty on some phones that listen fine: try.
                        support.installedOnDeviceLanguages.isEmpty() && support.supportedOnDeviceLanguages.isEmpty() -> State.ON_DEVICE
                        else -> fallback
                    }
                    runCatching { recognizer.destroy() }
                    done(state)
                }
                override fun onError(error: Int) {
                    runCatching { recognizer.destroy() }
                    // Not every recogniser can answer the question; assume it can listen.
                    done(State.ON_DEVICE)
                }
            })
        }.onFailure { runCatching { recognizer.destroy() }; done(State.ON_DEVICE) }
    }

    /** A recogniser for [state]: the on-device one, or the phone's own service when allowed. */
    fun create(context: Context, state: State): SpeechRecognizer? = runCatching {
        when (state) {
            State.SERVICE -> serviceComponent(context)?.let { SpeechRecognizer.createSpeechRecognizer(context, it) }
                ?: SpeechRecognizer.createSpeechRecognizer(context)
            State.ON_DEVICE, State.DOWNLOADING -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            State.NONE, State.MISSING, State.OWN -> null
        }
    }.getOrNull()

    /** The language pack is missing: what's true to say about it on this Android version. */
    fun languageMissing(): String =
        if (Build.VERSION.SDK_INT >= 33) "Your phone needs its speech pack for this language. It's being fetched now, so try again in a minute or two."
        else "Your phone hasn't got the speech pack for this language. Download it in the phone's settings, under languages and speech, then try again."

    /** A recogniser stopped for a reason the person should hear about. Null for silence. */
    fun errorText(error: Int, state: State): String? {
        val who = if (state == State.SERVICE) "The speech app" else "Speech recognition"
        return when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Quado needs permission to use the microphone."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, 11 /* server disconnected */ ->
                "$who couldn't reach its service. Check your connection, or use a speech app that works offline."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "$who is busy with something else. Try again in a moment."
            SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn't be read. Another app may be using it."
            else -> "$who stopped unexpectedly. Try again."
        }
    }

    /** What to tell the person when listening can't start. */
    fun explain(state: State): String = when (state) {
        State.DOWNLOADING -> "Your phone is downloading its speech pack for your language. Try again in a minute or two."
        State.NONE -> "This phone can't turn speech into text on its own. To use its speech app instead, turn on Settings → Quado → Use the phone's speech service."
        State.MISSING -> "This phone has no speech recognition installed, so nothing can turn speech into text yet. Install a speech recognition app, then turn on Settings → Quado → Use the phone's speech service."
        else -> ""
    }
}
