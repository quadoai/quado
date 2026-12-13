package com.quadrant.core.data

import com.quadrant.core.assist.GoalTalk
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Goals that roll down (7.21.0). */
class GoalsTest {
    private val wed = LocalDate(2026, 12, 9)

    @Test fun periodsPerHorizon() {
        assertEquals("2026", Horizon.YEAR.periodOf(wed))
        assertEquals("2026-Q4", Horizon.QUARTER.periodOf(wed))
        assertEquals("2026-12", Horizon.MONTH.periodOf(wed))
        assertEquals("2026-12-07", Horizon.WEEK.periodOf(wed), "a week is named by its Monday")
    }

    @Test fun goalsInWords() {
        val q = GoalTalk.newGoal("my goal this quarter is to ship my portfolio", wed)!!
        assertEquals("Ship my portfolio", q.title); assertEquals("quarter", q.horizon); assertEquals("2026-Q4", q.period)
        assertEquals("year", GoalTalk.newGoal("New goal for the year: run a half marathon", wed)!!.horizon)
        assertEquals("Read 12 books", GoalTalk.newGoal("goal: read 12 books", wed)!!.title)
        assertEquals("week", GoalTalk.newGoal("this week, my goal is to finish the essay draft", wed)!!.horizon)
        assertNull(GoalTalk.newGoal("buy goal posts for the garden", wed))
        assertNull(GoalTalk.newGoal("the goal of the meeting is unclear", wed))
        assertTrue(GoalTalk.asks("what are my goals?"))
    }

    @Test fun progressCountsTasksOfGoalsUnderneath() {
        val year = Goal(id = "y", title = "Get fit", horizon = "year", period = "2026")
        val week = Goal(id = "w", title = "Run 3 times", horizon = "week", period = "2026-12-07", parentId = "y")
        val tasks = listOf(Task(text = "Run", quadrant = Quadrant.DO.id, goalId = "w", done = true), Task(text = "Run again", quadrant = Quadrant.DO.id, goalId = "w"))
        assertEquals("1 of 2 done", Goals.progress(year, listOf(year, week), tasks))
        assertEquals(listOf("y", "w"), Goals.current(listOf(week, year), wed).map { it.id }, "biggest first")
    }

    @Test fun driftIsAGoalNothingThisWeekMoves() {
        val g = Goal(id = "g", title = "Ship portfolio", horizon = "quarter", period = "2026-Q4")
        assertEquals("Nothing this week moves “Ship portfolio”", Goals.driftLine(listOf(g), emptyList(), wed))
        val dueFriday = Task(text = "Write case study", quadrant = Quadrant.SCHEDULE.id, goalId = "g", dueDate = "2026-12-11")
        assertNull(Goals.driftLine(listOf(g), listOf(dueFriday), wed))
        val nextMonth = dueFriday.copy(dueDate = "2027-01-05")
        assertTrue(Goals.drift(listOf(g), listOf(nextMonth), wed).isNotEmpty())
    }

    @Test fun roundTrip() {
        val g = Goal(title = "Learn Spanish", horizon = "year", period = "2027", parentId = "p", done = true)
        assertEquals(listOf(g), Goals.decode(Goals.encode(listOf(g))))
        val t = Task(text = "Duolingo", quadrant = Quadrant.DO.id, goalId = g.id, spentMin = 25)
        assertEquals(t, Json.decodeTasks(Json.encodeTasks(listOf(t))).single())
    }
}
