package com.quadrant.core.data

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.isoDayNumber

/**
 * Goals that roll down (7.21.0; research: the most voted request found anywhere, 1.7k, 1.2k and 862
 * votes for monthly, yearly and quarterly objectives). A goal belongs to a year, a quarter, a month or a
 * week, may sit under a bigger one, and tasks point at it ([Task.goalId]). The planner then uses goals:
 * the Brief says when nothing this week moves one (Ultra, [drift]). Goals are the person's own
 * things, so making them is free on every plan. Synced and backed up like habits.
 */
data class Goal(
    val id: String = com.quadrant.core.newId(),
    val title: String,
    /** [Horizon.key]. */
    val horizon: String = Horizon.QUARTER.key,
    /** Which year, quarter, month or week: [Horizon.periodOf]. */
    val period: String = Horizon.QUARTER.periodOf(LocalDate.now()),
    /** The bigger goal this one serves, or empty. */
    val parentId: String = "",
    val done: Boolean = false,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = createdAt,
    val trashedAt: Long = 0L,
) {
    val inTrash: Boolean get() = trashedAt > 0L
    val horizonOf: Horizon get() = Horizon.fromKey(horizon)
    /** True while today falls in its year, quarter, month or week. */
    fun isCurrent(today: LocalDate = LocalDate.now()): Boolean = horizonOf.periodOf(today) == period
}

enum class Horizon(val key: String, val label: String, val words: Regex) {
    YEAR("year", "This year", Regex("""(?i)\b(?:this |the |for (?:the |this )?)?year(?:ly)?\b|\b20\d\d\b""")),
    QUARTER("quarter", "This quarter", Regex("""(?i)\b(?:this |the |for (?:the |this )?)?quarter(?:ly)?\b|\bq[1-4]\b""")),
    MONTH("month", "This month", Regex("""(?i)\b(?:this |the |for (?:the |this )?)?month(?:ly)?\b""")),
    WEEK("week", "This week", Regex("""(?i)\b(?:this |the |for (?:the |this )?)?week(?:ly)?\b""")),
    ;

    /** "2026", "2026-Q4", "2026-12", or the week's Monday ("2026-12-07"). */
    fun periodOf(d: LocalDate): String = when (this) {
        YEAR -> "${d.year}"
        QUARTER -> "${d.year}-Q${(d.monthNumber - 1) / 3 + 1}"
        MONTH -> "${d.year}-${d.monthNumber.pad2()}"
        WEEK -> d.minusDays(d.dayOfWeek.isoDayNumber - 1).toString()
    }

    companion object {
        fun fromKey(key: String?): Horizon = entries.firstOrNull { it.key == key } ?: QUARTER
        /** The horizon named in [text], the narrowest first ("this week" wins over "this year's"), or null. */
        fun named(text: String): Horizon? = listOf(WEEK, MONTH, QUARTER, YEAR).firstOrNull { it.words.containsMatchIn(text) }
    }
}

object Goals {
    /**
     * The goals as they are now, kept by each app from its store (MainActivity, the desktop's Main), so
     * Quado and the Brief can read them without every caller passing them along.
     */
    @kotlin.concurrent.Volatile var live: List<Goal> = emptyList()

    fun encode(list: List<Goal>): String = JSONArray().apply {
        list.forEach { g ->
            put(JSONObject().apply {
                put("id", g.id); put("title", g.title); put("horizon", g.horizon); put("period", g.period); put("parentId", g.parentId)
                put("done", g.done); put("createdAt", g.createdAt); put("updatedAt", g.updatedAt); put("trashedAt", g.trashedAt)
            })
        }
    }.toString()

    fun decode(raw: String?): List<Goal> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o ->
                Goal(
                    id = o.optString("id", com.quadrant.core.newId()), title = o.optString("title"), horizon = o.optString("horizon", Horizon.QUARTER.key),
                    period = o.optString("period"), parentId = o.optString("parentId"), done = o.optBoolean("done", false),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"), trashedAt = o.optLong("trashedAt"),
                )
            }?.takeIf { it.title.isNotBlank() }
        }
    }.getOrDefault(emptyList())

    /** The goals running now, biggest horizon first: what the Goals page and the task picker show. */
    fun current(goals: List<Goal>, today: LocalDate = LocalDate.now()): List<Goal> =
        goals.filter { !it.inTrash && !it.done && it.isCurrent(today) }.sortedWith(compareBy({ it.horizonOf.ordinal }, { it.createdAt }))

    /** Tasks that serve [goal]: pointed at it, or at a goal under it. */
    fun tasksFor(goal: Goal, goals: List<Goal>, tasks: List<Task>): List<Task> {
        val ids = mutableSetOf(goal.id)
        var grew = true
        while (grew) { val more = goals.filter { it.parentId in ids && it.id !in ids }.map { it.id }; grew = more.isNotEmpty(); ids += more }
        return tasks.filter { !it.inTrash && it.goalId in ids }
    }

    /** "3 of 5 done", or "No tasks yet". */
    fun progress(goal: Goal, goals: List<Goal>, tasks: List<Task>): String {
        val mine = tasksFor(goal, goals, tasks)
        return if (mine.isEmpty()) "No tasks yet" else "${mine.count { it.done }} of ${mine.size} done"
    }

    /**
     * Goal drift (Ultra, in the Brief): current goals nothing this week moves, meaning no task of theirs
     * was finished this week and none is open and due by Sunday (or waiting in Do first). The Brief names the first one.
     */
    fun drift(goals: List<Goal>, tasks: List<Task>, today: LocalDate = LocalDate.now()): List<Goal> {
        val monday = today.minusDays(today.dayOfWeek.isoDayNumber - 1)
        val sunday = monday.plusDays(6).toString()
        val weekStart = monday.toString()
        return current(goals, today).filter { g ->
            tasksFor(g, goals, tasks).none { t ->
                (t.done && t.completedAt > 0 && kotlinx.datetime.Instant.fromEpochMilliseconds(t.completedAt).toLocalDateTime(zone()).date.toString() >= weekStart) ||
                    (!t.done && ((t.dueDate.isNotBlank() && t.dueDate <= sunday) || (t.dueDate.isBlank() && t.quadrant == Quadrant.DO.id)))
            }
        }
    }

    /** The Brief's one line for drift, or null. */
    fun driftLine(goals: List<Goal>, tasks: List<Task>, today: LocalDate = LocalDate.now()): String? =
        drift(goals, tasks, today).firstOrNull()?.let { "Nothing this week moves “${it.title}”" }
}
