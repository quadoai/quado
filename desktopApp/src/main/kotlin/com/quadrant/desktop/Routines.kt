package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.LectureNotes
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Habit
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.data.Template
import com.quadrant.core.data.TemplateTask
import com.quadrant.core.data.WeeklyReview
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** Habits on the desktop: today's tick, the streak, the best, the last week as dots. */
@Composable
fun HabitsOverlay(state: AppState, onClose: () -> Unit) {
    val habits by state.content.habits.collectAsState(emptyList())
    val today = LocalDate.now()
    var name by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(emptySet<Int>()) }
    var nudge by remember { mutableStateOf("") }
    // The habit the form below is changing, if any: its ticks and streak stay.
    var editing by remember { mutableStateOf<Habit?>(null) }
    // Goals share this overlay (7.21.0): the long game in one place, as on the phone.
    var showGoals by remember { mutableStateOf(false) }
    val goals by state.content.goals.collectAsState(emptyList())
    val tasks by state.content.tasks.collectAsState(emptyList())
    Overlay(onClose, width = 600) {
        Column {
            OverlayHeader(if (showGoals) "Goals" else "Habits", onClose)
            SegmentedBar(listOf(Seg("Habits"), Seg("Goals")), if (showGoals) 1 else 0, { showGoals = it == 1 }, Modifier.width(240.dp).padding(top = 6.dp))
            if (showGoals) {
                Text("The year down to the week. Link tasks to a goal from the task editor.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    com.quadrant.ui.GoalsPanel(goals, tasks,
                        onSave = { g -> state.run { state.content.saveGoal(g) }; state.say(if (g.done) "Goal reached." else "Goal saved.") },
                        onTrash = { g -> state.run { state.content.trashGoal(g.id) }; state.say("Goal removed.") })
                }
                return@Column
            }
            Text("Tick a habit each day it's meant for. The streak is how many of those days in a row.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (habits.isEmpty()) Empty("No habits yet. Try “Drink water” or “Read 20 pages”. Or tell Quado “add a habit to stretch every morning”.")
                habits.forEach { h ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        val done = h.doneOn(today)
                        Box(
                            Modifier.size(20.dp).clip(CircleShape).background(if (done) Accent else Color.Transparent)
                                .border(1.5.dp, if (done) Accent else BorderAccent, CircleShape)
                                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                .clickable(enabled = h.isFor(today)) { state.sound(if (done) Sound.TAP else Sound.DONE); state.run { state.content.toggleHabit(h.id, today) } },
                            contentAlignment = Alignment.Center,
                        ) { if (done) Text("✓", color = contrastOn(Accent), fontSize = 11.sp) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(h.title, color = TextPrimary, fontSize = 13.5.sp)
                            Text(h.schedule + (if (h.remindAt.isNotBlank()) " · ${Dates.timeShort(h.remindAt)}" else "") + " · best ${h.best()}", color = TextMuted, fontSize = 10.5.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { d ->
                                Box(
                                    Modifier.size(12.dp).clip(CircleShape).background(if (h.doneOn(d)) Accent else if (h.isFor(d)) Surface3 else Color.Transparent)
                                        .clickable(enabled = h.isFor(d)) { state.run { state.content.toggleHabit(h.id, d) } },
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("🔥 ${h.streak(today)}", color = if (h.streak(today) > 0) TextPrimary else TextMuted, fontSize = 12.sp, fontFamily = Mono)
                        Spacer(Modifier.width(8.dp))
                        Chip("Edit") { editing = h; name = h.title; days = h.days.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(); nudge = h.remindAt }
                        Spacer(Modifier.width(4.dp))
                        Chip("Delete") { state.ask(ConfirmSpec("Delete “${h.title}”?", "Its streak and history go with it.") { state.run { state.content.deleteHabit(h.id) } }) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Marker(if (editing != null) "Change “${editing!!.title}”" else "New habit")
            Spacer(Modifier.height(6.dp))
            Field(name, { name = it }, placeholder = "e.g. Read 20 pages", modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                DayOfWeek.entries.forEach { d ->
                    val on = days.isEmpty() || d.value in days
                    Chip(d.name.take(2).lowercase().replaceFirstChar { it.uppercase() }, selected = on) {
                        val all = (1..7).toSet(); val cur = if (days.isEmpty()) all else days
                        val next = if (d.value in cur) cur - d.value else cur + d.value
                        days = if (next == all) emptySet() else next
                    }
                }
                Spacer(Modifier.width(8.dp))
                Field(nudge, { nudge = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, placeholder = "Nudge HH:MM", modifier = Modifier.width(110.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Spacer(Modifier.weight(1f))
                if (editing != null) { Chip("Cancel") { editing = null; name = ""; days = emptySet(); nudge = "" }; Spacer(Modifier.width(6.dp)) }
                Btn(if (editing != null) "Save" else "Add habit", enabled = name.isNotBlank()) {
                    val t = Regex("""^(\d{1,2}):(\d{2})$""").find(nudge)?.let { "%02d:%s".format(it.groupValues[1].toInt().coerceIn(0, 23), it.groupValues[2]) }.orEmpty()
                    val title = name.trim().replaceFirstChar { it.uppercase() }
                    val dayList = days.sorted().joinToString(",")
                    val h = editing?.copy(title = title, days = dayList, remindAt = t) ?: Habit(title = title, days = dayList, remindAt = t)
                    state.run { state.content.saveHabit(h) }
                    state.sound(Sound.ADD); name = ""; days = emptySet(); nudge = ""; editing = null
                }
            }
        }
    }
}

/** Templates on the desktop: use one, make one, delete one. */
@Composable
fun TemplatesOverlay(state: AppState, onClose: () -> Unit) {
    val templates by state.content.templates.collectAsState(emptyList())
    var making by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    Overlay(onClose, width = 600) {
        Column {
            OverlayHeader("Templates", onClose)
            Text("Use one and it's copied in fresh. The template itself never changes.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                templates.forEach { t ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, color = TextPrimary, fontSize = 13.5.sp)
                            Text(if (t.isNote) "Note · ${t.summary}" else t.tasks.joinToString(", ") { it.text }.take(90), color = TextMuted, fontSize = 10.5.sp, maxLines = 1)
                        }
                        Btn("Use") { state.run { val line = state.content.useTemplate(t); state.sound(Sound.ADD); state.say(line) }; onClose() }
                        Spacer(Modifier.width(6.dp))
                        Chip("Delete") { state.run { state.content.deleteTemplate(t.id) } }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (making == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("New task set") { making = "tasks" }
                    Chip("New note template") { making = "note" }
                }
                Text("Any note can become a template too: open it, then ⋯ → Save as template.", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            } else {
                Field(name, { name = it }, placeholder = "Template name", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Field(body, { body = it }, singleLine = false, modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    placeholder = if (making == "note") "What the note starts with. {date} becomes the day it's used." else "One task per line. Add a day like “tomorrow” or “in 2 days”, and a time.")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Chip("Cancel") { making = null }
                    Btn("Save template", enabled = name.isNotBlank() && body.isNotBlank()) {
                        val today = LocalDate.now()
                        val t = if (making == "note") Template(name = name.trim(), kind = "note", noteTitle = name.trim(), noteBody = body)
                        else Template(name = name.trim(), kind = "tasks", tasks = body.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
                            val task = (Quado.quick(line, today, "task")?.suggestion as? Suggestion.NewTask)?.task
                            TemplateTask(task?.text ?: line, task?.quadrant ?: com.quadrant.core.data.TODO_LIST,
                                task?.dueDate?.takeIf { it.isNotBlank() }?.let { daysBetween(today, LocalDate.parse(it)).toInt() }, task?.dueTime.orEmpty())
                        })
                        state.run { state.content.saveTemplate(t) }
                        making = null; name = ""; body = ""
                    }
                }
            }
        }
    }
}

/** Quado's weekly review, as a panel. */
@Composable
fun ReviewOverlay(state: AppState, review: WeeklyReview.Review, onClose: () -> Unit) {
    Overlay(onClose, width = 620) {
        Column {
            OverlayHeader("Weekly review", onClose) {
                Chip("Save as a note") {
                    val body = review.sections.filter { it.second.isNotEmpty() }.joinToString("\n\n") { (h, l) -> "## $h\n" + l.joinToString("\n") { "- $it" } } +
                        if (review.suggestions.isEmpty()) "" else "\n\n## Suggestions\n" + review.suggestions.joinToString("\n") { "- $it" }
                    state.run { state.content.addNote(com.quadrant.core.data.Note(title = review.title, body = body)); state.say("Review saved to Notes") }
                    onClose()
                }
            }
            Text(review.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                review.sections.filter { it.second.isNotEmpty() }.forEach { (h, lines) ->
                    Text(h, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp))
                    lines.forEach { Text("•  $it", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 1.dp)) }
                }
                if (review.suggestions.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(Accent.copy(alpha = 0.12f)).padding(12.dp)) {
                        Text("Quado suggests", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        review.suggestions.forEach { Text("•  $it", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)) }
                    }
                }
            }
        }
    }
}

/** The list builder on the desktop: one thing per line, with what each will become, then off to Quado. */
@Composable
fun ListBuilderOverlay(state: AppState, onSend: (String) -> Unit, onClose: () -> Unit) {
    val lines = remember { mutableStateListOf("") }
    Overlay(onClose, width = 640) {
        Column {
            OverlayHeader("Make a list", onClose)
            Text("One thing per line. Tasks, events, notes in any mix. Quado puts each where it goes.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEachIndexed { i, line ->
                    val (made, question) = remember(line) { Quado.preview(line) }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", color = Accent, fontSize = 12.sp, fontFamily = Mono, modifier = Modifier.width(22.dp))
                            Field(line, { v ->
                                if (v.contains('\n')) {
                                    val parts = v.split('\n'); lines[i] = parts.first(); parts.drop(1).forEachIndexed { k, p -> lines.add(i + 1 + k, p) }
                                } else lines[i] = v
                            }, placeholder = if (i == 0) "e.g. Dentist Thursday at 4pm" else "Next thing…", modifier = Modifier.weight(1f), onEnter = { lines.add(i + 1, "") })
                            if (lines.size > 1) { Spacer(Modifier.width(6.dp)); Chip("×") { lines.removeAt(i) } }
                        }
                        if (line.isNotBlank()) {
                            val label = when (val s = made?.suggestion) {
                                is Suggestion.NewTask -> "“${s.title}”, Task · ${com.quadrant.core.data.boxName(s.task.quadrant)}" + (made.details.substringAfter(" · ", "").takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                                is Suggestion.NewEvent -> "“${s.title}”, Event · ${made.details}"
                                is Suggestion.NewNote -> "“${s.title}”, Note"
                                null -> question ?: "Quado will work this one out"
                                else -> made.details
                            }
                            Text(label, color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 22.dp, top = 4.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("+ Add a line") { lines.add("") }
                Spacer(Modifier.weight(1f))
                val n = lines.count { it.isNotBlank() }
                Btn(if (n == 0) "Send to Quado" else "Send $n to Quado", enabled = n > 0) {
                    onSend(lines.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")); onClose()
                }
            }
        }
    }
}

/**
 * Listening mode on the computer. A desktop has no speech recognition that stays on the
 * machine, so rather than send a lecture somewhere to be transcribed, Quado works from the
 * words: paste a transcript, type as it goes, or open a transcript or subtitle file — and it
 * organises them into the same note the phone makes.
 */
@Composable
fun ListenOverlay(state: AppState, onClose: () -> Unit) {
    // The same five kinds as the phone (7.0.0), each doing its own work on the words.
    var mode by remember { mutableStateOf(state.listenMode) }
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<com.quadrant.core.assist.Listen.Result?>(null) }
    var addThem by remember { mutableStateOf(true) }
    var keep by remember { mutableStateOf(emptySet<Int>()) }
    val settings by state.content.settings.collectAsState(com.quadrant.core.data.Settings())
    val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)
    Overlay(onClose, width = 720) {
        Column {
            OverlayHeader(if (result == null) mode.label else if (result?.note == null) "What Quado found" else "Your note", onClose)
            if (result == null) {
                Text(
                    "On the phone, Quado listens and writes it down as it's said. A computer can't do that without sending the sound away, so here it works from the words: paste or type what was said, or open a transcript.",
                    color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val kinds = com.quadrant.core.assist.ListenMode.entries
                    SegmentedBar(kinds.map { k -> Seg(k.label, locked = k.feature?.let { locked(it) } == true) }, kinds.indexOf(mode), { i ->
                        val k = kinds[i]; val needs = k.feature
                        if (needs == null || plan.has(needs)) mode = k else state.nudge = needs
                    }, Modifier.weight(1f))
                    Spacer(Modifier.weight(1f))
                    Chip("Open a transcript…") {
                        Attachments.choose("A transcript", listOf("txt", "vtt", "srt", "md")).firstOrNull()?.let { f ->
                            text = runCatching { f.readText() }.getOrDefault("")
                                .lines().filterNot { it.isBlank() || it.trim().matches(Regex("""\d+""")) || it.contains("-->") || it.startsWith("WEBVTT") }.joinToString(" ")
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(mode.blurb, color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Field(text, { text = it }, singleLine = false, placeholder = "What was said…", modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 420.dp))
                Spacer(Modifier.height(10.dp))
                Row {
                    Spacer(Modifier.weight(1f))
                    Btn(if (mode == com.quadrant.core.assist.ListenMode.BRAIN_DUMP) "Sort it" else "Write it up", enabled = text.isNotBlank()) {
                        val r = com.quadrant.core.assist.Listen.organise(mode, text, LocalDate.now(), null, settings.defaultReminderMin)
                        keep = r.adds.indices.toSet(); addThem = true; result = r
                    }
                }
            } else {
                val r = result!!
                val note = r.note
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    if (note != null) {
                        Text(note.title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        RichBody(note.body)
                    } else if (r.adds.isEmpty()) {
                        Text("Quado didn't catch anything to add. Try a thing at a time: “call the dentist tomorrow, pay rent by Friday”.", color = TextSecondary, fontSize = 13.sp)
                    } else {
                        Text("Untick any you don't want. Nothing is added until you say so.", color = TextMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(6.dp))
                        r.adds.forEachIndexed { i, a ->
                            val line = when (a) {
                                is com.quadrant.core.assist.Suggestion.NewTask -> "Task in ${com.quadrant.core.data.boxName(a.task.quadrant)}" + (a.task.dueDate.takeIf { it.isNotBlank() }?.let { " · " + com.quadrant.core.time.Dates.prettyIso(it) } ?: "")
                                is com.quadrant.core.assist.Suggestion.NewEvent -> "Event · " + com.quadrant.core.time.Dates.prettyIso(a.event.date) + if (a.event.allDay) " · all day" else " · " + com.quadrant.core.time.Dates.timeShort(a.event.time)
                                is com.quadrant.core.assist.Suggestion.NewNote -> "Note of ideas"
                                else -> ""
                            }
                            Toggle(a.title, blurb = line, checked = i in keep) { on -> keep = if (on) keep + i else keep - i }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (note != null && r.adds.isNotEmpty()) Toggle("Also add ${r.addsLine}", checked = addThem) { addThem = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Chip("Back") { result = null }
                    val picked = if (note == null) r.adds.filterIndexed { i, _ -> i in keep } else if (addThem) r.adds else emptyList()
                    Btn(if (note != null) "Save note" else "Add ${picked.size}", enabled = note != null || picked.isNotEmpty()) {
                        state.run {
                            note?.let { state.content.addNote(it) }
                            picked.forEach { state.content.perform(it) }
                            state.sound(Sound.ADD)
                            val line = com.quadrant.core.assist.Listen.Result(null, picked).addsLine
                            state.say(if (note == null) "Added $line" else if (picked.isEmpty()) "Saved to Notes" else "Saved to Notes, with $line")
                            note?.let { state.edit(it) }
                        }
                        onClose()
                    }
                }
            }
        }
    }
}

/** A note's light marks drawn: headings, points, annotations, checkboxes. */
@Composable
fun RichBody(body: String) {
    body.split("\n").forEach { line ->
        when {
            line.startsWith("# ") -> Text(line.drop(2), color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
            line.startsWith("## ") -> Text(line.drop(3), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            line.startsWith("### ") -> Text(line.drop(4), color = TextSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            line.startsWith("- ") || line.startsWith("• ") -> Text("•  " + line.drop(2), color = TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 1.dp))
            line.startsWith("> ") -> Row(Modifier.padding(vertical = 2.dp).height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(Accent.copy(alpha = 0.6f)))
                Spacer(Modifier.width(8.dp))
                Text(line.drop(2), color = TextSecondary, fontSize = 12.5.sp, fontStyle = FontStyle.Italic)
            }
            line.startsWith("[ ] ") || line.startsWith("[x] ") || line.startsWith("[X] ") -> {
                val checked = !line.startsWith("[ ] ")
                Text((if (checked) "☑  " else "☐  ") + line.drop(4), color = if (checked) TextMuted else TextPrimary, fontSize = 13.sp,
                    textDecoration = if (checked) TextDecoration.LineThrough else null, modifier = Modifier.padding(vertical = 2.dp))
            }
            else -> Text(line, color = TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

/**
 * Plan tomorrow on the computer (7.2.0), as on the phone: what's left from today sorted, tomorrow's
 * calendar, and up to three picked as tomorrow's top three. Nothing changes until Set tomorrow.
 */
@Composable
fun TomorrowOverlay(state: AppState, onClose: () -> Unit) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val today = remember { kotlinx.datetime.LocalDate.now() }
    val left = remember(tasks.isEmpty()) { com.quadrant.core.assist.Tomorrow.leftovers(today, tasks) }
    val tomorrowEvents = remember(events.isEmpty()) { com.quadrant.core.assist.Tomorrow.events(today, events) }
    val choices = remember(tasks.isEmpty()) { com.quadrant.core.assist.Tomorrow.choices(today, tasks) }
    var sorts by remember(left) { mutableStateOf(left.associate { it.id to com.quadrant.core.assist.Tomorrow.Sort.TOMORROW }) }
    var picks by remember { mutableStateOf(emptyList<String>()) }
    Overlay(onClose, width = 620) {
        Column {
            OverlayHeader("Plan tomorrow", onClose)
            Text(today.plusDays(1).dayOfWeek.fullName() + ", " + com.quadrant.core.time.Dates.prettyIsoLong(today.plusDays(1).toString()), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (left.isNotEmpty()) {
                    Marker("Left from today", modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
                    left.forEach { t ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Surface2).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.text, color = TextPrimary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            val sortsAll = com.quadrant.core.assist.Tomorrow.Sort.entries
                            SegmentedBar(sortsAll.map { Seg(it.label) }, sortsAll.indexOf(sorts[t.id]), { i -> sorts = sorts + (t.id to sortsAll[i]) }, Modifier.width(320.dp))
                        }
                    }
                }
                Marker("Tomorrow's calendar", modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                if (tomorrowEvents.isEmpty()) Text("Nothing booked yet.", color = TextSecondary, fontSize = 12.5.sp)
                tomorrowEvents.take(8).forEach { e ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text(if (e.allDay) "All day" else com.quadrant.core.time.Dates.time12(e.time), color = Accent, fontSize = 12.sp, fontFamily = Mono, modifier = Modifier.width(80.dp))
                        Text(e.title, color = TextPrimary, fontSize = 12.5.sp, maxLines = 1)
                    }
                }
                Marker("Your top three · ${picks.size} of 3", modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                Text("Pick what matters most. They go to Do first, due tomorrow.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 4.dp))
                val open = choices.filter { c -> sorts[c.id] != com.quadrant.core.assist.Tomorrow.Sort.DONE && sorts[c.id] != com.quadrant.core.assist.Tomorrow.Sort.DROP }
                if (open.isEmpty()) Text("No open tasks to pick from.", color = TextSecondary, fontSize = 12.5.sp)
                open.forEach { t ->
                    val on = t.id in picks
                    val full = picks.size >= 3 && !on
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !full) { picks = if (on) picks - t.id else picks + t.id }.padding(vertical = 5.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Chip(if (on) "${picks.indexOf(t.id) + 1}" else "○", selected = on, enabled = !full) { picks = if (on) picks - t.id else picks + t.id }
                        Spacer(Modifier.width(8.dp))
                        Text(t.text, color = if (full) TextMuted else TextPrimary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(com.quadrant.core.data.boxName(t.quadrant), color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Chip("Not now") { onClose() }
                Btn("Set tomorrow") {
                    val before = tasks.filter { it.id in sorts.keys || it.id in picks }
                    val dropped = sorts.filterValues { it == com.quadrant.core.assist.Tomorrow.Sort.DROP }.keys
                    state.run {
                        sorts.forEach { (id, how) ->
                            val t = tasks.firstOrNull { it.id == id } ?: return@forEach
                            when (how) {
                                com.quadrant.core.assist.Tomorrow.Sort.DONE -> if (!t.done) state.content.toggleTask(id)
                                com.quadrant.core.assist.Tomorrow.Sort.DROP -> state.content.trashTask(id)
                                else -> com.quadrant.core.assist.Tomorrow.sorted(t, how, today)?.let { state.content.updateTask(it) }
                            }
                        }
                        picks.forEach { id -> state.content.tasksNow().firstOrNull { it.id == id }?.let { state.content.updateTask(com.quadrant.core.assist.Tomorrow.picked(it, today)) } }
                        state.say(if (picks.isEmpty()) "Tomorrow is set" else "Tomorrow is set: ${picks.size} to do first") {
                            state.run {
                                dropped.forEach { state.content.restoreTask(it) }
                                before.forEach { state.content.updateTask(it) }
                            }
                        }
                    }
                    onClose()
                }
            }
        }
    }
}
