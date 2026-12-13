package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * What Quado's chat ([AssistantPanel]) needs from the system it runs on (Phase B): the model on the
 * device, where chats are kept, how speech becomes words and the text box itself. The phone hands
 * its own in through [LocalQuadoHost] (Android's text field, because of the keyboard bugs in notes
 * 188 and 219, and its own recognisers); the defaults are a plain Compose field with no voice, which
 * is what the iPhone starts from.
 */
interface QuadoHost {
    /** The model on this device, or null: Quado then answers from the words alone. */
    val brain: com.quadrant.core.assist.Brain? get() = null

    /** Opens the chats kept on this device ([com.quadrant.core.assist.QuadoChatStore.attach]). */
    fun loadChats() {}

    /**
     * The microphone for the composer. [onWords] gets what was heard so far and the text that was
     * in the box when listening started; [onSay] is a line for the banner when speech can't start.
     */
    @Composable
    fun rememberVoice(onWords: (heard: String, before: String) -> Unit, onSay: (String) -> Unit): QuadoVoice = remember { QuadoVoice.None }

    /** Quado's text box: grows to six lines, sends on the keyboard's Send key. */
    @Composable
    fun Composer(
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
    ) = PlainComposer(draft, placeholder, onSubmit, modifier, autoFocus, focusNow, onFocusedNow)
}

/** Listening for the composer. */
interface QuadoVoice {
    val listening: Boolean
    /** Starts listening (keeping [before] in front of what is heard), or stops. */
    fun toggle(before: String)

    object None : QuadoVoice {
        override val listening = false
        override fun toggle(before: String) {}
    }
}

val LocalQuadoHost = staticCompositionLocalOf<QuadoHost> { object : QuadoHost {} }

/** The text box where the system has nothing better: Compose's own field in Quado's look. */
@Composable
fun PlainComposer(
    draft: QuadoDraft,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier,
    autoFocus: Boolean,
    focusNow: Int,
    onFocusedNow: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) { if (autoFocus) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus() } } }
    LaunchedEffect(focusNow) { if (focusNow > 0) { kotlinx.coroutines.delay(400); onFocusedNow(); runCatching { focus.requestFocus() } } }
    Box(
        modifier
            .heightIn(min = 50.dp)
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        if (draft.value.text.isEmpty()) Text(placeholder, color = TextMuted, fontSize = 15.sp)
        BasicTextField(
            value = draft.value,
            onValueChange = { draft.value = it },
            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp, fontFamily = LocalAppFont.current),
            cursorBrush = SolidColor(Accent),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSubmit() }),
            modifier = Modifier.focusRequester(focus),
        )
    }
}
