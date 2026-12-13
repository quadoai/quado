package com.quadrant.ui

import com.quadrant.ui.TextButton

import com.quadrant.core.time.Dates
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.UserCalendar
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * Event editor. `existing == null` creates, asked one thing at a time ([GuidedStep]); otherwise the event opens to read first
 * ([EventViewBody]) and a tap turns the sheet into the editor of the series (6.36.0).
 * [onSave] receives the event, whether to mirror it as a task, and which quadrant.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventSheet(
    visible: Boolean,
    existing: Event?,
    initialDate: LocalDate,
    initialTime: String? = null,
    defaultReminder: Int,
    calendars: List<UserCalendar> = emptyList(),
    initialCalendarId: String = "",
    onNewCalendar: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (Event, linkToMatrix: Boolean, quadrant: String) -> Unit,
    onDelete: ((Event) -> Unit)? = null,
    onDelay: ((Event) -> Unit)? = null,
    /** [existing] is a new event made elsewhere (from a note) — prefilled, not being edited. */
    isDraft: Boolean = false,
    /** The day that was tapped, when it's one occurrence of a repeating event. */
    occurrenceDate: String? = null,
    /** Places written before, newest first, offered as one tap choices. */
    recentPlaces: List<String> = emptyList(),
) {
    val key = existing?.id
    // Reading or editing, set afresh each time the sheet opens. A draft from a note is new, so
    // it opens straight in the editor.
    val opening = remember { OpenCount() }
    if (visible && !opening.shown) opening.n++
    opening.shown = visible
    var editing by remember(opening.n, key) { mutableStateOf(existing == null || isDraft || takeEditNext()) }
    var typing by remember(opening.n, key) { mutableStateOf(false) }
    val reading = !editing && existing != null && !isDraft
    var title by remember(visible, key, editing) { mutableStateOf(existing?.title.orEmpty()) }
    var location by remember(visible, key, editing) { mutableStateOf(existing?.location.orEmpty()) }
    var notes by remember(visible, key, editing) { mutableStateOf(existing?.notes.orEmpty()) }
    var date by remember(visible, key, editing) { mutableStateOf(existing?.let { Dates.parseIso(it.date) } ?: initialDate) }
    var time by remember(visible, key, editing) {
        mutableStateOf(
            existing?.let { runCatching { LocalTime.parse(it.time) }.getOrNull() }
                ?: initialTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
                ?: LocalTime.of(9, 0)
        )
    }
    var allDay by remember(visible, key, editing) { mutableStateOf(existing?.allDay ?: false) }
    var duration by remember(visible, key, editing) { mutableStateOf(existing?.durationMin ?: 30) }
    var reminder by remember(visible, key, editing) { mutableStateOf(existing?.reminderMin ?: defaultReminder) }
    var repeat by remember(visible, key, editing) { mutableStateOf(Repeat.fromKey(existing?.repeat)) }
    var repeatEvery by remember(visible, key, editing) { mutableStateOf(existing?.repeatEvery ?: 1) }
    var repeatDays by remember(visible, key, editing) { mutableStateOf(existing?.repeatDays.orEmpty()) }
    var repeatUntil by remember(visible, key, editing) { mutableStateOf(existing?.repeatUntil.orEmpty()) }
    var repeatCount by remember(visible, key, editing) { mutableStateOf(existing?.repeatCount ?: 0) }
    var customRepeat by remember { mutableStateOf(false) }
    fun clearCustomRepeat() { repeatEvery = 1; repeatDays = ""; repeatUntil = ""; repeatCount = 0 }
    var color by remember(visible, key, editing) { mutableStateOf(TaskColor.fromKey(existing?.color)) }
    var linkMatrix by remember(visible, key, editing) { mutableStateOf(existing?.linkedTaskId?.isNotBlank() == true) }
    var calendarId by remember(visible, key, editing) { mutableStateOf(existing?.calendarId ?: initialCalendarId) }
    var quadrant by remember(visible, key, editing) { mutableStateOf(Quadrant.SCHEDULE) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    // A new event is asked one thing at a time (7.6.0): what, when, does it repeat; the rest waits
    // under More options. A day or a time it was opened on counts as already answered.
    val guided = existing == null && !isDraft
    var stage by remember(visible, key, editing) { mutableStateOf(if (guided) 0 else 3) }
    var whenAnswered by remember(visible, key, editing) { mutableStateOf(!guided || initialTime != null || initialDate != LocalDate.now()) }
    var timeAnswered by remember(visible, key, editing) { mutableStateOf(!guided || initialTime != null) }
    var more by remember(visible, key, editing) {
        mutableStateOf(!guided && (existing?.location?.isNotBlank() == true || existing?.notes?.isNotBlank() == true || existing?.color?.isNotBlank() == true || existing?.calendarId?.isNotBlank() == true))
    }

    fun save() {
        if (title.isBlank()) return
        val base = existing ?: Event(title = "", date = "", time = "")
        onSave(
            base.copy(
                title = title.trim(),
                location = location.trim(),
                notes = notes.trim(),
                date = Dates.iso(date),
                time = if (allDay) "00:00" else time.toString().take(5),
                durationMin = if (allDay) 24 * 60 else duration,
                allDay = allDay,
                reminderMin = reminder,
                repeat = repeat.key,
                repeatEvery = repeatEvery,
                repeatDays = repeatDays,
                repeatUntil = repeatUntil,
                repeatCount = repeatCount,
                color = color.key,
                calendarId = calendarId,
            ),
            linkMatrix,
            quadrant.id,
        )
    }

    // Which picker dialog is up, if any.
    var picker by remember(visible, key, editing) { mutableStateOf<EventPicker?>(null) }
    val calendar = calendars.firstOrNull { it.id == calendarId }
    val accent = Accent  // read here; the picker lambdas below are not composable scope
    val calendarTint = calendar?.let { TaskColor.fromKey(it.color).takeIf { c -> c != TaskColor.NONE }?.color() } ?: accent
    val tint = if (color != TaskColor.NONE) color.color() else calendarTint
    val endTime = remember(time, duration) { time.plusMinutes(duration.toLong()) }

    var askDiscard by remember(visible, key, editing) { mutableStateOf(false) }
    val typed = !reading && (title.trim() != existing?.title.orEmpty().trim() || notes.trim() != existing?.notes.orEmpty().trim() || location.trim() != existing?.location.orEmpty().trim())
    if (askDiscard) DiscardDialog(onKeep = { askDiscard = false }, onDiscard = { askDiscard = false; onDismiss() })
    BottomSheet(visible = visible, onDismiss = { if (typed) askDiscard = true else onDismiss() }, mayRefuse = true) {
      ReadOrEdit(!reading, read = {
        existing?.let {
            EventViewBody(
                it, occurrence = com.quadrant.core.data.ItemView.occurrence(it, occurrenceDate),
                calendarName = calendar?.name, tint = tint,
                onClose = onDismiss,
                onEdit = { t -> typing = t; editing = true },
            )
        }
      }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (existing == null || isDraft) "New event" else "Edit event", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconChip(QIcons.Close, "Close", onClick = { if (typed) askDiscard = true else onDismiss() })
        }
        // 1. What is it?
        GuidedStep(true, "What is it?", done = stage > 0 && title.isNotBlank()) {
            QField(
                title, { title = it }, "Coffee with Priya", fontSize = 17, minHeight = 52,
                imeAction = if (guided && stage == 0) ImeAction.Next else ImeAction.Done,
                onNext = { if (title.isNotBlank()) stage = maxOf(stage, 1) },
                onSubmit = { if (title.isNotBlank()) stage = maxOf(stage, 1) },
                modifier = Modifier.fillMaxWidth(), autoFocus = existing == null || typing,
            )
            if (guided && stage == 0 && title.isNotBlank()) NextPill { stage = 1 }
        }

        // 2. When is it? The day, then the time and how long, then the reminder.
        GuidedStep(stage >= 1, "When is it?", done = whenAnswered && timeAnswered) {
            DayChoices(Dates.iso(date), whenAnswered, onDate = { d -> Dates.parseIso(d)?.let { date = it }; whenAnswered = true }, onPick = { pickDate = true }, noneLabel = null)
            // A repeating event's date is when the series starts, and changing it moves every one.
            val seriesOpenedOn = occurrenceDate?.takeIf { existing != null && repeat != Repeat.NONE && it != existing.date }
            if (existing != null && repeat != Repeat.NONE) ChoiceHint("The series starts ${Dates.prettyIsoLong(Dates.iso(date))}" + (seriesOpenedOn?.let { ". You opened ${Dates.prettyIso(it)}." } ?: "."))
            AnimatedVisibility(visible = whenAnswered) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    TimeChoices(
                        time.toString().take(5), allDay, answered = timeAnswered,
                        onAnyTime = null, onAllDay = { allDay = true; timeAnswered = true; stage = maxOf(stage, 2) }, onPick = { pickTime = true },
                    )
                    AnimatedVisibility(visible = timeAnswered && !allDay) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            val lengths = listOf(30 to "30 min", 60 to "1 hour", 90 to "90 min", 120 to "2 hours")
                            val other = duration !in lengths.map { it.first }
                            SegmentedBar(
                                lengths.map { Seg(it.second) } + Seg(if (other) Reminder.offsetLabel(duration) else "Other"),
                                if (other) lengths.size else lengths.indexOfFirst { it.first == duration },
                                { i -> if (i < lengths.size) duration = lengths[i].first else picker = EventPicker.DURATION },
                            )
                            ChoiceHint("Ends ${Dates.time12(endTime.toString().take(5))}" + if (endTime < time) " the next day" else "")
                        }
                    }
                    AnimatedVisibility(visible = timeAnswered) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp).fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp)).background(Surface2)
                                .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(vertical = 2.dp, horizontal = 6.dp),
                        ) {
                            EditorRow(
                                icon = QIcons.Bell, label = "Remind",
                                value = if (reminder == Reminder.NONE) null else Reminder.label(reminder), placeholder = "No reminder",
                                onClick = { picker = EventPicker.REMINDER },
                            )
                        }
                    }
                }
            }
        }

        // 3. Does it repeat?
        GuidedStep(stage >= 2, "Does it repeat?", done = !guided || stage > 2) {
            val custom = hasCustom(repeatEvery, repeatDays, repeatUntil, repeatCount)
            val repeats = listOf(Repeat.NONE, Repeat.DAILY, Repeat.WEEKLY, Repeat.MONTHLY)
            SegmentedBar(
                repeats.map { Seg(if (it == Repeat.NONE) "Once" else it.label) } + Seg("Custom"),
                if (!guided || stage > 2) (if (custom) repeats.size else repeats.indexOf(repeat)) else -1,
                { i -> if (i < repeats.size) { repeat = repeats[i]; clearCustomRepeat() } else customRepeat = true; stage = maxOf(stage, 3) },
            )
            if (repeat != Repeat.NONE) ChoiceHint(
                Dates.repeatSummary(Event(title = "", date = "", time = "", repeat = repeat.key, repeatEvery = repeatEvery, repeatDays = repeatDays, repeatUntil = repeatUntil, repeatCount = repeatCount)),
            )
        }

        // Everything else, folded away until it's wanted.
        AnimatedVisibility(visible = stage >= 2, enter = androidx.compose.animation.fadeIn(motionTween(220)), exit = androidx.compose.animation.fadeOut(motionTween(140))) {
            Column {
                val set = listOfNotNull(
                    calendar?.name,
                    location.takeIf { it.isNotBlank() },
                    "notes".takeIf { notes.isNotBlank() },
                    color.label.takeIf { color != TaskColor.NONE },
                    "in the matrix".takeIf { linkMatrix },
                )
                MoreOptions(more, if (set.isEmpty()) "Place, notes, calendar, colour, matrix" else set.joinToString(" · ")) { more = !more }
                AnimatedVisibility(
                    visible = more,
                    enter = androidx.compose.animation.fadeIn(motionTween(220)) + androidx.compose.animation.expandVertically(motionTween(300)),
                    exit = androidx.compose.animation.fadeOut(motionTween(140)) + androidx.compose.animation.shrinkVertically(motionTween(220)),
                ) {
                    ArrivalScope(Unit) {
                    Column(Modifier.padding(top = 12.dp)) {
                        PlaceField(location, { location = it }, recentPlaces)
                        Spacer(Modifier.height(8.dp))
                        QField(notes, { notes = it }, "Add notes", singleLine = false, minHeight = 56, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(16.dp)).background(Surface2)
                                .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(vertical = 4.dp, horizontal = 6.dp),
                        ) {
                            EditorRow(
                                icon = QIcons.Calendar, label = "Calendar",
                                value = calendar?.name ?: "Personal", dot = calendarTint,
                                onClick = { picker = EventPicker.CALENDAR },
                            )
                            EditorDivider()
                            EditorRow(
                                icon = QIcons.Palette, label = "Colour",
                                value = if (color == TaskColor.NONE) "Calendar colour" else color.label, dot = tint,
                                onClick = { picker = EventPicker.COLOR },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        CheckRow(
                            label = "Add to the matrix",
                            subtitle = if (linkMatrix && existing?.linkedTaskId.isNullOrBlank()) "In ${quadrant.title}" else "Creates a linked task with the same date and time",
                            checked = linkMatrix,
                            onChange = { linkMatrix = it },
                        )
                        AnimatedVisibility(visible = linkMatrix && existing?.linkedTaskId.isNullOrBlank()) {
                            Column {
                                Spacer(Modifier.height(6.dp))
                                ChipRow {
                                    Quadrant.entries.forEach { q ->
                                        ChoiceChip(
                                            label = q.title,
                                            selected = quadrant == q,
                                            accent = q.color(),
                                            onClick = { quadrant = q },
                                            leading = { Box(Modifier.size(8.dp).background(q.color(), CircleShape)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (existing != null && onDelete != null) {
                QButton("Delete", onClick = { onDelete(existing) }, primary = false, danger = true)
            }
            if (existing != null && onDelay != null) {
                QButton("Delay", onClick = { onDelay(existing) }, primary = false)
            }
            Spacer(Modifier.weight(1f))
            // Cancel on an event that was being read goes back to reading it.
            QButton("Cancel", onClick = { if (existing == null || isDraft) onDismiss() else editing = false }, primary = false)
            QButton(if (existing == null) "Add event" else "Save", enabled = title.isNotBlank(), onClick = { save() })
        }
        Spacer(Modifier.height(4.dp))
      }
    }

    if (pickDate) QDatePickerDialog(initial = date, onDismiss = { pickDate = false }, onPick = { date = it; whenAnswered = true })
    if (pickTime) QTimePickerDialog(title = "Start time", initial = time, onDismiss = { pickTime = false }, onPick = { time = it; allDay = false; timeAnswered = true; stage = maxOf(stage, 2) })

    var customDuration by remember { mutableStateOf(false) }
    var customReminder by remember { mutableStateOf(false) }
    when (picker) {
        EventPicker.DURATION -> RadioPickerDialog(
            title = "Duration",
            options = (DurationOptions + duration).distinct().sorted(),
            selected = duration,
            label = { Reminder.offsetLabel(it) },
            sublabel = { "ends ${Dates.time12(time.plusMinutes(it.toLong()).toString().take(5))}" },
            onPick = { duration = it },
            onDismiss = { picker = null },
            footer = { PickerFooterRow("Custom\u2026") { picker = null; customDuration = true } },
        )
        EventPicker.REMINDER -> RadioPickerDialog(
            title = "Remind me",
            options = (Reminder.options.map { it.first } + reminder).distinct().sortedWith(compareBy { if (it == Reminder.NONE) -1 else it }),
            selected = reminder,
            label = { Reminder.label(it) },
            onPick = { reminder = it },
            onDismiss = { picker = null },
            footer = { PickerFooterRow("Custom\u2026") { picker = null; customReminder = true } },
        )
        EventPicker.REPEAT -> RadioPickerDialog(
            title = "Repeats",
            options = Repeat.entries,
            selected = if (hasCustom(repeatEvery, repeatDays, repeatUntil, repeatCount)) null else repeat,
            label = { it.label },
            onPick = { repeat = it; clearCustomRepeat() },
            onDismiss = { picker = null },
            footer = { PickerFooterRow("Custom\u2026") { picker = null; customRepeat = true } },
        )
        EventPicker.CALENDAR -> RadioPickerDialog(
            title = "Calendar",
            options = listOf<UserCalendar?>(null) + calendars,
            selected = calendar,
            label = { it?.name ?: "Personal" },
            dot = { c -> c?.let { TaskColor.fromKey(it.color).takeIf { k -> k != TaskColor.NONE }?.color() } ?: accent },
            onPick = { calendarId = it?.id.orEmpty() },
            onDismiss = { picker = null },
            footer = if (onNewCalendar != null) ({ PickerFooterRow("New calendar\u2026") { picker = null; onNewCalendar() } }) else null,
        )
        EventPicker.COLOR -> ColorPickerDialog(
            selected = color,
            fallbackLabel = "Calendar colour",
            fallbackColor = calendarTint,
            onPick = { color = it },
            onDismiss = { picker = null },
        )
        null -> {}
    }
    if (customRepeat) CustomRepeatDialog(
        initial = RepeatRule(
            base = repeat, every = repeatEvery,
            days = repeatDays.split(',').mapNotNull { it.trim().toIntOrNull() },
            until = Dates.parseIso(repeatUntil), count = repeatCount,
        ),
        startDate = date,
        onDone = { r ->
            repeat = r.base; repeatEvery = r.every
            repeatDays = r.days.joinToString(",")
            repeatUntil = r.until?.let { Dates.iso(it) }.orEmpty()
            repeatCount = r.count
        },
        onDismiss = { customRepeat = false },
    )
    if (customDuration) CustomMinutesDialog("Custom duration", duration, onDismiss = { customDuration = false }, onPick = { duration = it })
    if (customReminder) CustomMinutesDialog("Remind me before", if (Reminder.isCustom(reminder)) reminder else 0, onDismiss = { customReminder = false }, onPick = { reminder = it })
}

private enum class EventPicker { DURATION, REMINDER, REPEAT, CALENDAR, COLOR }

private fun hasCustom(every: Int, days: String, until: String, count: Int) =
    every > 1 || days.isNotBlank() || until.isNotBlank() || count > 0

/** Read-only card for generated events (holidays) — they can't be edited, only hidden in Preferences. */
@Composable
fun GeneratedEventSheet(visible: Boolean, event: Event?, onDismiss: () -> Unit, onTakeNotes: ((Event) -> Unit)? = null) {
    val linked = event != null && com.quadrant.core.data.LinkedCalendars.isLinked(event)
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(event?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconChip(QIcons.Close, "Close", onClick = onDismiss)
        }
        Spacer(Modifier.height(8.dp))
        Text(event?.let { Dates.prettyIsoLong(it.date) + if (it.allDay) " · All day" else " · " + Dates.timeShort(it.time) }.orEmpty(), color = TextSecondary, fontSize = 14.sp)
        if (linked && event!!.location.isNotBlank()) Text(event.location.trim(), color = TextSecondary, fontSize = 14.sp, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        Text(
            if (event != null && com.quadrant.core.data.LinkedCalendars.isLinked(event)) "From your ${com.quadrant.core.data.LinkedCalendars.name(event.category)} calendar. Change it there; Quado shows it and reminds you before it starts."
            else "From the ${com.quadrant.core.data.Holidays.label(event?.category.orEmpty())} calendar. Turn it off in Settings → Calendar.",
            color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
        )
        if (linked) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onTakeNotes != null) QButton("Take notes", { onTakeNotes(event!!); onDismiss() }, Modifier.weight(1f))
                com.quadrant.core.data.LinkedCalendars.meetingLink(event!!)?.let { link ->
                    QButton("Join", { runCatching { uri.openUri(link) } }, Modifier.weight(1f), primary = onTakeNotes == null)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

/** Create or rename a user calendar: a name and a colour. */
@Composable
fun CalendarDialog(existing: UserCalendar?, onDismiss: () -> Unit, onSave: (name: String, color: String) -> Unit) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var color by remember(existing?.id) { mutableStateOf(TaskColor.fromKey(existing?.color).takeIf { it != TaskColor.NONE } ?: TaskColor.SKY) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
        title = { Text(if (existing == null) "New calendar" else "Edit calendar", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                QField(name, { name = it.take(30) }, "Name, e.g. School", fontSize = 16, minHeight = 50, modifier = Modifier.fillMaxWidth(), autoFocus = existing == null)
                Spacer(Modifier.height(14.dp))
                SectionLabel("Colour")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(5.dp),
                ) {
                    TaskColor.entries.filter { it != TaskColor.NONE }.forEach { c ->
                        val sel = c == color
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .drawnOutline(sel, CircleShape, TextPrimary, outset = 3.dp)
                                .clip(CircleShape)
                                .background(c.color())
                                .border(1.dp, BorderAccent, CircleShape)
                                .clickable { color = c },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sel) Icon(QIcons.Check, contentDescription = c.label, tint = contrastOn(c.color()), modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) { onSave(name.trim(), color.key); onDismiss() } }) {
                Text(if (existing == null) "Create" else "Save", color = Accent, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
