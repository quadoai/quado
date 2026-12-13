package com.quadrant.core.time

import com.quadrant.core.data.Event
import com.quadrant.core.data.Repeat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth

object Dates {


    /** The calendar can be browsed this many years either side of today. */
    const val YEAR_SPAN = 50

    fun today(): LocalDate = LocalDate.now()

    fun nowHHMM(): String = LocalTime.now().hhmm()

    fun iso(date: LocalDate): String = date.toString()

    fun parseIso(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()

    /** "Monday" */
    fun weekdayFull(date: LocalDate): String =
        date.dayOfWeek.fullName()

    /** "Mon" */
    fun weekdayShort(date: LocalDate): String =
        date.dayOfWeek.shortName()

    /** "M" */
    fun weekdayLetter(dow: DayOfWeek): String =
        dow.letter()

    /** "September 7" */
    fun monthDay(date: LocalDate): String =
        "${date.month.fullName()} ${date.dayOfMonth}"

    /** "September 2026" */
    fun monthYear(ym: YearMonth): String =
        "${ym.month.fullName()} ${ym.year}"


    /** "Sep 14" from an ISO date; falls back to the raw string. */
    fun prettyIso(iso: String): String = runCatching {
        val d = LocalDate.parse(iso)
        "${d.month.shortName()} ${d.dayOfMonth}"
    }.getOrDefault(iso)

    /** "Sep 14, 2027" — used when the year isn't the current one. */
    fun prettyIsoLong(iso: String): String = runCatching {
        val d = LocalDate.parse(iso)
        val base = prettyIso(iso)
        if (d.year == today().year) base else "$base, ${d.year}"
    }.getOrDefault(iso)

    /** Days from today to [iso]; negative when overdue. Null when unparseable. */
    fun daysUntil(iso: String): Long? = runCatching {
        daysBetween(today(), LocalDate.parse(iso))
    }.getOrNull()

    /** "Edited just now" / "Edited 3h ago" / "Edited Sep 4". */
    fun relative(epochMs: Long): String {
        val diff = nowMillis() - epochMs
        val min = diff / 60_000
        return when {
            min < 1 -> "Edited just now"
            min < 60 -> "Edited ${min}m ago"
            min < 60 * 24 -> "Edited ${min / 60}h ago"
            min < 60 * 24 * 7 -> "Edited ${min / (60 * 24)}d ago"
            else -> "Edited " + prettyIso(isoFromMillis(epochMs))
        }
    }

    fun isoFromMillis(ms: Long): String =
        dateOfMillis(ms).toString()

    /** Epoch millis for a local date + HH:mm. */
    fun millisOf(iso: String, time: String): Long? = runCatching {
        LocalDate.parse(iso).atTime(LocalTime.parse(time)).toEpochMillis()
    }.getOrNull()

    /** "1:23 PM" */
    fun time12(hhmm: String): String = runCatching {
        LocalTime.parse(hhmm).h12()
    }.getOrDefault(hhmm)

    /** "1 PM" / "1:30 PM" — compact form for grids. */
    fun timeShort(hhmm: String): String = runCatching {
        val t = LocalTime.parse(hhmm)
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        val ap = if (t.hour < 12) "AM" else "PM"
        if (t.minute == 0) "$h $ap" else "$h:${t.minute.toString().padStart(2, '0')} $ap"
    }.getOrDefault(hhmm)

    fun addMinutes(hhmm: String, minutes: Int): String = runCatching {
        LocalTime.parse(hhmm).plusMinutes(minutes.toLong()).hhmm()
    }.getOrDefault(hhmm)

    fun minutesOfDay(hhmm: String): Int = runCatching {
        val t = LocalTime.parse(hhmm); t.hour * 60 + t.minute
    }.getOrDefault(9 * 60)

    /** "30m" / "1h" / "1h 30m" */
    fun durationLabel(min: Int): String = when {
        min <= 0 -> ""
        min < 60 -> "${min}m"
        min % 60 == 0 -> "${min / 60}h"
        else -> "${min / 60}h ${min % 60}m"
    }

    /** Rolling window of upcoming days starting today. */
    fun upcomingDays(count: Int): List<LocalDate> =
        (0 until count).map { today().plusDays(it.toLong()) }

    fun eventsOn(events: List<Event>, date: LocalDate): List<Event> =
        occurrencesBetween(events, date, date).sortedWith(compareBy({ !it.allDay }, { it.time }))

    /** Monday-first (or locale-first) day order for grids. */
    fun weekDays(): List<DayOfWeek> {
        val first = localeFirstDayOfWeek()
        return (0 until 7).map { first.plus(it.toLong()) }
    }

    fun startOfWeek(date: LocalDate): LocalDate {
        val first = weekDays().first()
        var d = date
        while (d.dayOfWeek != first) d = d.minusDays(1)
        return d
    }

    /** 6 rows × 7 days covering [ym], padded with neighbouring months. */
    fun monthGrid(ym: YearMonth): List<LocalDate> {
        val start = startOfWeek(ym.atDay(1))
        return (0 until 42).map { start.plusDays(it.toLong()) }
    }

    // ---- Recurrence ----

    /**
     * Expands repeating events into concrete occurrences in [from]..[to] (inclusive).
     * Occurrences keep the parent id so tapping one edits the series.
     */
    fun occurrencesBetween(events: List<Event>, from: LocalDate, to: LocalDate): List<Event> {
        if (to.isBefore(from)) return emptyList()
        val out = mutableListOf<Event>()
        events.forEach { ev ->
            val start = parseIso(ev.date) ?: return@forEach
            val rule = Repeat.fromKey(ev.repeat)
            if (rule == Repeat.NONE) {
                if (!start.isBefore(from) && !start.isAfter(to)) out += ev
                return@forEach
            }
            val until = seriesEnd(ev, start)
            val skipped = ev.skipSet
            eachDay(from, to) { d ->
                if (d.isBefore(start)) return@eachDay
                if (until != null && d.isAfter(until)) return@eachDay
                if (recursOn(ev, rule, start, d) && iso(d) !in skipped) out += ev.copy(date = iso(d))
            }
        }
        return out
    }

    /** Does the series [ev] (with base [rule], starting [start]) land on [d]? Ignores the end rule. */
    fun recursOn(ev: Event, rule: Repeat, start: LocalDate, d: LocalDate): Boolean {
        val every = ev.repeatEvery.coerceAtLeast(1)
        // Weeks counted from Monday, whatever the locale's first day, so "every 2 weeks" never shifts with it.
        val weekOk = (daysBetween(start.previousOrSame(DayOfWeek.MONDAY), d.previousOrSame(DayOfWeek.MONDAY)) / 7) % every == 0L
        // A file's own series (RFC 5545) skips months without its day; the person's own lands on the last day.
        val strict = ev.isGenerated || ev.sourceUid.isNotBlank()
        val dayOk = d.dayOfMonth == if (strict) start.dayOfMonth else minOf(start.dayOfMonth, d.lengthOfMonth())
        return when (rule) {
            Repeat.NONE -> d == start
            Repeat.DAILY -> daysBetween(start, d) % every == 0L
            Repeat.WEEKDAYS -> d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && weekOk
            Repeat.WEEKLY -> {
                val days = ev.repeatDayNumbers
                val onDay = if (days.isEmpty()) d.dayOfWeek == start.dayOfWeek else d.dayOfWeek.value in days
                onDay && weekOk
            }
            Repeat.MONTHLY -> dayOk && monthsBetween(start, d) % every == 0L
            Repeat.YEARLY -> d.month == start.month && dayOk && (d.year - start.year) % every == 0
        }
    }

    /**
     * The last date the series may land on, from "until" or "after N times" — or null for
     * never. Counting walks forward from the start, so it is capped to keep it cheap.
     */
    fun seriesEnd(ev: Event, start: LocalDate): LocalDate? {
        val until = parseIso(ev.repeatUntil)
        if (ev.repeatCount <= 0) return until
        val rule = Repeat.fromKey(ev.repeat)
        var seen = 0
        var d = start
        var last: LocalDate? = null
        var guard = 0
        // Day by day, far enough for a yearly rule run 20 or more times (3,000 days cut it at 8).
        while (seen < ev.repeatCount && guard < 40_000) {
            if (recursOn(ev, rule, start, d)) { seen++; last = d }
            d = d.plusDays(1); guard++
        }
        val byCount = last ?: start
        return if (until == null) byCount else minOf(until, byCount)
    }

    /** "Every 2 weeks on Mon, Wed · until 1 Dec" — the rule in words, for the editor row. */
    /**
     * Days in the week's order, three or more in a row as a run (7.7.2): "Mon to Thu", "Friday to
     * Sunday"; otherwise each named, joined by [sep]. [plural] says "Mondays".
     */
    fun dayList(days: List<DayOfWeek>, short: Boolean = true, sep: String = ", ", plural: Boolean = false): String {
        fun name(d: DayOfWeek) = (if (short) d.shortName() else d.fullName()) + if (plural) "s" else ""
        val set = days.distinct()
        if (set.size in 3..6) {
            // A run may wrap the weekend: Friday, Saturday, Sunday.
            val start = set.firstOrNull { !set.contains(it.minus(1)) }
            if (start != null) {
                val run = generateSequence(start) { it.plus(1) }.take(set.size).toList()
                if (run.toSet() == set.toSet()) return name(run.first()) + " to " + name(run.last())
            }
        }
        val sorted = set.sortedBy { it.value }
        return if (sep == " and " || sorted.size < 2) sorted.joinToString(sep) { name(it) }
        else sorted.dropLast(1).joinToString(sep) { name(it) } + " and " + name(sorted.last())
    }

    fun repeatSummary(ev: Event): String {
        val rule = Repeat.fromKey(ev.repeat)
        if (rule == Repeat.NONE) return rule.label
        if (!ev.hasCustomRepeat) return rule.label
        val every = ev.repeatEvery.coerceAtLeast(1)
        val unit = when (rule) {
            Repeat.DAILY -> "day"; Repeat.WEEKLY, Repeat.WEEKDAYS -> "week"; Repeat.MONTHLY -> "month"; Repeat.YEARLY -> "year"; Repeat.NONE -> ""
        }
        val head = if (every == 1) rule.label else "Every $every ${unit}s"
        val days = if (rule == Repeat.WEEKLY && ev.repeatDayNumbers.isNotEmpty())
            " on " + dayList(ev.repeatDayNumbers.map { dayOfWeekOf(it) })
        else ""
        val end = when {
            ev.repeatCount > 0 -> " · ${ev.repeatCount}×"
            ev.repeatUntil.isNotBlank() -> parseIso(ev.repeatUntil)?.let { " · until ${monthDay(it)}" } ?: ""
            else -> ""
        }
        return head + days + end
    }

    private inline fun eachDay(from: LocalDate, to: LocalDate, block: (LocalDate) -> Unit) {
        // Guard against pathological ranges — nobody needs a daily event expanded over 50 years at once.
        val span = daysBetween(from, to).coerceAtMost(800)
        var d = from
        for (i in 0..span) { block(d); d = d.plusDays(1) }
    }

    /** The next occurrence of [ev] on or after [from], or null if the series is over. */
    fun nextOccurrence(ev: Event, from: LocalDate): Event? {
        val start = parseIso(ev.date) ?: return null
        val rule = Repeat.fromKey(ev.repeat)
        if (rule == Repeat.NONE) return if (start.isBefore(from)) null else ev
        // Walked day by day from the later of the two, far enough for one whole period of the rule
        // (every 2 years, a Feb 29 that waits for a leap year); occurrencesBetween caps at 800 days.
        val until = seriesEnd(ev, start)
        val skipped = ev.skipSet
        var d = maxOf(from, start)
        val last = d.plusDays(ev.repeatEvery.coerceIn(1, 99) * 366L * (if (rule == Repeat.YEARLY) 4 else 1) + 31)
        while (!d.isAfter(last)) {
            if (until != null && d.isAfter(until)) return null
            if (recursOn(ev, rule, start, d) && iso(d) !in skipped) return ev.copy(date = iso(d))
            d = d.plusDays(1)
        }
        return null
    }
}

/** One row in the agenda: either an event, or the live "Now" divider. */
sealed interface AgendaRow {
    data class EventRow(val event: Event, val isPast: Boolean) : AgendaRow
    data object NowRow : AgendaRow
}

/**
 * Builds today's rows with the "Now" line dropped in at the current time, so
 * the app and the widget can render an identical, time-aware agenda.
 */
fun buildAgendaRows(dayEvents: List<Event>, isToday: Boolean, nowHHMM: String): List<AgendaRow> {
    if (!isToday) return dayEvents.map { AgendaRow.EventRow(it, isPast = false) }
    val rows = mutableListOf<AgendaRow>()
    var inserted = false
    dayEvents.forEach { ev ->
        if (!inserted && !ev.allDay && ev.time > nowHHMM) {
            rows += AgendaRow.NowRow
            inserted = true
        }
        // Minutes, not the clock text: an event past midnight (23:00 for 2h) isn't "past" all day.
        rows += AgendaRow.EventRow(ev, isPast = !ev.allDay && Dates.minutesOfDay(ev.time) + ev.durationMin <= Dates.minutesOfDay(nowHHMM))
    }
    if (!inserted) rows += AgendaRow.NowRow
    return rows
}
