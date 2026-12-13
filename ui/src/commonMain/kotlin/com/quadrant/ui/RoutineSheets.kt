package com.quadrant.ui

import com.quadrant.ui.TextButton

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Habit
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Template
import com.quadrant.core.data.TemplateTask
import com.quadrant.core.data.WeeklyReview
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Habits: each one with today's tick, its streak and its best, and the last seven days as
 * dots. Adding one takes a name, which days, and an optional nudge time.
 */
@Composable
fun HabitsSheet(
    visible: Boolean,
    habits: List<Habit>,
    onToggle: (Habit, LocalDate) -> Unit,
    onSave: (Habit) -> Unit,
    onDelete: (Habit) -> Unit,
    onDismiss: () -> Unit,
    /** Goals share the sheet (7.21.0): the long game in one place. Null leaves Habits alone. */
    goals: List<com.quadrant.core.data.Goal> = emptyList(),
    tasks: List<com.quadrant.core.data.Task> = emptyList(),
    onSaveGoal: ((com.quadrant.core.data.Goal) -> Unit)? = null,
    onTrashGoal: (com.quadrant.core.data.Goal) -> Unit = {},
) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        var showGoals by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        if (onSaveGoal != null) {
            SegmentedBar(listOf(Seg("Habits"), Seg("Goals")), if (showGoals) 1 else 0, { showGoals = it == 1 })
            Spacer(Modifier.height(12.dp))
        }
        if (showGoals && onSaveGoal != null) {
            Text("GOALS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text("Where it's all going", style = MaterialTheme.typography.titleLarge)
            Text("The year down to the week. Link tasks to a goal from their sheet.", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) { GoalsPanel(goals, tasks, onSaveGoal, onTrashGoal) }
            return@BottomSheet
        }
        val today = LocalDate.now()
        var adding by remember { mutableStateOf(false) }
        // The habit being changed, when the form is open on one: its ticks and streak stay.
        var editing by remember { mutableStateOf<Habit?>(null) }
        var name by remember { mutableStateOf("") }
        var days by remember { mutableStateOf(emptySet<Int>()) }
        var nudge by remember { mutableStateOf<kotlinx.datetime.LocalTime?>(null) }
        var pickTime by remember { mutableStateOf(false) }
        var confirmDelete by remember { mutableStateOf<Habit?>(null) }
        Text("HABITS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text("Little and often", style = MaterialTheme.typography.titleLarge)
        Text("Tick a habit each day it's meant for. The streak is how many of those days in a row.", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (habits.isEmpty() && !adding) {
                Text("No habits yet. Try “Drink water”, “Read 20 pages” or “Stretch”. Or tell Quado “add a habit to stretch every morning”.", color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
            }
            habits.forEach { h ->
                val doneToday = h.doneOn(today)
                val pop by animateFloatAsState(if (doneToday) 1.12f else 1f, spring(dampingRatio = 0.4f, stiffness = 300f), label = "habitPop")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2)
                        .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.scale(pop)) { RoundCheck(checked = doneToday, tint = Accent, onToggle = { if (h.isFor(today)) onToggle(h, today) }, size = 26) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable {
                            // Tap the name to change it, its days or its nudge.
                            editing = h; adding = true; name = h.title
                            days = h.days.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                            nudge = h.remindAt.takeIf { it.isNotBlank() }?.let { runCatching { kotlinx.datetime.LocalTime.parse(it) }.getOrNull() }
                        }) {
                            Text(h.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                h.schedule + (if (h.remindAt.isNotBlank()) " · ${Dates.timeShort(h.remindAt)}" else "") + (if (!h.isFor(today)) " · not today" else ""),
                                color = TextMuted, fontSize = 11.5.sp,
                            )
                        }
                        val streak = h.streak(today)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(QIcons.Flame, contentDescription = null, tint = if (streak > 0) Accent else TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("$streak", color = if (streak > 0) TextPrimary else TextMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(QIcons.Trash, contentDescription = "Delete habit", tint = TextMuted, modifier = Modifier.size(18.dp).clip(CircleShape).clickable { confirmDelete = h })
                    }
                    Spacer(Modifier.height(8.dp))
                    // The last week, oldest first; tap a past day to fix a forgotten tick.
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 38.dp)) {
                        (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { d ->
                            val on = h.doneOn(d)
                            val meant = h.isFor(d)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(18.dp).clip(CircleShape)
                                        .background(eased(if (on) Accent else if (meant) Surface3 else androidx.compose.ui.graphics.Color.Transparent))
                                        .border(1.dp, if (meant) BorderColor else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                                        .clickable(enabled = meant) { onToggle(h, d) },
                                )
                                Text(d.dayOfWeek.name.take(1), color = TextMuted, fontSize = 9.5.sp)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Best ${h.best()}", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
            if (adding) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1)
                        .border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).padding(12.dp).animateContentSize(),
                ) {
                    QField(value = name, onValueChange = { name = it }, placeholder = "e.g. Read 20 pages", autoFocus = true)
                    Spacer(Modifier.height(10.dp))
                    Text("Which days", color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            val on = days.isEmpty() || d.value in days
                            Box(
                                Modifier.size(34.dp).drawnOutline(on, CircleShape, width = 1.6.dp).clip(CircleShape).background(eased(if (on) Accent.copy(alpha = 0.18f) else Surface2))
                                    .border(1.dp, BorderColor, CircleShape)
                                    .clickable {
                                        val all = (1..7).toSet()
                                        val current = if (days.isEmpty()) all else days
                                        val next = if (d.value in current) current - d.value else current + d.value
                                        days = if (next == all) emptySet() else next
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Text(d.name.take(2).lowercase().replaceFirstChar { it.uppercase() }, color = if (on) TextPrimary else TextMuted, fontSize = 12.sp) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChoiceChip(nudge?.let { "Nudge at ${Dates.timeShort(it.toString().take(5))}" } ?: "No nudge", selected = nudge != null, onClick = { pickTime = true })
                        if (nudge != null) {
                            Spacer(Modifier.width(8.dp))
                            Text("Remove", color = Accent, fontSize = 12.5.sp, modifier = Modifier.clickable { nudge = null }.padding(6.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QButton("Cancel", onClick = { adding = false; editing = null; name = ""; days = emptySet(); nudge = null }, primary = false, modifier = Modifier.weight(1f))
                        QButton(if (editing != null) "Save" else "Add habit", enabled = name.isNotBlank(), onClick = {
                            val title = name.trim().replaceFirstChar { it.uppercase() }
                            val dayList = days.sorted().joinToString(",")
                            val at = nudge?.toString()?.take(5).orEmpty()
                            onSave(editing?.copy(title = title, days = dayList, remindAt = at) ?: Habit(title = title, days = dayList, remindAt = at))
                            adding = false; editing = null; name = ""; days = emptySet(); nudge = null
                        }, modifier = Modifier.weight(1.4f))
                    }
                }
            }
        }
        if (!adding) {
            Spacer(Modifier.height(12.dp))
            QButton("New habit", onClick = { adding = true }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        if (pickTime) QTimePickerDialog("Nudge at", nudge ?: kotlinx.datetime.LocalTime.of(8, 0), onDismiss = { pickTime = false }) { nudge = it; pickTime = false }
        confirmDelete?.let { h ->
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                containerColor = Surface1,
                title = { Text("Delete “${h.title}”?", color = TextPrimary) },
                text = { Text("Its streak and history go with it.", color = TextSecondary) },
                confirmButton = { TextButton(onClick = { onDelete(h); confirmDelete = null }) { Text("Delete", color = Danger) } },
                dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep", color = TextSecondary) } },
            )
        }
    }
}

/**
 * Templates: notes and task sets used again and again. Use one and it's copied in fresh; make
 * one from lines typed here (tasks) or from any note's ⋮ menu.
 */
@Composable
fun TemplatesSheet(
    visible: Boolean,
    templates: List<Template>,
    onUse: (Template) -> Unit,
    onSave: (Template) -> Unit,
    onDelete: (Template) -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        var making by remember { mutableStateOf<String?>(null) }
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        Text("TEMPLATES", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text("Start from something", style = MaterialTheme.typography.titleLarge)
        Text("Use one and it's copied in fresh. The template itself never changes.", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            templates.forEach { t ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2)
                        .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(if (t.isNote) QIcons.Note else QIcons.Checklist, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(if (t.isNote) "Note · ${t.summary}" else t.tasks.joinToString(", ") { it.text }.take(80), color = TextMuted, fontSize = 11.5.sp, maxLines = 1)
                    }
                    Text("Use", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onUse(t) }.padding(8.dp))
                    Icon(QIcons.Trash, contentDescription = "Delete template", tint = TextMuted, modifier = Modifier.size(17.dp).clip(CircleShape).clickable { onDelete(t) })
                }
            }
            making?.let { kind ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1)
                        .border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).padding(12.dp),
                ) {
                    QField(value = name, onValueChange = { name = it }, placeholder = if (kind == "note") "Template name, e.g. Book notes" else "Template name, e.g. Sunday reset", autoFocus = true)
                    Spacer(Modifier.height(8.dp))
                    QField(
                        value = body, onValueChange = { body = it }, singleLine = false, minHeight = 120,
                        placeholder = if (kind == "note") "What the note starts with. {date} becomes the day it's used." else "One task per line. Add a day like “tomorrow” or “in 2 days”, and a time.",
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QButton("Cancel", onClick = { making = null }, primary = false, modifier = Modifier.weight(1f))
                        QButton("Save template", enabled = name.isNotBlank() && body.isNotBlank(), onClick = {
                            val today = LocalDate.now()
                            val t = if (kind == "note") Template(name = name.trim(), kind = "note", noteTitle = name.trim(), noteBody = body)
                            else Template(name = name.trim(), kind = "tasks", tasks = body.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
                                val p = com.quadrant.core.assist.Quado.quick(line, today, "task")?.suggestion as? com.quadrant.core.assist.Suggestion.NewTask
                                val task = p?.task
                                TemplateTask(
                                    text = task?.text ?: line,
                                    quadrant = task?.quadrant ?: com.quadrant.core.data.TODO_LIST,
                                    dayOffset = task?.dueDate?.takeIf { it.isNotBlank() }?.let { daysBetween(today, LocalDate.parse(it)).toInt() },
                                    time = task?.dueTime.orEmpty(),
                                )
                            })
                            onSave(t); making = null; name = ""; body = ""
                        }, modifier = Modifier.weight(1.4f))
                    }
                }
            }
        }
        if (making == null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QButton("New task set", onClick = { making = "tasks" }, primary = false, modifier = Modifier.weight(1f))
                QButton("New note template", onClick = { making = "note" }, modifier = Modifier.weight(1f))
            }
            Text("Any note can become a template too: open it, then ⋮ → Save as template.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Quado's weekly review, laid out: what happened, what's next, and a suggestion or two. */
@Composable
fun ReviewSheet(visible: Boolean, review: WeeklyReview.Review?, onSaveNote: (WeeklyReview.Review) -> Unit, onDismiss: () -> Unit) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        val rv = review ?: return@BottomSheet
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuadoMark(spread = 0f, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text("WEEKLY REVIEW", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Text(rv.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            rv.sections.filter { it.second.isNotEmpty() }.forEach { (head, lines) ->
                Box(Modifier.padding(top = 10.dp, bottom = 6.dp)) { EmblemHeader(reviewIcon(head), head, Accent) }
                lines.forEach { l ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text("•", color = Accent, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(l, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                    }
                }
            }
            if (rv.suggestions.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.1f))
                        .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).padding(12.dp),
                ) {
                    Text("Quado suggests", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    rv.suggestions.forEach { Text("• $it", color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            if (rv.sections.all { it.second.isEmpty() } && rv.suggestions.isEmpty()) {
                Text("A quiet week. Nothing finished, nothing slipped, nothing ahead yet.", color = TextSecondary, fontSize = 13.5.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QButton("Close", onClick = onDismiss, primary = false, modifier = Modifier.weight(1f))
            QButton("Save as a note", onClick = { onSaveNote(rv) }, modifier = Modifier.weight(1.4f))
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The emblem for a weekly review heading. */
private fun reviewIcon(head: String): androidx.compose.ui.graphics.vector.ImageVector {
    val h = head.lowercase()
    return when {
        "finish" in h || "done" in h -> QIcons.Check
        "slip" in h || "overdue" in h || "late" in h || "still open" in h -> QIcons.History
        "coming" in h || "next" in h || "ahead" in h -> QIcons.Event
        "habit" in h || "streak" in h -> QIcons.Flame
        else -> QIcons.Review
    }
}
