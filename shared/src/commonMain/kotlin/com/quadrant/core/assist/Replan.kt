package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * When the day changes under a plan (7.2.0, from the planners that re-plan as meetings move):
 * a task given a time today that an event now overlaps is a clash. Quado says so at the top of
 * its page with Re plan and Leave it; Re plan finds each clashing task the next free time today
 * the way Plan my day would ([DayPlan]), with an Undo. Part of Ultra, with Plan my day.
 */
object Replan {

    data class Clash(val task: Task, val event: Event)

    private val WANTS = Regex("""(?i)^\s*(?:(?:can|could|would) you\s+)?(?:please\s+)?(?:re ?plan|re ?shuffle|re ?schedule|fix|rework|redo|re ?do)\s+(?:my |the )?(?:day|today|plan)(?:\s+(?:for me|please|again))*\s*[?.!]*\s*$|^\s*my (?:day|plan|schedule) (?:changed|has changed|moved)\b""")

    fun wants(text: String): Boolean = WANTS.containsMatchIn(text.trim())

    /** Tasks with a time later today that an event now overlaps. Done, trashed and past ones are left alone. */
    fun clashes(today: LocalDate, now: LocalTime, tasks: List<Task>, events: List<Event>): List<Clash> {
        val iso = today.toString()
        val todays = Dates.occurrencesBetween(events.filter { !it.isGenerated && !it.inTrash }, today, today).filter { !it.allDay }
        return tasks.filter { !it.done && !it.inTrash && it.dueDate == iso && it.dueTime.isNotBlank() }.mapNotNull { t ->
            val s = parse(t.dueTime) ?: return@mapNotNull null
            if (s.isBefore(now)) return@mapNotNull null
            val e = s.plusMinutes(maxOf(t.durationMin, 15).toLong())
            todays.firstOrNull { ev ->
                ev.id != t.linkedEventId && ev.linkedTaskId != t.id && parse(ev.time)?.let { a -> a.isBefore(e) && a.plusMinutes(maxOf(ev.durationMin, 15).toLong()).isAfter(s) } == true
            }?.let { Clash(t, it) }
        }
    }

    /** What makes this set of clashes this set, so "Leave it" quiets just these. */
    fun key(cs: List<Clash>): String = cs.joinToString("|") { "${it.task.id}@${it.task.dueTime}~${it.event.id}@${it.event.time}" }

    /** The line on the card. */
    fun line(cs: List<Clash>): String {
        val c = cs.first()
        val one = "${c.event.title} at ${Dates.time12(c.event.time)} now overlaps “${c.task.text}”"
        return if (cs.size == 1) "Your day changed. $one." else "Your day changed. $one, and ${cs.size - 1} more clash${if (cs.size == 2) "" else "es"}."
    }

    /** New times for the clashing tasks, around everything else on today. */
    fun fix(today: LocalDate, now: LocalDateTime, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String): Pair<List<Suggestion.BlockTask>, List<Task>> {
        val cs = clashes(today, now.toLocalTime(), tasks, events)
        if (cs.isEmpty()) return emptyList<Suggestion.BlockTask>() to emptyList()
        val moving = cs.map { it.task.id }.toSet()
        // Only the clashing tasks are placed; every other timed task today stays as it is and counts as busy.
        val pool = tasks.filter { it.id in moving || (it.dueDate == today.toString() && it.dueTime.isNotBlank()) }
            .map { if (it.id in moving) it.copy(dueTime = "", linkedEventId = "") else it }
        val ownEvents = cs.mapNotNull { c -> c.task.linkedEventId.takeIf { it.isNotBlank() } }.toSet()
        val p = DayPlan.plan(today, now, pool, events.filter { it.id !in ownEvents && it.linkedTaskId !in moving }, dayStart, dayEnd)
        val byId = cs.associate { it.task.id to it.task }
        val blocks = p.blocks.filter { it.task.id in moving }.map { b ->
            Suggestion.BlockTask(byId.getValue(b.task.id), today, b.start, b.minutes, "Re planned")
        }
        val left = cs.map { it.task }.filter { t -> blocks.none { it.task.id == t.id } }
        return blocks to left
    }

    /** What Quado says once it has re planned. */
    fun reply(blocks: List<Suggestion.BlockTask>, left: List<Task>): String = when {
        blocks.isEmpty() && left.isEmpty() -> "Nothing clashes today. Your plan still fits."
        blocks.isEmpty() -> "There's no free time left today for ${left.joinToString(" or ") { "“${it.text}”" }}. Try tomorrow, or move something."
        else -> buildString {
            append("Moved ${if (blocks.size == 1) "it" else "them"} to the next free time. Each one has an Undo.\n")
            blocks.forEach { append("- ").append(Dates.time12(it.time.toString().take(5))).append(" · ").append(it.task.text).append('\n') }
            if (left.isNotEmpty()) append("No room today for ").append(left.joinToString(" or ") { "“${it.text}”" }).append('.')
        }.trim()
    }

    private fun parse(hhmm: String): LocalTime? = runCatching { LocalTime.parse(hhmm.trim()) }.getOrNull()
}
