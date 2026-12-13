package com.quadrant.core.data

/**
 * Quado's helpers that aren't core to the app (7.9.0, the user: "the ability to be disabled and enabled …
 * with most features that aren't core"). Each is on unless its key is in [Settings.helpersOff]. They are
 * listed together under Settings → Quado → Helpers, and Quado can turn them on or off ("turn off rhythm").
 */
enum class Helper(val key: String, val title: String, val blurb: String, val words: String) {
    PROMISES("promises", "Find my promises", "Quado notices things you said you'd do in your notes (\u201cI'll send Sam the deck by Friday\u201d) and offers them as tasks. Only your own notes, on this device; never a locked note.", "promises?|promise finder|commitments?"),
    STUCK("stuck", "Help with stuck tasks", "After a task has been pushed back three times, Quado offers to break it into steps, hand it off or let it go.", "stuck rescue|stuck tasks?"),
    WEEK_CHECK("weekCheck", "Say when a day is full", "When something lands on a day that's already close to full, Quado says so and offers a day with room.", "week check|full days?|day is full"),
    PLAN_OUT("planOut", "Offer to plan out deadlines", "A task with a deadline a few days off gets an offer to spread its steps over the days before it, and a nudge if a step slips.", "plan(?:ning)? (?:it )?out|back ?plan(?:ning)?|deadline planning"),
    RHYTHM("rhythm", "Learn my rhythm", "Quado learns when you tend to finish each kind of task, from your own ticks on this device, and Plan my day uses it. Off, nothing is learned.", "rhythm|productive hours|learn(?:ing)? when i"),
    BUDDY("buddy", "Focus buddy", "During a focus session Quado checks in once, halfway, and asks for the next small step at the end. Nothing leaves this device.", "focus buddy|body double|check ?ins?");

    /** The plan feature a helper belongs to (7.20.0); null for the ones on every plan. */
    val feature: Feature? get() = when (this) {
        PROMISES -> Feature.PROMISES
        WEEK_CHECK -> Feature.WEEK_CHECK
        PLAN_OUT -> Feature.BACK_PLAN
        RHYTHM -> Feature.PLAN_DAY
        BUDDY -> Feature.BUDDY
        STUCK -> null
    }
    companion object {
        fun fromKey(k: String): Helper? = entries.firstOrNull { it.key == k }
    }
}

fun Settings.helper(h: Helper): Boolean = h.key !in helpersOff.split(',').map { it.trim() }

/** [helpersOff] with [h] turned on or off. */
fun Settings.withHelper(h: Helper, on: Boolean): String {
    val off = helpersOff.split(',').map { it.trim() }.filter { it.isNotBlank() && it != h.key }
    return (if (on) off else off + h.key).joinToString(",")
}
