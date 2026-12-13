package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.TODO_LIST
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * Plan my day (7.0.0, Ultra): Quado fits the open tasks into the free time around the day's
 * events, most important first, the way a person would with a pen and their calendar.
 *
 * - The day runs from the person's start to end (Settings, 8 am to 9 pm unless changed); today
 *   it starts at the next quarter hour.
 * - Events and tasks that already have a time that day are left exactly where they are.
 * - What goes in, in order: anything overdue, then Do first, then what's due that day, then
 *   what's due within three days, then Delegate (a short follow up), then the to do list and
 *   Schedule with no date. Eliminate never goes in.
 * - A task takes its own length, else half an hour (a follow up a quarter); five minutes are
 *   left between blocks. What doesn't fit is said, not squeezed.
 *
 * Applying a block is the same as dragging a task onto an hour in the week view: the task gets
 * the day and time and a linked event keeps step with it ([Suggestion.BlockTask]).
 */
object DayPlan {

    data class Block(val task: Task, val start: LocalTime, val minutes: Int) {
        val end: LocalTime get() = start.plusMinutes(minutes.toLong())
    }

    data class Plan(val date: LocalDate, val blocks: List<Block>, val left: List<Task>, val events: List<Event>)

    private const val GAP = 5
    private const val MOST = 12

    private val WANTS = Regex(
        """(?i)^\s*(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:help me\s+)?""" +
            """(?:plan|schedule|organi[sz]e|time ?block|block out|sort out|map out|lay out|fit (?:in )?(?:my )?(?:tasks|to ?dos) (?:into|in))\s+""" +
            """(?:out\s+)?(?:my|the)?\s*(?<d>day|today|tomorrow|morning|afternoon|evening|tasks(?: for (?:today|tomorrow))?|to ?dos(?: for (?:today|tomorrow))?|day tomorrow)""" +
            """(?:\s+(?:today|tomorrow|for me|please|for today|for tomorrow))*\s*[?.!]*\s*$""",
    )
    private val WHAT_FIRST = Regex("""(?i)^\s*(?:what should i (?:do|work on)(?: (?:first|next|today|now))?|where do i start(?: today)?|help me plan(?: my day)?|plan my day)\s*[?.!]*\s*$""")

    /** The day a request asks to plan, or null when it isn't asking. */
    fun wants(text: String, today: LocalDate = LocalDate.now()): LocalDate? {
        val t = text.trim()
        if (WHAT_FIRST.matches(t)) return today
        val m = WANTS.find(t) ?: return null
        return if (Regex("""(?i)\btomorrow\b""").containsMatchIn(t)) today.plusDays(1) else today
    }

    /** Asking for the plan by name ("plan my day"), not just "what should I do first?". */
    fun asksForPlan(text: String): Boolean = WANTS.containsMatchIn(text.trim()) || Regex("""(?i)\bplan my day\b""").containsMatchIn(text)

    fun plan(date: LocalDate, now: LocalDateTime, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String, rhythm: Rhythm.Profile? = null): Plan {
        val iso = date.toString()
        val start = parse(dayStart) ?: LocalTime.of(8, 0)
        val end = (parse(dayEnd) ?: LocalTime.of(21, 0)).let { if (it <= start) LocalTime.of(23, 0) else it }
        var from = start
        if (date == now.toLocalDate()) {
            // The next quarter hour, with five minutes to get going.
            val m = ((minuteOf(now.toLocalTime()) + 5 + 14) / 15) * 15
            val next = timeOf(minOf(m, 23 * 60 + 45))
            if (next.isAfter(from)) from = next
            if (from.isAfter(end)) from = end
        }
        val dayEvents = Dates.occurrencesBetween(events.filter { !it.isGenerated }, date, date).filter { !it.allDay }
        // Busy minutes: events, and tasks already given a time that day.
        val busy = mutableListOf<IntRange>()
        dayEvents.forEach { e -> parse(e.time)?.let { t -> busy += minuteOf(t) until (minuteOf(t) + e.durationMin.coerceAtLeast(15)) } }
        tasks.filter { !it.done && !it.inTrash && it.dueDate == iso && it.dueTime.isNotBlank() && it.linkedEventId.isBlank() }.forEach { t ->
            parse(t.dueTime)?.let { s -> busy += minuteOf(s) until (minuteOf(s) + (t.durationMin.takeIf { it > 0 } ?: 30)) }
        }
        val gaps = free(minuteOf(from), minuteOf(end), busy)

        // Goals in the planning (7.21.0): within the same urgency, tasks that serve a goal running now go first.
        val goalIds = com.quadrant.core.data.Goals.current(com.quadrant.core.data.Goals.live, date).map { it.id }.toSet()
        fun rank(t: Task): Int = when {
            t.dueDate.isNotBlank() && t.dueDate < iso -> 0
            t.quadrant == Quadrant.DO.id -> 1
            t.dueDate == iso -> 2
            t.dueDate.isNotBlank() && t.dueDate <= date.plusDays(3).toString() -> 3
            t.quadrant == Quadrant.DELEGATE.id -> 4
            t.quadrant == TODO_LIST -> 5
            else -> 6
        }
        val candidates = tasks.filter { t ->
            !t.done && !t.inTrash && t.quadrant != Quadrant.ELIMINATE.id &&
                !(t.dueDate == iso && t.dueTime.isNotBlank()) &&
                // Later this week or beyond, unless it's urgent: it isn't today's work.
                (t.dueDate.isBlank() || t.dueDate <= date.plusDays(3).toString() || t.quadrant == Quadrant.DO.id) &&
                // Something given a time on another day stays on that day.
                !(t.dueTime.isNotBlank() && t.dueDate > iso)
        }.sortedWith(compareBy<Task>({ rank(it) }, { it.goalId !in goalIds }, { it.dueDate.ifBlank { "9999" } }, { it.createdAt }))

        val blocks = mutableListOf<Block>()
        val left = mutableListOf<Task>()
        candidates.forEach { t ->
            val len = when {
                // Learned pace (7.21.0): the estimate as this person really works.
                t.durationMin > 0 -> (rhythm?.paced(t.text, t.durationMin) ?: t.durationMin).coerceAtMost(180)
                t.quadrant == Quadrant.DELEGATE.id -> 15
                else -> 30
            }
            if (blocks.size >= MOST) { if (rank(t) <= 3) left += t; return@forEach }
            // Its own best hours first (Rhythm, 7.9.0), learned from when this person finishes such things.
            val i = gaps.indexOfFirst { it.last - it.first + 1 >= len && rhythm?.suits(t.text, it.first) == true }
                .takeIf { it >= 0 } ?: gaps.indexOfFirst { it.last - it.first + 1 >= len }
            if (i < 0) { if (rank(t) <= 3) left += t; return@forEach }
            val g = gaps[i]
            blocks += Block(t, timeOf(g.first), len)
            val rest = (g.first + len + GAP)..g.last
            if (rest.isEmpty() || rest.last - rest.first < 10) gaps.removeAt(i) else gaps[i] = rest
        }
        return Plan(date, blocks.sortedBy { it.start }, left, dayEvents)
    }

    /** What Quado says: the day as it now stands, then what didn't fit. */
    fun reply(p: Plan, today: LocalDate = LocalDate.now()): String {
        val day = when (p.date) { today -> "today"; today.plusDays(1) -> "tomorrow"; else -> Dates.prettyIso(p.date.toString()) }
        if (p.blocks.isEmpty()) {
            return if (p.left.isEmpty()) "There's nothing to fit in $day. Everything open already has its time, or there's nothing open."
            else "There's no free time left $day for ${p.left.size} open task${if (p.left.size == 1) "" else "s"}. Try tomorrow, or move something."
        }
        val rows = (p.blocks.map { it.start to "${it.task.text} (${length(it.minutes)})" } +
            p.events.mapNotNull { e -> parse(e.time)?.let { it to "${e.title}, already on" } }).sortedBy { it.first }
        return buildString {
            append("Here's $day, fitted around what's already on. Each block has an Undo.\n")
            append("## ").append(day.replaceFirstChar { it.uppercase() }).append('\n')
            rows.forEach { (t, what) -> append("- ").append(Dates.time12(t.toString())).append(" · ").append(what).append('\n') }
            if (p.left.isNotEmpty()) {
                append("## Didn't fit\n")
                p.left.take(5).forEach { append("- ").append(it.text).append('\n') }
            }
        }.trim()
    }

    private fun length(min: Int): String = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> if (min == 60) "1 hr" else "${min / 60} hr"
        else -> "${min / 60} hr ${min % 60} min"
    }

    private fun parse(hhmm: String): LocalTime? = runCatching { LocalTime.parse(hhmm.trim()) }.getOrNull()
    private fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute
    private fun timeOf(m: Int) = LocalTime.of((m / 60).coerceIn(0, 23), m % 60)

    /** The free stretches of [from]..[to] once [busy] is taken out, in order. */
    private fun free(from: Int, to: Int, busy: List<IntRange>): MutableList<IntRange> {
        val out = mutableListOf<IntRange>()
        var at = from
        busy.filter { it.last >= from && it.first < to }.sortedBy { it.first }.forEach { b ->
            if (b.first > at) out += at until minOf(b.first, to)
            at = maxOf(at, b.last + 1 + GAP)
        }
        if (at < to) out += at until to
        return out.filter { !it.isEmpty() }.toMutableList()
    }
}
