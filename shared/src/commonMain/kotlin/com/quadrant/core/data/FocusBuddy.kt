package com.quadrant.core.data

/**
 * The focus buddy (7.21.0, Ultra): a private body double. People with ADHD lean on another person more
 * than on any tool ("a person, unlike a reminder, cannot be dismissed"), so during a session Quado checks
 * in once, halfway, and at the end asks for the next small step instead of grading the session. Warm,
 * never scolding; a drift is normal and coming back is the point. Off in Settings → Quado → Helpers.
 */
object FocusBuddy {
    /** Whether a session of [minutes] on this plan, with these settings, gets the buddy. */
    fun on(settings: Settings, minutes: Int): Boolean =
        minutes >= 10 && settings.helper(Helper.BUDDY) && com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(Feature.BUDDY)

    /** When the halfway check in comes. */
    fun halfwayAt(startAt: Long, minutes: Int): Long = startAt + minutes * 30_000L

    private val HALF = listOf(
        "Halfway there. Still with %s? If you drifted, that's normal: pick it back up with one small step.",
        "Half done. How's %s going? Wandered off? Coming back is the whole skill.",
        "Halfway. You're doing %s. Stretch, sip some water, and keep going.",
    )

    /** The halfway line: a gentle check, never a scold. [n] varies the wording session to session. */
    fun halfway(task: String, n: Int): String = HALF[n.mod(HALF.size)].replace("%s", if (task.isBlank()) "it" else "\u201c${task.trim()}\u201d")

    /** The end of session line: what was done, and an ask for the next small step. */
    fun debrief(task: String, minutes: Int): String =
        if (task.isBlank()) "$minutes minutes of focus. What's the next small step? Take a break first."
        else "$minutes minutes on “${task.trim()}”. What's the next small step? Take a break first."
}
