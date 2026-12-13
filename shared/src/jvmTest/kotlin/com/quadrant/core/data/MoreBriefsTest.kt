package com.quadrant.core.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** More briefs (7.18.1): the stored list round trips, the next one is the soonest, and a brief about tomorrow reads tomorrow. */
class MoreBriefsTest {
    private val base = Settings(morningSummary = true, morningSummaryTime = "07:30", autoBriefDays = "", userName = "Sam")

    @Test fun roundTripsAndDropsJunk() {
        val slots = listOf(AutoBrief.Slot("18:00", "", AutoBrief.Cover.TOMORROW), AutoBrief.Slot("17:00", "7", AutoBrief.Cover.WEEK))
        val key = AutoBrief.moreKey(slots)
        assertEquals(slots, AutoBrief.more(base.copy(moreBriefs = key)))
        assertEquals(slots, AutoBrief.more(base.copy(moreBriefs = "$key;nonsense;25:99|x|today")))
        assertEquals("Every day at 6 PM · Tomorrow", slots[0].line.replace(" ", " "))
    }

    @Test fun nextIsTheSoonest() {
        val s = base.copy(moreBriefs = AutoBrief.moreKey(listOf(AutoBrief.Slot("18:00", "", AutoBrief.Cover.TOMORROW), AutoBrief.Slot("12:00", "", AutoBrief.Cover.TODAY))))
        val wed = LocalDate(2026, 12, 2)
        assertEquals(-1 to wed.atTime(7, 30), AutoBrief.nextAny(s, wed.atTime(6, 0)))
        assertEquals(1 to wed.atTime(12, 0), AutoBrief.nextAny(s, wed.atTime(9, 0)))
        assertEquals(0 to wed.atTime(18, 0), AutoBrief.nextAny(s, wed.atTime(13, 0)))
        assertEquals(-1 to wed.plusDays(1).atTime(7, 30), AutoBrief.nextAny(s, wed.atTime(19, 0)))
        assertNull(AutoBrief.nextAny(s.copy(morningSummary = false), wed.atTime(6, 0)))
    }

    @Test fun sameMinuteBriefsBothCome() {
        // 7.18.3 review: one shared alarm dropped a second brief at the same minute; each now has its own time.
        val s = base.copy(moreBriefs = AutoBrief.moreKey(listOf(AutoBrief.Slot("07:30", "", AutoBrief.Cover.WEEK))))
        val wed = LocalDate(2026, 12, 2)
        assertEquals(mapOf(-1 to wed.atTime(7, 30), 0 to wed.atTime(7, 30)), AutoBrief.nextAll(s, wed.atTime(6, 0)).toMap())
    }

    @Test fun tomorrowBriefReadsTomorrow() {
        val wed = LocalDate(2026, 12, 2)
        val s = base.copy(moreBriefs = AutoBrief.moreKey(listOf(AutoBrief.Slot("18:00", "", AutoBrief.Cover.TOMORROW))))
        val tasks = listOf(Task(text = "Essay", quadrant = Quadrant.DO.id, dueDate = "2026-12-03"), Task(text = "Laundry", quadrant = Quadrant.SCHEDULE.id, dueDate = "2026-12-02"))
        val events = listOf(Event(title = "Dentist", date = "2026-12-03", time = "09:00"))
        val b = AutoBrief.buildFor(s, 0, tasks, events, emptyList(), wed, LocalTime(18, 0))!!
        assertTrue(b.headline.startsWith("Tomorrow:"), b.headline)
        assertTrue(b.lines.any { it.kind == AutoBrief.Kind.EVENT && it.text == "Dentist" })
        assertTrue(b.lines.any { it.kind == AutoBrief.Kind.DUE && it.text == "Essay" })
        assertTrue(b.lines.any { it.label == "From today" && it.text == "Laundry" })
        assertTrue(b.title.startsWith("Good evening"))
    }
}
