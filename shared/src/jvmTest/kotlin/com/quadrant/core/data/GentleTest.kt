package com.quadrant.core.data

import com.quadrant.core.assist.AppControl
import com.quadrant.core.assist.Rhythm
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kind accounting and learned pace (7.21.0). */
class GentleTest {
    private val wed = LocalDate(2026, 12, 9)

    @Test fun anEasyDayPausesAStreakInsteadOfBreakingIt() {
        val h = Habit(title = "Walk", done = listOf("2026-12-06", "2026-12-07", "2026-12-09"))
        assertEquals(1, h.streak(wed, rest = emptySet()), "missing Tuesday breaks it")
        assertEquals(3, h.streak(wed, rest = setOf("2026-12-08")), "an easy Tuesday pauses it")
        assertEquals(3, h.best(rest = setOf("2026-12-08")))
    }

    @Test fun easyDaysAreKeptForSixtyDays() {
        val s = Settings(restDays = "2026-09-01,2026-12-01")
        val v = Gentle.withEasy(s, wed, true)
        assertEquals("2026-12-01,2026-12-09", v)
        assertTrue(Gentle.isEasy(s.copy(restDays = v), wed))
        assertFalse(Gentle.isEasy(s.copy(restDays = Gentle.withEasy(s.copy(restDays = v), wed, false)), wed))
    }

    @Test fun carryOverAsksOnceADayAboutOpenTasksFromBefore() {
        val old = Task(text = "Essay", quadrant = Quadrant.DO.id, dueDate = "2026-12-07")
        val done = old.copy(id = "d", done = true)
        val today = old.copy(id = "t", dueDate = "2026-12-09")
        val tasks = listOf(old, done, today)
        assertEquals(listOf(old), Gentle.carried(tasks, wed))
        assertTrue(Gentle.asksToday(Settings(), tasks, wed))
        assertFalse(Gentle.asksToday(Settings(carryAskedOn = "2026-12-09"), tasks, wed))
        assertEquals("Since Mon", Gentle.since("2026-12-07", wed))
        assertTrue(Gentle.since("2026-11-20", wed).startsWith("Since Nov"))
    }

    @Test fun theEasyPlanKeepsToThree() {
        val tasks = listOf(
            Task(text = "Later thing", quadrant = Quadrant.SCHEDULE.id),
            Task(text = "Pay rent", quadrant = Quadrant.DO.id, dueDate = "2026-12-09"),
        )
        val events = listOf(Event(title = "Class", date = "2026-12-09", time = "10:00"), Event(title = "Lab", date = "2026-12-09", time = "14:00"), Event(title = "Call", date = "2026-12-09", time = "16:00"))
        val habits = listOf(Habit(title = "Water plants"))
        val three = Gentle.baseline(tasks, events, habits, wed)
        assertEquals(3, three.size)
        assertTrue(three[0].endsWith("Class") && three[1].endsWith("Lab"), three.toString())
        assertEquals("Pay rent", three[2])
    }

    @Test fun focusCountsComebacks() {
        val one = Gentle.focusDayAfter("", wed)
        assertEquals("2026-12-09|1", one)
        assertNotNull(Gentle.comeback(one, wed))
        assertNull(Gentle.comeback("2026-12-08|4", wed), "yesterday's count doesn't carry")
        assertEquals("2026-12-09|2", Gentle.focusDayAfter(one, wed))
    }

    @Test fun quadoHearsAnEasyDay() {
        val s = Settings()
        for (said in listOf("I'm having a rough day", "low battery day", "take it easy today", "easy day", "I'm exhausted today")) {
            val rq = AppControl.read(said, s, desktop = false)
            assertTrue(rq is AppControl.Request.Set && rq.change.key == "restDays", "$said → $rq")
        }
        for (said in listOf("Easy day at the beach on Saturday", "plan a rough draft day")) {
            val rq = AppControl.read(said, s, desktop = false)
            assertFalse(rq is AppControl.Request.Set && rq.change.key == "restDays", "$said → $rq")
        }
    }

    @Test fun paceIsLearnedFromFocusTimeOnFinishedTasks() {
        fun done(text: String, est: Int, spent: Int) = Task(text = text, quadrant = Quadrant.DO.id, durationMin = est, spentMin = spent, done = true, completedAt = 1_765_000_000_000)
        val tasks = listOf(done("Write intro", 30, 45), done("Write essay", 60, 90), done("Draft report", 40, 60), done("Call mum", 10, 10), done("Email Sam", 10, 10))
        val p = Rhythm.learn(tasks)
        assertEquals(1.5, p.paceFor("Write the summary")!!, 0.01)
        assertEquals(90, p.paced("Write the summary", 60))
        assertNotNull(p.paceLine("Write the summary"))
        assertEquals(60, Rhythm.learn(tasks.take(2)).paced("Write the summary", 60), "two finishes are too few")
    }
}
