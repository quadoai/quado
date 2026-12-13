package com.quadrant.desktop

import com.quadrant.ui.*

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLock
import com.quadrant.core.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.quadrant.core.time.*

/**
 * Locking a note on the computer: a passcode of its own, or this computer's Quado password (the
 * desktop's stand in for the phone's fingerprint). The same choices and words as the phone's
 * LockNoteDialog, in desktop clothes.
 */
@Composable
fun LockNoteOverlay(state: AppState, note: Note, settings: Settings) {
    val canUseComputer = NoteLocks.canUseComputer(settings)
    var useCode by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var hideTitle by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val problem = when {
        !useCode -> null
        code.length < 4 -> "At least 4 characters."
        again.isNotEmpty() && again != code -> "The two don't match."
        hint.isNotBlank() && hint.contains(code, ignoreCase = true) -> "The hint can't contain the passcode."
        else -> null
    }
    val ready = !busy && if (useCode) problem == null && again == code else password.isNotBlank()
    val close = { state.lockingNote = null }
    fun go() {
        if (!ready) return
        busy = true
        scope.launch {
            // It must be the Quado password itself, or the first lock would set the computer key to whatever was typed.
            if (!useCode && !state.content.unlocks(password)) { busy = false; wrong = true; password = ""; return@launch }
            val stored = withContext(Dispatchers.Default) { NoteLocks.lock(note, if (useCode) code else null, if (useCode) null else password, hideTitle, if (useCode) hint else "") }
            busy = false
            if (stored == null) { wrong = true; password = ""; return@launch }
            state.content.updateNote(stored)
            state.lockingNote = null
            state.editingNote = NoteLock.Open.shown(stored)
            state.say("Locked. It seals again when you close it.")
        }
    }
    Overlay(close, width = 440) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OverlayHeader("Lock this note", close)
            Text("Its words, captions and files are encrypted on this computer, and in backups and sync.", color = TextSecondary, fontSize = 12.sp)
            Choice(useCode, "A passcode of its own", "Opens with a passcode you choose, here and on your phone.") { useCode = true }
            Choice(
                !useCode, "This computer's Quado password",
                if (canUseComputer) "Opens with the password Quado asks for when it starts. Only this computer can open it."
                else "Set a password in Settings, Locking it, first.",
            ) { if (canUseComputer) useCode = false }
            if (useCode) {
                Field(code, { code = it.take(64) }, placeholder = "Passcode", secret = true, modifier = Modifier.fillMaxWidth())
                Field(again, { again = it.take(64) }, placeholder = "Passcode again", secret = true, modifier = Modifier.fillMaxWidth(), onEnter = { go() })
                Field(hint, { hint = it.take(80) }, placeholder = "A hint, if you like", modifier = Modifier.fillMaxWidth())
                Text(
                    problem ?: "Nobody can reset it, not even me. Forget it and the note stays locked for good.",
                    color = if (problem != null && code.isNotEmpty()) Danger else TextMuted, fontSize = 11.sp,
                )
            } else {
                Field(password, { password = it; wrong = false }, placeholder = "Your Quado password", secret = true, modifier = Modifier.fillMaxWidth(), onEnter = { go() })
                if (wrong) Text("That isn't it.", color = Danger, fontSize = 11.sp)
            }
            Toggle("Hide the title too", "The list shows “Locked note” instead.", hideTitle) { hideTitle = it }
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = close)
                Spacer(Modifier.width(8.dp))
                Btn(if (busy) "Locking…" else "Lock", enabled = ready) { go() }
            }
        }
    }
}

@Composable
private fun Choice(selected: Boolean, title: String, line: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().drawnOutline(selected, shape, tick = true).clip(shape)
            .background(eased(if (selected) Accent.copy(alpha = 0.12f) else Surface2))
            .border(1.dp, BorderColor, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(line, color = TextSecondary, fontSize = 11.5.sp)
    }
}

/** The passcode (or this computer's password) for a locked note. Five wrong tries and it waits half a minute. */
@Composable
fun UnlockNoteOverlay(state: AppState, note: Note) {
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember(note.id) { mutableIntStateOf(NoteLocks.wrongTries[note.id] ?: 0) }
    var waitUntil by remember(note.id) { mutableLongStateOf(NoteLocks.waitUntil[note.id] ?: 0L) }
    var now by remember { mutableLongStateOf(nowMillis()) }
    val scope = rememberCoroutineScope()
    val envelope = remember(note.sealed) { NoteLock.envelope(note) }
    val byCode = note.lock == NoteLock.CODE
    LaunchedEffect(waitUntil) { while (nowMillis() < waitUntil) { now = nowMillis(); kotlinx.coroutines.delay(500) }; now = nowMillis() }
    val waiting = now < waitUntil
    val close = { state.unlockingNote = null }
    fun go() {
        if (busy || waiting || secret.isEmpty()) return
        busy = true
        scope.launch {
            val s = withContext(Dispatchers.Default) { NoteLocks.unlock(note, secret) }
            busy = false
            if (s == null) {
                wrong++; secret = ""; NoteLocks.wrongTries[note.id] = wrong
                if (wrong % 5 == 0) { waitUntil = nowMillis() + 30_000; NoteLocks.waitUntil[note.id] = waitUntil }
                return@launch
            }
            NoteLocks.wrongTries.remove(note.id); NoteLocks.waitUntil.remove(note.id)
            state.unlockingNote = null
            state.editingNote = NoteLock.Open.shown(note)
        }
    }
    Overlay(close, width = 380) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OverlayHeader(NoteLock.shownTitle(note), close)
            Field(secret, { secret = it.take(64) }, placeholder = if (byCode) "Passcode" else "Your Quado password", secret = true, modifier = Modifier.fillMaxWidth(), onEnter = { go() })
            val hint = envelope?.hint.orEmpty()
            Text(
                when {
                    waiting -> "Too many tries. Try again in ${(waitUntil - now) / 1000 + 1} seconds."
                    busy -> "Checking…"
                    wrong > 0 -> "That isn't it." + if (hint.isNotEmpty()) " Hint: $hint" else ""
                    hint.isNotEmpty() -> "Hint: $hint"
                    byCode -> "This note has a passcode of its own."
                    else -> "This note opens with this computer's Quado password."
                },
                color = if (wrong > 0 && !busy) Danger else TextMuted, fontSize = 11.5.sp,
            )
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = close)
                Spacer(Modifier.width(8.dp))
                Btn("Open", enabled = !busy && !waiting && secret.isNotEmpty()) { go() }
            }
        }
    }
}
