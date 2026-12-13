package com.quadrant.core.assist

import com.quadrant.core.time.pad2
import com.quadrant.core.data.Event
import com.quadrant.core.data.Habit
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * The day in one look (7.2.0, from the morning briefs calendar apps now give): what's on, what's
 * first, what's late, deadlines coming, habits still to tick and the longest free stretch. Quado
 * gives it when asked ("brief me", "how does my day look") and its screen shows the short form at
 * the top until something is asked. Read from what's in the app; nothing leaves the device.
 */
object Brief {

    private val WANTS = Regex(
        """(?i)^\s*(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:(?:can|could|would) you\s+)?(?:please\s+)?""" +
            """(?:(?:give|show|get) me\s+)?(?:(?:my|a|the|today'?s?)\s+)?(?:(?:daily|morning|day'?s?|quick)\s+)?""" +
            """(?:brief(?:ing)?(?: me)?|run ?down|overview of (?:my|the) day|start my day|how (?:does|is) my day (?:look(?:ing)?|shaping up)|what does my day look like|what'?s my day (?:like|looking like))""" +
            """(?:\s+(?:for )?today)?(?:\s+please)?\s*[?.!]*\s*$""",
    )

    fun wants(text: String): Boolean = WANTS.containsMatchIn(text.trim()) || SPAN_WANTS.containsMatchIn(text.trim())

    /** How far a brief looks (7.7.3, the user: "be briefed for a today, a week, or a month"). */
    enum class Span(val label: String, val ask: String) {
        TODAY("Today", "Brief me"), WEEK("Week", "Brief me on my week"), MONTH("Month", "Brief me on my month");
        companion object { fun fromKey(key: String?): Span = entries.firstOrNull { it.name.equals(key, true) } ?: TODAY }
    }

    private val SPAN_WANTS = Regex(
        """(?i)^\s*(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:(?:can|could|would) you\s+)?(?:please\s+)?(?:(?:give|show|get) me\s+)?(?:a\s+|my\s+|the\s+)?""" +
            """(?:(?:weekly|monthly)\s+brief(?:ing)?|brief(?:ing)?(?: me)?\s+(?:on|for|about)\s+(?:my|the|this|next)?\s*(?:week|month)|(?:week|month)(?:ly)?\s+(?:brief(?:ing)?|overview|at a glance|ahead)|""" +
            """how (?:does|is) my (?:week|month) (?:look(?:ing)?|shaping up)|what does my (?:week|month) look like|what'?s my (?:week|month) (?:like|looking like)|overview of (?:my|the) (?:week|month))""" +
            """(?:\s+please)?\s*[?.!]*\s*$""",
    )

    /** Which span a request for a brief means. */
    fun span(text: String): Span = when {
        Regex("""(?i)\bmonth""").containsMatchIn(text) -> Span.MONTH
        Regex("""(?i)\bweek""").containsMatchIn(text) -> Span.WEEK
        else -> Span.TODAY
    }

    /** The short form for the card, for [span]: Today is the day as before, Week the next 7 days, Month the next 30. */
    fun lines(span: Span, today: LocalDate, now: LocalTime, tasks: List<Task>, events: List<Event>, habits: List<Habit>, dayStart: String, dayEnd: String, easy: Boolean = false, goalAware: Boolean = false): List<String> =
        if (span == Span.TODAY) lines(today, now, tasks, events, habits, dayStart, dayEnd, easy, goalAware) else ahead(span, today, tasks, events).first

    /** Quado's answer for [span]. */
    fun reply(span: Span, today: LocalDate, now: LocalTime, tasks: List<Task>, events: List<Event>, habits: List<Habit>, name: String, dayStart: String, dayEnd: String, easy: Boolean = false, goalAware: Boolean = false): String =
        if (span == Span.TODAY) reply(today, now, tasks, events, habits, name, dayStart, dayEnd, easy, goalAware) else ahead(span, today, tasks, events).second

    /**
     * The week or month ahead: how busy it is and where, what falls due, the deadlines, and the
     * room left (the lightest day, the first free weekend). The card's lines and Quado's answer.
     */
    private fun ahead(span: Span, today: LocalDate, tasks: List<Task>, events: List<Event>): Pair<List<String>, String> {
        val length = if (span == Span.WEEK) 7L else 30L
        val last = today.plusDays(length - 1)
        val days = (0 until length).map { today.plusDays(it) }
        val open = tasks.filter { !it.done && !it.inTrash }
        val byDay = days.associateWith { d -> Dates.eventsOn(events, d).filter { !it.inTrash }.sortedBy { if (it.allDay) "" else it.time } }
        val total = byDay.values.sumOf { it.size }
        val iso = today.toString(); val lastIso = last.toString()
        val due = open.filter { it.dueDate.isNotBlank() && it.dueDate >= iso && it.dueDate <= lastIso }.sortedBy { it.dueDate }
        val overdue = open.count { it.dueDate.isNotBlank() && it.dueDate < iso }
        val deadlines = open.filter { it.deadline.isNotBlank() && it.deadline >= iso && it.deadline <= lastIso }.sortedBy { it.deadline }
        val busiest = byDay.entries.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 2 }
        val lightest = byDay.entries.filter { it.key.dayOfWeek.value <= 5 }.minByOrNull { it.value.size }
        val freeWeekend = days.filter { it.dayOfWeek == kotlinx.datetime.DayOfWeek.SATURDAY }.firstOrNull { sat ->
            (byDay[sat]?.isEmpty() ?: true) && (byDay[sat.plusDays(1)]?.isEmpty() ?: Dates.eventsOn(events, sat.plusDays(1)).isEmpty())
        }
        fun day(d: LocalDate) = if (span == Span.WEEK) d.dayOfWeek.fullName() else dayWord(d.toString(), today)
        val word = if (span == Span.WEEK) "this week" else "in the next 30 days"
        // The main points by name (7.18.1, the user: "make the info in the brief actually useful"): counts alone
        // ("6 on the calendar this week") said nothing a person could act on.
        fun more(n: Int) = if (n > 0) " and $n more" else ""
        val lines = buildList {
            if (total == 0) add("Nothing on the calendar $word")
            else busiest?.let { (d, evs) ->
                add("Busiest ${day(d)}: " + evs.take(2).joinToString(", ") { e -> e.title.trim() + if (e.allDay) "" else " " + Dates.timeShort(e.time) } + more(evs.size - 2))
            } ?: add("$total on the calendar $word")
            if (due.isNotEmpty()) add("Due: " + due.take(3).joinToString(", ") { t -> t.text.trim() + " " + shortDay(t.dueDate, today) } + more(due.size - 3))
            if (overdue > 0) add("Still open: " + open.filter { it.dueDate.isNotBlank() && it.dueDate < iso }.sortedBy { it.dueDate }.take(2).joinToString(", ") { it.text.trim() } + more(overdue - 2))
            deadlines.firstOrNull()?.let { d -> add("Deadline: ${d.text}, ${dayWord(d.deadline, today)}" + more(deadlines.size - 1)) }
            if (span == Span.WEEK) lightest?.takeIf { total > 0 }?.let { add("Most room: ${day(it.key)}") }
            else freeWeekend?.let { add("First free weekend: ${Dates.prettyIso(it.toString())}") }
        }
        val reply = buildString {
            append(if (span == Span.WEEK) "Here's your week." else "Here's the month ahead.")
            if (total > 0) {
                append("\n## On the calendar\n")
                if (span == Span.WEEK) days.forEach { d ->
                    val evs = byDay[d].orEmpty()
                    if (evs.isNotEmpty()) append("- ${day(d)}: ").append(evs.take(4).joinToString(", ") { e -> e.title + if (e.allDay) "" else " at " + Dates.time12(e.time) }).append(if (evs.size > 4) " and ${evs.size - 4} more" else "").append('\n')
                } else days.chunked(7).forEach { wk ->
                    val n = wk.sumOf { byDay[it].orEmpty().size }
                    if (n > 0) append("- ${Dates.prettyIso(wk.first().toString())} to ${Dates.prettyIso(wk.last().toString())}: $n").append(byDay.filterKeys { it in wk }.values.flatten().take(3).joinToString(", ", " (", ")") { it.title }).append('\n')
                }
            }
            if (due.isNotEmpty()) {
                append("\n## Due\n")
                due.take(8).forEach { append("- ").append(it.text).append(", ").append(dayWord(it.dueDate, today)).append('\n') }
                if (due.size > 8) append("- and ${due.size - 8} more\n")
            }
            if (deadlines.isNotEmpty()) {
                append("\n## Deadlines\n")
                deadlines.take(6).forEach { append("- ").append(it.text).append(", by ").append(dayWord(it.deadline, today)).append('\n') }
            }
            // The closing notes under their own heading (7.21.1): bare, they read as the last deadline.
            val also = listOfNotNull(
                if (overdue > 0) "${if (overdue == 1) "One thing from before today is" else "$overdue things from before today are"} still open. Ask \u201cwhat's overdue\u201d to see them." else null,
                if (span == Span.WEEK) lightest?.takeIf { total > 0 }?.let { "${day(it.key)} is your lightest weekday." }
                else freeWeekend?.let { "Your first free weekend is ${Dates.prettyIso(it.toString())}." },
            )
            if (also.isNotEmpty() && (total > 0 || due.isNotEmpty() || deadlines.isNotEmpty())) append("\n## Also\n").append(also.joinToString("\n") { "- $it" })
            else also.forEach { append("\n").append(it) }
            if (total == 0 && due.isEmpty() && deadlines.isEmpty()) append(" Nothing is booked and nothing falls due. Plenty of room.")
        }.trim()
        return lines to reply
    }

    /** The short form for a card: one line each, nothing when there's nothing to say. */
    fun lines(today: LocalDate, now: LocalTime, tasks: List<Task>, events: List<Event>, habits: List<Habit>, dayStart: String, dayEnd: String, easy: Boolean = false, goalAware: Boolean = false): List<String> {
        // An easy day (7.21.0): three things, nothing counted.
        if (easy) return listOf("Easy day: just these") + com.quadrant.core.data.Gentle.baseline(tasks, events, habits, today).ifEmpty { listOf("Nothing needs you today") }
        val iso = today.toString()
        val open = tasks.filter { !it.done && !it.inTrash }
        val todays = Dates.eventsOn(events, today).filter { !it.inTrash }.sortedBy { if (it.allDay) "" else it.time }
        val next = todays.firstOrNull { it.allDay || it.time >= "${now.hour.pad2()}:${now.minute.pad2()}" }
        val overdue = open.count { it.dueDate.isNotBlank() && it.dueDate < iso }
        val dueToday = open.count { it.dueDate == iso }
        val first = open.filter { it.quadrant == Quadrant.DO.id }.size
        val deadlines = open.filter { it.deadline.isNotBlank() && it.deadline >= iso && it.deadline <= today.plusDays(7).toString() }.sortedBy { it.deadline }
        val habitsLeft = habits.count { it.isFor(today) && !it.doneOn(today) }
        return buildList {
            if (todays.isEmpty()) add("Nothing on the calendar today")
            else add("${todays.size} on the calendar" + (next?.let { " · next: ${it.title}${if (it.allDay) "" else " at " + Dates.time12(it.time)}" } ?: ""))
            if (dueToday + overdue > 0) add(listOfNotNull(dueToday.takeIf { it > 0 }?.let { "$it due today" }, overdue.takeIf { it > 0 }?.let { "$it from before" }).joinToString(" · "))
            if (first > 0) add(if (first == 1) "1 in Do first" else "$first in Do first")
            deadlines.firstOrNull()?.let { d -> add("Due by ${dayWord(d.deadline, today)}: ${d.text}" + if (deadlines.size > 1) " and ${deadlines.size - 1} more" else "") }
            if (habitsLeft > 0) add(if (habitsLeft == 1) "1 habit to tick" else "$habitsLeft habits to tick")
            freeStretch(today, now, todays, open, dayStart, dayEnd)?.let { add(it) }
            // Goals in the planning (7.21.0, Ultra): one line when a goal is drifting.
            if (goalAware) com.quadrant.core.data.Goals.driftLine(com.quadrant.core.data.Goals.live, tasks, today)?.let { add(it) }
        }
    }

    /** Quado's answer when asked: a lead line, then the day under headings. */
    fun reply(today: LocalDate, now: LocalTime, tasks: List<Task>, events: List<Event>, habits: List<Habit>, name: String, dayStart: String, dayEnd: String, easy: Boolean = false, goalAware: Boolean = false): String {
        if (easy) {
            val three = com.quadrant.core.data.Gentle.baseline(tasks, events, habits, today)
            return buildString {
                append("It's an easy day").append(if (name.isNotBlank()) ", ${name.trim().substringBefore(' ')}." else ".")
                if (three.isEmpty()) append(" Nothing needs you today.")
                else { append(" Just these:\n## Today\n"); three.forEach { append("- ").append(it).append('\n') } }
                append("\nHabit streaks are paused today, so nothing breaks. Say \u201cback to normal\u201d for the whole day.")
            }.trim()
        }
        val iso = today.toString()
        val open = tasks.filter { !it.done && !it.inTrash }
        val todays = Dates.eventsOn(events, today).filter { !it.inTrash }.sortedBy { if (it.allDay) "" else it.time }
        val greet = when (now.hour) { in 4..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
        return buildString {
            append(greet).append(if (name.isNotBlank()) ", ${name.trim().substringBefore(' ')}." else ".").append(" Here's today.")
            if (todays.isNotEmpty()) {
                append("\n## On the calendar\n")
                todays.take(8).forEach { e -> append("- ").append(if (e.allDay) "All day" else Dates.time12(e.time)).append(" · ").append(e.title).append('\n') }
            }
            val first = open.filter { it.quadrant == Quadrant.DO.id }.sortedBy { it.dueDate.ifBlank { "9999" } }
            if (first.isNotEmpty()) {
                append("\n## Do first\n")
                first.take(4).forEach { append("- ").append(it.text).append('\n') }
            }
            val late = open.filter { it.dueDate.isNotBlank() && it.dueDate < iso && it.quadrant != Quadrant.DO.id }
            val due = open.filter { it.dueDate == iso && it.quadrant != Quadrant.DO.id }
            // Late things under their own heading, the way the Auto Brief notification shows them (7.7.7).
            if (late.isNotEmpty()) {
                append("\n## Still open\n")
                late.take(4).forEach { append("- ").append(it.text).append(" (from ${dayWord(it.dueDate, today)})\n") }
            }
            if (due.isNotEmpty()) {
                append("\n## Due today\n")
                due.take(4).forEach { append("- ").append(it.text).append(if (it.dueTime.isNotBlank()) " at ${Dates.time12(it.dueTime)}" else "").append('\n') }
            }
            val deadlines = open.filter { it.deadline.isNotBlank() && it.deadline >= iso && it.deadline <= today.plusDays(7).toString() }.sortedBy { it.deadline }
            if (deadlines.isNotEmpty()) {
                append("\n## Deadlines this week\n")
                deadlines.take(4).forEach { append("- ").append(it.text).append(", by ").append(dayWord(it.deadline, today)).append('\n') }
            }
            val habitsLeft = habits.filter { it.isFor(today) && !it.doneOn(today) }
            if (habitsLeft.isNotEmpty()) {
                append("\n## Habits\n")
                habitsLeft.take(4).forEach { append("- ").append(it.title).append('\n') }
            }
            if (todays.isEmpty() && first.isEmpty() && due.isEmpty() && late.isEmpty() && deadlines.isEmpty() && habitsLeft.isEmpty()) append(" Nothing is due and nothing is booked. A clear day.")
            // Its own heading: bare, it read as the last point under Overdue or Habits (7.18.3).
            freeStretch(today, now, todays, open, dayStart, dayEnd)?.let { append("\n## Free time\n- ").append(it).append('\n') }
            if (goalAware) com.quadrant.core.data.Goals.driftLine(com.quadrant.core.data.Goals.live, tasks, today)?.let { append("\n## Goals\n- ").append(it).append(". A task for it this week keeps it moving.\n") }
        }.trim()
    }

    /** "Free from 2:00 to 5:00 PM": the longest gap left today between events and timed tasks. */
    fun freeStretch(today: LocalDate, now: LocalTime, todays: List<Event>, open: List<Task>, dayStart: String, dayEnd: String): String? {
        // From the next quarter hour: "free from 7:49" reads oddly.
        val quarter = now.withSecond(0).withNano(0).let { t -> val m = (t.minute + 14) / 15 * 15; if (m == 60) (if (t.hour == 23) LocalTime.of(23, 59) else LocalTime.of(t.hour + 1, 0)) else t.withMinute(m) }
        val start = maxOf(runCatching { LocalTime.parse(dayStart) }.getOrDefault(LocalTime.of(8, 0)), quarter)
        val end = runCatching { LocalTime.parse(dayEnd) }.getOrDefault(LocalTime.of(21, 0))
        if (!start.isBefore(end)) return null
        val busy = (todays.filter { !it.allDay }.mapNotNull { e -> runCatching { LocalTime.parse(e.time) }.getOrNull()?.let { it to it.plusMinutes(e.durationMin.toLong()) } } +
            open.filter { it.dueDate == today.toString() && it.dueTime.isNotBlank() }.mapNotNull { t -> runCatching { LocalTime.parse(t.dueTime) }.getOrNull()?.let { it to it.plusMinutes(maxOf(t.durationMin, 15).toLong()) } })
            .sortedBy { it.first }
        var cursor = start
        var best: Pair<LocalTime, LocalTime>? = null
        fun consider(a: LocalTime, b: LocalTime) { if (b.isAfter(a) && (best == null || minutesBetween(a, b) > minutesBetween(best!!.first, best!!.second))) best = a to b }
        busy.forEach { (a, b) -> if (a.isAfter(cursor)) consider(cursor, minOf(a, end)); if (b.isAfter(cursor)) cursor = b }
        if (cursor.isBefore(end)) consider(cursor, end)
        val b = best ?: return null
        if (minutesBetween(b.first, b.second) < 45) return null
        return "Free from ${Dates.time12(b.first.toString().take(5))} to ${Dates.time12(b.second.toString().take(5))}"
    }

    /** "today", "tomorrow" or "Wed": short enough to sit beside a name in a notification row. */
    private fun shortDay(iso: String, today: LocalDate): String = when (val d = Dates.parseIso(iso)) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        null -> iso
        // A weekday alone only names this week; further out (the month brief) it needs the date.
        today.minusDays(1) -> "yesterday"
        else -> if (d > today && d <= today.plusDays(6)) Dates.weekdayShort(d) else Dates.prettyIso(iso)
    }

    private fun dayWord(iso: String, today: LocalDate): String = when (Dates.parseIso(iso)) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        today.minusDays(1) -> "yesterday"
        else -> Dates.parseIso(iso)?.let { d -> if (d.isAfter(today) && d.isBefore(today.plusDays(7))) d.dayOfWeek.fullName() else Dates.prettyIso(iso) } ?: iso
    }
}
