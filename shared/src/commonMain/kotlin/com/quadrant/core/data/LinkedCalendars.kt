package com.quadrant.core.data

import com.quadrant.core.ics.Ics
import com.quadrant.core.time.Dates
import com.quadrant.core.time.*

/**
 * Calendars Quado shows but doesn't own (7.19.0, the user: Quado should know your upcoming meetings
 * from your calendar the way a meeting notes app does). Two sources: the phone's own calendars
 * (Android, read on the device) and private calendar links (an iCal address from Google, Outlook or
 * iCloud, on every app). Their events carry [PREFIX] + the calendar's name in [Event.category], so
 * every view already treats them as read only ([Event.isGenerated]); they never enter the person's
 * data, sync or backups, and they only remind as Up next with Take notes.
 */
object LinkedCalendars {
    const val PREFIX = "linked:"
    /** How long before a linked event Up next appears. */
    const val UP_NEXT_MIN = 5

    fun isLinked(e: Event): Boolean = e.category.startsWith(PREFIX)
    fun name(category: String): String = category.removePrefix(PREFIX)

    /** One private calendar link, as kept on this device. */
    data class Link(val url: String, val name: String = "", val fetched: Long = 0L, val error: String = "")

    /**
     * webcal:// is https:// spelled for calendar apps. A link is a password to the calendar, so plain
     * http:// is moved to https:// too (only this device's own loopback keeps http). Anything else is refused.
     */
    fun normalize(raw: String): String? {
        val t = raw.trim()
        val loopback = Regex("""(?i)^http://(127\.0\.0\.1|localhost)[:/]""").containsMatchIn(t)
        val u = when {
            t.startsWith("webcal://", true) -> "https://" + t.substring(9)
            t.startsWith("http://", true) && !loopback -> "https://" + t.substring(7)
            else -> t
        }
        return u.takeIf { it.startsWith("https://", true) || loopback }?.takeIf { ' ' !in it && it.length > 10 }
    }

    /** The note Take notes already made for this occurrence, so tapping again opens it instead of making another. */
    fun existingNote(notes: List<Note>, e: Event): Note? {
        val first = noteBody(e).lineSequence().first()
        return notes.firstOrNull { !it.inTrash && it.title == noteTitle(e) && it.body.startsWith(first) }
    }

    /** An all day event over several days, as one event on each day (Quado's events are one day each); at most 31. */
    fun spread(e: Event, days: Int): List<Event> =
        if (days <= 1) listOf(e)
        else (0 until days.coerceAtMost(31)).map { i -> if (i == 0) e else e.copy(id = e.id + ":d" + i, date = (Dates.parseIso(e.date) ?: return listOf(e)).plusDays(i).toString()) }

    /** The calendar's own name (X-WR-CALNAME), else where it comes from. */
    fun nameOf(text: String, url: String): String =
        Regex("""(?im)^X-WR-CALNAME[^:]*:(.+)$""").find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
            ?: when {
                "google.com" in url -> "Google Calendar"
                "outlook" in url || "office365" in url || "live.com" in url -> "Outlook"
                "icloud.com" in url -> "iCloud"
                else -> url.substringAfter("://").substringBefore('/')
            }

    /** A link's events (Ics.read already puts a multi day all day event on each of its days, through [spread]), ready for [EventSource]: tagged with the calendar, quiet, ids that never meet the person's own. */
    fun events(text: String, calendar: String, key: String): List<Event> =
        Ics.read(text).events.mapIndexed { i, e ->
            e.copy(id = "lk:$key:${e.sourceUid.ifBlank { i.toString() }}", category = PREFIX + calendar, reminderMin = Reminder.NONE, linkedTaskId = "")
        }

    private val MEETING = Regex("""https://[^\s<>"]*(meet\.google\.com|zoom\.us|teams\.microsoft\.com|teams\.live\.com|webex\.com|whereby\.com|meet\.jit\.si)[^\s<>"]*""", RegexOption.IGNORE_CASE)

    /** The video call address in an event, for Join. */
    fun meetingLink(e: Event): String? = MEETING.find(e.location + "\n" + e.notes)?.value?.trimEnd('.', ',', ')')

    /** The line under an event in a list: where, with a bare call address said as "Video call", and a connected event's calendar. */
    fun subtitle(e: Event): List<String> = listOfNotNull(
        name(e.category).takeIf { isLinked(e) && it.isNotBlank() },
        e.location.trim().takeIf { it.isNotBlank() }?.let { if (meetingLink(e) == it) "Video call" else it },
    )

    /** What Take notes starts a note with: the event, when, and where. */
    fun noteTitle(e: Event): String = e.title.trim().ifBlank { "Meeting" } + " notes"
    fun noteBody(e: Event, last: Note? = null): String = listOfNotNull(
        // The year too, so last year's note for the same day is never taken for this one.
        Dates.prettyIso(e.date) + (Dates.parseIso(e.date)?.let { ", ${it.year}" } ?: "") + if (e.allDay) "" else " at ${Dates.timeShort(e.time)}",
        e.location.takeIf { it.isNotBlank() && meetingLink(e) != it.trim() }?.let { "Where: ${it.trim()}" },
        "",
    ).joinToString("\n") + last?.let { leftOpen(it) }?.takeIf { it.isNotEmpty() }?.let { open ->
        "Left open last time\n" + open.joinToString("\n") { "[ ] $it" } + "\n\n"
    }.orEmpty()

    /**
     * Meeting memory (7.20.0, Plus): the note Take notes made the last time this meeting or class met,
     * so Up next and the new note can carry what was left open. Same title, a different day; never a
     * locked note (its words are sealed).
     */
    fun lastTime(notes: List<Note>, e: Event): Note? {
        val first = noteBody(e).lineSequence().first()
        return notes.filter { !it.inTrash && it.lock.isBlank() && it.title == noteTitle(e) && !it.body.startsWith(first) }.maxByOrNull { it.updatedAt }
    }

    /** What a meeting note left open: its unticked checklist lines, at most eight. */
    fun leftOpen(n: Note): List<String> =
        n.body.lineSequence().map { it.trim() }.filter { it.startsWith("[ ] ") }.map { it.removePrefix("[ ] ").trim() }.filter { it.isNotBlank() }.distinct().take(8).toList()
}
