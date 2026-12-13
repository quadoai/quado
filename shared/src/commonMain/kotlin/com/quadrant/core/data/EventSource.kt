package com.quadrant.core.data

import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Everything the calendar shows: the user's events (with repeats expanded) plus the
 * generated calendars they've switched on. Holidays are computed per year and cached,
 * so scrolling through decades stays cheap.
 *
 * Events from hidden user calendars are dropped, and events without their own colour
 * pick up their calendar's colour here — so every view and widget just reads `event.color`.
 */
class EventSource(
    events: List<Event>,
    private val regions: Set<String>,
    calendars: List<UserCalendar> = emptyList(),
    /** Read only events from linked calendars ([LinkedCalendars]): the phone's own, or private links. */
    linked: List<Event> = emptyList(),
) {
    private val byId = calendars.associateBy { it.id }
    private val hidden = calendars.filter { !it.visible }.map { it.id }.toSet()
    private val events: List<Event> = events
        .filterNot { it.calendarId in hidden }
        .map { ev ->
            val cal = byId[ev.calendarId]
            if (ev.color.isBlank() && cal != null && cal.color.isNotBlank()) ev.copy(color = cal.color) else ev
        } + linked

    private val holidayCache = HashMap<Int, List<Event>>()

    private fun holidays(year: Int): List<Event> =
        if (regions.isEmpty()) emptyList()
        else holidayCache.getOrPut(year) { Holidays.forYear(regions, year) }

    fun on(date: LocalDate): List<Event> {
        val own = Dates.eventsOn(events, date)
        val gen = holidays(date.year).filter { it.date == date.toString() }
        return (gen + own).sortedWith(compareBy({ !it.allDay }, { it.time }))
    }

    fun between(from: LocalDate, to: LocalDate): List<Event> {
        val own = Dates.occurrencesBetween(events, from, to)
        val gen = (from.year..to.year).flatMap { holidays(it) }.filter { ev ->
            val d = Dates.parseIso(ev.date) ?: return@filter false
            !d.isBefore(from) && !d.isAfter(to)
        }
        return (gen + own).sortedWith(compareBy({ it.date }, { !it.allDay }, { it.time }))
    }

    fun countOn(date: LocalDate): Int = on(date).size
}
