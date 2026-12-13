package com.quadrant.core.assist

import com.quadrant.core.data.Habit
import com.quadrant.core.data.Stats
import com.quadrant.core.data.Template
import com.quadrant.core.data.WeeklyReview
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * The repeating side of a week, as Quado reads it: habits ("add a habit to stretch every
 * morning", "did my reading"), templates ("use the weekly reset"), steps inside a task
 * ("pack for the trip with steps passport, charger and socks") and the weekly review.
 */
internal object Routines {

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val NEW_HABIT = r("""^\s*(?:please\s+)?(?:(?:can|could) you\s+)?(?:add|make|create|start|track|set up|new|begin)\s+(?:me\s+)?(?:a\s+)?(?:new\s+)?(?:daily\s+)?habit(?:\s+(?:to|of|for|called|named|:|-))?\s+(?<what>.+)$|^\s*(?:i want to|help me|i'?d like to)\s+(?:build|start|make|form|get into)\s+(?:a|the)\s+habit\s+of\s+(?<what2>.+)$|^\s*(?:track|start tracking)\s+(?<what3>.+?)\s+(?:as a habit|every day|daily)\s*$""")
    private val TICK = r("""\b(?:done|did|tick(?:ed)?(?: off)?|check(?:ed)?(?: off)?|mark(?:ed)?|completed?|finished|log(?:ged)?)\b""")
    private val REVIEW = r("""\b(?:review (?:my|the|this) week|weekly review|week(?:ly)? recap|how did (?:my|this|the) week go|how was my week|my week in review|recap (?:my|the|this) week|look back (?:at|on) (?:my|the|this) week)\b""")
    private val USE = r("""\b(?:use|apply|start|load|run|do|open|make)\b""")
    /** "…with steps a, b and c", "…, steps: a; b; c", "…: subtasks a, b". */
    private val STEPS = r("""(?:\s*[,:;-]\s*|\s+)(?:with\s+(?:the\s+)?(?:steps?|subtasks?|sub-tasks?)|(?:steps?|subtasks?|sub-tasks?)\s*[:\-])\s*(?<list>.+)$""")

    fun newHabit(text: String, today: LocalDate): Habit? {
        val m = NEW_HABIT.find(text.trim()) ?: return null
        val what = (m.groups["what"] ?: m.groups["what2"] ?: m.groups["what3"])?.value?.trim()?.trimEnd('.', '!') ?: return null
        val slots = Slots.read(what, today)
        val title = slots.title.ifBlank { what }.replaceFirstChar { it.uppercase() }
        val days = when (slots.repeat) {
            Slots.Rep.WEEKDAYS -> "1,2,3,4,5"
            Slots.Rep.WEEKLY -> slots.days.map { it.value }.sorted().joinToString(",")
            else -> ""
        }
        return Habit(title = title, days = days, remindAt = slots.start?.toString()?.take(5).orEmpty())
    }

    /** "Did my reading", "tick off drink water": the habit it names, if one does. */
    fun tick(text: String, habits: List<Habit>): Habit? {
        if (habits.isEmpty()) return null
        if (!TICK.containsMatchIn(text)) return saidDone(text, habits)
        val l = text.lowercase()
        return habits.filter { !it.inTrash }.sortedByDescending { it.title.length }.firstOrNull { h ->
            val t = h.title.lowercase()
            l.contains(t) || (r("""\bhabit\b""").containsMatchIn(l) && t.split(' ').filter { it.length > 3 }.any { l.contains(it) })
        }
    }

    /** The past of a habit's verb, the way people say it's done: "drink" → "drank", "walk" → "walked". */
    private val PAST = mapOf(
        "drink" to listOf("drank", "drunk"), "read" to listOf("read"), "run" to listOf("ran", "run"), "eat" to listOf("ate", "eaten"),
        "go" to listOf("went", "gone"), "do" to listOf("did", "done"), "write" to listOf("wrote", "written"), "take" to listOf("took", "taken"),
        "swim" to listOf("swam", "swum"), "sleep" to listOf("slept"), "make" to listOf("made"), "get" to listOf("got"), "drive" to listOf("drove", "driven"),
        "ride" to listOf("rode", "ridden"), "sing" to listOf("sang", "sung"), "speak" to listOf("spoke", "spoken"), "learn" to listOf("learned", "learnt"),
        "spend" to listOf("spent"), "keep" to listOf("kept"), "feed" to listOf("fed"), "buy" to listOf("bought"), "think" to listOf("thought"),
        "journal" to listOf("journaled", "journalled"), "stretch" to listOf("stretched"), "floss" to listOf("flossed"), "brush" to listOf("brushed"),
    )
    private fun pastOf(verb: String): List<String> = PAST[verb] ?: when {
        verb.endsWith("e") -> listOf(verb + "d")
        verb.length > 2 && verb.endsWith("y") && verb[verb.length - 2] !in "aeiou" -> listOf(verb.dropLast(1) + "ied")
        else -> listOf(verb + "ed", verb + verb.last() + "ed")
    }

    /**
     * "I drank water today", "I've meditated", "walked the dog" (7.6.10): a habit's own words, said
     * as done, with no "done" or "tick" in them. A one word habit ("Read") only counts when little
     * else is said, so "I read the contract" isn't taken for it.
     */
    private fun saidDone(text: String, habits: List<Habit>): Habit? {
        val l = text.lowercase().trim().trimEnd('.', '!')
        return habits.filter { !it.inTrash }.sortedByDescending { it.title.length }.firstOrNull { h ->
            val words = h.title.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }
            val verb = words.firstOrNull() ?: return@firstOrNull false
            val rest = words.drop(1).filter { it.length > 3 }
            val m = Regex("""^(?:i(?:'ve| have)?\s+)?(?:just\s+|already\s+)?(?:${pastOf(verb).joinToString("|") { Regex.escape(it) }})\b(.*)$""").find(l) ?: return@firstOrNull false
            val after = m.groupValues[1].trim()
            if (rest.isEmpty()) after.split(' ').filter { it.isNotBlank() }.size <= 2 else rest.all { after.contains(it) }
        }
    }

    fun template(text: String, templates: List<Template>): Template? {
        val l = text.lowercase()
        val named = templates.sortedByDescending { it.name.length }.firstOrNull { l.contains(it.name.lowercase()) } ?: return null
        return if (USE.containsMatchIn(text) || r("""\btemplate\b""").containsMatchIn(text)) named else null
    }

    fun wantsReview(text: String): Boolean = REVIEW.containsMatchIn(text)

    fun review(tasks: List<com.quadrant.core.data.Task>, events: List<com.quadrant.core.data.Event>, habits: List<Habit>, stats: Stats, today: LocalDate): String {
        val rv = WeeklyReview.build(tasks, events, habits, stats, today)
        return rv.title + "\n" + rv.text()
    }

    /** Splits "…with steps a, b and c" off a request: the request without it, and the steps. */
    fun steps(text: String): Pair<String, List<String>>? {
        val m = STEPS.find(text) ?: return null
        val items = m.groups["list"]!!.value.split(Regex("""\s*(?:,|;|\band then\b|\bthen\b|\band\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim().trimEnd('.') }.filter { it.isNotBlank() }
        if (items.isEmpty()) return null
        return text.substring(0, m.range.first).trim() to items.map { it.replaceFirstChar { c -> c.uppercase() } }
    }
}
