package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLock
import com.quadrant.core.time.*

/**
 * Locking a note: this phone's own lock (fingerprint, face or screen lock) or a passcode of the
 * note's own. [onLock] gets the passcode, or null for the phone's lock.
 */
@Composable
fun LockNoteDialog(note: Note, canUseDevice: Boolean, onDismiss: () -> Unit, onLock: (code: String?, hideTitle: Boolean, hint: String) -> Unit) {
    var useCode by remember { mutableStateOf(!canUseDevice) }
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var hideTitle by remember { mutableStateOf(false) }
    val problem = when {
        !useCode -> null
        code.length < 4 -> "At least 4 characters."
        again.isNotEmpty() && again != code -> "The two don't match."
        hint.isNotBlank() && hint.contains(code, ignoreCase = true) -> "The hint can't contain the passcode."
        else -> null
    }
    val ready = !useCode || (problem == null && again == code)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.Lock, null, tint = Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Lock this note", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Its words, captions and files are encrypted on this phone, and in backups and sync.", color = TextSecondary, fontSize = 13.sp)
                if (canUseDevice) LockChoice(
                    selected = !useCode, title = "Fingerprint or screen lock",
                    line = "Opens with this phone's lock. Only this phone can ever open it.",
                ) { useCode = false }
                LockChoice(
                    selected = useCode, title = "A passcode of its own",
                    line = "Opens with a passcode you choose, on this phone and your computer.",
                ) { useCode = true }
                if (useCode) {
                    QField(code, { code = it.take(64) }, "Passcode", keyboardType = KeyboardType.Password, fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth(), autoFocus = true)
                    QField(again, { again = it.take(64) }, "Passcode again", keyboardType = KeyboardType.Password, fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth())
                    QField(hint, { hint = it.take(80) }, "A hint, if you like", fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth())
                    Text(
                        problem ?: "Nobody can reset it, not even me. Forget it and the note stays locked for good.",
                        color = if (problem != null && code.isNotEmpty()) Danger else TextMuted, fontSize = 12.sp,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { hideTitle = !hideTitle }.padding(vertical = 4.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Hide the title too", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("The list shows “Locked note” instead.", color = TextMuted, fontSize = 12.sp)
                    }
                    QSwitch(hideTitle) { hideTitle = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = { onLock(if (useCode) code else null, hideTitle, if (useCode) hint else "") }) {
                Text("Lock", color = if (ready) Accent else TextMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

@Composable
private fun LockChoice(selected: Boolean, title: String, line: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().drawnOutline(selected, shape, tick = true).clip(shape)
            .background(eased(if (selected) Accent.copy(alpha = 0.12f) else Surface2))
            .border(1.dp, BorderColor, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 18.dp)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(line, color = TextSecondary, fontSize = 12.sp)
        }
    }
}

/**
 * The passcode for a locked note. [open] checks it (off the main thread) and returns true when
 * it opened the note. Five wrong tries in a row and it waits half a minute before the next.
 */
@Composable
fun UnlockNoteDialog(note: Note, onDismiss: () -> Unit, open: suspend (String) -> Boolean) {
    var code by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var wrong by remember { mutableIntStateOf(0) }
    var waitUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(nowMillis()) }
    var submit by remember { mutableIntStateOf(0) }
    val hint = remember(note.sealed) { NoteLock.envelope(note)?.hint.orEmpty() }
    LaunchedEffect(waitUntil) { while (nowMillis() < waitUntil) { now = nowMillis(); kotlinx.coroutines.delay(500) }; now = nowMillis() }
    LaunchedEffect(submit) {
        if (submit == 0 || code.isEmpty()) return@LaunchedEffect
        checking = true
        val ok = open(code)
        checking = false
        if (!ok) {
            wrong++; code = ""
            if (wrong % 5 == 0) waitUntil = nowMillis() + 30_000
        }
    }
    val waiting = now < waitUntil
    val go = { if (!checking && !waiting && code.isNotEmpty()) submit++ }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.Lock, null, tint = Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(NoteLock.shownTitle(note), style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QField(code, { code = it.take(64) }, "Passcode", keyboardType = KeyboardType.Password, fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth(), autoFocus = true, onSubmit = go)
                val line = when {
                    waiting -> "Too many tries. Try again in ${((waitUntil - now) / 1000 + 1)} seconds."
                    checking -> "Checking…"
                    wrong > 0 -> "That isn't it." + if (hint.isNotEmpty()) " Hint: $hint" else ""
                    hint.isNotEmpty() -> "Hint: $hint"
                    else -> "This note has a passcode of its own."
                }
                Text(line, color = if (wrong > 0 && !checking) Danger else TextMuted, fontSize = 12.5.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = !checking && !waiting && code.isNotEmpty(), onClick = go) {
                Text("Open", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
