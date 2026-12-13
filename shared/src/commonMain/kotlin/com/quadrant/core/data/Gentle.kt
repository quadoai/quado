package com.quadrant.core.data

import com.quadrant.core.time.*
import kotlinx.datetime.LocalDate

/**
 * Kind accounting (7.21.0, research: Projects/reports/Quado unmet feature demand.md). Planners that count
 * what you didn't do make people mute them and leave: in 5,379 r/ADHD posts more than half described guilt
 * from their tools. So Quado never shows a red overdue count; a task from before today is "still open"
 * and the matrix asks once a day whether to carry it over. An easy day keeps today to three things and
 * pauses habit streaks instead of breaking them. Focus counts coming back, not time lost. Every plan.
 */
object Gentle {
    /**
     * Easy days the habit streak reads by default. Each app keeps it in step with [Settings.restDays]
     * when settings change (MainActivity, the desktop's App), so every streak on screen agrees.
     */
    @kotlin.concurrent.Volatile var restDays: Set<String> = emptySet()

    fun restSet(s: Settings?): Set<String> = s?.restDays.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun isEasy(s: Settings?, today: LocalDate = LocalDate.now()): Boolean = today.toString() in restSet(s)

    /** [Settings.restDays] with [day] added or taken away, keeping the last 60 days. */
    fun withEasy(s: Settings, day: LocalDate, on: Boolean): String {
        val keep = restSet(s).filter { Dates.parseIso(it)?.let { d -> !d.isBefore(day.minusDays(60)) } == true }.toMutableSet()
        if (on) keep += day.toString() else keep -= day.toString()
        return keep.sorted().joinToString(",")
    }

    /** Open tasks dated before [today]: what the carry over card offers to bring forward. */
    fun carried(tasks: List<Task>, today: LocalDate): List<Task> =
        tasks.filter { !it.done && !it.inTrash && it.dueDate.isNotBlank() && (Dates.parseIso(it.dueDate)?.isBefore(today) == true) }
            .sortedBy { it.dueDate }

    /** Whether the carry over card shows today: something to carry, and not answered today yet. */
    fun asksToday(s: Settings?, tasks: List<Task>, today: LocalDate): Boolean = s?.carryAskedOn != today.toString() && carried(tasks, today).isNotEmpty()

    /** How a task from before today is labelled: "Since Tue", "Since Nov 30". Never "Overdue". */
    fun since(dueIso: String, today: LocalDate): String {
        val d = Dates.parseIso(dueIso) ?: return "Still open"
        return if (!d.isBefore(today.minusDays(6))) "Since ${d.dayOfWeek.shortName()}" else "Since ${Dates.prettyIso(dueIso)}"
    }

    /**
     * An easy day's plan: three things at most. What is booked happens anyway, so timed events come first
     * (two at most), then the most pressing task, then one habit, so a streak can still grow.
     */
    fun baseline(tasks: List<Task>, events: List<Event>, habits: List<Habit>, today: LocalDate): List<String> {
        val iso = today.toString()
        val booked = Dates.eventsOn(events, today).filter { !it.inTrash && !it.allDay }.sortedBy { it.time }.take(2)
            .map { "${Dates.time12(it.time)} · ${it.title}" }
        val task = tasks.filter { !it.done && !it.inTrash && it.quadrant != TODO_LIST }
            .sortedWith(compareBy({ it.quadrant != Quadrant.DO.id }, { it.dueDate.ifBlank { "9999" } }, { it.dueDate > iso }))
            .firstOrNull()?.text?.trim()
        val habit = habits.firstOrNull { !it.inTrash && it.isFor(today) && !it.doneOn(today) }?.title
        return (booked + listOfNotNull(task, habit)).take(3)
    }

    /** Today's focus count after one more session ([Settings.focusDay] is "yyyy-MM-dd|n"). */
    fun focusDayAfter(focusDay: String, today: LocalDate): String {
        val (day, n) = focusDay.split('|').let { it.getOrNull(0).orEmpty() to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        return "$today|${if (day == today.toString()) n + 1 else 1}"
    }

    /** What the focus sheet says when a session starts: coming back counts, so a second start is praised. */
    fun comeback(focusDay: String, today: LocalDate): String? {
        val (day, n) = focusDay.split('|').let { it.getOrNull(0).orEmpty() to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        if (day != today.toString() || n < 1) return null
        return when (n) { 1 -> "Back for a second go today. Coming back is the skill."; else -> "Focus number ${n + 1} today. You keep coming back." }
    }
}
