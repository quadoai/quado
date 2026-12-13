package com.quadrant.ui

import androidx.compose.foundation.verticalScroll
import com.quadrant.ui.BottomSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Importers
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates

/** Where something can be brought in from. */
enum class ImportSource { TASK_FILE, TASK_PICTURE, TASK_CAMERA, NOTE_FILE, NOTE_PICTURE, NOTE_CAMERA, CALENDAR, SCHEDULE }

/**
 * "Bring things in": tasks from another app or from a picture of a list, notes from files or
 * from a picture of a page, a calendar file. The same options onboarding offers.
 */
@Composable
fun ImportChooser(visible: Boolean, onPick: (ImportSource) -> Unit, onDismiss: () -> Unit) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        Text("BRING THINGS IN", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text("From another app, or a picture", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text("Everything is read on this phone. You see what was found before anything is added.", color = TextMuted, fontSize = 12.5.sp)
        ImportOptions(onPick)
        Spacer(Modifier.height(8.dp))
    }
}

/** The options themselves — in the sheet above and on onboarding's import slide. */
@Composable
fun ImportOptions(onPick: (ImportSource) -> Unit, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp), modifier = Modifier.padding(top = 12.dp)) {
        GroupLabel("Tasks")
        ImportRow(QIcons.Matrix, "From another app", "Todoist, TickTick, Google Tasks, Reminders… a CSV, JSON, .ics or plain list", compact) { onPick(ImportSource.TASK_FILE) }
        ImportRow(QIcons.Image, "From a screenshot or picture", "A list in another app, or one on paper. Each line becomes a task", compact) { onPick(ImportSource.TASK_PICTURE) }
        ImportRow(QIcons.Camera, "Take a photo of a list", "Paper, a whiteboard, a sticky note", compact) { onPick(ImportSource.TASK_CAMERA) }
        GroupLabel("Notes")
        ImportRow(QIcons.Note, "From files", "Markdown, text, Google Keep (JSON), Evernote (.enex). Several at once is fine", compact) { onPick(ImportSource.NOTE_FILE) }
        ImportRow(QIcons.Image, "From a screenshot or picture", "The words are saved as a note", compact) { onPick(ImportSource.NOTE_PICTURE) }
        ImportRow(QIcons.Camera, "Take a photo of a page", "Handwriting works best when it's neat", compact) { onPick(ImportSource.NOTE_CAMERA) }
        GroupLabel("Calendar")
        ImportRow(QIcons.Calendar, "A calendar file", "An .ics from Google, Apple, Outlook or Proton", compact) { onPick(ImportSource.CALENDAR) }
        GroupLabel("Everything at once")
        ImportRow(QIcons.ListBullets, com.quadrant.core.assist.ScheduleIt.TITLE, "Type or paste your whole schedule. Quado sorts it and you check it before it goes in", compact) { onPick(ImportSource.SCHEDULE) }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
}

@Composable
private fun ImportRow(icon: ImageVector, title: String, blurb: String, compact: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 12.dp),
    ) {
        Box(Modifier.size(34.dp).background(Accent.copy(alpha = 0.12f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(blurb, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
    }
}

/**
 * What a file or a picture held, before any of it is added: untick what isn't wanted, tap a
 * task's dot to move it to another box. Things already ticked off in the other app go straight
 * to Completed.
 */
@Composable
fun ImportReview(found: Importers.Found?, onAdd: (List<Task>, List<Note>) -> Unit, onDismiss: () -> Unit) {
    val tasks = remember(found) { mutableStateListOf<Task>().apply { addAll(found?.tasks.orEmpty()) } }
    val notes = remember(found) { found?.notes.orEmpty() }
    val keepTask = remember(found) { mutableStateListOf<Boolean>().apply { repeat(found?.tasks?.size ?: 0) { add(true) } } }
    val keepNote = remember(found) { mutableStateListOf<Boolean>().apply { repeat(found?.notes?.size ?: 0) { add(true) } } }
    BottomSheet(visible = found != null, onDismiss = onDismiss) {
        val chosenTasks = tasks.filterIndexed { i, _ -> keepTask.getOrElse(i) { false } }
        val chosenNotes = notes.filterIndexed { i, _ -> keepNote.getOrElse(i) { false } }
        Text("FOUND", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(
            listOfNotNull(
                tasks.size.takeIf { it > 0 }?.let { "$it task${if (it == 1) "" else "s"}" },
                notes.size.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
            ).joinToString(" and "),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            if (tasks.isNotEmpty()) "Untick anything you don't want. Tap a dot to move a task to another box." else "Untick anything you don't want.",
            color = TextMuted, fontSize = 12.5.sp,
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(tasks) { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { keepTask[i] = !keepTask[i] }.padding(vertical = 7.dp)) {
                    RoundCheck(checked = keepTask[i], tint = Accent, onToggle = { keepTask[i] = !keepTask[i] }, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.text, color = if (keepTask[i]) TextPrimary else TextMuted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(
                            com.quadrant.core.data.boxName(t.quadrant),
                            t.dueDate.takeIf { it.isNotBlank() }?.let { "due ${Dates.prettyIso(it)}" + (t.dueTime.takeIf { tt -> tt.isNotBlank() }?.let { tt -> " · ${Dates.time12(tt)}" } ?: "") },
                            "already done, so it goes to Completed".takeIf { t.done },
                        )
                        Text(meta.joinToString(" · "), color = TextMuted, fontSize = 11.sp)
                    }
                    // The box: tap to move it along.
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).clickable {
                            // The four boxes, then the to do list, then round again.
                            val order = Quadrant.entries.map { it.id } + com.quadrant.core.data.TODO_LIST
                            tasks[i] = t.copy(quadrant = order[(order.indexOf(t.quadrant).coerceAtLeast(0) + 1) % order.size])
                        },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(12.dp).background(taskTint("", t.quadrant), CircleShape)) }
                }
            }
            itemsIndexed(notes) { i, n ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { keepNote[i] = !keepNote[i] }.padding(vertical = 7.dp)) {
                    RoundCheck(checked = keepNote[i], tint = Accent, onToggle = { keepNote[i] = !keepNote[i] }, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title.ifBlank { "Untitled" }, color = if (keepNote[i]) TextPrimary else TextMuted, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(n.body.lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" · ").ifBlank { "Empty" }, color = TextMuted, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val count = chosenTasks.size + chosenNotes.size
        QButton(
            if (count == 0) "Nothing chosen" else "Add $count",
            onClick = { if (count > 0) onAdd(chosenTasks, chosenNotes) },
            primary = count > 0,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

/** The import a move guide opens ([com.quadrant.core.data.MoveGuides.Guide.source]); "linked" has none. */
fun importSourceOf(source: String): ImportSource? = when (source) {
    "task-file" -> ImportSource.TASK_FILE
    "task-picture" -> ImportSource.TASK_PICTURE
    "note-file" -> ImportSource.NOTE_FILE
    "calendar" -> ImportSource.CALENDAR
    "schedule" -> ImportSource.SCHEDULE
    else -> null
}

/**
 * How to move in from the big apps (7.21.2): pick an app, read its two or three steps, and the button opens the
 * import that reads its export. Shared by onboarding's Moving in slide and Settings, Bring things in.
 */
@Composable
fun MoveGuidesDialog(onDismiss: () -> Unit, onImport: (ImportSource) -> Unit) {
    var open by remember { mutableStateOf<com.quadrant.core.data.MoveGuides.Guide?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(open?.let { "Moving from ${it.app}" } ?: "Moving from another app") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val g = open
                if (g == null) {
                    Text("Pick the app you're leaving. Each one takes a minute or two.", color = TextSecondary, fontSize = 13.sp)
                    com.quadrant.core.data.MoveGuides.all.forEach { guide ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).clickable { open = guide }.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(guide.app, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text(guide.what, color = TextMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    g.steps.forEachIndexed { i, step ->
                        Row {
                            Text("${i + 1}.", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                            Text(step, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
                        }
                    }
                    Text("Nothing is added until you've seen it and said yes.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        },
        confirmButton = {
            val g = open
            val src = g?.let { importSourceOf(it.source) }
            if (g != null && src != null) TextButton(onClick = { onDismiss(); onImport(src) }) { Text(g.button) }
            else TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = { if (open != null) TextButton(onClick = { open = null }) { Text("All apps") } },
    )
}
