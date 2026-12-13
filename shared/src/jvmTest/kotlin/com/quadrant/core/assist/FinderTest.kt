package com.quadrant.core.assist

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What Quado offers from mail and notifications, and what it leaves alone (2026-11-29). */
class FinderTest {
    private val today = LocalDate(2026, 11, 29) // a Sunday
    private fun look(subject: String, body: String) = Finder.look("mail", "test", "someone@example.com", subject, body, 1L, today)

    @Test fun appointmentsBecomeEvents() {
        val f = assertNotNull(look("Appointment reminder", "Your dentist appointment is on Tuesday, December 2 at 3:00 PM. Reply C to confirm."))
        assertEquals("event", f.kind); assertEquals("2026-12-02", f.date); assertEquals("15:00", f.time)
        val g = assertNotNull(look("Interview with Acme", "Hi, thanks for applying. Can we meet Thursday at 10am for a 30 minute call?"))
        assertEquals("event", g.kind); assertEquals("2026-12-03", g.date); assertEquals("Interview with Acme", g.title)
    }

    @Test fun deadlinesBecomeTasks() {
        val f = assertNotNull(look("Re: Lab report", "Reminder that the lab report is due Friday by 5pm. Submit it on the portal."))
        assertEquals("task", f.kind); assertEquals("2026-12-04", f.date); assertEquals("Lab report", f.title)
        val g = assertNotNull(look("", "Your electricity bill of $82.10 is due on December 12."))
        assertEquals("task", g.kind); assertEquals("2026-12-12", g.date)
    }

    @Test fun salesCodesAndChatterAreLeftAlone() {
        assertNull(look("Black Friday: 40% off ends Monday", "Shop now. Unsubscribe here."))
        assertNull(look("Your code", "Your verification code is 482913. It expires in 10 minutes."))
        assertNull(look("hey", "lol see you around"))
        assertNull(look("Weekly digest", "Here's what happened this week in your groups."))
    }

    @Test fun thePastIsNotOffered() {
        val past = look("Meeting notes", "Thanks for the meeting on November 3 at 2pm."); assertNull(past, past.toString())
    }

    @Test fun aNotificationWithNoSubject() {
        val f = assertNotNull(Finder.look("notification", "Messages", "Bright Smile Dental", "", "Your dentist appointment is on Tuesday, December 8 at 3:00 PM. Reply C to confirm.", 1L, today))
        assertEquals("2026-12-08", f.date); assertEquals("15:00", f.time); assertEquals("Dentist appointment", f.title)
    }

    @Test fun theListKeepsOneOfEach() {
        val f = assertNotNull(look("Appointment reminder", "Your dentist appointment is on Tuesday, December 2 at 3:00 PM."))
        val l = Finder.with(Finder.with(emptyList(), f), f.copy(id = "other"))
        assertEquals(1, l.size)
        assertEquals(l, Finder.decode(Finder.encode(l)))
    }
}
