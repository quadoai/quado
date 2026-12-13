package com.quadrant.core.data
import com.quadrant.core.time.grouped
import com.quadrant.core.time.*

/**
 * How much each plan holds.
 *
 * - **Free** — thirty things to start (tasks, events and notes counted together), then topped
 *   back up to twenty every fourteen days.
 * - **Plus** — five hundred to start, then topped back up to two hundred and fifty every
 *   fourteen days.
 * - **Ultra** — no limit.
 *
 * A top up never stacks (6.33.0, the user's rule): what's left rolls over, and the top up only
 * brings it back up to the plan's level. Twenty two left on Free when the window turns: still
 * twenty two. Fifteen left: back up to twenty. So unused room is never lost, but it can't be
 * banked into a pile either.
 *
 * The count is of things *made*, inside a window that rolls forward on its own. Deleting
 * something does not hand the allowance back, or a busy week could be spent twice; what you
 * already have keeps working either way, and nothing is ever taken away or locked behind the
 * paywall after the fact.
 */
object Quota {
    /** Free's first window: room for a real fortnight before the ceiling shows (150 since 2026-11-27, was 30). */
    const val FIRST = 150
    /** The level Free is topped back up to at the start of each later window (75 since 2026-11-27, was 20). */
    const val REFILL = 75
    /** Plus's old first window, kept only to read counts from before 2026-11-27: Plus has no limit now. */
    const val PLUS_FIRST = 500
    /** Plus's old top up level, the same. */
    const val PLUS_REFILL = 250
    /** How long a window lasts, in days, on both plans. */
    const val WINDOW_DAYS = 14
    const val WINDOW_MS = WINDOW_DAYS * 24L * 60 * 60 * 1000

    /** Allowances Free used to hand out (25 a week), so an old count is read as a fresh window. */
    private val OLD_FREE = setOf(25)
    /** Plus's old monthly allowance (6.31.0 and 6.32.0): a count of it starts Plus afresh. */
    private const val OLD_PLUS = 3000

    fun first(plan: Plan) = if (plan == Plan.PLUS) PLUS_FIRST else FIRST
    fun refill(plan: Plan) = if (plan == Plan.PLUS) PLUS_REFILL else REFILL

    private fun n(v: Int) = v.grouped()

    enum class Period { FORTNIGHT, NONE }

    data class State(
        val unlimited: Boolean,
        val allowance: Int,
        val used: Int,
        /** When the current window began; 0 before anything has been made. */
        val windowStart: Long,
        /** True in a plan's first window. */
        val first: Boolean,
        val period: Period = Period.FORTNIGHT,
        /** When the next top up arrives. */
        val refreshesAt: Long = windowStart + WINDOW_MS,
        /** The plan this count belongs to, stored beside it so a change of plan starts afresh. */
        val plan: Plan = Plan.FREE,
    ) {
        val left: Int get() = if (unlimited) Int.MAX_VALUE else (allowance - used).coerceAtLeast(0)
        val full: Boolean get() = !unlimited && left <= 0
        /** The level the next top up brings this plan back to. */
        val refill: Int get() = refill(plan)

        fun daysLeft(now: Long): Int {
            val ms = refreshesAt - now
            return if (ms <= 0) 0 else ((ms + 86_399_999) / 86_400_000).toInt()
        }

        private fun inDays(now: Long) = daysLeft(now).let { if (it <= 1) "tomorrow" else "in $it days" }

        /** "15 left · back up to 20 in 9 days", "22 left · topped up to 20 every 14 days", "No limit". */
        fun summary(now: Long): String = when {
            unlimited -> "No limit"
            full -> "Full · back up to ${n(refill)} ${inDays(now)}"
            left < refill -> "${n(left)} left · back up to ${n(refill)} ${inDays(now)}"
            else -> "${n(left)} left · topped up to ${n(refill)} every $WINDOW_DAYS days"
        }

        /** The sentence for the moment something is turned away. */
        val refusal: String get() =
            "That's all ${n(allowance)} for now. You're back up to ${n(refill)} within $WINDOW_DAYS days, or " +
                "Plus has no limit"
    }

    /** How many things a suggestion of Quado's makes, the way the allowance counts them. */
    fun makes(s: com.quadrant.core.assist.Suggestion): Int = when (s) {
        is com.quadrant.core.assist.Suggestion.NewTask -> 1 + (if (s.linkCalendar) 1 else 0)
        is com.quadrant.core.assist.Suggestion.NewEvent -> 1 + (if (s.quadrant != null) 1 else 0)
        is com.quadrant.core.assist.Suggestion.NewNote -> 1
        is com.quadrant.core.assist.Suggestion.LinkTaskToCalendar,
        is com.quadrant.core.assist.Suggestion.LinkEventToMatrix -> 1
        else -> 0
    }

    /**
     * Which of an answer's [wanted] rows go in straight away given the [room]: all of them when
     * they fit, otherwise only the ones that make nothing (changes to what's already there).
     * Null [room] means not known here; the store still guards every write.
     */
    fun fits(items: List<com.quadrant.core.assist.Suggestion>, wanted: Set<Int>, room: State?): Set<Int> {
        if (room == null || room.unlimited) return wanted
        val total = wanted.sumOf { makes(items[it]) }
        return if (total <= room.left) wanted else wanted.filter { makes(items[it]) == 0 }.toSet()
    }

    /** The allowance in [s] as it stands now. */
    fun of(s: Settings, now: Long = nowMillis()): State =
        state(com.quadrant.core.licence.Keys.planOf(s.licenceKey), s.quotaPlan, s.freeWindowStart, s.freeAllowance, s.freeUsed, now)

    /**
     * The allowance as it stands now, with the window rolled forward over any time that has
     * passed since the count was last touched.
     *
     * [countedFor] is the key of the plan the stored count was made under ("" before 6.33.0);
     * [allowance] and [windowStart] are what was last stored; both are 0 before anything has
     * been made. Whoever spends from the result stores its [State.plan] key, window, allowance
     * and used count back.
     */
    fun state(plan: Plan, countedFor: String, windowStart: Long, allowance: Int, used: Int, now: Long): State {
        if (plan.has(Feature.UNLIMITED)) return State(unlimited = true, allowance = 0, used = 0, windowStart = 0L, first = false, period = Period.NONE, plan = plan)
        if (windowStart <= 0L) return State(false, first(plan), 0, now, first = true, plan = plan)
        val was = when {
            countedFor.isNotBlank() -> Plan.fromKey(countedFor)
            allowance == OLD_PLUS -> null
            allowance in OLD_FREE -> null
            else -> Plan.FREE
        }
        if (was != plan) {
            // A new plan, or a count from an older version: those numbers mean nothing here.
            // Plus starts with its first window; Free coming down from a plan gets its top up
            // level, its first thirty having been had.
            return if (plan == Plan.PLUS) State(false, PLUS_FIRST, 0, now, first = true, plan = plan)
            else State(false, REFILL, 0, now, first = false, plan = plan)
        }
        val elapsed = now - windowStart
        if (elapsed < WINDOW_MS) {
            val size = if (allowance > 0) allowance else first(plan)
            return State(false, size, used.coerceIn(0, size), windowStart, first = size == first(plan), plan = plan)
        }
        // A top up, however many windows went by while the app was closed: what's left rolls
        // over, and is brought up to the plan's level only if it fell below it.
        val left = (allowance - used).coerceAtLeast(0)
        val windows = elapsed / WINDOW_MS
        return State(false, maxOf(left, refill(plan)), 0, windowStart + windows * WINDOW_MS, first = false, plan = plan)
    }
}
