package com.quadrant.core.data

import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * What a task or an event shows when it is opened to read rather than to change, the way a note
 * opens to read first. A reminder tapped on the phone, or clicked on the computer, opens this; a
 * tap on it (or Edit) goes on to the editor. Each line is a short label and its words, the same
 * on both.
 */
object ItemView {
    data class Line(val label: String, val value: String)

    fun dayWords(iso: String, today: LocalDate = Dates.today()): String = when (Dates.parseIso(iso)) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> Dates.prettyIsoLong(iso)
    }

    fun lengthWords(min: Int): String {
        val h = min / 60
        val m = min % 60
        val hours = if (h == 1) "1 hour" else "$h hours"
        val minutes = if (m == 1) "1 minute" else "$m minutes"
        return when { h == 0 -> minutes; m == 0 -> hours; else -> "$hours $minutes" }
    }

    /**
     * Which day of [e] to show. Only a repeating event has days of its own: [wanted] (the day its
     * reminder was armed for) if that is still one of them, otherwise the next one from [today].
     * A one off event, or one moved since the reminder, shows its own date.
     */
    fun occurrence(e: Event, wanted: String?, today: LocalDate = Dates.today()): String? {
        if (Repeat.fromKey(e.repeat) == Repeat.NONE) return null
        val day = wanted?.takeIf { it.isNotBlank() }?.let { Dates.parseIso(it) }
        if (day != null && Dates.occurrencesBetween(listOf(e), day, day).isNotEmpty()) return day.toString()
        return Dates.nextOccurrence(e, today)?.date
    }

    fun task(t: Task, today: LocalDate = Dates.today()): List<Line> = buildList {
        add(Line("In", boxName(t.quadrant)))
        if (t.dueDate.isNotBlank()) add(Line("Due", dayWords(t.dueDate, today) + if (t.allDayNow) ", all day" else if (t.dueTime.isBlank()) "" else " at ${Dates.timeShort(t.dueTime)}"))
        if (t.deadline.isNotBlank()) add(Line("Deadline", dayWords(t.deadline, today)))
        if (t.durationMin > 0) add(Line("Takes", lengthWords(t.durationMin)))
        if (t.dueDate.isNotBlank() && t.reminderMin != Reminder.NONE) add(Line("Reminder", Reminder.label(t.reminderMin)))
        if (t.location.isNotBlank()) add(Line("Place", t.location))
        if (t.linkedEventId.isNotBlank()) add(Line("Calendar", "On the calendar too"))
    }

    /** [occurrence] is the day of the one being shown, when it is one of a repeating series. */
    fun event(e: Event, occurrence: String? = null, calendar: String? = null, today: LocalDate = Dates.today()): List<Line> = buildList {
        val day = occurrence?.takeIf { it.isNotBlank() && Repeat.fromKey(e.repeat) != Repeat.NONE } ?: e.date
        add(Line("When", dayWords(day, today) + if (e.allDay) ", all day" else ", ${Dates.timeShort(e.time)} to ${Dates.timeShort(e.endTime)}"))
        if (!e.allDay && e.durationMin > 0) add(Line("Length", lengthWords(e.durationMin)))
        if (Repeat.fromKey(e.repeat) != Repeat.NONE) add(Line("Repeats", Dates.repeatSummary(e)))
        if (e.reminderMin != Reminder.NONE) add(Line("Reminder", Reminder.label(e.reminderMin)))
        if (e.location.isNotBlank()) add(Line("Place", e.location))
        if (!calendar.isNullOrBlank()) add(Line("Calendar", calendar))
        if (e.linkedTaskId.isNotBlank()) add(Line("Matrix", "In the matrix too"))
    }
}
