package com.quadrant.core.assist

import com.quadrant.core.data.LinkedCalendars
import com.quadrant.core.ics.Ics
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.fail

/** Hostile and random input (2026-12-06 bug hunt): nothing a person types or a calendar sends may crash or hang. */
class FuzzTest {
    private val rnd = Random(20261206)
    private val pieces = listOf(
        "tomorrow", "at", "3pm", "12am", "noon", "next friday", "every monday", "remind me", "in 90 minutes", "@", "#", "[ ] ",
        "delete", "all", "\n", "  ", "🙂", "٣", "２", "😀😀", ",,,", "...", "-", "'", "\"", "\\", "dentist", "call mom", "by", "until",
        "Feb 30", "13/45", "25:99", "0", "-1", "999999999999", "BEGIN:VCALENDAR", "RRULE:FREQ=WEEKLY;BYDAY=MO", "\u0000", "\uFFFF",
    )
    private fun junk(n: Int) = (0 until n).joinToString(" ") { if (rnd.nextInt(5) == 0) String(CharArray(rnd.nextInt(1, 6)) { rnd.nextInt(1, 0x2FFF).toChar() }) else pieces.random(rnd) }

    @Test fun quadoNeverCrashesOrHangs() = runBlocking {
        repeat(600) { i ->
            val text = junk(rnd.nextInt(1, 14))
            val t0 = System.nanoTime()
            runCatching { Quado.plan(null, text, emptyList(), 15) }.onFailure { fail("crash on #$i \"$text\": $it") }
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (ms > 3_000) fail("took $ms ms on \"$text\"")
        }
    }

    @Test fun icsReaderNeverCrashes() {
        val lines = listOf("BEGIN:VCALENDAR", "END:VCALENDAR", "BEGIN:VEVENT", "END:VEVENT", "UID:x", "SUMMARY:Meet\\, greet", "DTSTART:20261207T150000Z",
            "DTSTART;VALUE=DATE:20261207", "DTSTART;TZID=America/New_York:20261207T090000", "DTEND:20261206T000000Z", "RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=3",
            "RRULE:FREQ=MONTHLY;BYMONTHDAY=31", "EXDATE:20261214T150000Z", "DURATION:PT90M", "DURATION:P1D", " folded continuation", "LOCATION:Room 4",
            "DTSTART:garbage", "RRULE:FREQ=YEARLY;UNTIL=20270101", "BEGIN:VALARM", "TRIGGER:-PT15M", "END:VALARM", "X-WR-CALNAME:Work", "")
        repeat(2000) { i ->
            val text = (0 until rnd.nextInt(1, 30)).joinToString("\r\n") { lines.random(rnd) }
            runCatching { Ics.read(text); LinkedCalendars.events(text, "Work", "k") }.onFailure { fail("ICS crash on #$i:\n$text\n$it") }
        }
    }

    @Test fun linkNormaliserNeverCrashes() {
        repeat(2000) { runCatching { LinkedCalendars.normalize(junk(rnd.nextInt(1, 4))) }.onFailure { fail("normalize crash: $it") } }
    }
}
