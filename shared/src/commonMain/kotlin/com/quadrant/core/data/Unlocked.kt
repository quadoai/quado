package com.quadrant.core.data

/**
 * What the app says the moment Plus or Ultra comes on (7.3.0, the user: "a nice animation once
 * Ultra and Plus is unlocked"). Both apps show the same words over their own animation.
 */
object Unlocked {
    fun title(plan: Plan): String = "${plan.label} is yours"

    fun line(plan: Plan): String = when (plan) {
        Plan.ULTRA -> "Everything in Quado is open now. Here's what's new for you."
        Plan.PLUS -> "Quado helps with more now: promises, steps, meeting memory and the rest. Here's what's new for you."
        Plan.FREE -> ""
    }

    const val GO = "Let's go"

    /** True when [now] is a step up from [before]: the moment worth celebrating. */
    fun isStepUp(before: Plan?, now: Plan): Boolean = before != null && now.ordinal > before.ordinal
}
