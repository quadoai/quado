package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Importers
import com.quadrant.core.data.Quadrant
import com.quadrant.core.ics.Ics
import com.quadrant.core.time.Dates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bringing things in on the desktop: the phone's import sheet as a panel. Files from other
 * apps, screenshots and photos of lists or pages (read by the system's own text reader, see
 * [TextReader]), and calendar files. Nothing is added until the review says so.
 */
object Imports {

    fun start(state: AppState, what: String) {
        when (what) {
            "schedule" -> { state.importOpen = false; state.openSchedule("", false) }
            "task-file" -> pick(state, "Tasks from another app", listOf("csv", "tsv", "json", "ics", "txt", "md")) { files ->
                Importers.Found(tasks = files.flatMap { Importers.tasksFromFile(it.name, it.readText()) })
            }
            "note-file" -> pick(state, "Notes from files", listOf("md", "markdown", "txt", "json", "enex", "html", "htm", "pdf")) { files ->
                // A PDF is read into a note of its own; everything else is text.
                val (pdfs, texts) = files.partition { it.extension.equals("pdf", true) }
                pdfs.forEach { PdfActions.toNote(state, it, it.name) }
                Importers.Found(notes = texts.flatMap { Importers.notesFromFile(it.name, it.readText()) })
            }
            "task-picture", "note-picture" -> pick(state, "A screenshot or photo", listOf("png", "jpg", "jpeg", "bmp", "gif", "tif", "tiff", "heic", "webp")) { files ->
                state.say("Reading the picture…")
                val lines = files.flatMap { f -> TextReader.read(f).getOrElse { e -> state.say(e.message ?: "That picture couldn't be read"); emptyList() } }
                if (what == "task-picture") Importers.Found(tasks = Importers.tasksFromLines(lines))
                else Importers.Found(notes = listOfNotNull(Importers.noteFromText(lines.joinToString("\n"), "Note from a picture")))
            }
            "calendar" -> {
                val files = Attachments.choose("Import a calendar", listOf("ics"))
                // The same merge as a file opened with Quado: bringing the same file in twice changes nothing.
                if (files.isNotEmpty()) state.pickedIcs = files.joinToString("\n") { f -> runCatching { f.readText() }.getOrDefault("") }
            }
        }
    }

    private fun pick(state: AppState, title: String, extensions: List<String>, read: (List<java.io.File>) -> Importers.Found) {
        val files = Attachments.choose(title, extensions)
        if (files.isEmpty()) return
        state.run {
            val found = withContext(Dispatchers.IO) { runCatching { read(files) }.getOrDefault(Importers.Found()) }
            if (found.isEmpty) state.say("Nothing to bring in there") else { state.importOpen = false; state.importFound = found }
        }
    }
}

/** The options — the overlay below and onboarding's import step share them. */
@Composable
fun ImportOptionsList(state: AppState) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Marker("Tasks")
        ImportOption("From another app", "Todoist, TickTick, Google Tasks, Reminders… a CSV, JSON, .ics or plain list") { Imports.start(state, "task-file") }
        ImportOption("From a screenshot or photo", "A list in another app, or one on paper. Each line becomes a task") { Imports.start(state, "task-picture") }
        Spacer(Modifier.height(4.dp))
        Marker("Notes")
        ImportOption("From files", "Markdown, text, Google Keep (JSON), Evernote (.enex). Several at once is fine") { Imports.start(state, "note-file") }
        ImportOption("From a screenshot or photo", "The words are saved as a note") { Imports.start(state, "note-picture") }
        Spacer(Modifier.height(4.dp))
        Marker("Calendar")
        ImportOption("A calendar file", "An .ics from Google, Apple, Outlook or Proton") { Imports.start(state, "calendar") }
        Spacer(Modifier.height(4.dp))
        Marker("Everything at once")
        ImportOption(com.quadrant.core.assist.ScheduleIt.TITLE, "Type or paste your whole schedule. Quado sorts it and you check it before it goes in") { Imports.start(state, "schedule") }
    }
}

@Composable
private fun ImportOption(title: String, blurb: String, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (hovered.value) Surface3 else Surface2)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(blurb, color = TextMuted, fontSize = 11.sp)
        }
        Text("›", color = TextSecondary, fontSize = 14.sp)
    }
}

@Composable
fun ImportOverlay(state: AppState, onClose: () -> Unit) {
    Overlay(onClose, width = 520) {
        Column {
            OverlayHeader("Bring things in", onClose)
            Text("Everything is read on this computer. You see what was found before anything is added.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            ImportOptionsList(state)
            Spacer(Modifier.height(8.dp))
            MoveGuidesInline(state)
        }
    }
}

/** What was found, before it is added: untick what isn't wanted, click a dot to change the box. */
@Composable
fun ImportReviewOverlay(state: AppState, found: Importers.Found, onClose: () -> Unit) {
    val tasks = remember(found) { mutableStateListOf(*found.tasks.toTypedArray()) }
    val keepTask = remember(found) { mutableStateListOf(*Array(found.tasks.size) { true }) }
    val keepNote = remember(found) { mutableStateListOf(*Array(found.notes.size) { true }) }
    Overlay(onClose, width = 600) {
        Column {
            OverlayHeader(
                listOfNotNull(
                    tasks.size.takeIf { it > 0 }?.let { "$it task${if (it == 1) "" else "s"}" },
                    found.notes.size.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
                ).joinToString(" and ") + " found",
                onClose,
            )
            Text("Untick anything you don't want. Click a dot to move a task to another box.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(tasks) { i, t ->
                    val q = Quadrant.fromId(t.quadrant)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { keepTask[i] = !keepTask[i] }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (keepTask[i]) "☑" else "☐", color = if (keepTask[i]) Accent else TextMuted, fontSize = 15.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.text, color = if (keepTask[i]) TextPrimary else TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    q.title,
                                    t.dueDate.takeIf { it.isNotBlank() }?.let { "due ${Dates.prettyIso(it)}" + (t.dueTime.takeIf { x -> x.isNotBlank() }?.let { x -> " · ${Dates.time12(x)}" } ?: "") },
                                    "already done, so it goes to Completed".takeIf { t.done },
                                ).joinToString(" · "),
                                color = TextMuted, fontSize = 10.5.sp,
                            )
                        }
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable {
                                tasks[i] = t.copy(quadrant = Quadrant.entries[(Quadrant.entries.indexOf(q) + 1) % Quadrant.entries.size].id)
                            },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(11.dp).clip(CircleShape).background(q.color())) }
                    }
                }
                itemsIndexed(found.notes) { i, n ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { keepNote[i] = !keepNote[i] }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (keepNote[i]) "☑" else "☐", color = if (keepNote[i]) Accent else TextMuted, fontSize = 15.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.title.ifBlank { "Untitled" }, color = if (keepNote[i]) TextPrimary else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(n.body.lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" · ").ifBlank { "Empty" }, color = TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val chosenTasks = tasks.filterIndexed { i, _ -> keepTask.getOrElse(i) { false } }
            val chosenNotes = found.notes.filterIndexed { i, _ -> keepNote.getOrElse(i) { false } }
            val count = chosenTasks.size + chosenNotes.size
            Row {
                Spacer(Modifier.weight(1f))
                Btn(if (count == 0) "Nothing chosen" else "Add $count", enabled = count > 0) {
                    state.run {
                        val t = state.content.addTasks(chosenTasks)
                        val n = state.content.addNotes(chosenNotes)
                        state.sound(Sound.ADD)
                        state.say(listOfNotNull(
                            t.takeIf { it > 0 }?.let { "$it task${if (it == 1) "" else "s"}" },
                            n.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
                        ).joinToString(" and ").let { if (it.isBlank()) "Nothing brought in. This week's room is used up." else "$it brought in" })
                    }
                    onClose()
                }
            }
        }
    }
}
