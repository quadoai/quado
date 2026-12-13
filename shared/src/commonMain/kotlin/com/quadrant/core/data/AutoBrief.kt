package com.quadrant.core.data

import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * Auto Brief (7.7.6, the user: "Set up Auto Brief as a notification and a feature in the app … such
 * as having the user choosing when to Auto Brief"). It grew out of the morning summary and keeps its
 * switch and time (`Settings.morningSummary`, `morningSummaryTime`), adding the days it comes on
 * (`autoBriefDays`) and the week ahead on the first of them (`autoBriefWeek`).
 *
 * The brief is rows, not a paragraph: each event at its time, then what's late, what's due, the
 * deadlines close by and the habits for today, each with the colour of its box. Both apps draw the
 * same rows: the phone as its notification and in Settings, the desktop as its notification and in
 * Settings. Quado's "brief me" says the longer form ([com.quadrant.core.assist.Brief]).
 */
object AutoBrief {
    enum class Kind { EVENT, OVERDUE, DUE, DEADLINE, HABIT, START, FREE }

    /** One row: a short label ("9:00 AM", "Due", "Overdue"), the thing, and what colours its dot (a box id, "event" or "habit"). */
    data class Line(val kind: Kind, val label: String, val text: String, val hue: String)

    data class Brief(
        val title: String,
        /** One line of counts, for the collapsed notification: "2 events, 1 due, 1 habit". */
        val headline: String,
        val lines: List<Line>,
        /** Rows past the ones shown. */
        val more: Int,
        /** The week ahead, on the first brief of the week when asked for. */
        val week: List<String>,
    )

    /** Rows shown at most; the rest are counted. */
    const val MAX_LINES = 7

    /** The ways of picking days, as Settings offers them; anything else is the person's own days. */
    enum class Days(val key: String, val label: String) {
        EVERY("", "Every day"), WEEKDAYS("1,2,3,4,5", "Weekdays"), WEEKENDS("6,7", "Weekends");
        companion object { fun fromKey(key: String): Days? = entries.firstOrNull { it.key == key } }
    }

    /** The days a brief comes on. Blank, or a key that names none, means every day. */
    fun days(key: String): Set<DayOfWeek> {
        val picked = key.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..7 }?.let(::dayOfWeekOf) }.toSet()
        return picked.ifEmpty { DayOfWeek.entries.toSet() }
    }

    /** The key for [days]: blank for all seven. */
    fun daysKey(days: Set<DayOfWeek>): String = if (days.isEmpty() || days.size == 7) "" else days.map { it.value }.sorted().joinToString(",")

    /** "Every day", "Weekdays", "Weekends" or "Mon, Wed and Fri". */
    fun daysLabel(key: String): String = Days.fromKey(key)?.label ?: days(key).sortedBy { it.value }.map {
        it.shortName()
    }.let { if (it.size <= 1) it.joinToString() else it.dropLast(1).joinToString(", ") + " and " + it.last() }

    /** When it comes, said in one line: "Weekdays at 7:30 AM". */
    fun whenLine(s: Settings): String = if (!s.morningSummary) "Off" else "${daysLabel(s.autoBriefDays)} at ${Dates.timeShort(s.morningSummaryTime)}"

    fun isDay(s: Settings, day: LocalDate): Boolean = day.dayOfWeek in days(s.autoBriefDays)

    // ---- More briefs (7.18.1, the user: "include recurring briefs that the user can select the day") ----

    /** What a brief covers: the day it comes, the next one (an evening brief), or the week ahead. */
    enum class Cover(val key: String, val label: String) {
        TODAY("today", "Today"), TOMORROW("tomorrow", "Tomorrow"), WEEK("week", "The week ahead");
        companion object { fun fromKey(key: String): Cover = entries.firstOrNull { it.key == key } ?: TODAY }
    }

    /** One more brief, with its own time, days and cover. The first brief stays the one in Settings' own fields. */
    data class Slot(val time: String, val days: String, val cover: Cover) {
        /** "Sundays at 6 PM · The week ahead". */
        val line: String get() = "${daysLabel(days)} at ${Dates.timeShort(time)} · ${cover.label}"
        fun isDay(day: LocalDate): Boolean = day.dayOfWeek in days(days)
    }

    /** Briefs at most beside the first, so Settings stays one short list. */
    const val MAX_MORE = 4

    fun more(s: Settings): List<Slot> = s.moreBriefs.split(';').mapNotNull { part ->
        val f = part.split('|')
        if (f.size != 3 || runCatching { LocalTime.parse(f[0]) }.isFailure) null else Slot(f[0], f[1], Cover.fromKey(f[2]))
    }.take(MAX_MORE)

    fun moreKey(slots: List<Slot>): String = slots.take(MAX_MORE).joinToString(";") { "${it.time}|${it.days}|${it.cover.key}" }

    /** Which brief comes next and when: -1 is the first brief, 0 up the index in [more]. Null when Auto Brief is off. */
    fun nextAny(s: Settings, now: LocalDateTime = LocalDateTime.now()): Pair<Int, LocalDateTime>? = nextAll(s, now).minByOrNull { it.second }

    /** Every brief's next time, each on its own: two at the same minute both come (the phone arms one alarm each). */
    fun nextAll(s: Settings, now: LocalDateTime = LocalDateTime.now()): List<Pair<Int, LocalDateTime>> {
        if (!s.morningSummary) return emptyList()
        val first = next(s, now)?.let { -1 to it }
        val others = more(s).mapIndexedNotNull { i, slot ->
            val at = runCatching { LocalTime.parse(slot.time) }.getOrNull() ?: return@mapIndexedNotNull null
            (0L..7L).map { now.toLocalDate().plusDays(it) }.firstOrNull { d -> slot.isDay(d) && d.atTime(at).isAfter(now) }?.let { i to it.atTime(at) }
        }
        return listOfNotNull(first) + others
    }

    /** The brief for [index] ([nextAny]'s numbering) as it would come [today]. */
    fun buildFor(
        s: Settings, index: Int, tasks: List<Task>, events: List<Event>, habits: List<Habit>,
        today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now(), force: Boolean = false,
    ): Brief? {
        if (index < 0) return build(s, tasks, events, habits, today, now, force)
        val slot = more(s).getOrNull(index) ?: return null  // removed since its alarm was set
        val at = runCatching { LocalTime.parse(slot.time) }.getOrDefault(now)
        return when (slot.cover) {
            Cover.TODAY -> build(s, tasks, events, habits, today, now, force, at = at, withWeek = false)
            Cover.TOMORROW -> build(s, tasks, events, habits, today, now, force, at = at, withWeek = false, day = today.plusDays(1))
            Cover.WEEK -> {
                val week = com.quadrant.core.assist.Brief.lines(com.quadrant.core.assist.Brief.Span.WEEK, today, now, tasks, events, habits, s.dayStart, s.dayEnd)
                Brief(greeting(if (force) now else at, s.userName.trim().substringBefore(' ')), "Your week ahead", emptyList(), 0, week)
            }
        }
    }

    /** The next brief after [now], or null when it's off. */
    fun next(s: Settings, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        if (!s.morningSummary) return null
        val at = runCatching { LocalTime.parse(s.morningSummaryTime) }.getOrDefault(LocalTime.of(7, 30))
        return (0L..7L).map { now.toLocalDate().plusDays(it) }.firstOrNull { d -> isDay(s, d) && d.atTime(at).isAfter(now) }?.atTime(at)
    }

    /** "Good morning", "Good afternoon" or "Good evening", by the brief's own time. */
    fun greeting(at: LocalTime, name: String): String {
        val part = when { at.hour < 12 -> "Good morning"; at.hour < 17 -> "Good afternoon"; else -> "Good evening" }
        return if (name.isBlank()) part else "$part, $name"
    }

    /**
     * The brief for [today], or null when there's nothing in it at all (no notification is better than
     * an empty one). [force] builds one anyway, for "Show me now" in Settings.
     */
    fun build(
        s: Settings, tasks: List<Task>, events: List<Event>, habits: List<Habit>,
        today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now(), force: Boolean = false,
        /** The brief's own time (its greeting and where free time starts); the first brief's by default. */
        at: LocalTime? = null,
        /** The week ahead may come with it (the first brief only). */
        withWeek: Boolean = true,
        /** The day it covers: [today], or tomorrow for an evening brief (7.18.1). */
        day: LocalDate = today,
    ): Brief? {
        val iso = day.toString()
        val ahead = day != today
        val open = tasks.filter { !it.done && !it.inTrash }
        val on = Dates.occurrencesBetween(events.filter { !it.inTrash && !it.isGenerated }, day, day).sortedBy { if (it.allDay) "" else it.time }
        val overdue = open.filter { it.dueDate.isNotBlank() && it.dueDate < iso }.sortedBy { it.dueDate }
        val due = open.filter { it.dueDate == iso }.sortedBy { it.dueTime.ifBlank { "99" } }
        val soon = day.plusDays(3).toString()
        val deadlines = open.filter { it.deadline.isNotBlank() && it.deadline >= iso && it.deadline <= soon && it.deadline != it.dueDate }.sortedBy { it.deadline }
        val habitsToday = habits.filter { !it.inTrash && it.isFor(day) && !it.doneOn(day) }

        val rows = buildList {
            on.forEach { e ->
                add(Line(Kind.EVENT, if (e.allDay) "All day" else Dates.timeShort(e.time), e.title.trim().trimEnd('.'), e.color.ifBlank { "event" }))
            }
            overdue.forEach { t -> add(Line(Kind.OVERDUE, if (ahead && t.dueDate == today.toString()) "From today" else "Overdue", t.text.trim().trimEnd('.'), t.quadrant)) }
            due.forEach { t -> add(Line(Kind.DUE, if (t.dueTime.isBlank()) "Due" else "Due ${Dates.timeShort(t.dueTime)}", t.text.trim().trimEnd('.'), t.quadrant)) }
            deadlines.forEach { t -> add(Line(Kind.DEADLINE, "Deadline ${dayWord(t.deadline, today)}", t.text.trim().trimEnd('.'), t.quadrant)) }
            habitsToday.forEach { h -> add(Line(Kind.HABIT, "Habit", h.title.trim(), "habit")) }
        }
        // The two things a person acts on (7.18.1): what to start with, and the room left to do it in.
        val listed = (overdue + due).map { it.id }.toSet()
        val start = open.filter { it.quadrant == Quadrant.DO.id && it.id !in listed }.sortedBy { it.dueDate.ifBlank { "9999" } }.firstOrNull()
        val briefAt = at ?: runCatching { LocalTime.parse(s.morningSummaryTime) }.getOrDefault(now)
        // Free time from now when shown now, from the brief's time when it comes, and from the start of a day ahead.
        val free = com.quadrant.core.assist.Brief.freeStretch(day, if (ahead) LocalTime.of(0, 0) else if (force) now else briefAt, on, open, s.dayStart, s.dayEnd)
        val points = listOfNotNull(
            start?.let { Line(Kind.START, "Start with", it.text.trim().trimEnd('.'), it.quadrant) },
            free?.let { Line(Kind.FREE, "Free", it.removePrefix("Free from "), "free") },
        )
        val all = points + rows
        val firstOfWeek = days(s.autoBriefDays).minByOrNull { it.value }
        val week = if (withWeek && !ahead && s.autoBriefWeek && today.dayOfWeek == firstOfWeek) {
            com.quadrant.core.assist.Brief.lines(com.quadrant.core.assist.Brief.Span.WEEK, today, now, tasks, events, habits, s.dayStart, s.dayEnd)
        } else emptyList()
        if (rows.isEmpty() && start == null && week.isEmpty() && !force) return null

        fun count(n: Int, one: String, many: String = one + "s") = if (n == 0) null else "$n ${if (n == 1) one else many}"
        val headline = listOfNotNull(
            count(on.size, "event"), count(due.size, "due", "due"), count(overdue.size, "overdue", "overdue"),
            count(deadlines.size, "deadline"), count(habitsToday.size, "habit"),
        ).joinToString(", ").ifBlank { if (ahead) "Nothing planned yet. A clear day." else "Nothing planned. A clear day." }
        // Shown now (Settings → Show me now), it greets for now: "Good morning" at 8 PM read wrong (7.7.7).
        val greetAt = if (force) now else briefAt
        return Brief(
            title = greeting(greetAt, s.userName.trim().substringBefore(' ')),
            headline = if (ahead) "Tomorrow: $headline" else headline,
            lines = all.take(MAX_LINES),
            more = (all.size - MAX_LINES).coerceAtLeast(0),
            week = week,
        )
    }

    private fun dayWord(iso: String, today: LocalDate): String = when (Dates.parseIso(iso)) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> Dates.parseIso(iso)?.dayOfWeek?.fullName() ?: iso
    }

    /** As plain lines, for a notification that can't draw rows (the desktop's) and for a note. */
    fun text(b: Brief): String = buildString {
        b.lines.forEach { append(it.label).append("  ").append(it.text).append('\n') }
        if (b.more > 0) append("and ${b.more} more\n")
        if (b.week.isNotEmpty()) { append("This week\n"); b.week.forEach { append(it).append('\n') } }
    }.trim()
}
