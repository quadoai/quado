package com.quadrant.core.assist

import kotlin.concurrent.Volatile
import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * Moving something that already exists to another day — the request Quado used to fumble.
 *
 * Three real conversations went wrong in the same way:
 *
 * - "Can you move it to Frida" — a typo, and "it" meaning the overdue task Quado had just
 *   listed. Quado looked for something called "Frida".
 * - "Can you move it to Friday?" — read as a *question* because of the question mark, and
 *   answered with what was on that day.
 * - "Can you move my overdue task on Sep 30 to Oct 2nd" — made a brand-new task called
 *   "Move my overdue task", due a year later.
 *
 * So a move is read here, before anything else gets a chance: a moving verb, a thing, and a
 * new day. The thing can be a pronoun (resolved against what the last answer made *or named*),
 * "my overdue task", a title, and may carry the day it is on now ("on Sep 30"). Politeness
 * ("can you…", "please") and a trailing question mark do not turn a request into a question.
 */
internal object Moves {

    /** "Can you", "could you please", "please" — a request, not a question, when an action follows. */
    private val POLITE = Regex("""^\s*(?:hey\s+)?(?:quado,?\s+)?(?:(?:can|could|would|will)\s+(?:you|u)\s+(?:please\s+)?|please\s+|pls\s+|i\s+need\s+(?:you\s+)?to\s+|i\s+want\s+(?:you\s+)?to\s+|let'?s\s+)""", RegexOption.IGNORE_CASE)
    private val ACTION_START = Regex("""^\s*(?:move|push|shift|reschedule|bump|postpone|delay|put off|put back|change|switch|add|put|create|make|schedule|set|remind|delete|remove|cancel|mark|finish|complete|tick|note|write|jot|drop|scrap)\b""", RegexOption.IGNORE_CASE)

    /** The request with any polite lead and a trailing question mark taken off, when what is left is an instruction. */
    fun unwrap(text: String): String {
        val m = POLITE.find(text) ?: return text
        val rest = text.substring(m.range.last + 1).trim()
        if (!ACTION_START.containsMatchIn(rest)) return text
        return rest.trimEnd('?', ' ', '.', '!').replace(Regex("""\s+please$""", RegexOption.IGNORE_CASE), "")
    }

    // ---- typos in the words that say when ----

    /** Slips people make in the everyday words of a request, put right anywhere they stand (7.6.10). */
    private val WORD_SLIPS = mapOf(
        "tsk" to "task", "taks" to "task", "tasl" to "task",
        "tonite" to "tonight", "tonigt" to "tonight", "2nite" to "tonight",
        "remaind" to "remind", "rmind" to "remind", "remnd" to "remind", "remidn" to "remind",
        "apointment" to "appointment", "appointmnet" to "appointment", "appoinment" to "appointment", "appt" to "appointment",
        "calender" to "calendar", "calandar" to "calendar",
    )
    private val WORD = Regex("""\b[A-Za-z0-9]{3,11}\b""")

    /** "tomorow", "tommorrow", "2morrow" → "tomorrow"; "add a tsk" → "add a task". A word of its own stays. */
    fun fixWordTypos(text: String): String = WORD.replace(text) { m ->
        val w = m.value
        val lower = w.lowercase()
        WORD_SLIPS[lower]?.let { return@replace it }
        // Close to "tomorrow" and starting like it: a slip, never another word.
        if (lower != "tomorrow" && (lower.startsWith("tom") || lower.startsWith("tmo") || lower.startsWith("2mor") || lower.startsWith("2moro")) &&
            lower.length >= 5 && distance(lower.replace("2", "to"), "tomorrow") <= 2) return@replace "tomorrow"
        w
    }

    private val DAY_NAMES = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val MONTH_NAMES = listOf("january", "february", "march", "april", "june", "july", "august", "september", "october", "november", "december")
    private val SHORT_FORMS = setOf(
        "tues", "weds", "thur", "thurs", "satur", "sept",
        "janu", "febr", "marc", "apri", "augu", "octo", "nove", "dece",
    )
    private val WHEN_LEAD = Regex("""\b(on|to|until|till|for|by|next|this|every|before|after|from|due|onto)\s+([A-Za-z]{4,12})\b""", RegexOption.IGNORE_CASE)

    /**
     * "to Frida" → "to friday", "on Wensday" → "on wednesday", "to Octber 2" → "to october 2".
     * Only a word sitting where a day or month goes is touched, so a person called Frida in a
     * title stays Frida.
     */
    fun fixDateTypos(text: String): String = WHEN_LEAD.replace(text) { m ->
        val word = m.groupValues[2]
        val lower = word.lowercase()
        val all = DAY_NAMES + MONTH_NAMES
        // The full name, or a short form people really write ("Fri", "Thurs", "Sept"), is fine
        // as it is; anything else close to a name is a slip of the thumb.
        // "Sundays" is a repeat, not a slip.
        if (lower in all || lower in SHORT_FORMS || lower.removeSuffix("s") in DAY_NAMES) return@replace m.value
        val best = all.minByOrNull { distance(lower, it) } ?: return@replace m.value
        val d = distance(lower, best)
        val allowed = if (best.length >= 7) 2 else 1
        // "frida" is a prefix-plus-one of "friday": count that as close too.
        val prefixy = best.startsWith(lower.dropLast(1)) && lower.length >= best.length - 2
        // A slip keeps its first letter: "remember" is a word of its own, not "December".
        if (lower.first() != best.first()) return@replace m.value
        if (d <= allowed || prefixy && d <= 2) "${m.groupValues[1]} $best" else m.value
    }

    private fun distance(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) dp[i][j] = minOf(dp[i][j], dp[i - 2][j - 2] + 1)
        }
        return dp[a.length][b.length]
    }

    // ---- the move itself ----

    private val MOVE = Regex(
        """^\s*(?:move|push|shift|reschedule|bump|postpone|delay|put\s+off|put\s+back|change|switch)\s+(.+?)\s+(?:to|until|till|onto|over\s+to|for)\s+(.+?)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val PRONOUNS = Regex("""^(?:it|that|this|them|those|these|that one|this one|the task|that task|this task|the event|that event)$""", RegexOption.IGNORE_CASE)
    private val PLURAL = Regex("""\b(them|those|these|all|tasks|everything)\b""", RegexOption.IGNORE_CASE)
    private val ON_DAY = Regex("""\s+(?:on|from|due|dated)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val QUOTED = Regex("""“([^”]+)”""")
    private val QUADRANT_WORDS = Regex("""^(?:the\s+)?(?:do first|do|schedule|delegate|eliminate)(?:\s+(?:box|quadrant))?$""", RegexOption.IGNORE_CASE)

    /** What is waiting on "which one?", so the tapped answer finishes the move. */
    private class Waiting(val date: LocalDate, val time: LocalTime?, val tasks: List<Task>, val events: List<Event>)
    @Volatile private var waiting: Waiting? = null

    fun move(
        raw: String,
        last: Quado.Turn?,
        tasks: List<Task>,
        events: List<Event>,
        today: LocalDate,
    ): Quado.Answer? {
        val open = tasks.filter { !it.done }
        val userEvents = events.filter { !it.isGenerated }

        // The answer to "which one?".
        waiting?.let { w ->
            val pick = raw.trim().trimEnd('.', '!')
            val task = w.tasks.firstOrNull { it.text.equals(pick, true) }
            val event = w.events.firstOrNull { it.title.equals(pick, true) }
            waiting = null
            if (task != null) return done(listOf(task), emptyList(), w.date, w.time, today)
            if (event != null) return done(emptyList(), listOf(event), w.date, w.time, today)
        }

        val text = fixDateTypos(unwrap(raw))
        val m = MOVE.find(text) ?: return null
        val what = m.groupValues[1].trim()
        val whenPhrase = m.groupValues[2].trim()
        // "Move gym to schedule" is a quadrant, not a day; the matrix path handles it.
        if (QUADRANT_WORDS.matches(whenPhrase)) return null
        val sg = Refine.read(whenPhrase, today)
        val date = sg.date ?: sg.dayMention?.let { Refine.firstOf(listOf(it), today, sg.start) } ?: return null
        val time = sg.start

        // The day the thing is on now, when the request names it: "my task on Sep 30".
        var subject = what
        var currentDay: MonthDay? = null
        ON_DAY.find(subject)?.let { od ->
            val d = Refine.read(od.groupValues[1], today).date
            if (d != null) { currentDay = MonthDay.from(d); subject = subject.substring(0, od.range.first).trim() }
        }
        subject = subject.replace(Regex("""^(?:my|the|our|that|this)\s+""", RegexOption.IGNORE_CASE), "").trim()

        fun onDay(iso: String) = currentDay == null || Dates.parseIso(iso)?.let { MonthDay.from(it) == currentDay } == true

        var hitTasks: List<Task>
        var hitEvents: List<Event>
        val pronoun = PRONOUNS.matches(subject) || PRONOUNS.matches(what.trim())
        when {
            pronoun -> {
                // What the last answer made, then anything it named in quotes.
                val made = last?.made.orEmpty()
                val named = QUOTED.findAll(last?.quado.orEmpty()).map { it.groupValues[1] }.toList()
                hitTasks = open.filter { t -> made.any { it.id == t.id } || named.any { n -> n.equals(t.text, true) } }
                hitEvents = userEvents.filter { e -> made.any { it.id == e.id } || named.any { n -> n.equals(e.title, true) } }
                if (hitTasks.isEmpty() && hitEvents.isEmpty()) {
                    return Quado.Answer(emptyList(), reply = "Which one should I move to ${say(date, today)}? Tell me its name and I'll do it.")
                }
            }
            Regex("""\boverdue\b""", RegexOption.IGNORE_CASE).containsMatchIn(subject) -> {
                hitTasks = open.filter { it.dueDate.isNotBlank() && it.dueDate < today.toString() }
                hitEvents = emptyList()
                if (hitTasks.isEmpty()) return Quado.Answer(emptyList(), reply = "Nothing is overdue, so there's nothing to move.")
            }
            else -> {
                val key = subject.lowercase()
                if (key.isBlank()) return null
                hitTasks = open.filter { it.text.lowercase().contains(key) || key.contains(it.text.lowercase()) }
                hitEvents = userEvents.filter { it.title.lowercase().contains(key) || key.contains(it.title.lowercase()) }
                if (hitTasks.isEmpty() && hitEvents.isEmpty()) {
                    // Nothing by that name: not a move after all — let the rest of Quado read it.
                    return null
                }
            }
        }
        hitTasks = hitTasks.filter { onDay(it.dueDate) }
        hitEvents = hitEvents.filter { onDay(it.date) }
        if (hitTasks.isEmpty() && hitEvents.isEmpty()) {
            return Quado.Answer(emptyList(), reply = "I couldn't find that on the day you named.")
        }
        val total = hitTasks.size + hitEvents.size
        if (total > 1 && !PLURAL.containsMatchIn(what)) {
            waiting = Waiting(date, time, hitTasks, hitEvents)
            val names = hitTasks.map { it.text } + hitEvents.map { it.title }
            return Quado.Answer(emptyList(), reply = "Which one goes to ${say(date, today)}?", options = names.take(4))
        }
        return done(hitTasks, hitEvents, date, time, today)
    }

    private fun done(tasks: List<Task>, events: List<Event>, date: LocalDate, time: LocalTime?, today: LocalDate): Quado.Answer {
        val iso = date.toString()
        val hhmm = time?.toString()?.take(5)
        val proposals = tasks.map { t ->
            val moved = t.copy(dueDate = iso, dueTime = hhmm ?: t.dueTime)
            // The suggestion carries the task as it was, so Undo can put it back exactly.
            Quado.Proposal(
                Suggestion.RescheduleTask(t, date, time, "Moved to ${say(date, today)}"),
                "Due ${Dates.prettyIso(iso)}${if (moved.dueTime.isNotBlank()) " · " + Dates.timeShort(moved.dueTime) else ""}",
            )
        } + events.map { e ->
            val moved = e.copy(date = iso, time = hhmm ?: e.time)
            Quado.Proposal(
                Suggestion.RescheduleEvent(e, date, time, "Moved to ${say(date, today)}"),
                "${Dates.prettyIso(iso)}${if (moved.allDay) " · all day" else " · " + Dates.timeShort(moved.time)}",
            )
        }
        val names = tasks.map { it.text } + events.map { it.title }
        val reply = if (names.size == 1) "Moved “${names[0]}” to ${say(date, today)}${if (time != null) " at " + Dates.time12(hhmm!!) else ""}."
        else "Moved ${names.size} to ${say(date, today)}: " + names.joinToString(", ") { "“$it”" } + "."
        return Quado.Answer(proposals, reply = reply)
    }

    /** "tomorrow", "Friday", "Friday, Oct 9". */
    private fun say(date: LocalDate, today: LocalDate): String {
        val days = daysBetween(today, date)
        val weekday = date.dayOfWeek.fullName()
        return when {
            days == 0L -> "today"
            days == 1L -> "tomorrow"
            days in 2..6 -> weekday
            else -> "$weekday, ${Dates.prettyIso(date.toString())}"
        }
    }
}
