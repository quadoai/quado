package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.ScheduleIt
import com.quadrant.core.assist.Suggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Schedule it on the computer (7.7.0, the phone's `ScheduleItScreen` in desktop clothes): the whole
 * schedule as a bulleted list, then Quado's check over with files in and out at the bottom. The list
 * is kept in [AppState.scheduleDraft], so closing the window by accident loses nothing.
 */
@Composable
fun ScheduleItOverlay(state: AppState, onClose: () -> Unit) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    val calendars by state.content.calendars.collectAsState(emptyList())
    val settings by state.content.settings.collectAsState(com.quadrant.core.data.Settings())
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<ScheduleIt.Row>?>(null) }
    var reading by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }

    fun readAll() {
        val text = state.scheduleDraft
        if (text.isBlank() || reading) return
        reading = true
        scope.launch {
            val read = withContext(Dispatchers.Default) { ScheduleIt.read(text, calendars, settings.defaultReminderMin, tasks, events, notes) }
            rows = read
            reading = false
            // Then Quado thinks each row over (7.7.6), one at a time; a row already changed by hand is left alone.
            read.forEach { row ->
                val better = ScheduleIt.thinkOver(row, state.brain)
                if (better !== row) rows = rows?.map { if (it === row) better else it }
            }
        }
    }
    LaunchedEffect(state.scheduleCheck) { if (state.scheduleCheck > 0 && state.scheduleDraft.isNotBlank()) readAll() }

    fun bring(found: List<ScheduleIt.Row>, what: String) {
        if (found.isEmpty()) { state.say("There were no $what in that file."); return }
        rows = rows.orEmpty() + found
        state.say("Added ${found.size} from the file to the list. Check them over below.")
    }
    fun import(kind: String) {
        val title = ScheduleIt.IMPORTS.first { it.first == kind }.second.first
        val files = Attachments.choose(title, when (kind) { "events" -> listOf("ics", "ical", "ifb", "icalendar"); "tasks" -> listOf("csv", "tsv", "json", "txt", "md", "ics"); else -> listOf("md", "txt", "markdown", "json", "enex", "html", "htm") })
        if (files.isEmpty()) return
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                files.flatMap { f ->
                    val text = runCatching { f.readText() }.getOrDefault("")
                    when (kind) {
                        "events" -> runCatching { ScheduleIt.fromEvents(com.quadrant.core.ics.Ics.read(text).events, f.name) }.getOrDefault(emptyList())
                        "tasks" -> ScheduleIt.fromTasks(com.quadrant.core.data.Importers.tasksFromFile(f.name, text), f.name)
                        else -> if (com.quadrant.core.data.Importers.looksBinary(f.name, text)) emptyList() else ScheduleIt.fromNotes(com.quadrant.core.data.Importers.notesFromFile(f.name, text), f.name)
                    }
                }
            }
            bring(found, kind)
        }
    }
    fun export(kind: String) {
        val kept = rows.orEmpty().filter { it.keep }
        val body = when (kind) {
            "events" -> com.quadrant.core.ics.Ics.export(ScheduleIt.eventsOf(kept))
            "tasks" -> ScheduleIt.tasksCsv(ScheduleIt.tasksOf(kept))
            "notes" -> com.quadrant.core.ics.NotesFile.export(ScheduleIt.notesOf(kept))
            else -> ScheduleIt.asText(kept)
        }
        val file = Attachments.chooseSave(ScheduleIt.EXPORT, ScheduleIt.fileName(kind)) ?: return
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { file.writeText(body) }.isSuccess }
            state.say(if (ok) "Saved ${file.name}" else "That couldn't be saved. Try another folder.")
        }
    }

    Overlay(onClose, width = 720) {
        val checking = rows
        if (checking == null) Column {
            OverlayHeader(ScheduleIt.TITLE, onClose, eyebrow = "Quado", icon = QIcons.Calendar) {
                if (state.scheduleDraft.isNotBlank()) {
                    // Words pasted as one paragraph (a transcript, an email): Quado sorts them into lines.
                    Chip(ScheduleIt.SORT, tint = Accent) {
                        val said = state.scheduleDraft
                        scope.launch {
                            val sorted = withContext(Dispatchers.Default) { ScheduleIt.organise(said, tasks, events, notes) }
                            if (sorted.isNotEmpty()) state.scheduleDraft = sorted.joinToString("\n")
                            state.say(ScheduleIt.sorted(sorted, spoken = false))
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Chip("Clear") { state.scheduleDraft = "" }
                }
            }
            Text(ScheduleIt.HINT, color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
            var field by remember { mutableStateOf(TextFieldValue(state.scheduleDraft, TextRange(state.scheduleDraft.length))) }
            if (field.text != state.scheduleDraft) field = TextFieldValue(state.scheduleDraft, TextRange(state.scheduleDraft.length))
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            val bullets = BulletLines(Accent, TextPrimary)
            BasicTextField(
                value = field,
                onValueChange = { field = it; state.scheduleDraft = it.text },
                textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, lineHeight = 22.sp, fontFamily = LocalAppFont.current),
                cursorBrush = SolidColor(Accent),
                visualTransformation = bullets,
                modifier = Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(14.dp)).background(Surface2)
                    .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(14.dp).focusRequester(focus),
                decorationBox = { inner ->
                    Box {
                        if (field.text.isEmpty()) Text(BulletLines(TextMuted, TextMuted).filter(AnnotatedString(ScheduleIt.PLACEHOLDER)).text, color = TextMuted, fontSize = 14.sp, lineHeight = 22.sp)
                        inner()
                    }
                },
            )
            val lines = state.scheduleDraft.lines().count { it.isNotBlank() }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (lines == 0) ScheduleIt.EMPTY else "$lines line${if (lines == 1) "" else "s"}", color = TextMuted, fontSize = 11.sp, fontFamily = Mono, modifier = Modifier.weight(1f))
                Btn(if (reading) ScheduleIt.READING else ScheduleIt.SEND, enabled = lines > 0 && !reading) { readAll() }
            }
        } else Column {
            OverlayHeader(ScheduleIt.CHECK_TITLE, onClose, eyebrow = "Quado", icon = QIcons.Calendar)
            Text(ScheduleIt.summary(checking), color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            Text(ScheduleIt.forComputer(ScheduleIt.CHECK_HINT), color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                checking.forEach { row ->
                    key(row.key) {
                        CheckRow(
                            row, editing == row.key,
                            onToggle = { rows = checking.map { if (it.key == row.key) it.copy(keep = !it.keep && it.proposal != null) else it } },
                            onEdit = { editing = row.key },
                            onDone = { line ->
                                editing = null
                                if (line.trim() != row.line) rows = checking.map {
                                    if (it.key == row.key) ScheduleIt.reread(row, line, calendars, settings.defaultReminderMin, tasks, events, notes) else it
                                }
                            },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MenuButton(ScheduleIt.IMPORT, items = ScheduleIt.IMPORTS.map { (kind, words) -> words.first to { import(kind) } })
                if (checking.any { it.proposal != null }) MenuButton(ScheduleIt.EXPORT, items = ScheduleIt.exports(checking.filter { it.keep }).map { (kind, label) -> label to { export(kind) } })
                Spacer(Modifier.weight(1f))
                Btn(ScheduleIt.BACK, primary = false) { rows = null }
                Btn(ScheduleIt.addLabel(checking), enabled = checking.any { it.keep && it.proposal != null }) {
                    // Added here, so it goes in even before Quado's pane exists (from onboarding); the pane
                    // then shows it in the chat, each thing with its own Undo.
                    val list = state.scheduleDraft
                    val kept = checking.filter { it.keep && it.proposal != null }
                    val items = kept.map { it.proposal!! }
                    state.scheduleDraft = ""
                    rows = null
                    onClose()
                    state.run {
                        val applied = com.quadrant.core.data.Quota.fits(items.map { it.suggestion }, items.indices.toSet(), state.content.quota()).sorted()
                        val made = applied.map { items[it] }
                        made.forEach { state.content.perform(it.suggestion) }
                        val left = items.size - applied.size
                        if (left > 0) state.roomSpent()
                        val reply = ScheduleIt.reply(applied.map { kept[it] }, left)
                        state.sound(Sound.ADD)
                        state.say(reply, undo = if (made.isEmpty()) null else ({ state.run { made.reversed().forEach { state.content.undo(it.suggestion) } } }))
                        state.quadoSchedule = list to com.quadrant.core.assist.Quado.Answer(made, reply = reply)
                        if (settings.onboarded) state.pane = Pane.QUADO
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(row: ScheduleIt.Row, editing: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onDone: (String) -> Unit) {
    val s = row.proposal?.suggestion
    val (tint, kind) = when (s) {
        is Suggestion.NewEvent -> eventTint(s.event.color) to "Event"
        is Suggestion.NewTask -> taskTint(s.task.color, s.task.quadrant) to "Task"
        is Suggestion.NewNote -> Accent to "Note"
        null -> TextMuted to "Not read"
        else -> Accent to "Change"
    }
    val on = row.keep && s != null
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2)
            .border(1.dp, if (row.note != null && s == null) Accent.copy(alpha = 0.5f) else BorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape).background(if (on) Accent else Color.Transparent)
                .border(1.5.dp, if (on) Accent else BorderColor, CircleShape).clickable(enabled = s != null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(QIcons.Check, contentDescription = "Leave this out", tint = OnAccent, modifier = Modifier.size(12.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).then(if (editing) Modifier else Modifier.clickable(onClick = onEdit))) {
            Text(kind.uppercase(), color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
            Text(
                s?.title ?: row.line, color = if (on || s == null) TextPrimary else TextMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                textDecoration = if (!on && s != null) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            row.proposal?.details?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextSecondary, fontSize = 12.sp) }
            row.note?.let { Text(ScheduleIt.forComputer(it), color = Accent, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp)) }
            if (editing) {
                var value by remember(row.key) { mutableStateOf(row.line) }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field(value, { value = it.replace("\n", " ") }, modifier = Modifier.weight(1f), onEnter = { onDone(value) })
                    Spacer(Modifier.width(8.dp))
                    Chip("Done", tint = Accent) { onDone(value) }
                }
            } else Text(
                if (row.file != null) "From ${row.file}" else "From “${row.line}”",
                color = TextMuted, fontSize = 11.sp, maxLines = 2, modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** Each line with a bullet in front; a line ending in ":" is a heading without one (as on the phone). */
private class BulletLines(private val bullet: Color, private val heading: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        // Nothing written yet: no bullet, or it sits on top of the example underneath.
        if (text.text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val lines = text.text.split('\n')
        val prefix = IntArray(lines.size) { i -> if (lines[i].trimEnd().endsWith(":")) 0 else 3 }
        val starts = IntArray(lines.size)
        var p = 0
        lines.forEachIndexed { i, l -> starts[i] = p; p += l.length + 1 }
        val added = IntArray(lines.size)
        var sum = 0
        lines.indices.forEach { i -> sum += prefix[i]; added[i] = sum }
        val out = androidx.compose.ui.text.buildAnnotatedString {
            lines.forEachIndexed { i, line ->
                if (prefix[i] > 0) withStyle(SpanStyle(color = bullet, fontWeight = FontWeight.Bold)) { append("•  ") }
                if (prefix[i] == 0 && line.isNotBlank()) withStyle(SpanStyle(color = heading, fontWeight = FontWeight.Bold)) { append(line) } else append(line)
                if (i < lines.lastIndex) append('\n')
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                var i = lines.lastIndex
                while (i > 0 && starts[i] > offset) i--
                return offset + added[i]
            }
            override fun transformedToOriginal(offset: Int): Int {
                lines.indices.forEach { i ->
                    val tStart = starts[i] + (if (i == 0) 0 else added[i - 1])
                    val textStart = tStart + prefix[i]
                    val textEnd = textStart + lines[i].length
                    if (offset < textStart) return starts[i]
                    if (offset <= textEnd) return starts[i] + (offset - textStart)
                }
                return text.length
            }
        }
        return TransformedText(out, mapping)
    }
}
