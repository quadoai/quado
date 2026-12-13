package com.quadrant.app.ui

import com.quadrant.ui.*

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.resolveAsTypeface
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.assist.ChatStore
import com.quadrant.app.assist.DeviceBrain
import com.quadrant.app.assist.Dictation
import com.quadrant.app.assist.SpeechAccess

/**
 * Quado's chat on the phone (Phase B): the screen itself lives in the shared ui module; this hands
 * it the phone's model, the chats file, Android's own text field ([ComposerEdit], notes 188, 219)
 * and the phone's recognisers ([Dictation], with the speech app's own screen and the microphone
 * permission). Provided around every [AssistantPanel] by [ProvideQuadoHost].
 */
class AndroidQuadoHost(private val context: Context) : QuadoHost {
    override val brain: com.quadrant.core.assist.Brain = DeviceBrain(context)

    override fun loadChats() { ChatStore.load(context) }

    @Composable
    override fun rememberVoice(onWords: (heard: String, before: String) -> Unit, onSay: (String) -> Unit): QuadoVoice {
        val words by rememberUpdatedState(onWords)
        val say by rememberUpdatedState(onSay)
        val dictation = remember(context) { Dictation(context) }
        val state = remember { PhoneVoice(dictation) }
        // The speech app's own "speak now" screen, where its service can't be reached directly.
        val speechScreen = rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val heard = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull { it.isNotBlank() }
            com.quadrant.core.Log.w("Dictation", "speech screen came back: code=${result.resultCode} words=${heard != null} extras=${result.data?.extras?.keySet()}")
            when {
                heard != null -> words(com.quadrant.core.assist.SpokenNumbers.tidy(heard), state.before)
                // Nothing came back: say why when we can tell, rather than leaving an empty box.
                !SpeechAccess.serviceMicAllowed(context) -> say(SpeechAccess.askServiceMic(context))
                result.resultCode == android.app.Activity.RESULT_OK -> say("Your phone's speech app didn't catch any words. Try again and start speaking once it's listening.")
            }
        }
        // Allowing the microphone starts listening: tapping the mic a second time isn't needed.
        val micPermission = rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { granted -> if (granted) state.toggle(state.before) else say(SpeechAccess.refused(context)) }
        state.listener = remember {
            object : Dictation.Listener {
                override fun onPartial(heard: String) = words(heard, state.before)
                override fun onFinal(heard: String) { words(heard, state.before); state.on = false }
                override fun onStopped(message: String?) {
                    state.on = false
                    if (dictation.needsAllow) state.askAllow = true else message?.let(say)
                }
                override fun onUseScreen(intent: android.content.Intent) {
                    state.on = false
                    // The speech app records the sound itself: without its own microphone permission it hears nothing.
                    if (!SpeechAccess.serviceMicAllowed(context)) { say(SpeechAccess.askServiceMic(context)); return }
                    runCatching { speechScreen.launch(intent) }.onFailure { say("Speech isn't available just now.") }
                }
            }
        }
        state.askMic = { micPermission.launch(android.Manifest.permission.RECORD_AUDIO) }
        DisposableEffect(Unit) { onDispose { dictation.stop() } }
        if (state.askAllow) AllowSpeechDialog(
            onAllow = { state.askAllow = false; SpeechAccess.allow(); state.on = true; dictation.start(state.listener) },
            onDismiss = { state.askAllow = false },
        )
        return state
    }

    private class PhoneVoice(val dictation: Dictation) : QuadoVoice {
        var on by mutableStateOf(false)
        var askAllow by mutableStateOf(false)
        var before = ""
        lateinit var listener: Dictation.Listener
        var askMic: () -> Unit = {}
        override val listening: Boolean get() = on
        override fun toggle(before: String) {
            if (on) { dictation.stop(); on = false; return }
            this.before = before
            if (!dictation.hasPermission) { askMic(); return }
            on = true
            dictation.start(listener)
        }
    }

    /** Quado's text box: [QField]'s look on Android's own text field ([ComposerEdit], 7.5.1). */
    @Composable
    override fun Composer(
        draft: QuadoDraft,
        chipsOf: (String) -> List<com.quadrant.core.assist.Mentions.Chip>,
        chipsKey: Any?,
        onSwap: (com.quadrant.core.assist.Mentions.Chip?) -> Unit,
        placeholder: String,
        onSubmit: () -> Unit,
        modifier: Modifier,
        autoFocus: Boolean,
        focusNow: Int,
        onFocusedNow: () -> Unit,
    ) {
        val ink = TextPrimary.toArgb()
        val muted = TextMuted.toArgb()
        val accent = Accent.toArgb()
        val typeface by androidx.compose.ui.platform.LocalFontFamilyResolver.current.resolveAsTypeface(LocalAppFont.current)
        val textSize = with(androidx.compose.ui.platform.LocalDensity.current) { 15.sp.toPx() }
        val chips by rememberUpdatedState(chipsOf)
        val swap by rememberUpdatedState(onSwap)
        val submit by rememberUpdatedState(onSubmit)
        val edit = remember {
            ComposerEdit(context).apply {
                this.chipsOf = { t -> chips(t) }
                this.onSwap = { c -> swap(c) }
                this.onSend = { submit() }
                this.onChange = { t, a, b -> draft.value = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(a, b)) }
                setText(draft.value.text)
                // A new box (after list mode, say) keeps the cursor where the draft had it.
                setSelection(draft.value.selection.end.coerceIn(0, draft.value.text.length))
            }
        }
        fun showKeyboard() {
            edit.requestFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.showSoftInput(edit, 0)
        }
        LaunchedEffect(autoFocus) { if (autoFocus) { kotlinx.coroutines.delay(250); showKeyboard() } }
        // The Ask Quado tile: the box takes focus (and the keyboard comes up) once the page is there.
        LaunchedEffect(focusNow) {
            if (focusNow > 0) { kotlinx.coroutines.delay(400); onFocusedNow(); showKeyboard() }
        }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { edit },
            update = { v ->
                v.tintOf = { c -> mentionTint(c).toArgb() }
                v.chipsKey = chipsKey
                v.style(ink, muted, accent, typeface, textSize, placeholder)
                // Changed from outside (a pick from the @ list, a send, the tour filling the box).
                v.show(draft.value.text, draft.value.selection.end)
                v.restyle()
            },
            modifier = modifier
                .heightIn(min = 50.dp)
                .background(Surface2, RoundedCornerShape(12.dp))
                .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** Gives Quado's shared chat the phone's model, chats, voice and text box. */
@Composable
fun ProvideQuadoHost(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val host = remember(context) { AndroidQuadoHost(context) }
    CompositionLocalProvider(LocalQuadoHost provides host, content = content)
}
