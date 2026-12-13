package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import com.quadrant.core.time.*

/**
 * How Quado talks.
 *
 * Two things separate it from a box that says "Task added". The first is that it says what it
 * did in its own register — short, plain, a little dry, never breathless, and never the same
 * three words every time. The second is that it looks around before it answers: what else is
 * on that day, what it now clashes with, whether that box is filling up. A line like
 * "that's your third thing on Thursday, and it runs into Contract law" is the difference
 * between a form and something paying attention.
 */
internal object Voice {

    // ---- the register ----
    //
    // Confirmations vary, but they never gush. Quado is the colleague who writes it down and
    // tells you what else is on that afternoon, not the one who says "Great choice!".

    private val FILED = listOf("Filed.", "Noted.", "That's in.", "Down it goes.", "Got it.", "On the board.")
    private val DONE = listOf("Ticked off.", "Done with.", "That's off your plate.", "Struck through.")
    private val GONE = listOf("Gone.", "Taken out.", "Off the board.", "Binned.")
    private val MOVED = listOf("Moved.", "Shifted.", "Pushed along.", "Rebooked.")
    /** Into another box: nothing was rebooked, it was sorted (7.6.10). */
    private val BOXED = listOf("Moved.", "Sorted.", "Done.")

    /** A different opener each time, chosen by the thing itself rather than at random. */
    private fun opener(bank: List<String>, seed: String): String = bank[abs(seed.hashCode()) % bank.size]

    // ---- what it noticed ----

    /**
     * The clause Quado adds after the plain fact: what else is on that day, what this now runs
     * into, how full that box is getting. Empty when there is genuinely nothing to say — an
     * assistant that comments on everything is noise.
     */
    fun context(
        suggestion: Suggestion,
        tasks: List<Task>,
        events: List<Event>,
        today: LocalDate,
    ): String {
        return when (suggestion) {
            is Suggestion.NewEvent -> aboutEvent(suggestion.event, events, tasks, today)
            is Suggestion.NewTask -> aboutTask(suggestion.task, tasks, events, today)
            is Suggestion.CompleteTask -> aboutFinishing(suggestion.task, tasks, today)
            else -> ""
        }
    }

    private fun aboutEvent(event: Event, events: List<Event>, tasks: List<Task>, today: LocalDate): String {
        val date = Dates.parseIso(event.date) ?: return ""
        val sameDay = events.filter { !it.isGenerated && it.id != event.id && it.date == event.date && !it.inTrash }
        // A clash is the most useful thing Quado can notice, so it comes first.
        val clash = if (!event.allDay) sameDay.firstOrNull { other ->
            !other.allDay && other.time < event.endTime && event.time < other.endTime
        } else null
        if (clash != null) {
            return "That runs into “${clash.title}” (${Dates.timeShort(clash.time)} to ${Dates.timeShort(clash.endTime)}). Want me to move one?"
        }
        val dueThatDay = tasks.count { !it.done && it.dueDate == event.date }
        return when {
            sameDay.isEmpty() && dueThatDay == 0 -> "Nothing else ${dayWord(date, today)}."
            sameDay.size == 1 && dueThatDay == 0 -> "“${sameDay.first().title}” is the only other thing ${dayWord(date, today)}."
            sameDay.isNotEmpty() && dueThatDay > 0 ->
                "That makes ${sameDay.size + 1} ${dayWord(date, today)}, with $dueThatDay due."
            sameDay.isNotEmpty() -> "That makes ${sameDay.size + 1} ${dayWord(date, today)}."
            else -> "$dueThatDay ${if (dueThatDay == 1) "thing is" else "things are"} due ${dayWord(date, today)} as well."
        }
    }

    private fun aboutTask(task: Task, tasks: List<Task>, events: List<Event>, today: LocalDate): String {
        val open = tasks.filter { !it.done && it.id != task.id }
        if (task.dueDate.isBlank()) {
            val box = Quadrant.fromId(task.quadrant)
            val inBox = open.count { it.quadrant == task.quadrant }
            if (task.quadrant == com.quadrant.core.data.TODO_LIST) return if (inBox == 0) "It waits in To sort above the boxes until you place it." else ""
            return when {
                box == Quadrant.DO && inBox >= 5 -> "Do first is up to ${inBox + 1}. Some of that might really be Schedule."
                inBox == 0 -> "First one in ${box.title}."
                else -> ""
            }
        }
        val date = Dates.parseIso(task.dueDate) ?: return ""
        val dueThatDay = open.count { it.dueDate == task.dueDate }
        val eventsThatDay = events.count { !it.isGenerated && !it.inTrash && it.date == task.dueDate }
        val overdue = open.count { it.dueDate.isNotBlank() && it.dueDate < today.toString() }
        return when {
            date.isBefore(today) -> "That date has already gone. Want it today instead?"
            dueThatDay >= 3 -> "${dueThatDay + 1} things due ${dayWord(date, today)} now. That's a full day."
            dueThatDay > 0 && eventsThatDay > 0 -> "${dueThatDay + 1} due ${dayWord(date, today)}, around $eventsThatDay on the calendar."
            dueThatDay > 0 -> "${dueThatDay + 1} due ${dayWord(date, today)}."
            eventsThatDay > 0 -> "You've $eventsThatDay on the calendar ${dayWord(date, today)} too."
            overdue >= 3 -> "Worth knowing: $overdue things are already past their date."
            else -> ""
        }
    }

    private fun aboutFinishing(task: Task, tasks: List<Task>, today: LocalDate): String {
        val leftToday = tasks.count { !it.done && it.id != task.id && it.dueDate == today.toString() }
        val leftInBox = tasks.count { !it.done && it.id != task.id && it.quadrant == task.quadrant }
        return when {
            leftToday == 0 && leftInBox == 0 -> "That clears ${com.quadrant.core.data.boxName(task.quadrant)}."
            leftToday == 0 -> "Nothing else due today."
            leftToday == 1 -> "One more due today."
            else -> "$leftToday still due today."
        }
    }

    /** "today", "tomorrow", "on Thursday" — the way a person would say the day. */
    private fun dayWord(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> if (date.isBefore(today.plusDays(7))) "on ${Dates.weekdayFull(date)}" else "on ${Dates.monthDay(date)}"
    }

    // ---- the openers ----

    fun filed(seed: String): String = opener(FILED, seed)
    fun finished(seed: String): String = opener(DONE, seed)
    fun removed(seed: String): String = opener(GONE, seed)
    fun moved(seed: String): String = opener(MOVED, seed)
    fun boxed(seed: String): String = opener(BOXED, seed)
}
