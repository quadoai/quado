package com.quadrant.core.data

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import com.quadrant.core.time.*

/**
 * What has been finished, and the ways to sift it.
 *
 * Both apps show the same list — finished tasks with the day they were done and the box they
 * were in — filtered the same way, so this is where the filtering lives. A task finished
 * before the app recorded *when* (it has no `completedAt`) still belongs; it is simply
 * "earlier".
 */
object Completed {

    enum class Period(val label: String) {
        TODAY("Today"), WEEK("7 days"), MONTH("30 days"), ALL("All time");
    }

    /** The day a task was finished, in the person's own time zone; null when nobody wrote it down. */
    fun dayOf(task: Task, zone: TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault()): LocalDate? =
        task.completedAt.takeIf { it > 0 }?.let { dateOfMillis(it, zone) }

    /** Finished tasks that are still kept (not in the trash). */
    fun all(tasks: List<Task>): List<Task> = tasks.filter { it.done && !it.inTrash }

    fun filter(
        tasks: List<Task>,
        period: Period,
        quadrant: String?,
        query: String,
        today: LocalDate = LocalDate.now(),
    ): List<Task> {
        val from: LocalDate? = when (period) {
            Period.TODAY -> today
            Period.WEEK -> today.minusDays(6)
            Period.MONTH -> today.minusDays(29)
            Period.ALL -> null
        }
        val q = query.trim().lowercase()
        return all(tasks)
            .filter { quadrant == null || it.quadrant == quadrant }
            .filter { from == null || dayOf(it)?.let { d -> !d.isBefore(from) } == true }
            .filter { q.isEmpty() || it.text.lowercase().contains(q) || it.description.lowercase().contains(q) }
            .sortedByDescending { it.completedAt }
    }

    /**
     * Everything finished with a known day, cleared or not — clearing tidies the board, it
     * shouldn't rewrite the record. The figures on the Performance page count from this.
     */
    private fun record(tasks: List<Task>): List<Task> = tasks.filter { it.done && it.completedAt > 0 }

    /** How many were finished inside [period] (counting ones since cleared to the trash). */
    fun count(tasks: List<Task>, period: Period, today: LocalDate = LocalDate.now()): Int {
        val from = when (period) {
            Period.TODAY -> today
            Period.WEEK -> today.minusDays(6)
            Period.MONTH -> today.minusDays(29)
            Period.ALL -> return record(tasks).size
        }
        return record(tasks).count { dayOf(it)?.let { d -> !d.isBefore(from) } == true }
    }

    /** Finished per day for the last [days] days, oldest first — the bars on the Performance page. */
    fun perDay(tasks: List<Task>, days: Int, today: LocalDate = LocalDate.now()): List<Pair<LocalDate, Int>> {
        val counts = record(tasks).mapNotNull { dayOf(it) }.groupingBy { it }.eachCount()
        return (days - 1 downTo 0).map { back -> today.minusDays(back.toLong()).let { it to (counts[it] ?: 0) } }
    }

    /** How many were finished in each box over [period]. */
    fun byQuadrant(tasks: List<Task>, period: Period = Period.ALL, today: LocalDate = LocalDate.now()): Map<String, Int> {
        val from = when (period) {
            Period.TODAY -> today
            Period.WEEK -> today.minusDays(6)
            Period.MONTH -> today.minusDays(29)
            Period.ALL -> null
        }
        return record(tasks).filter { from == null || dayOf(it)?.let { d -> !d.isBefore(from) } == true }.groupingBy { it.quadrant }.eachCount()
    }

    /** Days in a row, ending today (or yesterday, if nothing yet today), with at least one finish. */
    fun streak(tasks: List<Task>, today: LocalDate = LocalDate.now()): Int {
        val days = record(tasks).mapNotNull { dayOf(it) }.toSet()
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }
}
