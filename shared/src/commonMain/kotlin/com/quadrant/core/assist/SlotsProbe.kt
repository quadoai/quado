package com.quadrant.core.assist
import com.quadrant.core.time.*

/** A public door onto [Slots] for tools that test the reading (it stays internal to the app). */
object SlotsProbe {
    data class R(
        val title: String, val date: kotlinx.datetime.LocalDate?, val start: kotlinx.datetime.LocalTime?, val end: kotlinx.datetime.LocalTime?,
        val durationMin: Int?, val reminderMin: Int?, val allDay: Boolean, val repeat: String? = null, val days: List<kotlinx.datetime.DayOfWeek> = emptyList(),
    )
    fun signals(text: String): String = Refine.readAll(text, kotlinx.datetime.LocalDate.now()).toString()
    fun read(text: String, today: kotlinx.datetime.LocalDate = kotlinx.datetime.LocalDate.now()): R =
        Slots.read(text, today).let { R(it.title, it.date, it.start, it.end, it.durationMin, it.reminderMin, it.allDay, it.repeat?.name, it.days) }
}
