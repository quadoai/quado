package com.quadrant.core.data

import com.quadrant.core.assist.Suggestion
import com.quadrant.core.ics.Ics
import com.quadrant.core.json.JSONObject
import com.quadrant.core.sync.Remote
import com.quadrant.core.sync.Sync
import com.quadrant.core.time.AgendaRow
import com.quadrant.core.time.Dates
import com.quadrant.core.time.buildAgendaRows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The data, sync, calendar file and repeat fixes from the 2026-12-05 bug hunt, one check each. */
class BugHuntDataTest {
    private class MemStore : Store {
        val data = MutableStateFlow<Map<String, String>>(emptyMap())
        override fun watch(key: String): Flow<String?> = data.map { it[key] }
        override suspend fun read(key: String) = data.value[key]
        override suspend fun write(key: String, value: String?) { data.value = if (value == null) data.value - key else data.value + (key to value) }
        override suspend fun update(key: String, block: (String?) -> String?) = write(key, block(data.value[key]))
    }

    private class MemRemote : Remote {
        var file: String? = null
        var writes = 0
        override fun read(name: String) = file
        override fun write(name: String, body: String) { file = body; writes++ }
        override fun check(): Result<Unit> = Result.success(Unit)
    }

    /** Runs [block] with this JVM's zone (and so kotlinx's system zone) set to [id]. */
    private fun <T> inZone(id: String, block: () -> T): T {
        val was = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(id))
        try { return block() } finally { java.util.TimeZone.setDefault(was) }
    }

    private fun ics(vararg lines: String) = (listOf("BEGIN:VCALENDAR", "BEGIN:VEVENT", "UID:u1", "SUMMARY:Thing") + lines + listOf("END:VEVENT", "END:VCALENDAR")).joinToString("\r\n")

    // S1
    @Test fun aRestoreDigsUpGravesAndWinsTheNextSync() = runBlocking {
        val c = Content(MemStore())
        val t = Task(text = "Pay rent", quadrant = TODO_LIST, updatedAt = 1000L)
        c.addTask(t)
        val backup = c.exportAll()
        c.deleteTaskForever(t.id)
        assertTrue(t.id in c.graves())
        assertTrue(c.importAll(backup))
        assertFalse(t.id in c.graves(), "the restored task has no grave")
        assertTrue(c.allTasksNow().single().updatedAt > 1000L, "and is stamped now")
        val remote = MemRemote()
        Sync.run(c, remote, "d1")
        assertEquals(listOf("Pay rent"), c.allTasksNow().map { it.text }, "so the next sync keeps it")
    }

    // S2
    @Test fun twoDevicesStopUploadingOnceTheyAgree() = runBlocking {
        val a = Content(MemStore()); val b = Content(MemStore())
        val remote = MemRemote()
        a.addTask(Task(id = "z", text = "Z", quadrant = TODO_LIST)); a.addTask(Task(id = "y", text = "Y", quadrant = TODO_LIST))
        b.addTask(Task(id = "x", text = "X", quadrant = TODO_LIST))
        // Same id, same stamp, different words: both must settle on one.
        a.addNote(Note(id = "n", title = "Mine", body = "", updatedAt = 5L)); b.addNote(Note(id = "n", title = "Theirs", body = "", updatedAt = 5L))
        repeat(3) { Sync.run(a, remote, "a"); Sync.run(b, remote, "b") }
        val before = remote.writes
        repeat(3) { Sync.run(a, remote, "a"); Sync.run(b, remote, "b") }
        assertEquals(before, remote.writes, "agreed devices don't upload again")
        assertEquals(a.allNotesNow().single().title, b.allNotesNow().single().title)
    }

    // S3, S4
    @Test fun undoRestampsAndTakesTheLinkedEventBack() = runBlocking {
        val c = Content(MemStore())
        val t = Task(text = "Essay", quadrant = TODO_LIST, dueDate = "2026-12-10", dueTime = "10:00")
        c.saveTaskWithCalendar(t, linkToCalendar = true)
        val before = c.allTasksNow().single()
        val move = Suggestion.RescheduleTask(before, LocalDate(2026, 12, 12), null, "")
        c.perform(move)
        assertEquals("2026-12-12", c.allEventsNow().single().date)
        Thread.sleep(2)
        c.undo(move)
        val after = c.allTasksNow().single()
        assertEquals("2026-12-10", after.dueDate)
        assertEquals("2026-12-10", c.allEventsNow().single().date, "the event moves back with it")
        assertTrue(after.updatedAt > before.updatedAt, "the undone copy is newer, so sync keeps it")
    }

    // S21, S22
    @Test fun countsAndPrivateSettings() = runBlocking {
        val c = Content(MemStore())
        c.addEvents(listOf(Event(title = "A", date = "2026-12-10", time = "09:00"), Event(title = "B", date = "2026-12-11", time = "09:00")))
        assertEquals(2, c.stats.first().eventsCreated)
        c.editSettings { it.copy(appLock = true, deviceName = "Laptop") }
        assertFalse(c.unlocks("anything"), "a lock with no password never opens for any password")
        val settings = JSONObject(c.exportAll()).getJSONObject("settings")
        assertFalse(settings.has("appLock") || settings.has("deviceName") || settings.has("syncKinds"))
    }

    // S6, S7, S8
    @Test fun repeatRulesAreReadToTheRightDays() = inZone("America/New_York") {
        // UNTIL in UTC early on the 31st is still the 30th in New York.
        val until = Ics.import(ics("DTSTART:20261201T150000Z", "RRULE:FREQ=DAILY;UNTIL=20261231T045959Z")).single()
        assertEquals("2026-12-30", until.repeatUntil)
        // Monday 8am in Tokyo is Sunday evening in New York: the series repeats on Sundays here.
        val tokyo = Ics.import(ics("DTSTART;TZID=Asia/Tokyo:20261207T080000", "RRULE:FREQ=WEEKLY;BYDAY=MO,WE")).single()
        assertEquals("2026-12-06", tokyo.date)
        assertEquals("2,7", tokyo.repeatDays)
        // Rules Quado has no field for come in once, never on wrong days.
        assertEquals(Repeat.NONE.key, Ics.import(ics("DTSTART:20261208T090000", "RRULE:FREQ=MONTHLY;BYDAY=2TU")).single().repeat)
        assertEquals(Repeat.NONE.key, Ics.import(ics("DTSTART:20261231T090000", "RRULE:FREQ=MONTHLY;BYMONTHDAY=-1")).single().repeat)
        assertEquals(Repeat.YEARLY.key, Ics.import(ics("DTSTART:20261225T090000", "RRULE:FREQ=YEARLY;BYMONTH=12;BYMONTHDAY=25")).single().repeat)
    }

    // S9, S26, S23
    @Test fun spansDurationsAndOutlookZones() = inZone("America/New_York") {
        val days = Ics.import(ics("DTSTART;VALUE=DATE:20261208", "DTEND;VALUE=DATE:20261211"))
        assertEquals(listOf("2026-12-08", "2026-12-09", "2026-12-10"), days.map { it.date })
        assertEquals(3, days.map { it.sourceUid }.toSet().size, "each day is found again on its own")
        assertEquals(3, LinkedCalendars.events(ics("DTSTART;VALUE=DATE:20261208", "DTEND;VALUE=DATE:20261211"), "Work", "k").map { it.id }.toSet().size)
        assertEquals(24 * 60, Ics.import(ics("DTSTART:20261208T090000", "DURATION:PT30H")).single().durationMin)
        assertEquals(24 * 60, Ics.import(ics("DTSTART:20261208T090000", "DTEND:20261209T150000")).single().durationMin)
        val outlook = Ics.import(ics("DTSTART;TZID=\"(UTC-08:00) Pacific Time (US & Canada)\":20261208T090000", "DTEND;TZID=\"(UTC-08:00) Pacific Time (US & Canada)\":20261208T100000")).single()
        assertEquals("12:00", outlook.time)
    }

    // S12, S24
    @Test fun exportKeepsRemindersUidsAndLineBreaks() {
        val e = Event(title = "Call", date = "2026-12-08", time = "09:00", notes = "a\r\nb\rc", reminderMin = 15, sourceUid = "abc@google.com")
        val out = Ics.export(listOf(e))
        assertTrue("UID:abc@google.com\r\n" in out)
        assertTrue("DESCRIPTION:a\\nb\\nc\r\n" in out)
        assertTrue("TRIGGER:-PT15M" in out)
        assertTrue(Regex("""DTSTAMP:\d{8}T\d{6}Z""").containsMatchIn(out))
        assertEquals(15, Ics.import(out).single().reminderMin)
    }

    // S13
    @Test fun anEventPastMidnightIsNotPastAllDay() {
        val late = Event(title = "Late", date = "2026-12-08", time = "23:00", durationMin = 120)
        val row = buildAgendaRows(listOf(late), isToday = true, nowHHMM = "10:00").filterIsInstance<AgendaRow.EventRow>().single()
        assertFalse(row.isPast)
    }

    // S14, S15, S16, S17
    @Test fun repeatsLandOnTheRightDays() {
        val twoYears = Event(title = "Checkup", date = "2026-03-01", time = "09:00", repeat = Repeat.YEARLY.key, repeatEvery = 2)
        assertEquals("2028-03-01", Dates.nextOccurrence(twoYears, LocalDate(2026, 3, 2))?.date)
        val far = Event(title = "Later", date = "2029-01-01", time = "09:00", repeat = Repeat.YEARLY.key)
        assertEquals("2029-01-01", Dates.nextOccurrence(far, LocalDate(2026, 12, 5))?.date)

        val locale = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.US) // Sunday first
        try {
            val fortnight = Event(title = "F", date = "2026-12-06", time = "09:00", repeat = Repeat.WEEKLY.key, repeatEvery = 2, repeatDays = "1,7")
            val on = Dates.occurrencesBetween(listOf(fortnight), LocalDate(2026, 12, 6), LocalDate(2026, 12, 20)).map { it.date }
            assertEquals(listOf("2026-12-06", "2026-12-14", "2026-12-20"), on, "weeks start on Monday whatever the locale")
        } finally { java.util.Locale.setDefault(locale) }

        val weekdays = Event(title = "W", date = "2026-12-07", time = "09:00", repeat = Repeat.WEEKDAYS.key, repeatEvery = 2)
        val wd = Dates.occurrencesBetween(listOf(weekdays), LocalDate(2026, 12, 7), LocalDate(2026, 12, 20))
        assertEquals(5, wd.size, "every 2 weeks skips the second week")

        val own = Event(title = "Rent", date = "2026-10-31", time = "09:00", repeat = Repeat.MONTHLY.key)
        assertNotNull(Dates.occurrencesBetween(listOf(own), LocalDate(2026, 11, 1), LocalDate(2026, 11, 30)).singleOrNull { it.date == "2026-11-30" })
        val imported = own.copy(sourceUid = "x@y")
        assertTrue(Dates.occurrencesBetween(listOf(imported), LocalDate(2026, 11, 1), LocalDate(2026, 11, 30)).isEmpty(), "a file's series skips a month without its day")
        assertEquals("2026-12-31", Dates.nextOccurrence(imported, LocalDate(2026, 11, 1))?.date)
    }

    // S25
    @Test fun ukChristmasSubstituteDays() {
        fun xmas(y: Int) = Holidays.forYear(setOf("uk"), y).filter { it.title == "Christmas Day" || it.title == "Boxing Day" }.associate { it.title to it.date }
        assertEquals(mapOf("Christmas Day" to "2021-12-27", "Boxing Day" to "2021-12-28"), xmas(2021))
        assertEquals(mapOf("Christmas Day" to "2022-12-27", "Boxing Day" to "2022-12-26"), xmas(2022))
        assertEquals(mapOf("Christmas Day" to "2026-12-25", "Boxing Day" to "2026-12-28"), xmas(2026))
        assertEquals(mapOf("Christmas Day" to "2025-12-25", "Boxing Day" to "2025-12-26"), xmas(2025))
    }

    // S11
    @Test fun anAllDayEventFromTheToolsExports() = runBlocking {
        val c = Content(MemStore())
        com.quadrant.core.connect.QuadoTools.call("add_event", JSONObject().put("title", "Trip").put("date", "2026-12-20").put("all_day", true), c)
        val e = c.allEventsNow().single()
        assertEquals("00:00", e.time); assertEquals(24 * 60, e.durationMin)
        assertTrue("DTSTART;VALUE=DATE:20261220" in Ics.export(listOf(e)))
    }

    // S5
    @Test fun aMissingWebDavFolderIsSaidPlainly() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> ex.sendResponseHeaders(404, -1); ex.close() }
        server.start()
        try {
            val r = com.quadrant.core.sync.WebDavRemote("http://127.0.0.1:${server.address.port}", "", "").check()
            assertTrue(r.exceptionOrNull()?.message.orEmpty().startsWith("Make a folder named \"quadrant\""), r.exceptionOrNull()?.message)
        } finally { server.stop(0) }
    }
}
