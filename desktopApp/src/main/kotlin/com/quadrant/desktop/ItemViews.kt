package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.ItemView

/**
 * A task opened to read, as a note opens: what a clicked reminder shows. A click on the words, or
 * Edit, opens the editor; the steps tick from here. The phone's TaskView, in desktop clothes.
 */
@Composable
fun TaskViewOverlay(state: AppState, id: String) {
    val tasks by state.content.tasks.collectAsState(null as List<com.quadrant.core.data.Task>?)
    // Gone (deleted here, on the phone, or by a sync): nothing to show, so nothing left open either.
    LaunchedEffect(tasks, id) { if (tasks?.none { it.id == id } == true) state.viewingTask = null }
    val t = tasks?.firstOrNull { it.id == id } ?: return
    val close = { state.viewingTask = null }
    val edit = { state.viewingTask = null; state.editingTask = t }
    val tint = taskTint(t.color, t.quadrant)
    Overlay(close, width = 460) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OverlayHeader("Task", close) { Text("Click to edit", color = TextMuted, fontSize = 11.5.sp) }
            Spacer(Modifier.height(10.dp))
            Readable(edit) {
                Text(
                    t.text, color = if (t.done) TextMuted else TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                )
                Spacer(Modifier.height(10.dp))
                // The same boxes as Quado's answers (7.4.0).
                ViewBox(QIcons.Matrix, "Details", tint) { Lines(ItemView.task(t), tint) }
                if (t.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    ViewBox(QIcons.Notes, "Notes", tint) { Text(t.description, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp) }
                }
            }
            if (t.subtasks.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.padding(bottom = 4.dp)) { EmblemHeader(QIcons.Steps, "Steps ${t.stepsLine}", tint) }
                t.subtasks.forEachIndexed { i, s ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                state.run { state.content.toggleStep(t.id, i) }
                            }
                            .padding(vertical = 5.dp),
                    ) {
                        Box(
                            Modifier.size(16.dp).clip(CircleShape).background(if (s.done) tint else Color.Transparent).border(1.5.dp, if (s.done) tint else BorderAccent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (s.done) Text("✓", color = contrastOn(tint), fontSize = 10.sp) }
                        Spacer(Modifier.width(9.dp))
                        Text(s.text, color = if (s.done) TextMuted else TextPrimary, fontSize = 13.5.sp, textDecoration = if (s.done) TextDecoration.LineThrough else null)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                // Steps for a task too big to start: the editor opens on its steps with suggestions
                // to take one by one (7.6.0; they used to be dropped in all at once).
                if (!t.done && t.subtasks.isEmpty()) Chip("Add steps") { state.stepsNext = true; edit() }
                Spacer(Modifier.weight(1f))
                Chip(if (t.done) "Not done" else "Mark done") {
                    state.toggle(t)
                    if (!t.done) { state.viewingTask = null; state.say("Done", undo = { state.run { state.content.toggleTask(t.id) } }) }
                }
                Btn("Edit") { edit() }
            }
        }
    }
}

/** An event opened to read: when, where, how it repeats, its notes. Click or Edit to change it. */
@Composable
fun EventViewOverlay(state: AppState, id: String, occurrence: String?) {
    val events by state.content.events.collectAsState(null as List<com.quadrant.core.data.Event>?)
    val calendars by state.content.calendars.collectAsState(emptyList())
    LaunchedEffect(events, id) { if (events?.none { it.id == id } == true) state.viewingEvent = null }
    val e = events?.firstOrNull { it.id == id } ?: return
    // The day the reminder was for, while it is still one of the series' days.
    val day = ItemView.occurrence(e, occurrence)
    val close = { state.viewingEvent = null }
    val edit = { state.viewingEvent = null; state.editingEvent = EventEdit(e, onDate = day ?: e.date) }
    val tint = eventTint(e.color)
    val calendar = e.calendarId.takeIf { it.isNotBlank() }?.let { c -> calendars.firstOrNull { it.id == c }?.name }
    Overlay(close, width = 460) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OverlayHeader("Event", close) { Text("Click to edit", color = TextMuted, fontSize = 11.5.sp) }
            Spacer(Modifier.height(10.dp))
            Readable(edit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                    Spacer(Modifier.width(8.dp))
                    Text(e.title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
                ViewBox(QIcons.Event, "When and where", tint) { Lines(ItemView.event(e, day, calendar), tint) }
                if (e.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    ViewBox(QIcons.Notes, "Notes", tint) { Text(e.notes, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Btn("Edit") { edit() } }
        }
    }
}

@Composable
private fun Readable(onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        content = content,
    )
}

@Composable
private fun Lines(lines: List<ItemView.Line>, tint: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        lines.forEach { l ->
            Row {
                Text(l.label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp))
                Text(l.value, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A part of an item's view in the newer box: an emblem header over its contents (7.4.0). */
@Composable
fun ViewBox(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        EmblemHeader(icon, label, tint)
        Spacer(Modifier.height(7.dp))
        content()
    }
}
