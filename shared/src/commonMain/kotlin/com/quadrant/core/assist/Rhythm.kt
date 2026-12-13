package com.quadrant.core.assist

import com.quadrant.core.data.Task
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import com.quadrant.core.time.*

/**
 * Your own rhythm, learned privately (7.9.0). From when this person actually finishes things
 * (Task.completedAt, kept on the device and never sent anywhere), Quado learns the hours each kind
 * of task tends to get done and how long things take, then Plan my day puts each task in its
 * kind's best hours and the week check uses the real lengths. Nothing is guessed: a kind needs
 * [MIN] finishes before Quado speaks for it.
 */
object Rhythm {
    const val MIN = 6
    /** Finished, focused tasks a kind needs before its pace is used (7.21.0), and all of them together. */
    const val PACE_KIND = 3
    const val PACE_ALL = 5

    /** Kinds of task, read from the words (the same idea as Breakdown's kinds). */
    enum class Kind(val label: String, val words: Regex) {
        WRITING("writing", Regex("""(?i)\b(?:write|writing|draft|essay|report|paper|article|blog|cover letter|thesis|edit|proofread)\b""")),
        STUDY("studying", Regex("""(?i)\b(?:study|revise|review|read|reading|chapter|homework|exam|quiz|test|notes|flashcards|practice|learn)\b""")),
        MESSAGES("calls and email", Regex("""(?i)\b(?:call|ring|phone|email|e-mail|text|message|reply|respond|follow up|contact)\b""")),
        ERRANDS("errands", Regex("""(?i)\b(?:buy|pick up|drop off|return|post|mail|shop|groceries|pharmacy|bank|order|book|renew|pay)\b""")),
        HOME("chores", Regex("""(?i)\b(?:clean|wash|laundry|dishes|tidy|vacuum|cook|water|fix|repair|garage|trash|bins)\b""")),
        MOVING("exercise", Regex("""(?i)\b(?:gym|run|walk|workout|yoga|swim|bike|stretch|train)\b""")),
        MAKING("creative work", Regex("""(?i)\b(?:design|draw|paint|sketch|build|code|program|record|plan|slides|presentation|prep|prepare)\b""")),
        ;
        companion object { fun of(title: String): Kind? = entries.firstOrNull { it.words.containsMatchIn(title) } }
    }

    enum class Part(val label: String, val from: Int, val to: Int) {
        MORNING("in the morning", 5, 12), AFTERNOON("in the afternoon", 12, 17), EVENING("in the evening", 17, 22), LATE("late at night", 22, 29);
        companion object { fun of(hour: Int): Part = entries.firstOrNull { hour >= it.from && hour < it.to } ?: if (hour < 5) LATE else EVENING }
    }

    data class Profile(
        /** Finishes per kind per hour (0..23). */
        val hours: Map<Kind?, IntArray>,
        /** Median minutes from the day it was due (or made) to done, per kind, where it was timed. */
        val minutes: Map<Kind?, Int>,
        val total: Int,
        /**
         * Learned pace (7.21.0): the median of actual over estimated minutes per kind, from finished tasks
         * that had a length and focus time on them ([Task.spentMin]). null is every kind together.
         */
        val pace: Map<Kind?, Double> = emptyMap(),
        /** How many finished tasks each pace figure rests on. */
        val paceCount: Map<Kind?, Int> = emptyMap(),
    ) {
        fun count(k: Kind?): Int = hours[k]?.sum() ?: 0

        /** The two hour stretch this kind is most often finished in, or null with too few finishes. */
        fun peak(k: Kind?): IntRange? {
            val h = hours[k] ?: return null
            if (h.sum() < MIN) return null
            val best = (0..22).maxByOrNull { h[it] + h[it + 1] } ?: return null
            return best..(best + 1)
        }

        fun part(k: Kind?): Part? {
            val h = hours[k] ?: return null
            if (h.sum() < MIN) return null
            val byPart = Part.entries.associateWith { p -> (p.from until p.to).sumOf { h[it % 24] } }
            val top = byPart.maxByOrNull { it.value } ?: return null
            // Only a real lean counts: at least half of the finishes in one part of the day.
            return if (top.value * 2 >= h.sum()) top.key else null
        }

        /** Whether a block starting at [minute] of the day sits in the task's best part of the day. */
        fun suits(title: String, minute: Int): Boolean {
            val p = part(Kind.of(title)) ?: part(null) ?: return false
            val hour = minute / 60
            return hour >= p.from && hour < p.to
        }

        fun typicalMinutes(title: String): Int? = minutes[Kind.of(title)]

        /** This person's pace for a task like [title]: its kind's, else their overall, else null. */
        fun paceFor(title: String): Double? = Kind.of(title).let { k -> pace[k] ?: pace[null] }

        /** An estimate stretched (or shrunk) to how long this person really takes ([paceFor]). */
        fun paced(title: String, estimate: Int): Int = paceFor(title)?.let { (estimate * it).toInt().coerceIn(5, 12 * 60) } ?: estimate

        /** "You usually take about 1.5 times as long on writing", or null when there's no clear lean. */
        fun paceLine(title: String): String? {
            val k = Kind.of(title)
            val (key, x) = pace[k]?.let { k to it } ?: pace[null]?.let { null to it } ?: return null
            if (x in 0.87..1.15) return null
            val what = key?.label ?: "tasks"
            val times = ((x * 10).toInt() / 10.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }
            return if (x > 1) "You usually take about $times times as long as planned on $what." else "You usually finish $what in about ${(x * 100).toInt()}% of the time planned."
        }
    }

    fun learn(tasks: List<Task>, zone: TimeZone = TimeZone.currentSystemDefault()): Profile {
        val hours = mutableMapOf<Kind?, IntArray>()
        val lengths = mutableMapOf<Kind?, MutableList<Int>>()
        var total = 0
        for (t in tasks) {
            if (t.completedAt <= 0L) continue
            val at = Instant.fromEpochMilliseconds(t.completedAt).toLocalDateTime(zone)
            val k = Kind.of(t.text)
            for (key in listOf(k, null)) hours.getOrPut(key) { IntArray(24) }[at.hour]++
            total++
            if (t.durationMin in 5..480) lengths.getOrPut(k) { mutableListOf() } += t.durationMin
        }
        val med = lengths.filterValues { it.size >= 3 }.mapValues { (_, v) -> v.sorted()[v.size / 2] }
        // Pace: estimate against focus time actually spent, only where both are real.
        val ratios = mutableMapOf<Kind?, MutableList<Double>>()
        for (t in tasks) {
            if (t.completedAt <= 0L || t.durationMin !in 5..480 || t.spentMin !in 3..960) continue
            val r = (t.spentMin.toDouble() / t.durationMin).coerceIn(0.3, 4.0)
            for (key in listOf(Kind.of(t.text), null)) ratios.getOrPut(key) { mutableListOf() } += r
        }
        val pace = ratios.filter { (k, v) -> v.size >= (if (k == null) PACE_ALL else PACE_KIND) }.mapValues { (_, v) -> v.sorted()[v.size / 2] }
        return Profile(hours, med, total, pace, ratios.mapValues { it.value.size })
    }

    /** "When am I most productive?", "when do I get things done?", "what's my rhythm?" */
    private val ASKS = Regex("""(?i)\b(?:when (?:am i|do i) (?:most )?(?:productive|focused|get (?:the most |things |stuff |work )?done|work best|finish (?:things|tasks|stuff))|my (?:rhythm|productive hours|best hours|peak hours)|what time of day (?:am i|do i)|when (?:should|do) i (?:do|work on|study|write)\b.*\bbest)""")
    fun asks(text: String): Boolean = ASKS.containsMatchIn(text)

    /** What Quado says about this person's rhythm, from their own finishes only. */
    fun reply(p: Profile): String {
        if (p.total < MIN) return "I learn your rhythm from when you tick things off. After about ${MIN - p.total} more finished tasks I can tell you when you get things done, and Plan my day will use it. It all stays on this device."
        val lines = mutableListOf<String>()
        p.part(null)?.let { lines += "Most of what you finish gets done ${it.label}." }
        Kind.entries.forEach { k -> p.part(k)?.let { part -> lines += "- ${k.label.replaceFirstChar { c -> c.uppercase() }}: ${part.label}" } }
        if (lines.isEmpty()) lines += "You finish things across the whole day, with no strong lean yet."
        return lines.joinToString("\n") + "\nPlan my day puts each task in its best hours. This is learned only from your own ticks, on this device."
    }
}
