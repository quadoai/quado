package com.quadrant.core.assist

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 7.21.1: the two Eisenhower questions answered in words pick the box, and leave the name clean. */
class EisenhowerWordsTest {
    private val day = LocalDate(2026, 12, 6)
    private fun read(t: String) = Slots.read(t, day).let { it.title to it.box }

    @Test fun answersPickTheBox() {
        assertEquals("Plan the Lisbon trip" to "schedule", read("Plan the Lisbon trip, important but not urgent"))
        assertEquals("Book the dentist" to "schedule", read("Book the dentist Friday, important not urgent"))
        assertEquals("Ask Kim for the slides" to "delegate", read("Ask Kim for the slides by Tuesday, urgent but not important"))
        assertEquals("Sort old photos" to "eliminate", read("Sort old photos, not urgent or important"))
        assertEquals("Read the article" to "eliminate", read("Read the article, neither urgent nor important"))
        assertEquals("Finish the report" to "do", read("Finish the report, it's important and urgent"))
    }

    @Test fun aLoneNotLeavesNoWordsBehind() {
        assertEquals("Call the bank", read("Call the bank, it's not urgent").first)
        assertNull(read("Call the bank, it's not urgent").second)
        assertEquals("Water the plants", read("Water the plants, not important").first)
    }
}
