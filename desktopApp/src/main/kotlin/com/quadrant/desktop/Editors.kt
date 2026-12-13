package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.data.TaskColor
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

/** Everything a task holds, on one panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditor(state: AppState, original: Task) {
    var task by remember(original.id) { mutableStateOf(original) }
    var linkCalendar by remember(original.id) { mutableStateOf(original.linkedEventId.isNotBlank()) }
    val isNew = remember(original.id) { original.text.isBlank() && original.createdAt > nowMillis() - 5_000 }

    Overlay({ state.editingTask = null }, width = 520) {
        Column {
            OverlayHeader(if (isNew) "New task" else "Edit task", { state.editingTask = null })
            Spacer(Modifier.height(12.dp))
            // A new task is asked one thing at a time (7.6.0, as on the phone): what, when, which box;
            // the rest waits under More options.
            var stage by remember(original.id) { mutableStateOf(if (isNew) 0 else 2) }
            var whenAnswered by remember(original.id) { mutableStateOf(!isNew) }
            val stepsNow = remember(original.id) { state.stepsNext.also { state.stepsNext = false } }
            var more by remember(original.id) { mutableStateOf(stepsNow || !isNew && (original.subtasks.isNotEmpty() || original.description.isNotBlank() || original.location.isNotBlank() || original.deadline.isNotBlank() || original.color.isNotBlank() || original.goalId.isNotBlank())) }
            Scroller(Modifier.heightIn(max = 560.dp)) {
                GuidedStep(true, "What needs doing?", done = stage > 0 && task.text.isNotBlank()) {
                    Field(task.text, { task = task.copy(text = it) }, placeholder = "Hand in the essay", fontSize = 15, weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), onEnter = { if (task.text.isNotBlank()) stage = maxOf(stage, 1) })
                    if (isNew && stage == 0 && task.text.isNotBlank()) { Spacer(Modifier.height(8.dp)); Btn("Next") { stage = 1 } }
                }
                // A picked day or none, then any time, all day or a picked time (7.6.5, the user:
                // "just have pick a date or no date" and "any time, all day or pick a time").
                GuidedStep(stage >= 1, "When is it due?", done = whenAnswered) {
                    var pickDay by remember { mutableStateOf(false) }
                    Box {
                        val picked = task.dueDate.isNotBlank()
                        SegmentedBar(
                            listOf(Seg(if (picked) Dates.prettyIsoLong(task.dueDate) else "Pick a date", icon = QIcons.Calendar), Seg("No date")),
                            when { !whenAnswered -> -1; picked -> 0; else -> 1 },
                            { i ->
                                if (i == 0) pickDay = true
                                else { task = task.copy(dueDate = "", dueTime = "", allDay = false); linkCalendar = false; whenAnswered = true; stage = maxOf(stage, 2) }
                            },
                        )
                        DateMenu(pickDay, task.dueDate, { pickDay = false }) { task = task.copy(dueDate = it); whenAnswered = true; stage = maxOf(stage, 2) }
                    }
                    AnimatedVisibility(task.dueDate.isNotBlank()) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            var pickTime by remember { mutableStateOf(false) }
                            Box {
                                SegmentedBar(
                                    listOf(Seg("Any time"), Seg("All day"), Seg(if (task.dueTime.isNotBlank()) Dates.timeShort(task.dueTime) else "Pick a time", icon = QIcons.Clock)),
                                    when { task.allDayNow -> 1; task.dueTime.isBlank() -> 0; else -> 2 },
                                    { i -> when (i) { 0 -> task = task.copy(dueTime = "", allDay = false); 1 -> task = task.copy(dueTime = "", allDay = true); else -> pickTime = true } },
                                )
                                TimeMenu(pickTime, task.dueTime, { pickTime = false }) { task = task.copy(dueTime = it, allDay = false) }
                            }
                            Spacer(Modifier.height(8.dp))
                            MenuBar(QIcons.Bell, "Remind", task.reminderMin, Reminder.options, { task = task.copy(reminderMin = it) })
                        }
                    }
                }
                GuidedStep(stage >= 2, "Which box?", done = !isNew || stage > 2) {
                    val boxes = listOf(com.quadrant.core.data.TODO_LIST) + Quadrant.entries.map { it.id }
                    SegmentedBar(
                        boxes.map { id -> if (id == com.quadrant.core.data.TODO_LIST) Seg("To sort", dot = TodoTint) else Quadrant.fromId(id).let { Seg(it.title, dot = it.color()) } },
                        boxes.indexOf(task.quadrant), { task = task.copy(quadrant = boxes[it]); stage = maxOf(stage, 3) },
                    )
                    Text(if (task.quadrant == com.quadrant.core.data.TODO_LIST) "Waits in To sort above the boxes until you place it." else Quadrant.fromId(task.quadrant).sub, color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 5.dp))
                }
                AnimatedVisibility(stage >= 2) {
                    Column {
                        val set = listOfNotNull(
                            task.subtasks.size.takeIf { it > 0 }?.let { "$it step${if (it == 1) "" else "s"}" },
                            "notes".takeIf { task.description.isNotBlank() }, task.location.takeIf { it.isNotBlank() },
                            "deadline".takeIf { task.deadline.isNotBlank() }, "on the calendar".takeIf { linkCalendar && task.dueDate.isNotBlank() },
                        )
                        MoreOptions(more, if (set.isEmpty()) "Steps, notes, deadline, how long, place, colour, calendar" else set.joinToString(" · ")) { more = !more }
                        MoreContent(more) {
                            Spacer(Modifier.height(8.dp))
                            // Steps inside the task, with suggestions to take one by one (7.6.0).
                            SubtaskEditor(
                                task.subtasks, { task = task.copy(subtasks = it) }, taskTint(task.color, task.quadrant),
                                suggest = if (task.text.isBlank()) null else ({ if (com.quadrant.core.licence.Keys.planOf(state.content.settingsNow().licenceKey).has(com.quadrant.core.data.Feature.BREAKDOWN)) com.quadrant.core.assist.Breakdown.steps(task, state.brain) else { state.nudge = com.quadrant.core.data.Feature.BREAKDOWN; emptyList() } }),
                                suggestNow = stepsNow,
                            )
                            Spacer(Modifier.height(8.dp))
                            Field(task.description, { task = task.copy(description = it) }, placeholder = "Notes", singleLine = false, modifier = Modifier.fillMaxWidth().arrive().heightIn(min = 60.dp))
                            // The hard "due by" day, apart from the day it's planned for (7.2.0).
                            Labelled("Deadline", if (task.deadline.isNotBlank() && task.dueDate.isNotBlank() && task.dueDate > task.deadline) "Planned for after its deadline." else "The day it must be done by, whenever you plan to do it.") {
                                // As the due day is picked (7.6.5): a picked day or none, as one bar.
                                var pickDeadline by remember { mutableStateOf(false) }
                                Box {
                                    SegmentedBar(
                                        listOf(Seg(if (task.deadline.isNotBlank()) Dates.prettyIsoLong(task.deadline) else "Pick a date", icon = QIcons.Calendar), Seg("No deadline")),
                                        if (task.deadline.isNotBlank()) 0 else 1,
                                        { i -> if (i == 0) pickDeadline = true else task = task.copy(deadline = "") },
                                    )
                                    DateMenu(pickDeadline, task.deadline.ifBlank { task.dueDate }, { pickDeadline = false }) { task = task.copy(deadline = it) }
                                }
                            }
                            Labelled("How long") {
                                val lengths = listOf(0 to "Not set", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 120 to "2 hours")
                                SegmentedBar(lengths.map { Seg(it.second) }, lengths.indexOfFirst { it.first == task.durationMin }, { task = task.copy(durationMin = lengths[it].first) })
                            }
                            Labelled("Where") { PlaceInput(state, task.location) { task = task.copy(location = it) } }
                            // The goal it serves (7.21.0), as on the phone.
                            val goals by state.content.goals.collectAsState(emptyList())
                            com.quadrant.ui.GoalPicker(task.goalId, goals) { task = task.copy(goalId = it) }
                            Labelled("Colour") { ColorRow(task.color) { task = task.copy(color = it) } }
                            Spacer(Modifier.height(6.dp))
                            Toggle(
                                "Put it on the calendar too",
                                "Keeps an event in step with this task.",
                                checked = linkCalendar, enabled = task.dueDate.isNotBlank(),
                            ) { linkCalendar = it }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) {
                    Chip("Delete") {
                        state.ask(ConfirmSpec("Delete this task?", task.text.ifBlank { "Untitled" }) {
                            state.run { state.content.trashTask(task.id) }
                            state.editingTask = null
                            state.say("Task moved to the trash")
                        })
                    }
                }
                Spacer(Modifier.weight(1f))
                // Cancel on a task that was being read goes back to reading it.
                Chip("Cancel") { state.editingTask = null; if (!isNew) state.viewingTask = original.id }
                Spacer(Modifier.width(8.dp))
                Btn("Save", enabled = task.text.isNotBlank()) {
                    // No day, no reminder: as on the phone (7.6.10).
                    val ready = if (task.dueDate.isBlank()) task.copy(reminderMin = com.quadrant.core.data.Reminder.NONE, dueTime = "", allDay = false) else task
                    state.run { state.content.saveTaskWithCalendar(ready, linkCalendar && ready.dueDate.isNotBlank()) }
                    state.editingTask = null
                    state.say(if (isNew) "Added to ${com.quadrant.core.data.boxName(task.quadrant)}" else "Saved")
                }
            }
        }
    }
}

/** Everything an event holds, including the whole repeat rule. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventEditor(state: AppState, edit: EventEdit, settings: Settings) {
    var event by remember(edit.event.id) { mutableStateOf(edit.event) }
    // The calendar hands over one occurrence (its date, its calendar's colour filled in).
    // Edit the stored event itself, or saving would restart the series on the clicked day.
    LaunchedEffect(edit.event.id) {
        if (!edit.isNew) state.content.allEventsNow().firstOrNull { it.id == edit.event.id }?.let { event = it }
    }
    val calendars by state.content.calendars.collectAsState(emptyList())
    var showRepeat by remember { mutableStateOf(false) }
    var linkMatrix by remember(edit.event.id) { mutableStateOf(edit.event.linkedTaskId.isNotBlank()) }
    var matrixQuadrant by remember(edit.event.id) { mutableStateOf(Quadrant.SCHEDULE) }

    Overlay({ state.editingEvent = null }, width = 560) {
        Column {
            OverlayHeader(if (edit.isNew) "New event" else "Edit event", { state.editingEvent = null })
            Spacer(Modifier.height(12.dp))
            // A new event is asked one thing at a time (7.6.0, as on the phone): what, when, does it
            // repeat; the rest waits under More options.
            var stage by remember(edit.event.id) { mutableStateOf(if (edit.isNew) 0 else 3) }
            var more by remember(edit.event.id) { mutableStateOf(!edit.isNew && (edit.event.location.isNotBlank() || edit.event.notes.isNotBlank() || edit.event.color.isNotBlank() || edit.event.calendarId.isNotBlank())) }
            Scroller(Modifier.heightIn(max = 580.dp)) {
                GuidedStep(true, "What is it?", done = stage > 0 && event.title.isNotBlank()) {
                    Field(event.title, { event = event.copy(title = it) }, placeholder = "Coffee with Priya", fontSize = 15, weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), onEnter = { if (event.title.isNotBlank()) stage = maxOf(stage, 1) })
                    if (edit.isNew && stage == 0 && event.title.isNotBlank()) { Spacer(Modifier.height(8.dp)); Btn("Next") { stage = 1 } }
                }
                // The day as a row that opens the month; then all day or a picked time (7.6.5).
                GuidedStep(stage >= 1, "When is it?", done = stage > 1) {
                    var pickDay by remember { mutableStateOf(false) }
                    RowBar(QIcons.Calendar, "Date", Dates.prettyIsoLong(event.date), "Pick a date", { pickDay = true }) {
                        DateMenu(pickDay, event.date, { pickDay = false }) { event = event.copy(date = it) }
                    }
                    Spacer(Modifier.height(8.dp))
                    var pickTime by remember { mutableStateOf(false) }
                    Box {
                        SegmentedBar(
                            listOf(Seg("All day"), Seg(if (!event.allDay && stage >= 2) Dates.timeShort(event.time) else "Pick a time", icon = QIcons.Clock)),
                            when { stage < 2 -> -1; event.allDay -> 0; else -> 1 },
                            { i -> if (i == 0) { event = event.copy(allDay = true); stage = maxOf(stage, 2) } else pickTime = true },
                        )
                        TimeMenu(pickTime, event.time, { pickTime = false }) { event = event.copy(time = it, allDay = false); stage = maxOf(stage, 2) }
                    }
                    AnimatedVisibility(!event.allDay && stage >= 2) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            val lengths = listOf(15, 30, 45, 60, 90, 120, 180)
                            MenuBar(QIcons.Timer, "How long", event.durationMin, (lengths + event.durationMin).distinct().sorted().map { it to Dates.durationLabel(it) }, { event = event.copy(durationMin = it) })
                            Text("Ends at ${Dates.timeShort(event.endTime)}", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    AnimatedVisibility(stage >= 2) {
                        Box(Modifier.padding(top = 8.dp)) { MenuBar(QIcons.Bell, "Remind", event.reminderMin, Reminder.options, { event = event.copy(reminderMin = it) }) }
                    }
                }
                GuidedStep(stage >= 2, "Does it repeat?", done = stage > 2) {
                    val repeats = listOf(Repeat.NONE, Repeat.DAILY, Repeat.WEEKLY, Repeat.MONTHLY)
                    SegmentedBar(
                        repeats.map { Seg(if (it == Repeat.NONE) "Once" else it.label) } + Seg("Custom"),
                        repeats.indexOf(Repeat.fromKey(event.repeat)).takeIf { it >= 0 } ?: repeats.size,
                        { i ->
                            if (i < repeats.size) { val r = repeats[i]; event = event.copy(repeat = r.key, repeatDays = if (r == Repeat.WEEKLY) event.repeatDays else "") } else showRepeat = true
                            stage = maxOf(stage, 3)
                        },
                    )
                    if (Repeat.fromKey(event.repeat) != Repeat.NONE) Text(Dates.repeatSummary(event), color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                }
                AnimatedVisibility(stage >= 2) {
                    Column {
                        val set = listOfNotNull(
                            calendars.firstOrNull { it.id == event.calendarId }?.name, event.location.takeIf { it.isNotBlank() },
                            "notes".takeIf { event.notes.isNotBlank() }, "in the matrix".takeIf { linkMatrix },
                        )
                        MoreOptions(more, if (set.isEmpty()) "Place, notes, calendar, colour, matrix" else set.joinToString(" · ")) { more = !more }
                        MoreContent(more) {
                            Labelled("Where") { PlaceInput(state, event.location) { event = event.copy(location = it) } }
                            Labelled("Notes") { Field(event.notes, { event = event.copy(notes = it) }, placeholder = "Anything to remember", singleLine = false, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) }
                            Labelled("Calendar") {
                                SegmentedBar(
                                    listOf(Seg("Default")) + calendars.map { c -> Seg(c.name, dot = TaskColor.fromKey(c.color).takeIf { it != TaskColor.NONE }?.color()) },
                                    if (event.calendarId.isBlank()) 0 else calendars.indexOfFirst { it.id == event.calendarId }.let { if (it < 0) -1 else it + 1 },
                                    { i -> event = event.copy(calendarId = if (i == 0) "" else calendars[i - 1].id) },
                                    scroll = calendars.size + 1 > 4,
                                )
                            }
                            Labelled("Colour") { ColorRow(event.color) { event = event.copy(color = it) } }
                            Spacer(Modifier.height(4.dp))
                            Toggle("Put it in the matrix too", "Adds a task that points at this event.", checked = linkMatrix) { linkMatrix = it }
                            if (linkMatrix && edit.event.linkedTaskId.isBlank()) {
                                SegmentedBar(Quadrant.entries.map { Seg(it.title, dot = it.color()) }, Quadrant.entries.indexOf(matrixQuadrant), { matrixQuadrant = Quadrant.entries[it] })
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!edit.isNew) {
                    Chip("Delete") { state.deleteEvent(edit) }
                }
                Spacer(Modifier.weight(1f))
                Chip("Cancel") { state.editingEvent = null; if (!edit.isNew && !edit.event.isGenerated) state.viewingEvent = edit.event.id to edit.onDate }
                Spacer(Modifier.width(8.dp))
                Btn("Save", enabled = event.title.isNotBlank()) {
                    val saved = event
                    state.run {
                        if (edit.isNew) {
                            if (!state.content.addEvent(saved)) state.roomSpent()
                        } else state.content.updateEvent(saved)
                        val already = saved.linkedTaskId.isNotBlank()
                        if (linkMatrix && !already) {
                            state.content.perform(com.quadrant.core.assist.Suggestion.LinkEventToMatrix(saved, matrixQuadrant, "In the matrix"))
                        } else if (!linkMatrix && already) {
                            // As on the phone: the task stays in the matrix, it just isn't tied to the event now.
                            state.content.unlinkTask(saved.linkedTaskId)
                            state.content.updateEvent(saved.copy(linkedTaskId = ""))
                        }
                    }
                    state.editingEvent = null
                    state.say(if (edit.isNew) "Event added" else "Saved")
                }
            }
        }
    }

    if (showRepeat) {
        RepeatEditor(event, { showRepeat = false }) { event = it; showRepeat = false }
    }
}

/**
 * Deleting an occurrence of a series is a question, not a command: this one, this and
 * everything after, or the whole thing. A one-off skips the question.
 */
fun AppState.deleteEvent(edit: EventEdit) {
    val event = edit.event
    if (Repeat.fromKey(event.repeat) == Repeat.NONE) {
        ask(ConfirmSpec("Delete this event?", event.title) {
            run { content.trashEvent(event.id) }
            editingEvent = null
            say("Event moved to the trash")
        })
        return
    }
    seriesDelete = edit
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatEditor(event: Event, onDismiss: () -> Unit, onSave: (Event) -> Unit) {
    var draft by remember { mutableStateOf(event) }
    val rule = Repeat.fromKey(draft.repeat)
    Overlay(onDismiss, width = 440) {
        Column {
            OverlayHeader("How it repeats", onDismiss)
            Spacer(Modifier.height(10.dp))
            Labelled("Every") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(1, 2, 3, 4).forEach { n ->
                        Chip(
                            when (n) {
                                1 -> rule.label
                                else -> "$n ${unitOf(rule)}"
                            },
                            selected = draft.repeatEvery == n,
                        ) { draft = draft.copy(repeatEvery = n) }
                    }
                }
            }
            if (rule == Repeat.WEEKLY) {
                Labelled("On these days", "Nothing picked means the day it starts on.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            val on = d.value in draft.repeatDayNumbers
                            Chip(Dates.weekdayLetter(d), selected = on) {
                                val next = if (on) draft.repeatDayNumbers - d.value else draft.repeatDayNumbers + d.value
                                draft = draft.copy(repeatDays = next.sorted().joinToString(","))
                            }
                        }
                    }
                }
            }
            Labelled("Until") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip("Forever", selected = draft.repeatUntil.isBlank() && draft.repeatCount == 0) {
                        draft = draft.copy(repeatUntil = "", repeatCount = 0)
                    }
                    DateField(draft.repeatUntil, { draft = draft.copy(repeatUntil = it, repeatCount = 0) }, placeholder = "A date")
                    listOf(5, 10, 20).forEach { n ->
                        Chip("$n times", selected = draft.repeatCount == n) { draft = draft.copy(repeatCount = n, repeatUntil = "") }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(Dates.repeatSummary(draft), color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                Btn("Done") { onSave(draft) }
            }
        }
    }
}

private fun unitOf(r: Repeat): String = when (r) {
    Repeat.DAILY, Repeat.WEEKDAYS -> "days"
    Repeat.WEEKLY -> "weeks"
    Repeat.MONTHLY -> "months"
    Repeat.YEARLY -> "years"
    Repeat.NONE -> "times"
}

/** The question asked when an occurrence of a series is deleted. */
@Composable
fun SeriesDelete(state: AppState, edit: EventEdit) {
    val event = edit.event
    Overlay({ state.seriesDelete = null }, width = 420) {
        Column {
            OverlayHeader("Delete “${event.title}”", { state.seriesDelete = null })
            Spacer(Modifier.height(6.dp))
            Text("This one repeats. How much of it should go?", color = TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))
            SeriesOption("Just this one", Dates.prettyIso(edit.onDate)) {
                state.run { state.content.skipOccurrences(event.id, setOf(edit.onDate)) }
                state.seriesDelete = null; state.editingEvent = null; state.say("That one is gone")
            }
            SeriesOption("This and everything after", "Ends the series on ${Dates.prettyIso(edit.onDate)}") {
                state.run { state.content.endSeriesBefore(event.id, edit.onDate) }
                state.seriesDelete = null; state.editingEvent = null; state.say("The series ends there")
            }
            SeriesOption("Every one of them", "The whole series goes to the trash") {
                state.run { state.content.trashEvent(event.id) }
                state.seriesDelete = null; state.editingEvent = null; state.say("Series moved to the trash")
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel") { state.seriesDelete = null }
            }
        }
    }
}

@Composable
private fun SeriesOption(title: String, blurb: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(11.dp))
            .clickable { onClick() }.padding(12.dp),
    ) {
        Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(blurb, color = TextMuted, fontSize = 11.sp)
    }
    Spacer(Modifier.height(7.dp))
}

/**
 * Where something happens, typed the way you'd say it. Places used before come back as one
 * click choices, and Map opens the place in the browser's map. Nothing asks where you are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceInput(state: AppState, value: String, onChange: (String) -> Unit) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val recent = remember(tasks, events) { com.quadrant.core.data.recentPlaces(tasks, events) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(value, onChange, placeholder = "Add a place", modifier = Modifier.weight(1f))
            if (value.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Chip("Map") {
                    runCatching {
                        java.awt.Desktop.getDesktop().browse(java.net.URI("https://www.openstreetmap.org/search?query=" + java.net.URLEncoder.encode(value.trim(), "UTF-8")))
                    }.onFailure { state.say("Couldn't open a browser for the map.") }
                }
            }
        }
        val offer = recent.filter { !it.equals(value.trim(), ignoreCase = true) && (value.isBlank() || it.contains(value.trim(), ignoreCase = true)) }.take(4)
        if (offer.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                offer.forEach { p -> Chip(p) { onChange(p) } }
            }
        }
    }
}
