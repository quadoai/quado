package com.quadrant.core.ics

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Reminder
import kotlinx.datetime.LocalDateTime
import com.quadrant.core.time.*
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * Minimal RFC 5545 reader/writer — enough to round-trip with Proton Calendar,
 * Google Calendar, Apple Calendar and anything else that speaks .ics.
 */
object Ics {

    private val stamp = "yyyyMMdd'T'HHmmss"

    fun export(events: List<Event>): String {
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\n")
        sb.append("VERSION:2.0\r\n")
        sb.append("PRODID:-//Quado//Quado for Android//EN\r\n")
        sb.append("CALSCALE:GREGORIAN\r\n")
        // DTSTAMP is UTC by the standard.
        val now = nowInstant().toLocalDateTime(kotlinx.datetime.TimeZone.UTC).format(stamp) + "Z"
        events.filterNot { it.isGenerated }.forEach { ev ->
            val start = runCatching {
                LocalDateTime.parse("${ev.date}T${ev.time.ifBlank { "00:00" }}:00")
            }.getOrNull() ?: return@forEach
            val end = start.plusMinutes(ev.durationMin.toLong())
            sb.append("BEGIN:VEVENT\r\n")
            // The sender's UID goes back out, so their calendar knows it; a single moved day ("uid#day") or a spread day doesn't.
            val uid = ev.sourceUid.takeIf { it.isNotBlank() && '#' !in it && SPREAD !in it } ?: "${ev.id}@quadrant.app"
            sb.append("UID:$uid\r\n")
            sb.append("DTSTAMP:$now\r\n")
            if (ev.allDay) {
                val day = "yyyyMMdd"
                sb.append("DTSTART;VALUE=DATE:${start.toLocalDate().format(day)}\r\n")
                sb.append("DTEND;VALUE=DATE:${start.toLocalDate().plusDays(1).format(day)}\r\n")
            } else {
                sb.append("DTSTART:${start.format(stamp)}\r\n")
                sb.append("DTEND:${end.format(stamp)}\r\n")
            }
            sb.append("SUMMARY:${escape(ev.title)}\r\n")
            if (ev.location.isNotBlank()) sb.append("LOCATION:${escape(ev.location)}\r\n")
            if (ev.notes.isNotBlank()) sb.append("DESCRIPTION:${escape(ev.notes)}\r\n")
            rrule(ev)?.let { sb.append("RRULE:$it\r\n") }
            // Removed occurrences travel as EXDATE, one per line, dated like DTSTART.
            ev.skipSet.forEach { d ->
                val tag = if (ev.allDay) "EXDATE;VALUE=DATE:${d.replace("-", "")}" else "EXDATE:${d.replace("-", "")}T${ev.time.replace(":", "")}00"
                sb.append("$tag\r\n")
            }
            if (ev.reminderMin >= 0) {
                sb.append("BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:${escape(ev.title)}\r\nTRIGGER:-PT${ev.reminderMin}M\r\nEND:VALARM\r\n")
            }
            sb.append("END:VEVENT\r\n")
        }
        sb.append("END:VCALENDAR\r\n")
        return sb.toString()
    }

    fun import(text: String): List<Event> = read(text).events

    /**
     * What a calendar file holds, read for bringing in (7.1.0, the user: open an .ics from an
     * email straight into Quado). [events] are ready to add, each carrying the file's UID in
     * [Event.sourceUid] so opening the same file again, or a rescheduled one, is recognised
     * ([IcsMerge]). [cancelled] are UIDs the file says are off (METHOD:CANCEL or STATUS:CANCELLED).
     * [invitation] is true when someone sent it (an ORGANIZER or METHOD:REQUEST), which is when
     * Quado explains what it keeps and what it can't.
     */
    class Invite(
        val events: List<Event>,
        val cancelled: Set<String>,
        val invitation: Boolean,
        /**
         * Single days a series loses: one occurrence cancelled, or moved to another day (the file
         * then carries it as its own event, UID "uid#day"). Each is the series' UID and the day.
         */
        val skipped: List<Pair<String, String>> = emptyList(),
    )

    fun read(text: String): Invite {
        val unfolded = unfold(text)
        val out = mutableListOf<Event>()
        val cancelled = mutableSetOf<String>()
        var method = ""
        var invitation = false
        // One-off changes to a series: the series skips that day and the changed one stands alone.
        val skipped = mutableListOf<Pair<String, String>>()
        // Where the current VCALENDAR's events start in [out]: several files read together each
        // keep their own METHOD (one cancellation must not cancel another file's invite).
        var calStart = 0
        fun closeCalendar() {
            if (method == "CANCEL") {
                val mine = out.subList(calStart, out.size)
                mine.forEach { ev ->
                    val u = ev.sourceUid
                    if (u.isBlank()) return@forEach
                    cancelled += u
                    if ('#' in u) skipped += u.substringBefore('#') to u.substringAfter('#')
                }
                mine.clear()
            }
            if (method == "REQUEST") invitation = true
            method = ""
            calStart = out.size
        }
        var inEvent = false
        var inAlarm = false
        var summary = ""
        var location = ""
        var description = ""
        var rule = ""
        var dtStart: Prop? = null
        var dtEnd: Prop? = null
        var duration: String? = null
        var exdates = mutableListOf<String>()
        var uid = ""
        var status = ""
        var organizer = ""
        var recurrenceId: Prop? = null
        var alarm: Int? = null

        unfolded.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            val prop = prop(line)
            when {
                line.equals("BEGIN:VEVENT", true) -> {
                    inEvent = true; inAlarm = false; summary = ""; location = ""; description = ""; rule = ""
                    dtStart = null; dtEnd = null; duration = null; exdates = mutableListOf(); uid = ""; status = ""; organizer = ""; recurrenceId = null; alarm = null
                }
                line.equals("BEGIN:VALARM", true) -> inAlarm = true
                line.equals("END:VALARM", true) -> inAlarm = false
                line.equals("END:VEVENT", true) -> {
                    if (inEvent) {
                        val allDay = dtStart?.let { it.value.length == 8 || it.params["VALUE"].equals("DATE", true) } ?: false
                        parseDateTime(dtStart)?.let { (date, time) ->
                            val span = duration?.let(::durationOf) ?: durationMinutes(dtStart, dtEnd)
                            // One rule for DTEND and DURATION alike: 5 minutes to a day.
                            val minutes = (span ?: 30).coerceIn(5, 24 * 60)
                            // The day the start moved to here (a Monday 8am in Tokyo is Sunday in New York): BYDAY moves with it.
                            val shift = runCatching { daysBetween(kotlinx.datetime.LocalDate.parse(rawDate(dtStart!!.value)), kotlinx.datetime.LocalDate.parse(date)).toInt() }.getOrDefault(0)
                            val (repeat, extras) = ruleOf(rule, rawDate(dtStart!!.value), shift)
                            val rid = recurrenceId?.let { parseDateTime(it)?.first }
                            // One occurrence cancelled or moved away: the series loses that day only.
                            if (rid != null && uid.isNotBlank()) skipped += uid to rid
                            if (status.equals("CANCELLED", true) && uid.isNotBlank()) cancelled += if (rid != null) "$uid#$rid" else uid
                            val notes = listOf(description.trim(), organizer.takeIf { it.isNotBlank() }?.let { "From $it" }.orEmpty())
                                .filter { it.isNotBlank() }.joinToString("\n\n")
                            if (!status.equals("CANCELLED", true)) out += spreadDays(allDay, repeat, span, Event(
                                title = summary.ifBlank { "Untitled event" },
                                date = date,
                                time = if (allDay) "00:00" else time,
                                durationMin = if (allDay) 24 * 60 else minutes,
                                location = location,
                                notes = notes,
                                reminderMin = alarm ?: Reminder.NONE,
                                repeat = if (rid != null) Repeat.NONE.key else repeat.key,
                                repeatEvery = extras.every,
                                repeatDays = extras.days,
                                repeatUntil = extras.until,
                                repeatCount = extras.count,
                                skipDates = exdates.distinct().joinToString(","),
                                allDay = allDay,
                                sourceUid = if (rid != null && uid.isNotBlank()) "$uid#$rid" else uid,
                            ))
                        }
                    }
                    inEvent = false; inAlarm = false
                }
                // A reminder block has its own DESCRIPTION: it must not overwrite the event's.
                inEvent && inAlarm -> if (prop?.name == "TRIGGER" && !prop.params["VALUE"].equals("DATE-TIME", true)) {
                    triggerMinutes(prop.value)?.let { m -> alarm = alarm?.let { maxOf(it, m) } ?: m }
                }
                inEvent && prop != null -> when (prop.name) {
                    "SUMMARY" -> summary = unescape(prop.value)
                    "LOCATION" -> location = unescape(prop.value)
                    "DESCRIPTION" -> description = unescape(prop.value)
                    "RRULE" -> rule = prop.value
                    "EXDATE" -> prop.value.split(',').forEach { v -> parseDateTime(prop.copy(value = v.trim()))?.let { exdates += it.first } }
                    "DTSTART" -> dtStart = prop
                    "DTEND" -> dtEnd = prop
                    "DURATION" -> duration = prop.value.trim()
                    "UID" -> uid = prop.value.trim()
                    "STATUS" -> status = prop.value.trim()
                    "RECURRENCE-ID" -> recurrenceId = prop
                    "ORGANIZER" -> {
                        invitation = true
                        organizer = prop.params["CN"]?.let(::unescape)?.takeIf { it.isNotBlank() } ?: prop.value.substringAfter("mailto:", prop.value).trim()
                    }
                }
                !inEvent && line.equals("BEGIN:VCALENDAR", true) -> { method = ""; calStart = out.size }
                !inEvent && line.equals("END:VCALENDAR", true) -> closeCalendar()
                !inEvent && prop?.name == "METHOD" -> method = prop.value.trim().uppercase()
            }
        }
        // A file without its closing line still has its METHOD honoured.
        closeCalendar()
        // A series in the file skips the days it lost elsewhere in the same file.
        val events = out.map { ev ->
            val days = skipped.filter { it.first == ev.sourceUid }.map { it.second }
            if (days.isEmpty()) ev else ev.copy(skipDates = (ev.skipDates.split(',').filter { it.isNotBlank() } + days).distinct().joinToString(","))
        }
        return Invite(events, cancelled, invitation, skipped.distinct())
    }

    /** One content line: its name, its parameters (TZID, VALUE, CN…) and its value. */
    private data class Prop(val name: String, val params: Map<String, String>, val value: String)

    private fun prop(line: String): Prop? {
        // The value starts at the first colon outside quotes ("TZID=\"x:y\"" can hold one).
        var quoted = false
        var colon = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') quoted = !quoted
            if (c == ':' && !quoted) { colon = i; break }
        }
        if (colon <= 0) return null
        val head = line.substring(0, colon)
        val parts = head.split(';')
        val params = parts.drop(1).associate { p -> p.substringBefore('=').uppercase() to p.substringAfter('=', "").trim('"') }
        return Prop(parts[0].uppercase(), params, line.substring(colon + 1))
    }

    /** "-PT15M" → 15, "-P1D" → 1440, "PT0S" → 0 (at the time); after the start is not a reminder Quado keeps. */
    private fun triggerMinutes(value: String): Int? {
        val v = value.trim()
        if (v.startsWith("+") || (!v.startsWith("-") && v != "PT0S" && v != "P0D")) return if (v == "PT0S" || v == "P0D") 0 else null
        return durationOf(v.removePrefix("-"))?.coerceIn(0, 4 * 7 * 24 * 60)
    }

    /** An RFC 5545 duration ("PT1H30M", "P1D", "P2W") in minutes. */
    private fun durationOf(value: String): Int? = runCatching {
        val v = value.trim().removePrefix("+").uppercase()
        val weeks = Regex("""^P(\d+)W$""").find(v)?.groupValues?.get(1)?.toLong()
        val minutes = if (weeks != null) weeks * 7 * 24 * 60 else kotlin.time.Duration.parseIsoString(v).inWholeMinutes
        minutes.toInt().coerceAtLeast(0)
    }.getOrNull()

    /** RFC 5545 line folding: continuation lines start with a space or tab. */
    private fun unfold(text: String): String =
        text.replace("\r\n ", "").replace("\r\n\t", "")
            .replace("\n ", "").replace("\n\t", "")

    /**
     * ISO date + HH:mm in this device's time, or null if the value can't be understood. A trailing
     * Z is UTC (Google writes every time this way); a TZID is that zone (a dentist's invite says
     * where the dentist is); neither is a floating time, kept as written.
     */
    private fun parseDateTime(p: Prop?): Pair<String, String>? = p?.let { parseDateTime(it.value, it.params["TZID"]) }

    private fun parseDateTime(value: String?, tzid: String? = null): Pair<String, String>? {
        val raw = value?.substringAfterLast(':')?.trim() ?: return null
        val utc = raw.endsWith("Z", ignoreCase = true)
        val v = raw.removeSuffix("Z").removeSuffix("z")
        if (v.length < 8 || !v.take(8).all { it.isDigit() }) return null
        val date = "${v.substring(0, 4)}-${v.substring(4, 6)}-${v.substring(6, 8)}"
        val time = if (v.length >= 13 && v[8] == 'T') "${v.substring(9, 11)}:${v.substring(11, 13)}" else "09:00"
        if (v.length < 13) return date to time
        val zone = when {
            utc -> kotlinx.datetime.TimeZone.UTC
            tzid != null -> zoneOf(tzid)
            else -> null
        } ?: return date to time
        return runCatching {
            val local = LocalDateTime.parse("${date}T$time:00").toInstant(zone)
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
            local.date.toString() to "${local.hour.pad2()}:${local.minute.pad2()}"
        }.getOrDefault(date to time)
    }

    /** A TZID as the time zone database knows it: an IANA name, or the Windows names Outlook writes for the common ones. */
    private fun zoneOf(tzid: String): kotlinx.datetime.TimeZone? {
        val id = tzid.trim().trim('"').removePrefix("/")
        runCatching { return kotlinx.datetime.TimeZone.of(id) }
        val windows = mapOf(
            "Eastern Standard Time" to "America/New_York", "Central Standard Time" to "America/Chicago",
            "Mountain Standard Time" to "America/Denver", "Pacific Standard Time" to "America/Los_Angeles",
            "US Mountain Standard Time" to "America/Phoenix", "Alaskan Standard Time" to "America/Anchorage",
            "Hawaiian Standard Time" to "Pacific/Honolulu", "Atlantic Standard Time" to "America/Halifax",
            "GMT Standard Time" to "Europe/London", "W. Europe Standard Time" to "Europe/Berlin",
            "Romance Standard Time" to "Europe/Paris", "Central Europe Standard Time" to "Europe/Budapest",
            "E. Europe Standard Time" to "Europe/Chisinau", "Arabian Standard Time" to "Asia/Dubai",
            "India Standard Time" to "Asia/Kolkata", "China Standard Time" to "Asia/Shanghai",
            "Tokyo Standard Time" to "Asia/Tokyo", "AUS Eastern Standard Time" to "Australia/Sydney",
            "Arab Standard Time" to "Asia/Riyadh", "Egypt Standard Time" to "Africa/Cairo",
            "Turkey Standard Time" to "Europe/Istanbul", "Pakistan Standard Time" to "Asia/Karachi",
            "UTC" to "UTC",
        )
        windows[id]?.let { runCatching { return kotlinx.datetime.TimeZone.of(it) } }
        // Outlook's display names ("(UTC-05:00) Eastern Time (US & Canada)"): the offset they start with.
        val m = Regex("""^\((?:UTC|GMT)(?:([+-])(\d{1,2}):?(\d{2}))?\)""").find(id) ?: return null
        if (m.groupValues[1].isEmpty()) return kotlinx.datetime.TimeZone.UTC
        val sign = if (m.groupValues[1] == "-") -1 else 1
        return runCatching<kotlinx.datetime.TimeZone> { kotlinx.datetime.FixedOffsetTimeZone(kotlinx.datetime.UtcOffset(hours = sign * m.groupValues[2].toInt(), minutes = sign * m.groupValues[3].toInt())) }.getOrNull()
    }

    /** Minutes from DTSTART to DTEND, unclamped; null when either is missing. */
    private fun durationMinutes(start: Prop?, end: Prop?): Int? {
        val s = parseDateTime(start) ?: return null
        val e = parseDateTime(end) ?: return null
        return runCatching {
            val a = LocalDateTime.parse("${s.first}T${s.second}:00")
            val b = LocalDateTime.parse("${e.first}T${e.second}:00")
            minutesBetween(a, b).toInt()
        }.getOrNull()
    }

    /** Marks the second and later days of a spread all day event in [Event.sourceUid] ("uid~2026-12-09"). */
    internal const val SPREAD = "~"

    /** The yyyy-MM-dd a DTSTART value names, before any zone moves it. */
    private fun rawDate(value: String): String = value.substringAfterLast(':').trim().take(8).let { "${it.take(4)}-${it.drop(4).take(2)}-${it.drop(6).take(2)}" }

    /**
     * An all day event over several days, as one event on each day (Quado's events are one day each).
     * shortcut: only one off events spread, and a timed event over midnight stays one day of at most 24 hours; spread those if people ask.
     */
    private fun spreadDays(allDay: Boolean, repeat: Repeat, span: Int?, ev: Event): List<Event> {
        if (!allDay || repeat != Repeat.NONE) return listOf(ev)
        return com.quadrant.core.data.LinkedCalendars.spread(ev, span?.div(24 * 60) ?: 1).mapIndexed { i, d ->
            if (i == 0 || ev.sourceUid.isBlank()) d else d.copy(sourceUid = ev.sourceUid + SPREAD + d.date)
        }
    }

    private val byDay = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /** The base frequency plus whatever the custom rule adds: INTERVAL, BYDAY, UNTIL or COUNT. */
    private fun rrule(ev: Event): String? {
        val base = when (Repeat.fromKey(ev.repeat)) {
            Repeat.NONE -> return null
            Repeat.DAILY -> "FREQ=DAILY"
            Repeat.WEEKDAYS -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
            Repeat.WEEKLY -> "FREQ=WEEKLY" + ev.repeatDayNumbers.takeIf { it.isNotEmpty() }?.let { ";BYDAY=" + it.joinToString(",") { d -> byDay[d - 1] } }.orEmpty()
            Repeat.MONTHLY -> "FREQ=MONTHLY"
            Repeat.YEARLY -> "FREQ=YEARLY"
        }
        val sb = StringBuilder(base)
        if (ev.repeatEvery > 1) sb.append(";INTERVAL=${ev.repeatEvery}")
        if (ev.repeatCount > 0) sb.append(";COUNT=${ev.repeatCount}")
        // UNTIL takes the same form as DTSTART: a plain date for all day events, a floating time otherwise.
        else if (ev.repeatUntil.isNotBlank()) sb.append(";UNTIL=${ev.repeatUntil.replace("-", "")}" + if (ev.allDay) "" else "T235959")
        return sb.toString()
    }

    /**
     * The repeat and its INTERVAL / BYDAY / UNTIL / COUNT, as Quado can keep them. [start] is DTSTART's
     * own date and [shift] how many days it moved in this device's zone: BYDAY moves the same way.
     * A rule Quado has no field for (2nd Tuesday, the last day of the month, BYSETPOS...) is read as
     * the one occurrence, never as a series on the wrong days.
     */
    private fun ruleOf(rule: String, start: String, shift: Int): Pair<Repeat, Extras> {
        val none = Repeat.NONE to Extras(1, "", "", 0)
        if (rule.isBlank()) return none
        val parts = rule.uppercase().split(';').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        val every = parts["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 99) ?: 1
        val freq = parts["FREQ"]
        val days = parts["BYDAY"]?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        // DAILY on chosen weekdays is a weekly rule (Outlook writes weekdays this way).
        val weekly = freq == "WEEKLY" || (freq == "DAILY" && days.isNotEmpty() && every == 1)
        val known = setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "BYDAY", "BYMONTHDAY", "BYMONTH", "WKST")
        val day = start.takeLast(2).toIntOrNull()
        val month = start.drop(5).take(2).toIntOrNull()
        val fits = (parts.keys - known).isEmpty() &&
            (days.isEmpty() || (weekly && days.all { it in byDay })) &&
            (parts["BYMONTHDAY"] == null || ((freq == "MONTHLY" || freq == "YEARLY") && parts["BYMONTHDAY"]?.toIntOrNull() == day)) &&
            (parts["BYMONTH"] == null || (freq == "YEARLY" && parts["BYMONTH"]?.toIntOrNull() == month))
        val base = if (weekly) Repeat.WEEKLY else repeatFrom(rule)
        if (!fits || base == Repeat.NONE) return none
        val shifted = days.map { d -> ((byDay.indexOf(d) + shift) % 7 + 7) % 7 + 1 }.distinct().sorted()
        val weekdays = weekly && shifted == listOf(1, 2, 3, 4, 5)
        // UNTIL in UTC can be another day here: read like any other time, to this device's day.
        val until = parts["UNTIL"]?.let { parseDateTime(it)?.first }.orEmpty()
        return (if (weekdays) Repeat.WEEKDAYS else base) to Extras(
            every = every,
            days = if (weekdays) "" else shifted.joinToString(","),
            until = until,
            count = parts["COUNT"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        )
    }

    private data class Extras(val every: Int, val days: String, val until: String, val count: Int)

    private fun repeatFrom(rule: String): Repeat {
        val parts = rule.uppercase().split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        return when (parts["FREQ"]) {
            "DAILY" -> Repeat.DAILY
            "WEEKLY" -> if (parts["BYDAY"] == "MO,TU,WE,TH,FR") Repeat.WEEKDAYS else Repeat.WEEKLY
            "MONTHLY" -> Repeat.MONTHLY
            "YEARLY" -> Repeat.YEARLY
            else -> Repeat.NONE
        }
    }

    private fun escape(s: String) =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\\n")

    /** One pass, left to right, so an escaped backslash followed by n stays a backslash and an n (a Windows path survives). */
    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n', 'N' -> out.append('\n')
                    else -> out.append(n)
                }
                i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }
}

/** Notes are plain Markdown: each note is a `## Title` heading plus its body. */
object NotesFile {

    fun export(notes: List<Note>): String =
        notes.joinToString("\n\n") { "## ${it.title.ifBlank { "Untitled" }}\n${it.body}" }

    fun import(text: String, fallbackTitle: String): List<Note> {
        val out = mutableListOf<Note>()
        var title: String? = null
        val body = StringBuilder()

        fun flush() {
            val t = title
            if (t != null || body.isNotBlank()) {
                out += Note(title = t ?: fallbackTitle, body = body.toString().trimEnd())
            }
            title = null
            body.clear()
        }

        text.lineSequence().forEach { line ->
            if (line.startsWith("## ")) {
                flush()
                title = line.removePrefix("## ").trim().ifBlank { "Untitled" }
            } else {
                if (body.isNotEmpty()) body.append('\n')
                body.append(line)
            }
        }
        flush()
        return out.filter { it.title.isNotBlank() || it.body.isNotBlank() }
    }
}
