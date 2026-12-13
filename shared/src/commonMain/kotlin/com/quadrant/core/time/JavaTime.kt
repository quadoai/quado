package com.quadrant.core.time

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Instant

// Phase A (iPhone port): the shared code was written against java.time, which only exists on the
// JVM. It now uses kotlinx-datetime, and this file gives those types the java.time calls the code
// already made (plusDays, withDayOfMonth, isBefore, LocalTime.of, next(DayOfWeek)…), so moving a
// file over is mostly a change of imports. Behaviour matches java.time: month arithmetic clamps to
// the month's last day, LocalTime arithmetic wraps round midnight.

// ── Now ───────────────────────────────────────────────────────────────────────────────────────

fun zone(): TimeZone = TimeZone.currentSystemDefault()

/**
 * The moment the code takes as now. Null (always, in the apps) means the real clock; the dataset
 * generator (tools/quado-dataset.kt) pins it so one request can be read on every day of the week.
 */
object Now { var fixed: Instant? = null }
private fun clockNow(): Instant = Now.fixed ?: Clock.System.now()

fun nowMillis(): Long = clockNow().toEpochMilliseconds()
fun nowInstant(): Instant = clockNow()

fun LocalDate.Companion.now(): LocalDate = clockNow().toLocalDateTime(zone()).date
fun LocalTime.Companion.now(): LocalTime = clockNow().toLocalDateTime(zone()).time
fun LocalDateTime.Companion.now(): LocalDateTime = clockNow().toLocalDateTime(zone())

// ── LocalDate ─────────────────────────────────────────────────────────────────────────────────

fun LocalDate.Companion.of(year: Int, month: Int, day: Int): LocalDate = LocalDate(year, month, day)
fun LocalDate.Companion.of(year: Int, month: Month, day: Int): LocalDate = LocalDate(year, month, day)
fun LocalDate.Companion.ofEpochDay(day: Long): LocalDate = LocalDate.fromEpochDays(day)
fun LocalDate.Companion.ofYearDay(year: Int, dayOfYear: Int): LocalDate = LocalDate(year, 1, 1).plusDays(dayOfYear - 1L)

fun LocalDate.plusDays(n: Long): LocalDate = plus(n, DateTimeUnit.DAY)
fun LocalDate.plusDays(n: Int): LocalDate = plus(n, DateTimeUnit.DAY)
fun LocalDate.minusDays(n: Long): LocalDate = minus(n, DateTimeUnit.DAY)
fun LocalDate.minusDays(n: Int): LocalDate = minus(n, DateTimeUnit.DAY)
fun LocalDate.plusWeeks(n: Long): LocalDate = plus(n, DateTimeUnit.WEEK)
fun LocalDate.plusWeeks(n: Int): LocalDate = plus(n, DateTimeUnit.WEEK)
fun LocalDate.minusWeeks(n: Long): LocalDate = minus(n, DateTimeUnit.WEEK)
fun LocalDate.minusWeeks(n: Int): LocalDate = minus(n, DateTimeUnit.WEEK)
fun LocalDate.plusMonths(n: Long): LocalDate = plus(n, DateTimeUnit.MONTH)
fun LocalDate.plusMonths(n: Int): LocalDate = plus(n, DateTimeUnit.MONTH)
fun LocalDate.minusMonths(n: Long): LocalDate = minus(n, DateTimeUnit.MONTH)
fun LocalDate.minusMonths(n: Int): LocalDate = minus(n, DateTimeUnit.MONTH)
fun LocalDate.plusYears(n: Long): LocalDate = plus(n, DateTimeUnit.YEAR)
fun LocalDate.plusYears(n: Int): LocalDate = plus(n, DateTimeUnit.YEAR)
fun LocalDate.minusYears(n: Long): LocalDate = minus(n, DateTimeUnit.YEAR)
fun LocalDate.minusYears(n: Int): LocalDate = minus(n, DateTimeUnit.YEAR)

fun LocalDate.withDayOfMonth(d: Int): LocalDate = LocalDate(year, month, d)
fun LocalDate.withDayOfYear(d: Int): LocalDate = LocalDate.ofYearDay(year, d)
fun LocalDate.withMonth(m: Int): LocalDate = LocalDate(year, m, minOf(day, monthLength(year, m)))
fun LocalDate.withYear(y: Int): LocalDate = LocalDate(y, month, minOf(day, monthLength(y, month.number)))

val LocalDate.monthValue: Int get() = month.number
fun LocalDate.lengthOfMonth(): Int = monthLength(year, month.number)
fun LocalDate.lengthOfYear(): Int = if (isLeap(year)) 366 else 365
fun LocalDate.isLeapYear(): Boolean = isLeap(year)
fun LocalDate.isBefore(other: LocalDate): Boolean = this < other
fun LocalDate.isAfter(other: LocalDate): Boolean = this > other
fun LocalDate.isEqual(other: LocalDate): Boolean = this == other
fun LocalDate.toEpochDay(): Long = toEpochDays().toLong()
fun LocalDate.atTime(hour: Int, minute: Int): LocalDateTime = LocalDateTime(this, LocalTime(hour, minute))
fun LocalDate.atTime(time: LocalTime): LocalDateTime = LocalDateTime(this, time)
fun LocalDate.atStartOfDay(): LocalDateTime = LocalDateTime(this, LocalTime(0, 0))
fun LocalDate.startMillis(tz: TimeZone = zone()): Long = atStartOfDayIn(tz).toEpochMilliseconds()

/** ChronoUnit.DAYS.between(a, b). */
fun daysBetween(from: LocalDate, to: LocalDate): Long = from.daysUntil(to).toLong()

// TemporalAdjusters
fun LocalDate.next(d: DayOfWeek): LocalDate = plusDays(((d.isoDayNumber - dayOfWeek.isoDayNumber + 6) % 7) + 1)
fun LocalDate.nextOrSame(d: DayOfWeek): LocalDate = plusDays((d.isoDayNumber - dayOfWeek.isoDayNumber + 7) % 7)
fun LocalDate.previous(d: DayOfWeek): LocalDate = minusDays(((dayOfWeek.isoDayNumber - d.isoDayNumber + 6) % 7) + 1)
fun LocalDate.previousOrSame(d: DayOfWeek): LocalDate = minusDays((dayOfWeek.isoDayNumber - d.isoDayNumber + 7) % 7)
fun LocalDate.firstDayOfMonth(): LocalDate = LocalDate(year, month, 1)
fun LocalDate.lastDayOfMonth(): LocalDate = LocalDate(year, month, lengthOfMonth())
fun LocalDate.firstDayOfNextMonth(): LocalDate = firstDayOfMonth().plusMonths(1)
fun LocalDate.firstDayOfYear(): LocalDate = LocalDate(year, 1, 1)
fun LocalDate.lastDayOfYear(): LocalDate = LocalDate(year, 12, 31)

fun isLeap(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
fun monthLength(year: Int, month: Int): Int = when (month) {
    2 -> if (isLeap(year)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

// ── DayOfWeek and Month ───────────────────────────────────────────────────────────────────────

/** java.time's DayOfWeek.getValue(): Monday 1 … Sunday 7. (On the JVM the member answers.) */
val DayOfWeek.value: Int get() = isoDayNumber
fun DayOfWeek.plus(days: Long): DayOfWeek = DayOfWeek((((isoDayNumber - 1 + days) % 7 + 7) % 7 + 1).toInt())
fun DayOfWeek.minus(days: Long): DayOfWeek = plus(-days)
fun dayOfWeekOf(iso: Int): DayOfWeek = DayOfWeek(iso)

val Month.value: Int get() = number
fun Month.plus(months: Long): Month = Month((((number - 1 + months) % 12 + 12) % 12 + 1).toInt())
fun monthOf(n: Int): Month = Month(n)

private val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July",
    "August", "September", "October", "November", "December")

/** "Monday" (java's TextStyle.FULL in English). */
fun DayOfWeek.fullName(): String = DAY_NAMES[isoDayNumber - 1]
/** "Mon" (TextStyle.SHORT). */
fun DayOfWeek.shortName(): String = DAY_NAMES[isoDayNumber - 1].take(3)
/** "M" (TextStyle.NARROW). */
fun DayOfWeek.letter(): String = DAY_NAMES[isoDayNumber - 1].take(1)
/** "September" */
fun Month.fullName(): String = MONTH_NAMES[number - 1]
/** "Sep" */
fun Month.shortName(): String = MONTH_NAMES[number - 1].take(3)

// ── LocalTime ─────────────────────────────────────────────────────────────────────────────────

fun LocalTime.Companion.of(hour: Int, minute: Int): LocalTime = LocalTime(hour, minute)
fun LocalTime.Companion.of(hour: Int, minute: Int, second: Int): LocalTime = LocalTime(hour, minute, second)
fun LocalTime.Companion.ofSecondOfDay(s: Long): LocalTime = LocalTime.fromSecondOfDay(s.toInt())
val LocalTime.Companion.MIDNIGHT: LocalTime get() = LocalTime(0, 0)
val LocalTime.Companion.NOON: LocalTime get() = LocalTime(12, 0)
val LocalTime.Companion.MAX: LocalTime get() = LocalTime(23, 59, 59, 999_999_999)

private fun LocalTime.shiftedSeconds(s: Long): LocalTime =
    LocalTime.fromSecondOfDay((((toSecondOfDay() + s) % 86_400) + 86_400).rem(86_400).toInt())

fun LocalTime.plusMinutes(n: Long): LocalTime = shiftedSeconds(n * 60)
fun LocalTime.plusMinutes(n: Int): LocalTime = plusMinutes(n.toLong())
fun LocalTime.minusMinutes(n: Long): LocalTime = plusMinutes(-n)
fun LocalTime.minusMinutes(n: Int): LocalTime = plusMinutes(-n.toLong())
fun LocalTime.plusHours(n: Long): LocalTime = shiftedSeconds(n * 3600)
fun LocalTime.plusHours(n: Int): LocalTime = plusHours(n.toLong())
fun LocalTime.minusHours(n: Long): LocalTime = plusHours(-n)
fun LocalTime.minusHours(n: Int): LocalTime = plusHours(-n.toLong())
fun LocalTime.withHour(h: Int): LocalTime = LocalTime(h, minute, second)
fun LocalTime.withMinute(m: Int): LocalTime = LocalTime(hour, m, second)
fun LocalTime.withSecond(s: Int): LocalTime = LocalTime(hour, minute, s)
fun LocalTime.withNano(n: Int): LocalTime = LocalTime(hour, minute, second, n)
fun LocalTime.isBefore(other: LocalTime): Boolean = this < other
fun LocalTime.isAfter(other: LocalTime): Boolean = this > other
fun LocalTime.toMinuteOfDay(): Int = hour * 60 + minute
/** truncatedTo(ChronoUnit.MINUTES). */
fun LocalTime.toMinutes(): LocalTime = LocalTime(hour, minute)

// ── LocalDateTime ─────────────────────────────────────────────────────────────────────────────

fun LocalDateTime.Companion.of(date: LocalDate, time: LocalTime): LocalDateTime = LocalDateTime(date, time)
fun LocalDateTime.Companion.of(year: Int, month: Int, day: Int, hour: Int, minute: Int): LocalDateTime =
    LocalDateTime(year, month, day, hour, minute)
fun LocalDateTime.Companion.of(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): LocalDateTime =
    LocalDateTime(year, month, day, hour, minute, second)

private fun LocalDateTime.shiftedSeconds(s: Long): LocalDateTime {
    val total = time.toSecondOfDay() + s
    val dayShift = total.floorDiv(86_400L)
    val sec = total.mod(86_400L)
    val t = LocalTime.fromSecondOfDay(sec.toInt())
    return LocalDateTime(date.plusDays(dayShift), LocalTime(t.hour, t.minute, t.second, time.nanosecond))
}

fun LocalDateTime.plusSeconds(n: Long): LocalDateTime = shiftedSeconds(n)
fun LocalDateTime.plusMinutes(n: Long): LocalDateTime = shiftedSeconds(n * 60)
fun LocalDateTime.plusMinutes(n: Int): LocalDateTime = plusMinutes(n.toLong())
fun LocalDateTime.minusMinutes(n: Long): LocalDateTime = plusMinutes(-n)
fun LocalDateTime.minusMinutes(n: Int): LocalDateTime = plusMinutes(-n.toLong())
fun LocalDateTime.plusHours(n: Long): LocalDateTime = shiftedSeconds(n * 3600)
fun LocalDateTime.plusHours(n: Int): LocalDateTime = plusHours(n.toLong())
fun LocalDateTime.minusHours(n: Long): LocalDateTime = plusHours(-n)
fun LocalDateTime.minusHours(n: Int): LocalDateTime = plusHours(-n.toLong())
fun LocalDateTime.plusDays(n: Long): LocalDateTime = LocalDateTime(date.plusDays(n), time)
fun LocalDateTime.plusDays(n: Int): LocalDateTime = plusDays(n.toLong())
fun LocalDateTime.minusDays(n: Long): LocalDateTime = plusDays(-n)
fun LocalDateTime.minusDays(n: Int): LocalDateTime = plusDays(-n.toLong())
fun LocalDateTime.plusWeeks(n: Long): LocalDateTime = LocalDateTime(date.plusWeeks(n), time)
fun LocalDateTime.plusMonths(n: Long): LocalDateTime = LocalDateTime(date.plusMonths(n), time)
fun LocalDateTime.plusYears(n: Long): LocalDateTime = LocalDateTime(date.plusYears(n), time)
fun LocalDateTime.toLocalDate(): LocalDate = date
fun LocalDateTime.toLocalTime(): LocalTime = time
fun LocalDateTime.isBefore(other: LocalDateTime): Boolean = this < other
fun LocalDateTime.isAfter(other: LocalDateTime): Boolean = this > other
fun LocalDateTime.toEpochMillis(tz: TimeZone = zone()): Long = toInstant(tz).toEpochMilliseconds()
/** Minutes from this to [other] (ChronoUnit.MINUTES.between). */
fun LocalDateTime.minutesUntil(other: LocalDateTime): Long =
    (other.toInstant(TimeZone.UTC).toEpochMilliseconds() - toInstant(TimeZone.UTC).toEpochMilliseconds()) / 60_000

fun dateTimeOfMillis(ms: Long, tz: TimeZone = zone()): LocalDateTime =
    Instant.fromEpochMilliseconds(ms).toLocalDateTime(tz)
fun dateOfMillis(ms: Long, tz: TimeZone = zone()): LocalDate = dateTimeOfMillis(ms, tz).date

// ── YearMonth ─────────────────────────────────────────────────────────────────────────────────

fun YearMonth.Companion.now(): YearMonth = LocalDate.now().let { YearMonth(it.year, it.month) }
fun YearMonth.Companion.of(year: Int, month: Int): YearMonth = YearMonth(year, month)
fun YearMonth.Companion.from(date: LocalDate): YearMonth = YearMonth(date.year, date.month)
val YearMonth.monthValue: Int get() = month.number
fun YearMonth.plusMonths(n: Long): YearMonth = atDay(1).plusMonths(n).let { YearMonth(it.year, it.month) }
fun YearMonth.plusMonths(n: Int): YearMonth = plusMonths(n.toLong())
fun YearMonth.minusMonths(n: Long): YearMonth = plusMonths(-n)
fun YearMonth.minusMonths(n: Int): YearMonth = plusMonths(-n.toLong())
fun YearMonth.plusYears(n: Long): YearMonth = YearMonth(year + n.toInt(), month)
fun YearMonth.minusYears(n: Long): YearMonth = YearMonth(year - n.toInt(), month)
fun YearMonth.atDay(d: Int): LocalDate = LocalDate(year, month, d)
fun YearMonth.atEndOfMonth(): LocalDate = LocalDate(year, month, lengthOfMonth())
fun YearMonth.lengthOfMonth(): Int = monthLength(year, month.number)
fun YearMonth.isBefore(other: YearMonth): Boolean = this < other
fun YearMonth.isAfter(other: YearMonth): Boolean = this > other

// ── Small text helpers that String.format did on the JVM ──────────────────────────────────────

/** "%02d" */
fun Int.pad2(): String = toString().padStart(2, '0')
fun Long.pad2(): String = toString().padStart(2, '0')
/** "%02x" of a byte. */
fun Byte.hex2(): String = (toInt() and 0xff).toString(16).padStart(2, '0')
/** "%,d" */
fun Long.grouped(): String {
    val s = kotlin.math.abs(this).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (this < 0) "-$s" else s
}
fun Int.grouped(): String = toLong().grouped()
/** "%.Nf", rounding half up like Java does for these values. */
fun Double.fixed(decimals: Int): String {
    if (isNaN() || isInfinite()) return toString()
    var p = 1L
    repeat(decimals) { p *= 10 }
    val neg = this < 0
    val scaled = kotlin.math.floor(kotlin.math.abs(this) * p + 0.5).toLong()  // half up, as String.format
    val whole = scaled / p
    val frac = scaled % p
    val body = if (decimals == 0) "$whole" else "$whole." + frac.toString().padStart(decimals, '0')
    return if (neg && scaled != 0L) "-$body" else body
}

// ── Formats the shared code used DateTimeFormatter for ────────────────────────────────────────

/** "HH:mm" */
fun LocalTime.hhmm(): String = "${hour.pad2()}:${minute.pad2()}"
/** "h:mm a" in English: "1:05 PM". */
fun LocalTime.h12(): String = "${if (hour % 12 == 0) 12 else hour % 12}:${minute.pad2()} ${if (hour < 12) "AM" else "PM"}"
/** "yyyyMMdd" */
fun LocalDate.basicIso(): String = "${year.toString().padStart(4, '0')}${month.number.pad2()}${day.pad2()}"
/** "yyyyMMdd'T'HHmmss" */
fun LocalDateTime.basicIso(): String = "${date.basicIso()}T${hour.pad2()}${minute.pad2()}${second.pad2()}"
/** Whole months from [from]'s month to [to]'s (ChronoUnit.MONTHS between their YearMonths). */
fun monthsBetween(from: LocalDate, to: LocalDate): Long =
    (to.year * 12L + to.month.number) - (from.year * 12L + from.month.number)
fun monthsBetween(from: YearMonth, to: YearMonth): Long =
    (to.year * 12L + to.month.number) - (from.year * 12L + from.month.number)

// ── Durations, MonthDay, nth weekday ──────────────────────────────────────────────────────────

/** Duration.between(a, b).toMinutes() for times of day (negative when b is earlier). */
fun minutesBetween(a: LocalTime, b: LocalTime): Long = (b.toSecondOfDay() - a.toSecondOfDay()).toLong() / 60
fun minutesBetween(a: LocalDateTime, b: LocalDateTime): Long = a.minutesUntil(b)

data class MonthDay(val month: Month, val day: Int) {
    companion object {
        fun from(date: LocalDate): MonthDay = MonthDay(date.month, date.day)
        fun of(month: Int, day: Int): MonthDay = MonthDay(Month(month), day)
    }
}

/** TemporalAdjusters.dayOfWeekInMonth(n, dow), n from 1. */
fun LocalDate.dayOfWeekInMonth(n: Int, dow: DayOfWeek): LocalDate = firstDayOfMonth().nextOrSame(dow).plusWeeks(n - 1)
/** TemporalAdjusters.lastInMonth(dow). */
fun LocalDate.lastInMonth(dow: DayOfWeek): LocalDate = lastDayOfMonth().previousOrSame(dow)

// ── DateTimeFormatter patterns, for the handful the shared code writes and reads ──────────────
// Letters: yyyy yy MMMM MMM MM M dd d EEEE EEE HH H hh h mm ss a, and 'quoted' text. English only.

private fun tokens(pattern: String): List<String> {
    val out = mutableListOf<String>()
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c == '\'') {
            val end = pattern.indexOf('\'', i + 1).let { if (it < 0) pattern.length else it }
            out += "'" + pattern.substring(i + 1, end)
            i = end + 1
        } else if (c.isLetter()) {
            var j = i
            while (j < pattern.length && pattern[j] == c) j++
            out += pattern.substring(i, j)
            i = j
        } else {
            out += "'$c"
            i++
        }
    }
    return out
}

private fun formatParts(pattern: String, date: LocalDate?, time: LocalTime?): String = buildString {
    for (t in tokens(pattern)) {
        if (t.startsWith("'")) { append(t.substring(1)); continue }
        when (t) {
            "yyyy", "uuuu" -> append(date!!.year.toString().padStart(4, '0'))
            "yy", "uu" -> append((date!!.year % 100).pad2())
            "MMMM" -> append(date!!.month.fullName())
            "MMM" -> append(date!!.month.shortName())
            "MM" -> append(date!!.month.number.pad2())
            "M" -> append(date!!.month.number)
            "dd" -> append(date!!.day.pad2())
            "d" -> append(date!!.day)
            "EEEE" -> append(date!!.dayOfWeek.fullName())
            "EEE", "E" -> append(date!!.dayOfWeek.shortName())
            "HH" -> append(time!!.hour.pad2())
            "H" -> append(time!!.hour)
            "hh" -> append((if (time!!.hour % 12 == 0) 12 else time.hour % 12).pad2())
            "h" -> append(if (time!!.hour % 12 == 0) 12 else time.hour % 12)
            "mm" -> append(time!!.minute.pad2())
            "ss" -> append(time!!.second.pad2())
            "a" -> append(if (time!!.hour < 12) "AM" else "PM")
            else -> append(t)
        }
    }
}

fun LocalDate.format(pattern: String): String = formatParts(pattern, this, null)
fun LocalTime.format(pattern: String): String = formatParts(pattern, null, this)
fun LocalDateTime.format(pattern: String): String = formatParts(pattern, date, time)

/** LocalDate.parse(text, DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)), strict like java's. */
fun LocalDate.Companion.parse(text: String, pattern: String): LocalDate {
    var i = 0
    var y: Int? = null
    var m: Int? = null
    var d: Int? = null
    fun digits(min: Int, max: Int): Int {
        val start = i
        while (i < text.length && i - start < max && text[i].isDigit()) i++
        if (i - start < min) throw IllegalArgumentException("Text '$text' could not be parsed")
        return text.substring(start, i).toInt()
    }
    for (t in tokens(pattern)) {
        if (t.startsWith("'")) {
            val lit = t.substring(1)
            if (!text.startsWith(lit, i)) throw IllegalArgumentException("Text '$text' could not be parsed")
            i += lit.length
            continue
        }
        when (t) {
            "yyyy", "uuuu" -> y = digits(4, 4)
            "yy", "uu" -> y = 2000 + digits(2, 2)
            "MM" -> m = digits(2, 2)
            "M" -> m = digits(1, 2)
            "dd" -> d = digits(2, 2)
            "d" -> d = digits(1, 2)
            "MMM", "MMMM" -> {
                val hit = Month.entries.firstOrNull { mo ->
                    val name = if (t == "MMM") mo.shortName() else mo.fullName()
                    text.regionMatches(i, name, 0, name.length, ignoreCase = true)
                } ?: throw IllegalArgumentException("Text '$text' could not be parsed")
                i += if (t == "MMM") 3 else hit.fullName().length
                m = hit.number
            }
            else -> throw IllegalArgumentException("Unsupported pattern $t")
        }
    }
    if (i != text.length || y == null || m == null || d == null) throw IllegalArgumentException("Text '$text' could not be parsed")
    return LocalDate(y, m, d)
}

/** java.time's date.with(DayOfWeek): that day in the same Monday to Sunday week. */
fun LocalDate.with(d: DayOfWeek): LocalDate = plusDays((d.isoDayNumber - dayOfWeek.isoDayNumber).toLong())
