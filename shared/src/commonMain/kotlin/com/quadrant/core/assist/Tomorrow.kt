package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.TODO_LIST
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Plan tomorrow (7.2.0, from the evening shutdown rituals planners now have): at the time the
 * person picks (Settings → Reminders; off until set), a nudge opens a short sheet. What's left
 * from today is sorted (Tomorrow, Later, Done, Drop), tomorrow's calendar is shown, and up to
 * three tasks are picked as tomorrow's top three: due tomorrow, in Do first.
 */
object Tomorrow {

    /** What's still open from today and before: the leftovers to sort. */
    fun leftovers(today: LocalDate, tasks: List<Task>): List<Task> {
        val iso = today.toString()
        return tasks.filter { !it.done && !it.inTrash && it.dueDate.isNotBlank() && it.dueDate <= iso }
            .sortedWith(compareBy({ it.dueDate }, { it.dueTime.ifBlank { "99" } }))
    }

    /** Tomorrow's calendar, in order. */
    fun events(today: LocalDate, events: List<Event>): List<Event> =
        Dates.occurrencesBetween(events.filter { !it.isGenerated && !it.inTrash }, today.plusDays(1), today.plusDays(1))
            .sortedBy { if (it.allDay) "" else it.time }

    /** What could be tomorrow's top three, likeliest first: Do first, due soon, then the rest. */
    fun choices(today: LocalDate, tasks: List<Task>): List<Task> {
        val tmr = today.plusDays(1).toString()
        fun rank(t: Task): Int = when {
            t.dueDate == tmr -> 0
            t.dueDate.isNotBlank() && t.dueDate <= today.toString() -> 1
            t.quadrant == Quadrant.DO.id -> 2
            t.deadline.isNotBlank() && t.deadline <= today.plusDays(3).toString() -> 3
            t.dueDate.isNotBlank() && t.dueDate <= today.plusDays(3).toString() -> 4
            t.quadrant == Quadrant.SCHEDULE.id -> 5
            t.quadrant == TODO_LIST -> 6
            else -> 7
        }
        return tasks.filter { !it.done && !it.inTrash && it.quadrant != Quadrant.ELIMINATE.id && (it.dueDate.isBlank() || it.dueDate <= today.plusDays(7).toString()) }
            .sortedWith(compareBy<Task>({ rank(it) }, { it.dueDate.ifBlank { "9999" } }, { -it.updatedAt }))
            .take(20)
    }

    /** What sorting a leftover does to it. */
    enum class Sort(val label: String) { TOMORROW("Tomorrow"), LATER("Later"), DONE("Done"), DROP("Drop") }

    /** A leftover as sorted: tomorrow keeps its time; later loses its day and goes to Schedule. */
    fun sorted(t: Task, how: Sort, today: LocalDate, now: Long = nowMillis()): Task? = when (how) {
        Sort.TOMORROW -> t.copy(dueDate = today.plusDays(1).toString(), updatedAt = now)
        Sort.LATER -> t.copy(dueDate = "", dueTime = "", quadrant = if (t.quadrant == Quadrant.DO.id) Quadrant.SCHEDULE.id else t.quadrant, updatedAt = now)
        Sort.DONE -> t.copy(done = true, completedAt = now, updatedAt = now)
        Sort.DROP -> null
    }

    /** A top three pick: due tomorrow, in Do first, keeping a time it already had tomorrow. */
    fun picked(t: Task, today: LocalDate, now: Long = nowMillis()): Task {
        val tmr = today.plusDays(1).toString()
        return t.copy(dueDate = tmr, dueTime = if (t.dueDate == tmr) t.dueTime else "", quadrant = if (t.quadrant == TODO_LIST) t.quadrant else Quadrant.DO.id, updatedAt = now)
    }

    /** The nudge's words. */
    fun nudge(today: LocalDate, tasks: List<Task>, events: List<Event>): String {
        val left = leftovers(today, tasks).size
        val ev = events(today, events).size
        return listOfNotNull(
            if (left > 0) "$left left from today" else "Nothing left over today",
            if (ev > 0) "$ev on tomorrow's calendar" else null,
        ).joinToString(" · ") + ". Pick tomorrow's top three."
    }

    /** "plan tomorrow", "shut down for the day", "wrap up my day". */
    private val WANTS = Regex("""(?i)^\s*(?:(?:can|could) you\s+)?(?:let'?s\s+|help me\s+)?(?:wrap up|close out|shut down|end)\s+(?:my |the |for the )?(?:day|today)\s*[?.!]*\s*$|^\s*(?:evening (?:review|ritual|shutdown)|shutdown ritual|end of day review|plan (?:for )?tomorrow'?s? top (?:three|3))\s*[?.!]*\s*$""")

    fun wants(text: String): Boolean = WANTS.containsMatchIn(text.trim())
}
