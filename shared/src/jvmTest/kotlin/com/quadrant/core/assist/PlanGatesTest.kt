package com.quadrant.core.assist

import com.quadrant.core.data.Note
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Settings
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

/** The 2026-12-06 plans in Quado's answers: Plus and Ultra abilities say so on Free, and chat never switches the app lock. */
class PlanGatesTest {
    private val notes = listOf(Note(title = "Team meeting", body = "I'll send Kim the deck by Friday."))
    private fun ask(text: String, plan: Plan, settings: Settings = Settings()) = runBlocking {
        Quado.asPlan(plan) { Quado.plan(null, text, emptyList(), 15, notes = notes, settings = settings) }
    }

    @Test fun promisesArePlus() {
        assertTrue(ask("what did I promise?", Plan.FREE).reply.orEmpty().contains("comes with Plus"))
        assertTrue(ask("what did I promise?", Plan.PLUS).items.isNotEmpty())
    }

    @Test fun stepsArePlus() {
        assertTrue(ask("break it into steps", Plan.FREE).reply.orEmpty().contains("comes with Plus"))
    }

    @Test fun chatNeverSwitchesTheAppLock() {
        val on = ask("turn on the app lock", Plan.ULTRA)
        assertTrue(on.items.none { it.suggestion is Suggestion.ChangeSetting }, on.reply)
        val off = ask("turn off the app lock", Plan.ULTRA, Settings(appLock = true))
        assertTrue(off.items.none { it.suggestion is Suggestion.ChangeSetting }, off.reply)
    }
}
