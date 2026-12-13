package com.quadrant.core.assist

import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertTrue

/** 7.18.3: the free stretch has its own heading, so it never reads as the last overdue point. */
class BriefReplyTest {
    private val wed = LocalDate(2026, 12, 2)

    @Test fun freeTimeHasItsOwnHeading() {
        val late = Task(text = "Lab report", quadrant = Quadrant.SCHEDULE.id, dueDate = "2026-12-01")
        val r = Brief.reply(wed, LocalTime(9, 0), listOf(late), emptyList(), emptyList(), "Sam", "08:00", "21:00")
        assertTrue(r.indexOf("## Still open") in 0 until r.indexOf("## Free time"), r)
        assertTrue(r.substringAfter("## Free time\n").startsWith("- Free from"), r)
    }

    @Test fun clearDayLineComesBeforeTheList() {
        val r = Brief.reply(wed, LocalTime(9, 0), emptyList(), emptyList(), emptyList(), "", "08:00", "21:00")
        assertTrue(r.indexOf("A clear day") < r.indexOf("## Free time"), r)
    }
}
