package com.quadrant.core.assist

import com.quadrant.core.data.Goal
import com.quadrant.core.data.Goals
import com.quadrant.core.data.Horizon
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate

/**
 * Goals in words (7.21.0): "my goal this quarter is to ship the portfolio", "new goal for the year: run
 * a half marathon", "goal: read 12 books"; "what are my goals?" lists them with how far along they are.
 * The horizon comes from the words (week, month, quarter, year), a quarter when none is said.
 */
object GoalTalk {
    private const val H = """(?:this |the |for (?:the |this )?|of the )?(?:year|quarter|month|week|q[1-4]|20\d\d)(?:'s)?"""
    private val NEW = listOf(
        Regex("""(?i)^(?:(?:my|our)\s+(?:main\s+|big\s+|one\s+)?goals?\s+(?:for\s+|this\s+)?(?:$H\s+)?(?:is|=)\s+(?:to\s+)?(.+))$"""),
        Regex("""(?i)^(?:(?:$H)\s*,?\s+my\s+goal\s+is\s+(?:to\s+)?(.+))$"""),
        Regex("""(?i)^(?:(?:please\s+)?(?:add|set|make|create|start)?\s*(?:a\s+|my\s+)?(?:new\s+)?(?:(?:year|quarter|month|week)(?:ly)?\s+)?goal(?:\s+for\s+$H)?\s*(?::|to\b|of\b)\s*(.+))$"""),
    )
    private val ASKS = Regex("""(?i)^(?:what (?:are|r) my goals|(?:show|list|open)(?: me)? my goals|my goals|how are my goals(?: going| doing)?|am i on track(?: with my goals)?)\s*[?.!]*$""")

    /** A goal made from [text], or null when it isn't one. */
    fun newGoal(text: String, today: LocalDate): Goal? {
        val t = text.trim().trimEnd('.', '!')
        val m = NEW.firstNotNullOfOrNull { it.matchEntire(t) } ?: return null
        val what = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.trimEnd('.', '!')
            ?.replace(Regex("""(?i)\s+(?:this|for the|by the end of the)\s+(?:year|quarter|month|week)$"""), "")
            ?.replaceFirstChar { it.uppercase() } ?: return null
        if (what.length < 3 || what.split(' ').size > 16) return null
        val horizon = Horizon.named(t) ?: Horizon.QUARTER
        return Goal(title = what, horizon = horizon.key, period = horizon.periodOf(today))
    }

    fun asks(text: String): Boolean = ASKS.matches(text.trim())

    /** The goals running now, each with how far along it is. */
    fun reply(goals: List<Goal>, tasks: List<Task>, today: LocalDate): String {
        val now = Goals.current(goals, today)
        if (now.isEmpty()) return "You haven't set any goals yet. Say something like “my goal this quarter is to ship my portfolio”, then link tasks to it from the task sheet."
        return buildString {
            append("Your goals right now:")
            Horizon.entries.forEach { h ->
                val these = now.filter { it.horizonOf == h }
                if (these.isNotEmpty()) {
                    append("\n## ").append(h.label).append('\n')
                    these.forEach { append("- ").append(it.title).append(" (").append(Goals.progress(it, goals, tasks).replaceFirstChar { c -> c.lowercase() }).append(")\n") }
                }
            }
            Goals.driftLine(goals, tasks, today)?.let { append("\n").append(it).append(". Link a task to it, or give one a day this week.") }
        }.trim()
    }
}
