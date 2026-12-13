package com.quadrant.core.data

import com.quadrant.core.time.Dates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkedCalendarsTest {
    private val ics = """
        BEGIN:VCALENDAR
        X-WR-CALNAME:Work
        BEGIN:VEVENT
        UID:abc@google.com
        SUMMARY:Standup
        DTSTART:20261207T150000Z
        DTEND:20261207T151500Z
        DESCRIPTION:Join https://meet.google.com/xyz-abcd-efg
        BEGIN:VALARM
        TRIGGER:-PT30M
        END:VALARM
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    @Test fun linkEventsAreTaggedQuietAndReadOnly() {
        val name = LinkedCalendars.nameOf(ics, "https://calendar.google.com/x/basic.ics")
        assertEquals("Work", name)
        val e = LinkedCalendars.events(ics, name, "k1").single()
        assertEquals("lk:k1:abc@google.com", e.id)
        assertTrue(LinkedCalendars.isLinked(e) && e.isGenerated)
        assertEquals("Work", LinkedCalendars.name(e.category))
        assertEquals(Reminder.NONE, e.reminderMin)
        assertEquals("https://meet.google.com/xyz-abcd-efg", LinkedCalendars.meetingLink(e))
        assertEquals("Standup notes", LinkedCalendars.noteTitle(e))
        // The calendar shows it beside the person's own events.
        val day = Dates.parseIso(e.date)!!
        assertTrue(EventSource(emptyList(), emptySet(), linked = listOf(e)).on(day).any { it.id == e.id })
    }

    @Test fun linksAreCheckedBeforeKeeping() {
        assertEquals("https://p01.icloud.com/a.ics", LinkedCalendars.normalize(" webcal://p01.icloud.com/a.ics "))
        assertNull(LinkedCalendars.normalize("file:///etc/passwd"))
        assertNull(LinkedCalendars.normalize("not a link"))
        // A link is a password: plain http goes over https, except this device's own loopback.
        assertEquals("https://example.com/cal.ics", LinkedCalendars.normalize("http://example.com/cal.ics"))
        assertEquals("http://127.0.0.1:8080/c.ics", LinkedCalendars.normalize("http://127.0.0.1:8080/c.ics"))
        assertEquals("Outlook", LinkedCalendars.nameOf("BEGIN:VCALENDAR", "https://outlook.office365.com/owa/calendar/x/calendar.ics"))
    }

    @Test fun linksAreFetchedKeptAndRemoved() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/cal.ics") { ex -> val b = ics.toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
        server.createContext("/gone") { ex -> ex.sendResponseHeaders(404, -1); ex.close() }
        server.start()
        val dir = kotlin.io.path.createTempDirectory("links").toFile()
        try {
            val links = CalendarLinks(dir)
            val base = "http://127.0.0.1:${server.address.port}"
            assertTrue(links.add("$base/gone").isFailure)
            assertTrue(links.load().isEmpty(), "a refused link is never kept")
            val l = links.add("$base/cal.ics").getOrThrow()
            assertEquals("Work", l.name)
            assertEquals(listOf("Standup"), links.events().map { it.title })
            server.stop(0)
            links.refresh()
            assertTrue(links.load().single().error.isNotBlank(), "an unreachable calendar says why")
            assertEquals(1, links.events().size, "and keeps its last copy")
            links.remove(l.url)
            assertTrue(links.load().isEmpty() && links.events().isEmpty())
        } finally { server.stop(0); dir.deleteRecursively() }
    }

    @Test fun subtitleNamesTheCalendarAndHidesBareCallAddresses() {
        val call = Event(title = "Design review", date = "2026-12-04", time = "14:00", location = "https://meet.google.com/abc-defg-hij", category = LinkedCalendars.PREFIX + "Work")
        assertEquals(listOf("Work", "Video call"), LinkedCalendars.subtitle(call))
        assertEquals(listOf("Room 4"), LinkedCalendars.subtitle(Event(title = "Own", date = "2026-12-04", time = "09:00", location = "Room 4")))
        assertEquals(emptyList(), LinkedCalendars.subtitle(Event(title = "Own", date = "2026-12-04", time = "09:00")))
    }

    @Test fun multiDayEventsShowOnEachDay() {
        val e = Event(id = "ph:1:0", title = "Conference", date = "2026-12-08", time = "00:00", allDay = true, category = LinkedCalendars.PREFIX + "Work")
        val days = LinkedCalendars.spread(e, 3)
        assertEquals(listOf("2026-12-08", "2026-12-09", "2026-12-10"), days.map { it.date })
        assertEquals(3, days.map { it.id }.toSet().size)
        assertEquals(listOf(e), LinkedCalendars.spread(e, 1))
    }

    @Test fun takeNotesAgainOpensTheSameNote() {
        val e = Event(id = "lk:k:1", title = "Standup", date = "2026-12-07", time = "09:00", category = LinkedCalendars.PREFIX + "Work")
        val made = Note(title = LinkedCalendars.noteTitle(e), body = LinkedCalendars.noteBody(e) + "My notes")
        assertEquals(made, LinkedCalendars.existingNote(listOf(made), e))
        assertNull(LinkedCalendars.existingNote(listOf(made), e.copy(date = "2026-12-14")), "next week's standup gets its own note")
        assertNull(LinkedCalendars.existingNote(listOf(made), e.copy(date = "2027-12-07")), "next year's standup on the same day too")
        assertEquals(made, LinkedCalendars.lastTime(listOf(made), e.copy(date = "2027-12-07")))
    }

    @Test fun aLinkRemovedDuringARefreshStaysRemoved() {
        val gate = java.util.concurrent.CountDownLatch(1)
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        var slow = false
        server.createContext("/cal.ics") { ex -> if (slow) gate.await(); val b = ics.toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
        server.start()
        val dir = kotlin.io.path.createTempDirectory("links").toFile()
        try {
            val links = CalendarLinks(dir)
            val l = links.add("http://127.0.0.1:${server.address.port}/cal.ics").getOrThrow()
            slow = true
            val t = Thread { links.refresh() }.apply { start() }
            Thread.sleep(300)
            links.remove(l.url)
            gate.countDown(); t.join(10_000)
            assertTrue(links.load().isEmpty() && links.events().isEmpty(), "the refresh must not bring it back")
        } finally { server.stop(0); dir.deleteRecursively() }
    }

    @Test fun meetingMemoryCarriesWhatWasLeftOpen() {
        val mon = Event(id = "lk:k:s", title = "Standup", date = "2026-12-07", time = "09:00", category = LinkedCalendars.PREFIX + "Work")
        val last = Note(title = "Standup notes", body = LinkedCalendars.noteBody(mon.copy(date = "2026-11-30")) + "[x] Ship the beta\n[ ] Send Kim the deck\n[ ] Book the room\n")
        val found = LinkedCalendars.lastTime(listOf(last), mon)
        assertEquals(last, found)
        assertEquals(listOf("Send Kim the deck", "Book the room"), LinkedCalendars.leftOpen(last))
        val body = LinkedCalendars.noteBody(mon, found)
        assertTrue(body.contains("Left open last time\n[ ] Send Kim the deck\n[ ] Book the room"))
        // Today's own note is never "last time", and a locked note is never read.
        assertNull(LinkedCalendars.lastTime(listOf(Note(title = "Standup notes", body = LinkedCalendars.noteBody(mon))), mon))
        assertNull(LinkedCalendars.lastTime(listOf(last.copy(lock = "code")), mon))
    }
}
