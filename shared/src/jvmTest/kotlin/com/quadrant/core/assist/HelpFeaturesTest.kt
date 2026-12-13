package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The four helpers of 7.9.0: stuck rescue, the week check, back planning and rhythm. */
class HelpFeaturesTest {
    private val today = LocalDate(2026, 11, 23)

    @Test fun movesCountOnlyWhenTheDayGoesLater() {
        val t = Task(text = "Write the report", quadrant = "do", dueDate = "2026-11-24")
        val later = Stuck.counted(t, t.copy(dueDate = "2026-11-25"))
        assertEquals(1, later.moves)
        assertEquals(0, Stuck.counted(t, t.copy(dueDate = "2026-11-23")).moves)
        assertEquals(0, Stuck.counted(t.copy(dueDate = ""), t.copy(dueDate = "2026-11-25")).moves)
        val thrice = (1..3).fold(t) { acc, i -> Stuck.counted(acc, acc.copy(dueDate = "2026-11-2${4 + i}")) }
        assertEquals(3, thrice.moves)
        assertEquals(listOf(thrice), Stuck.of(listOf(thrice, t)))
        assertTrue(Stuck.of(listOf(thrice.copy(movesSeen = 3))).isEmpty(), "kept stays quiet until it moves again")
        assertNotNull(Stuck.clause(thrice))
    }

    @Test fun aFullDaySaysSoAndOffersARoomyOne() {
        val workshop = Event(title = "Workshop", date = "2026-11-24", time = "08:00", durationMin = 12 * 60)
        val check = Capacity.check(LocalDate(2026, 11, 24), 60, emptyList(), listOf(workshop), "08:00", "21:00", today)
        assertNotNull(check)
        assertTrue(check.first.startsWith("Heads up: tomorrow already has 12 hours"), check.first)
        assertEquals(LocalDate(2026, 11, 25), check.second)
        assertNull(Capacity.check(LocalDate(2026, 11, 25), 60, emptyList(), listOf(workshop), "08:00", "21:00", today))
    }

    @Test fun backPlanSpreadsStepsBeforeTheDeadline() {
        val essay = Task(text = "Hand in the history essay", quadrant = "do", dueDate = "2026-12-03", deadline = "2026-12-03")
        assertTrue(BackPlan.canPlan(essay, today))
        val steps = BackPlan.plan(essay, today, listOf(essay), emptyList(), "08:00", "21:00")
        assertEquals(listOf("History essay: Outline", "History essay: First draft", "History essay: Revise", "History essay: Final read through"), steps.map { it.text })
        assertTrue(steps.all { it.dueDate >= "2026-11-23" && it.dueDate < "2026-12-03" && it.planFor == essay.id })
        assertEquals(steps.map { it.dueDate }.sorted(), steps.map { it.dueDate }, "in order")
        // The outline slipped: what's left moves over the days still before the deadline.
        val later = LocalDate(2026, 11, 30)
        val slipped = steps.mapIndexed { i, s -> if (i == 0) s.copy(dueDate = "2026-11-24") else s }
        assertEquals(listOf(essay), BackPlan.behind(slipped + essay, later))
        val moved = BackPlan.respread(essay, slipped + essay, emptyList(), later, "08:00", "21:00")
        assertEquals(4, moved.size)
        assertTrue(moved.values.all { it >= later && it < LocalDate(2026, 12, 3) })
        assertTrue(!BackPlan.canPlan(essay.copy(deadline = "2026-11-24", dueDate = "2026-11-24"), today), "too soon")
    }

    @Test fun rhythmLearnsWhenThingsGetDone() {
        val zone = TimeZone.currentSystemDefault()
        fun done(title: String, hour: Int, day: Int) = Task(text = title, quadrant = "do", done = true,
            completedAt = LocalDateTime(2026, 11, day, hour, 10).toInstant(zone).toEpochMilliseconds())
        val few = Rhythm.learn(listOf(done("Write the intro", 9, 2)))
        assertTrue(Rhythm.reply(few).startsWith("I learn your rhythm"))
        val tasks = (1..6).map { done("Write chapter $it", 9 + it % 2, it) } + (1..6).map { done("Call the bank $it", 15, it + 6) }
        val p = Rhythm.learn(tasks)
        assertEquals(Rhythm.Part.MORNING, p.part(Rhythm.Kind.WRITING))
        assertEquals(Rhythm.Part.AFTERNOON, p.part(Rhythm.Kind.MESSAGES))
        assertTrue(p.suits("Draft the essay", 9 * 60))
        assertTrue(!p.suits("Draft the essay", 15 * 60))
        assertTrue(Rhythm.reply(p).contains("Writing: in the morning"))
        assertTrue(Rhythm.asks("when am I most productive?"))
    }
}
