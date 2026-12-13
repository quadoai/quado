package com.quadrant.core.assist

import com.quadrant.core.time.Dates
import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * What the app says to the person at the top of the matrix and in Quado. Picks from pools
 * by what is actually going on (overdue work, a clear board, a streak, the day of the
 * week, the hour), and stays the same for an hour so it doesn't flicker between visits.
 */
object Greetings {

    data class Lines(val headline: String, val prompt: String)

    fun forNow(
        name: String,
        tasks: List<Task>,
        events: List<Event>,
        streak: Int,
        now: LocalTime = LocalTime.now(),
        today: LocalDate = LocalDate.now(),
    ): Lines {
        val who = name.trim().takeIf { it.isNotBlank() }
        val open = tasks.filter { !it.done }
        val overdue = open.count { it.dueDate.isNotBlank() && it.dueDate < today.toString() }
        val dueToday = open.count { it.dueDate == today.toString() }
        val eventsToday = Dates.eventsOn(events, today).size
        val h = now.hour
        val seed = today.toEpochDay() * 24 + h   // one pick per hour

        val timeWord = when {
            h < 5 -> "Late night"; h < 12 -> "Morning"; h < 17 -> "Afternoon"; h < 22 -> "Evening"; else -> "Night"
        }
        val plain = if (who != null) "$timeWord, $who" else timeWord

        val pool: List<Pair<String, String>> = buildList {
            // Situational lines first: these are the ones that feel like the app is paying attention.
            if (overdue > 0) {
                add(Pair("$overdue still open${who?.let { ", $it" } ?: ""}", "Start with what's overdue?"))
                add("$overdue from before today" to "Want to clear the overdue ones first?")
            }
            if (dueToday > 0 && overdue == 0) {
                add("$dueToday due today" to "What else is on for today?")
                add(Pair(if (dueToday == 1) "One thing today" else "$dueToday things today", "Anything to add for today?"))
            }
            if (open.isEmpty()) {
                add("Clear board${who?.let { ", $it" } ?: ""}" to "Nothing open. What's next?")
                add("All caught up" to "Plan something for later?")
            }
            if (eventsToday >= 3) add("Busy day: $eventsToday events" to "Need a task carved out between meetings?")
            if (streak >= 3) add("Day $streak in a row" to "Keep it going. What needs doing?")
            when (today.dayOfWeek) {
                DayOfWeek.MONDAY -> add("New week${who?.let { ", $it" } ?: ""}" to "How does the week look?")
                DayOfWeek.FRIDAY -> add("Friday${who?.let { ", $it" } ?: ""}" to "What has to land before the weekend?")
                DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> add("Weekend mode" to "Anything worth planning, or leave it?")
                else -> {}
            }
            if (h < 5) add("Still up${who?.let { ", $it" } ?: ""}" to "Jot it down and sleep on it?")
            if (h in 5..8) add("Early start${who?.let { ", $it" } ?: ""}" to "What's first?")
            if (h in 21..23) add("Winding down" to "Set up tomorrow?")
            // The plain one always sits in the pool so the tone never gets forced.
            add(Pair(plain, who?.let { "What needs doing, $it?" } ?: "What needs doing?"))
            add(plain to "What's on your plate?")
        }
        val pick = pool[(seed % pool.size).toInt().let { if (it < 0) it + pool.size else it }]
        return Lines(pick.first, pick.second)
    }
}
