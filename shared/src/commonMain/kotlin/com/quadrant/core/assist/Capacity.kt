package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import com.quadrant.core.time.*

/**
 * Honest week check (7.9.0). Other planners accept everything; Quado says when a day is already
 * full and offers the nearest day that isn't. A day's load is its timed events plus the tasks due
 * that day (their own length, else what [Rhythm] learned this person takes for that kind of task,
 * else 30 minutes), against the working day in Settings (dayStart to dayEnd).
 */
object Capacity {
    /** Planned past this share of the working day is full. */
    const val FULL = 0.85

    data class Load(val day: LocalDate, val minutes: Int, val window: Int) {
        val full: Boolean get() = window > 0 && minutes >= window * FULL
        val hours: String get() = (minutes / 60.0).let { h -> if (h >= 10 || h % 1.0 < 0.25) "${h.toInt()} hours" else "${(h * 2).toInt() / 2.0} hours".replace(".0 ", " ") }
    }

    /** "today", "tomorrow", "Friday" within the week, else "Friday, Dec 4". */
    fun dayWord(d: LocalDate, today: LocalDate): String {
        val name = d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
        val gap = today.daysUntil(d)
        return when {
            gap == 0 -> "today"
            gap == 1 -> "tomorrow"
            gap in 2..6 -> name
            else -> "$name, ${d.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} ${d.dayOfMonth}"
        }
    }

    private fun parse(s: String): LocalTime? = runCatching { LocalTime.parse(s.trim()) }.getOrNull()
    private fun minutes(t: LocalTime) = t.hour * 60 + t.minute

    fun window(dayStart: String, dayEnd: String): Int {
        val a = parse(dayStart) ?: LocalTime.of(8, 0)
        val b = parse(dayEnd) ?: LocalTime.of(21, 0)
        // A day ending at or after midnight (08:00 to 00:00, 22:00 to 06:00) wraps past 24:00.
        val span = minutes(b) - minutes(a)
        return (if (span <= 0) span + 24 * 60 else span).coerceAtLeast(60)
    }

    fun load(day: LocalDate, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String, rhythm: Rhythm.Profile? = null): Load {
        val iso = day.toString()
        val ev = Dates.occurrencesBetween(events.filter { !it.isGenerated && !it.inTrash }, day, day)
            .filter { !it.allDay && it.linkedTaskId.isBlank() }.sumOf { it.durationMin.coerceIn(15, 12 * 60) }
        val ts = tasks.filter { !it.done && !it.inTrash && it.dueDate == iso }
            .sumOf { t -> if (t.durationMin > 0) rhythm?.paced(t.text, t.durationMin) ?: t.durationMin else rhythm?.typicalMinutes(t.text) ?: 30 }
        return Load(day, ev + ts, window(dayStart, dayEnd))
    }

    /** The first of the next seven days (not [after] itself) with room for [need] more minutes. */
    fun roomy(after: LocalDate, need: Int, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String, rhythm: Rhythm.Profile? = null): LocalDate? =
        (1..7).map { after.plusDays(it.toLong()) }.firstOrNull { d ->
            val l = load(d, tasks, events, dayStart, dayEnd, rhythm); l.minutes + need < l.window * FULL
        }

    /** What Quado says after putting something on a full day, and the day it offers instead; null when the day is fine. */
    fun check(day: LocalDate, need: Int, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String, today: LocalDate = LocalDate.now(), rhythm: Rhythm.Profile? = null): Pair<String, LocalDate?>? {
        if (day < today) return null
        val l = load(day, tasks, events, dayStart, dayEnd, rhythm)
        if (!l.full) return null
        val other = roomy(day, need, tasks, events, dayStart, dayEnd, rhythm)
        val name = dayWord(day, today)
        val line = "Heads up: $name already has ${l.hours} planned, close to your whole day." +
            (other?.let { " ${dayWord(it, today).replaceFirstChar { c -> c.uppercase() }} has room. Want it there?" } ?: "")
        return line to other
    }

    /** The chip that moves it, as words Quado reads ("Move it to Monday"). */
    fun moveChip(day: LocalDate, today: LocalDate = LocalDate.now()): String = "Move it to " + dayWord(day, today)
    const val KEEP = "Keep it there"
}
