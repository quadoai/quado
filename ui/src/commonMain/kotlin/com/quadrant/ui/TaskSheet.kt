package com.quadrant.ui


import com.quadrant.core.time.Dates
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Task
import com.quadrant.core.data.TaskColor
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

/**
 * Full task editor. `existing == null` creates a new task, asked one thing at a time ([GuidedStep]);
 * otherwise the task opens to read first ([TaskViewBody]) and a tap on it turns the sheet into the
 * editor (6.36.0).
 * [onSave] receives the task plus whether it should be mirrored to the calendar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TaskSheet(
    visible: Boolean,
    existing: Task?,
    /** Where a new task starts: a quadrant id, or the to do list. */
    defaultQuadrant: String,
    defaultReminder: Int,
    onDismiss: () -> Unit,
    onSave: (Task, linkToCalendar: Boolean) -> Unit,
    onDelete: ((Task) -> Unit)? = null,
    onDelay: ((Task) -> Unit)? = null,
    onFocus: ((Task) -> Unit)? = null,
    /** Places written before, newest first, offered as one tap choices. */
    recentPlaces: List<String> = emptyList(),
    /** Ticks from the read view, saved at once. */
    onToggleDone: ((Task) -> Unit)? = null,
    onToggleStep: ((Task, Int) -> Unit)? = null,
    /** Steps for a task too big to start (7.2.0, [com.quadrant.core.assist.Breakdown]). */
    breakDown: (suspend (Task) -> List<String>)? = null,
    /** Record a voice note on the task (7.2.0). */
    onVoiceNote: ((Task) -> Unit)? = null,
    /** Goals the task can serve (7.21.0); the row hides while there are none. */
    goals: List<com.quadrant.core.data.Goal> = emptyList(),
) {
    val key = existing?.id
    // Reading or editing. Set afresh each time the sheet opens, not when it closes, so a saved
    // task doesn't flick back to its read view on the way down.
    val opening = remember { OpenCount() }
    if (visible && !opening.shown) opening.n++
    opening.shown = visible
    var editing by remember(opening.n, key) { mutableStateOf(existing == null || takeEditNext()) }
    var typing by remember(opening.n, key) { mutableStateOf(false) }
    // Reset the form each time the sheet opens for a different task, and each time the editor
    // opens from the read view, so steps ticked there aren't undone by saving.
    var title by remember(visible, key, editing) { mutableStateOf(existing?.text.orEmpty()) }
    var description by remember(visible, key, editing) { mutableStateOf(existing?.description.orEmpty()) }
    // A quadrant id, or the to do list's: the to do list is a place of its own, not a box.
    var quadrant by remember(visible, key, editing) { mutableStateOf(existing?.quadrant ?: defaultQuadrant) }
    var color by remember(visible, key, editing) { mutableStateOf(TaskColor.fromKey(existing?.color)) }
    var dueDate by remember(visible, key, editing) { mutableStateOf(existing?.dueDate.orEmpty()) }
    var dueTime by remember(visible, key, editing) { mutableStateOf(existing?.dueTime.orEmpty()) }
    var allDay by remember(visible, key, editing) { mutableStateOf(existing?.allDayNow ?: false) }
    var duration by remember(visible, key, editing) { mutableStateOf(existing?.durationMin ?: 0) }
    var reminder by remember(visible, key, editing) { mutableStateOf(existing?.reminderMin ?: defaultReminder) }
    var linkCalendar by remember(visible, key, editing) { mutableStateOf(existing?.linkedEventId?.isNotBlank() == true) }
    val steps = remember(visible, key, editing) { mutableStateListOf<com.quadrant.core.data.Subtask>().apply { addAll(existing?.subtasks.orEmpty()) } }
    var location by remember(visible, key, editing) { mutableStateOf(existing?.location.orEmpty()) }
    var deadline by remember(visible, key, editing) { mutableStateOf(existing?.deadline.orEmpty()) }
    var goalId by remember(visible, key, editing) { mutableStateOf(existing?.goalId.orEmpty()) }
    // Recordings taken off in the editor go when it's saved; the files themselves are kept until then.
    var recordings by remember(visible, key, editing) { mutableStateOf(existing?.recordings.orEmpty()) }
    // Asked one thing at a time on a new task (7.6.0): what, then when, then which box; the rest
    // waits under More options. An existing task opens with everything it has shown.
    val guided = existing == null
    var stage by remember(visible, key, editing) { mutableStateOf(if (guided) 0 else 2) }
    var whenAnswered by remember(visible, key, editing) { mutableStateOf(!guided) }
    var more by remember(visible, key, editing) {
        mutableStateOf(existing != null && (existing.subtasks.isNotEmpty() || existing.description.isNotBlank() || existing.location.isNotBlank() || existing.deadline.isNotBlank() || existing.color.isNotBlank() || existing.goalId.isNotBlank()))
    }
    // From the read view's Add steps: the steps open and suggestions are asked for at once.
    var stepsNow by remember(opening.n, key) { mutableStateOf(false) }
    var showDeadlinePicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    fun save() {
        if (title.isBlank()) return
        val base = existing ?: Task(text = "", quadrant = quadrant)
        onSave(
            base.copy(
                text = title.trim(),
                description = description.trim(),
                quadrant = quadrant,
                color = color.key,
                dueDate = dueDate,
                dueTime = if (dueDate.isBlank() || allDay) "" else dueTime,
                allDay = dueDate.isNotBlank() && allDay,
                durationMin = duration,
                reminderMin = if (dueDate.isBlank()) Reminder.NONE else reminder,
                subtasks = steps.filter { it.text.isNotBlank() }.toList(),
                location = location.trim(),
                deadline = deadline,
                recordings = recordings,
                goalId = goalId,
            ),
            linkCalendar && dueDate.isNotBlank(),
        )
    }

    var picker by remember(visible, key, editing) { mutableStateOf<TaskPicker?>(null) }
    val hasDate = dueDate.isNotBlank()
    val tint = taskTint(color.key, quadrant)

    // Swiping the sheet away or tapping outside it shouldn't quietly throw away what was typed.
    var askDiscard by remember(visible, key, editing) { mutableStateOf(false) }
    val typed = editing && (title.trim() != existing?.text.orEmpty().trim() || description.trim() != existing?.description.orEmpty().trim())
    if (askDiscard) DiscardDialog(onKeep = { askDiscard = false }, onDiscard = { askDiscard = false; onDismiss() })
    BottomSheet(visible = visible, onDismiss = { if (typed) askDiscard = true else onDismiss() }, mayRefuse = true) {
      ReadOrEdit(editing || existing == null, read = {
        existing?.let {
            TaskViewBody(
                it,
                onClose = onDismiss,
                onEdit = { t -> typing = t; editing = true },
                onToggleDone = onToggleDone,
                onToggleStep = onToggleStep,
                onFocus = onFocus,
                onBreakDown = if (breakDown != null) ({ _ -> stepsNow = true; editing = true }) else null,
                onVoiceNote = onVoiceNote,
            )
        }
      }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (existing == null) "New task" else "Edit task",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (existing != null && onFocus != null) {
                IconChip(QIcons.Timer, "Focus on this task", onClick = { onFocus(existing) })
            }
            IconChip(QIcons.Close, "Close", onClick = { if (typed) askDiscard = true else onDismiss() })
        }
        if (stepsNow) LaunchedEffect(Unit) { more = true }

        // 1. What needs doing?
        GuidedStep(true, "What needs doing?", done = stage > 0 && title.isNotBlank()) {
            QField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Hand in the essay",
                fontSize = 17,
                minHeight = 52,
                imeAction = if (guided && stage == 0) ImeAction.Next else ImeAction.Done,
                onNext = { if (title.isNotBlank()) stage = maxOf(stage, 1) },
                onSubmit = { if (title.isNotBlank()) stage = maxOf(stage, 1) },
                modifier = Modifier.fillMaxWidth(),
                autoFocus = existing == null || typing,
            )
            if (guided && stage == 0 && title.isNotBlank()) NextPill { stage = 1 }
        }

        // 2. When is it due? Then the time and the reminder, once there is a day.
        GuidedStep(stage >= 1, "When is it due?", done = whenAnswered) {
            DayChoices(dueDate, whenAnswered, onDate = { d ->
                dueDate = d; if (d.isBlank()) { dueTime = ""; allDay = false; linkCalendar = false }
                whenAnswered = true; stage = maxOf(stage, 2)
            }, onPick = { showDatePicker = true })
            androidx.compose.animation.AnimatedVisibility(visible = hasDate) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    TimeChoices(
                        dueTime, allDay, answered = true,
                        onAnyTime = { dueTime = ""; allDay = false }, onAllDay = { dueTime = ""; allDay = true }, onPick = { showTimePicker = true },
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp)).background(Surface2)
                            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(vertical = 2.dp, horizontal = 6.dp),
                    ) {
                        EditorRow(
                            icon = QIcons.Bell, label = "Remind",
                            value = if (reminder == Reminder.NONE) null else Reminder.label(reminder), placeholder = "No reminder",
                            onClick = { picker = TaskPicker.REMINDER },
                        )
                    }
                    if (dueTime.isBlank() && reminder != Reminder.NONE) ChoiceHint(if (allDay) "All day. Reminders count from 9:00 AM that day." else "No time set. Reminders count from 9:00 AM that day.")
                }
            }
        }

        // 3. Which box? The to do list keeps it out of the matrix until it's sorted.
        GuidedStep(stage >= 2, "Which box?", done = !guided || quadrant != defaultQuadrant || stage > 2) {
            BoxChoices(quadrant) { quadrant = it; stage = maxOf(stage, 3) }
            ChoiceHint(if (quadrant == com.quadrant.core.data.TODO_LIST) "Waits in To sort above the boxes until you place it." else Quadrant.fromId(quadrant).sub)
        }

        // Everything else, folded away until it's wanted.
        androidx.compose.animation.AnimatedVisibility(visible = stage >= 2, enter = androidx.compose.animation.fadeIn(motionTween(220)), exit = androidx.compose.animation.fadeOut(motionTween(140))) {
            Column {
                val set = listOfNotNull(
                    steps.size.takeIf { it > 0 }?.let { "$it step${if (it == 1) "" else "s"}" },
                    "details".takeIf { description.isNotBlank() },
                    location.takeIf { it.isNotBlank() },
                    "deadline".takeIf { deadline.isNotBlank() },
                    color.label.takeIf { color != TaskColor.NONE },
                    "on the calendar".takeIf { linkCalendar && hasDate },
                    "a goal".takeIf { goalId.isNotBlank() },
                )
                MoreOptions(more, if (set.isEmpty()) "Steps, details, place, deadline, goal, colour, calendar" else set.joinToString(" · ")) { more = !more }
                androidx.compose.animation.AnimatedVisibility(
                    visible = more,
                    enter = androidx.compose.animation.fadeIn(motionTween(220)) + androidx.compose.animation.expandVertically(motionTween(300)),
                    exit = androidx.compose.animation.fadeOut(motionTween(140)) + androidx.compose.animation.shrinkVertically(motionTween(220)),
                ) {
                    ArrivalScope(Unit) {
                    Column(Modifier.padding(top = 12.dp)) {
                        // Steps inside the task, with suggestions to take one by one (7.6.0).
                        SubtaskEditor(
                            steps, tint,
                            suggest = breakDown?.takeIf { title.isNotBlank() }?.let { bd ->
                                val ask: suspend () -> List<String> = { bd((existing ?: Task(text = "", quadrant = quadrant)).copy(text = title.trim(), description = description.trim())) }
                                ask
                            },
                            suggestNow = stepsNow,
                        )
                        Spacer(Modifier.height(10.dp))
                        QField(
                            value = description,
                            onValueChange = { description = it },
                            placeholder = "Details",
                            singleLine = false,
                            minHeight = 44,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(16.dp)).background(Surface2)
                                .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(vertical = 4.dp, horizontal = 6.dp),
                        ) {
                            EditorRow(
                                icon = QIcons.Flame, label = "Deadline",
                                value = if (deadline.isNotBlank()) Dates.prettyIsoLong(deadline) else null, placeholder = "None",
                                onClick = { showDeadlinePicker = true },
                                trailing = if (deadline.isNotBlank()) ({ ClearButton("Clear deadline") { deadline = "" } }) else null,
                            )
                            if (hasDate) {
                                EditorDivider()
                                EditorRow(
                                    icon = QIcons.Timer, label = "Duration",
                                    value = if (duration > 0) Reminder.offsetLabel(duration) else null, placeholder = "None",
                                    onClick = { picker = TaskPicker.DURATION },
                                )
                            }
                            EditorDivider()
                            EditorRow(
                                icon = QIcons.Palette, label = "Colour",
                                value = if (color == TaskColor.NONE) "Box colour" else color.label, dot = tint,
                                onClick = { picker = TaskPicker.COLOR },
                            )
                        }
                        if (deadline.isNotBlank() && hasDate && dueDate > deadline) ChoiceHint("Planned for after its deadline.", Danger)
                        // The goal it serves (7.21.0).
                        GoalPicker(goalId, goals) { goalId = it }
                        Spacer(Modifier.height(10.dp))
                        // Where it happens, in words: the same field events have.
                        PlaceField(location, { location = it }, recentPlaces)
                        Spacer(Modifier.height(10.dp))
                        CheckRow(
                            label = "Add to calendar",
                            subtitle = if (hasDate) "Keeps a linked event in step with this task" else "Set a day first",
                            checked = linkCalendar,
                            onChange = { linkCalendar = it },
                            enabled = hasDate,
                        )
                        // Voice notes on it (7.2.0): played here, taken off with the cross.
                        val platform = LocalPlatform.current
                        val here = recordings.filter { existing != null && platform.recordingExists(existing.filesKey, it.name) }
                        if (existing != null && here.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                here.forEach { a -> LocalAudioRow.current(existing.filesKey, a, true) { r -> recordings = recordings - r } }
                            }
                        }
                    }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (existing != null && onDelete != null) {
                QButton("Delete", onClick = { onDelete(existing) }, primary = false, danger = true)
            }
            if (existing != null && onDelay != null && !existing.done) {
                QButton("Delay", onClick = { onDelay(existing) }, primary = false)
            }
            Spacer(Modifier.weight(1f))
            // Cancel on a task that was being read goes back to reading it.
            QButton("Cancel", onClick = { if (existing == null) onDismiss() else editing = false }, primary = false)
            QButton(if (existing == null) "Add task" else "Save", onClick = { save() }, enabled = title.isNotBlank())
        }
        Spacer(Modifier.height(4.dp))
      }
    }

    var customDuration by remember { mutableStateOf(false) }
    var customReminder by remember { mutableStateOf(false) }
    when (picker) {
        TaskPicker.QUADRANT -> RadioPickerDialog(
            title = "Box",
            options = listOf(com.quadrant.core.data.TODO_LIST) + Quadrant.entries.map { it.id },
            selected = quadrant,
            label = { com.quadrant.core.data.boxName(it) },
            sublabel = { if (it == com.quadrant.core.data.TODO_LIST) "Kept out of the matrix" else Quadrant.fromId(it).sub },
            dot = { taskTint("", it) },
            onPick = { quadrant = it },
            onDismiss = { picker = null },
        )
        TaskPicker.COLOR -> ColorPickerDialog(
            selected = color,
            fallbackLabel = "Box colour",
            fallbackColor = taskTint("", quadrant),
            onPick = { color = it },
            onDismiss = { picker = null },
        )
        TaskPicker.DURATION -> RadioPickerDialog(
            title = "Duration",
            options = (listOf(0) + DurationOptions + duration).distinct().sorted(),
            selected = duration,
            label = { if (it == 0) "None" else Reminder.offsetLabel(it) },
            onPick = { duration = it },
            onDismiss = { picker = null },
            footer = { PickerFooterRow("Custom\u2026") { picker = null; customDuration = true } },
        )
        TaskPicker.REMINDER -> RadioPickerDialog(
            title = "Remind me",
            options = (Reminder.options.map { it.first } + reminder).distinct().sortedWith(compareBy { if (it == Reminder.NONE) -1 else it }),
            selected = reminder,
            label = { Reminder.label(it) },
            onPick = { reminder = it },
            onDismiss = { picker = null },
            footer = { PickerFooterRow("Custom\u2026") { picker = null; customReminder = true } },
        )
        null -> {}
    }
    if (customDuration) CustomMinutesDialog("Custom duration", duration, onDismiss = { customDuration = false }, onPick = { duration = it })
    if (customReminder) CustomMinutesDialog("Remind me before", if (Reminder.isCustom(reminder)) reminder else 0, onDismiss = { customReminder = false }, onPick = { reminder = it })

    if (showDatePicker) {
        QDatePickerDialog(
            initial = Dates.parseIso(dueDate) ?: LocalDate.now(),
            onDismiss = { showDatePicker = false },
            onPick = { dueDate = it.toString(); whenAnswered = true; stage = maxOf(stage, 2) },
        )
    }
    if (showDeadlinePicker) {
        QDatePickerDialog(
            initial = Dates.parseIso(deadline) ?: Dates.parseIso(dueDate) ?: LocalDate.now(),
            onDismiss = { showDeadlinePicker = false },
            onPick = { deadline = it.toString() },
        )
    }
    if (showTimePicker) {
        QTimePickerDialog(
            title = "Due time",
            initial = runCatching { LocalTime.parse(dueTime) }.getOrNull() ?: LocalTime.of(9, 0),
            onDismiss = { showTimePicker = false },
            onPick = { dueTime = it.toString().take(5); allDay = false },
        )
    }
}


private enum class TaskPicker { QUADRANT, COLOR, DURATION, REMINDER }

/** Delete confirmation with the "don't ask again" opt-out. */
@Composable
fun ConfirmDeleteDialog(
    taskText: String,
    onConfirm: (dontAskAgain: Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** "task" or "event": what is being deleted, said plainly. */
    noun: String = "task",
) {
    var dontAsk by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Delete this $noun?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    // Deleting moves it to the trash (with an Undo), so say that rather than "can't be undone".
                    "“$taskText” goes to the trash. You can bring it back from there.",
                    color = TextSecondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { dontAsk = !dontAsk }
                        .padding(vertical = 4.dp),
                ) {
                    RoundCheck(checked = dontAsk, tint = Accent, onToggle = { dontAsk = !dontAsk }, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Text("Don't ask again", color = TextPrimary, fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(dontAsk) }) { Text("Delete", color = Danger, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep", color = TextSecondary) }
        },
    )
}

/**
 * Where something happens, typed the way you'd say it: "Library", "Gym", "12 High St".
 * Places used before come back as one tap choices, and a filled in place opens in the phone's
 * maps app. Quado never asks where the phone is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceField(value: String, onChange: (String) -> Unit, recent: List<String>) {
    val platform = LocalPlatform.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        QField(
            value, onChange, "Add a place", modifier = Modifier.weight(1f), imeAction = androidx.compose.ui.text.input.ImeAction.Next,
            leading = { Icon(QIcons.Place, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp)) },
        )
        if (value.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                "Map", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Accent.copy(alpha = 0.12f))
                    .clickable { platform.openInMaps(value) }.padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
    // Earlier places, until one is typed or picked.
    val offer = recent.filter { !it.equals(value.trim(), ignoreCase = true) && (value.isBlank() || it.contains(value.trim(), ignoreCase = true)) }.take(4)
    if (offer.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            offer.forEach { p ->
                Text(
                    p, color = TextSecondary, fontSize = 12.5.sp, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(999.dp))
                        .clickable { onChange(p) }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}


/** "Discard changes?" for a sheet dismissed by a swipe or a tap outside it. */
@Composable
fun DiscardDialog(onKeep: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Discard your changes?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("What you typed here hasn't been saved.", color = TextSecondary, fontSize = 14.sp) },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Discard", color = Danger, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onKeep) { Text("Keep editing", color = TextSecondary) } },
    )
}
