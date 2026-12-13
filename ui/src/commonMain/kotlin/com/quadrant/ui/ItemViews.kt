package com.quadrant.ui


import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Event
import com.quadrant.core.data.ItemView
import com.quadrant.core.data.Task

/**
 * A task opened to read, the way a note opens. Every existing task opens like this (6.36.0), from
 * the matrix, the to do list, a reminder: tapping the words, or Edit, turns the same sheet into
 * the editor. The steps tick from here.
 */
@Composable
fun TaskViewBody(
    t: Task,
    onClose: () -> Unit,
    /** True when the words were tapped: the editor opens with the title ready to type in. */
    onEdit: (typing: Boolean) -> Unit,
    onToggleDone: ((Task) -> Unit)?,
    onToggleStep: ((Task, Int) -> Unit)?,
    onFocus: ((Task) -> Unit)? = null,
    onBreakDown: ((Task) -> Unit)? = null,
    onVoiceNote: ((Task) -> Unit)? = null,
) {
    val tint = taskTint(t.color, t.quadrant)
    Column(Modifier.fillMaxWidth()) {
        ViewHeader(onClose, extra = if (onFocus != null) ({ IconChip(QIcons.Timer, "Focus on this task", onClick = { onFocus(t) }) }) else null) {
            if (onToggleDone != null) RoundCheck(t.done, tint, onToggle = { onToggleDone(t) })
            else Box(Modifier.size(12.dp).background(tint, CircleShape))
        }
        Readable({ onEdit(true) }) {
            Text(
                t.text, color = if (t.done) TextMuted else TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
            )
            Spacer(Modifier.height(12.dp))
            // The facts and the notes in the same boxes as Quado's answers (7.4.0).
            ViewBox(QIcons.Matrix, "Details", tint) { Lines(ItemView.task(t), tint) }
            if (t.description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                ViewBox(QIcons.Notes, "Notes", tint) { Text(t.description, color = TextSecondary, fontSize = 15.sp, lineHeight = 21.sp) }
            }
        }
        if (t.subtasks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            ViewBox(QIcons.Steps, "Steps ${t.stepsLine}", tint) {
            StepProgress(t.subtasks.count { it.done }, t.subtasks.size, tint)
            Spacer(Modifier.height(4.dp))
            t.subtasks.forEachIndexed { i, s ->
                val tick = { if (onToggleStep != null) onToggleStep(t, i) else onEdit(false) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = tick).padding(vertical = 7.dp),
                ) {
                    RoundCheck(s.done, tint, onToggle = tick, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        s.text, color = if (s.done) TextMuted else TextPrimary, fontSize = 15.sp,
                        textDecoration = if (s.done) TextDecoration.LineThrough else null,
                    )
                }
            }
            }
        }
        // Voice notes on it (7.2.0), each with its summary already in the notes above.
        // Only those on this phone: recordings stay on the device that made them (and its backups).
        val platform = LocalPlatform.current
        val here = remember(t.recordings) { t.recordings.filter { platform.recordingExists(t.filesKey, it.name) } }
        if (here.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            ViewBox(QIcons.Mic, "Voice notes", tint) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    here.forEach { a -> LocalAudioRow.current(t.filesKey, a, false) {} }
                }
            }
        }
        if (!t.done && (onBreakDown != null && t.subtasks.isEmpty() || onVoiceNote != null)) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onBreakDown != null && t.subtasks.isEmpty()) ActionPill(QIcons.Steps, "Add steps") { onBreakDown(t) }
                if (onVoiceNote != null) ActionPill(QIcons.Mic, "Voice note") { onVoiceNote(t) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onToggleDone != null) QButton(if (t.done) "Not done" else "Mark done", onClick = { onToggleDone(t) }, primary = false, modifier = Modifier.weight(1f))
            QButton("Edit", onClick = { onEdit(false) }, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** An event opened to read: when, where, how it repeats, its notes. Tap or Edit to change it. */
@Composable
fun EventViewBody(
    e: Event,
    occurrence: String?,
    calendarName: String?,
    tint: Color,
    onClose: () -> Unit,
    onEdit: (typing: Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        ViewHeader(onClose) { Box(Modifier.size(12.dp).background(tint, CircleShape)) }
        Readable({ onEdit(true) }) {
            Text(e.title, color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            ViewBox(QIcons.Event, "When and where", tint) { Lines(ItemView.event(e, occurrence, calendarName), tint) }
            if (e.notes.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                ViewBox(QIcons.Notes, "Notes", tint) { Text(e.notes, color = TextSecondary, fontSize = 15.sp, lineHeight = 21.sp) }
            }
        }
        Spacer(Modifier.height(16.dp))
        QButton("Edit", onClick = { onEdit(false) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ViewHeader(onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null, lead: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.CenterStart) { lead() }
        Spacer(Modifier.weight(1f))
        // No "Tap to edit" hint (7.18.3): the Edit button below says it, and the words still open the editor.
        if (extra != null) { extra(); Spacer(Modifier.width(8.dp)) }
        IconChip(QIcons.Close, "Close", onClick = onDismiss)
    }
    Spacer(Modifier.height(6.dp))
}

/** The words of the item: a tap anywhere on them opens the editor, like a note's text does. */
@Composable
private fun Readable(onTap: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        content = content,
    )
}

@Composable
private fun Lines(lines: List<ItemView.Line>, tint: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { l ->
            Row(verticalAlignment = Alignment.Top) {
                Text(l.label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(78.dp))
                Text(l.value, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Set by an explicit Edit (a menu's Edit, a swipe to edit): the next task or event sheet opens
 * straight in the editor instead of reading first.
 */
object EditNext { var armed = false }

fun editNext() { EditNext.armed = true }

/** Whether this opening skips reading; one use per arming. */
fun takeEditNext(): Boolean = EditNext.armed.also { EditNext.armed = false }

/** How many times a sheet has opened: what its read or edit state is remembered against. */
class OpenCount { var n = 0; var shown = false }

/**
 * A task or event sheet's two faces: reading it, and the editor. The change between them is a
 * quick crossfade with the sheet growing to fit, so tapping to edit feels like the same card
 * opening up rather than a new one arriving.
 */
@Composable
fun ReadOrEdit(editing: Boolean, read: @Composable () -> Unit, edit: @Composable ColumnScope.() -> Unit) {
    AnimatedContent(
        targetState = editing,
        transitionSpec = {
            (fadeIn(tween(220, delayMillis = 70)) + slideInVertically(tween(260)) { it / 14 }) togetherWith
                fadeOut(tween(110)) using SizeTransform(clip = false)
        },
        label = "readOrEdit",
    ) { e -> Column(Modifier.fillMaxWidth()) { if (e) edit() else read() } }
}

/** A small rounded action under an item's details: an icon and a few words. */
@Composable
private fun ActionPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** A part of an item's view in the newer box: an emblem header over its contents (7.4.0). */
@Composable
fun ViewBox(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(16.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        EmblemHeader(icon, label, tint)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
