package com.quadrant.core.assist

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * The one way every task and event is read: slot by slot, each slot taking the words it
 * understood out of the sentence, so whatever is left is the name.
 *
 * "Class on Thursday from 1pm to 4pm, remind me 30 before" →
 *   reminder 30 min ("remind me 30 before"), time 1–4 pm ("from 1pm to 4pm"),
 *   day Thursday ("on Thursday") — and the name is what remains: "Class".
 *
 * The old reading found the facts in one place and cut the name out in another, with different
 * patterns, so anything the second pass missed ("from", "30 before", "next week") was left in the
 * title. Here a word belongs either to a fact or to the name, never both and never neither.
 *
 * Order matters and is fixed: reminder first (so "30 before" is not a time), then ranges, single
 * times, durations, all-day, dates, repeats, place and urgency; the leftovers are cleaned of
 * request words ("remind me to", "I have", "can you add") and dangling joiners.
 */
internal object Slots {

    data class Read(
        val title: String,
        val date: LocalDate? = null,
        val start: LocalTime? = null,
        val end: LocalTime? = null,
        val durationMin: Int? = null,
        val allDay: Boolean = false,
        /** Minutes before; 0 = at the time; [NO_REMINDER] = said "no reminder". */
        val reminderMin: Int? = null,
        /** Weekdays it repeats on, when it repeats weekly. */
        val days: List<DayOfWeek> = emptyList(),
        val repeat: Rep? = null,
        val every: Int = 1,
        val until: LocalDate? = null,
        val count: Int? = null,
        val location: String? = null,
        val urgent: Boolean = false,
        val low: Boolean = false,
        /** The box the words name in Eisenhower terms ("important but not urgent"), a [com.quadrant.core.data.Quadrant] id, or null. */
        val box: String? = null,
        val deadline: Boolean = false,
        /** The "by Friday" day, when another day is the one it happens on (7.4.0). */
        val byDate: LocalDate? = null,
        /** A part of the day was named ("tomorrow morning") rather than a clock time. */
        val partOfDay: Boolean = false,
    )

    enum class Rep { DAILY, WEEKDAYS, WEEKLY, MONTHLY, YEARLY }

    const val NO_REMINDER = -2

    // ---- the sentence, and the words already spoken for ----

    private class Sentence(val text: String) {
        val used = BooleanArray(text.length)
        // Spaces between facts may be shared: "from 9 to 5 remind me…" is two facts and one space.
        fun free(r: IntRange) = r.all { it in used.indices && (!used[it] || text[it].isWhitespace()) }
        fun take(r: IntRange) { r.forEach { if (it in used.indices) used[it] = true } }
        /** First match of [re] that touches no word already taken. */
        fun find(re: Regex): MatchResult? {
            // Every starting point, not just non-overlapping matches: a match that runs into a
            // taken word must not hide a shorter one just after it.
            var i = 0
            while (i <= text.length) {
                val m = re.find(text, i) ?: return null
                if (free(m.range)) return m
                i = m.range.first + 1
            }
            return null
        }
        fun findAll(re: Regex): List<MatchResult> {
            // Like [find], every start position counts: "every other Monday" has "every other"
            // taken already, and "Monday" on its own must still be found.
            val out = mutableListOf<MatchResult>()
            var i = 0
            while (i <= text.length) {
                val m = re.find(text, i) ?: break
                if (free(m.range)) { out += m; i = m.range.last + 1 } else i = m.range.first + 1
            }
            return out
        }
        /** What nobody took, as the person wrote it. */
        fun rest(): String = text.indices.joinToString("") { if (used[it]) " " else text[it].toString() }
    }

    fun read(text: String, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): Read {
        val s = Sentence(Refine.normalise(text))
        // 0. The request itself — "I have", "Put in", "Remind me to" — is not part of the name,
        // and must go first so "Put in Coffee with Ana" is never read as a place called "Coffee".
        val leadEnd = s.find(LEAD_FRONT)?.let { s.take(it.range); it.range.last + 1 } ?: 0

        // 0b. "in 20 minutes", "in an hour and a half", "half an hour from now": a time counted from now
        // (7.7.7; "remind me to call the bank in 2 minutes" made a two minute task with no time).
        var fromNow: kotlinx.datetime.LocalDateTime? = null
        s.find(FROM_NOW)?.let { m ->
            val mins = durationOf(m.value.lowercase().replace(Regex("""\bin\s+(?:about|around|roughly|like)?\s*"""), " "))
            // Counted on the clock, not the wall: an hour from now across a DST change is still an hour (7.20).
            if (mins != null && mins in 1..1440) { fromNow = dateTimeOfMillis(kotlinx.datetime.LocalDateTime.of(today, now.withSecond(0).withNano(0)).toEpochMillis() + mins * 60_000L); s.take(m.range) }
        }

        // 1. Reminder — before anything else, so "30 before" is never mistaken for a time.
        var reminder: Int? = null
        s.find(NO_REMIND)?.let { s.take(it.range); reminder = NO_REMINDER }
        if (reminder == null) s.find(REMIND_AT_TIME)?.let { s.take(it.range); reminder = 0 }
        if (reminder == null) s.find(REMIND_DAY_BEFORE)?.let { s.take(it.range); reminder = 1440 }
        if (reminder == null) s.find(REMIND)?.let { m ->
            s.take(m.range)
            reminder = minutes(m.groups["n"]?.value, m.groups["u"]?.value)
        }
        // "Remind me to call mom at 6, 10 minutes before": the reminder said without "remind".
        if (reminder == null) s.find(REMIND_TAIL)?.let { m ->
            s.take(m.range)
            reminder = minutes(m.groups["n"]?.value, m.groups["u"]?.value)
        }
        if (reminder == null) s.find(REMIND_NOUN)?.let { m ->
            s.take(m.range)
            reminder = minutes(m.groups["n"]?.value ?: m.groups["n2"]?.value, m.groups["u"]?.value ?: m.groups["u2"]?.value)
        }
        // "…, remind me 3 hours" at the end, with no "before": before is what it means (7.6.0, the
        // user's screenshot: the words stayed in the event's name and "3 hours" became its length).
        if (reminder == null) s.find(REMIND_BARE)?.let { m ->
            s.take(m.range)
            reminder = minutes(m.groups["n"]?.value, m.groups["u"]?.value)
        }
        // "notify me at 9am": the time is the thing's own time, and the reminder is at it.
        if (reminder == null) s.find(REMIND_AT_CLOCK)?.let { s.take(it.range); reminder = 0 }
        // "…, remind me" with nothing more: the usual reminder, and never part of the name.
        if (reminder == null) s.find(REMIND_ALONE)?.let { s.take(it.range) }

        // 2. A span of time: "from 1pm to 4pm", "3pm-4:30pm", "between 2 and 3", "9 to 5".
        var start: LocalTime? = null
        var end: LocalTime? = null
        s.findAll(RANGE).firstOrNull { m ->
            // "between 2 and 3" is a span; "chapters 3 and 4", "pages 10-20" are counts.
            val joinedByAnd = m.groups["c"]?.value.equals("and", true)
            val counted = COUNTED.containsMatchIn(s.text.substring(0, m.range.first))
            !(joinedByAnd && m.groups["b"] == null) && !(counted && m.groups["m1"] == null && m.groups["m2"] == null && m.groups["b"] == null && m.groups["f"] == null)
        }?.let { m ->
            val endMer = m.groups["m2"]?.value
            val e = m.groups["h2"]?.let { clock(it.value, m.groups["n2"]?.value, endMer) } ?: clockWord(m.groups["w2"]?.value)
            var st = clock(m.groups["h1"]!!.value, m.groups["n1"]?.value, m.groups["m1"]?.value ?: endMer)
            if (e != null && st != null) {
                // "11 to 1pm": the start is before noon. "9 to 5" with no am/pm: nine in the morning.
                if (m.groups["m1"] == null && st.isAfter(e)) st = st.minusHours(12)
                if (m.groups["m1"] == null && endMer == null && m.groups["w2"] == null) {
                    val (a, b) = guessPair(m.groups["h1"]!!.value.toInt(), m.groups["n1"]?.value, m.groups["h2"]!!.value.toInt(), m.groups["n2"]?.value)
                    // "Party from 8 to 11": an evening thing's bare hours are the evening's.
                    if (a.hour in 7..10 && b.hour in 8..11 && EVENING_THING.containsMatchIn(s.text) && !Refine.choreVerb(s.text)) { st = a.plusHours(12); end = b.plusHours(12) }
                    else { st = a; end = b }
                } else end = e
                start = st
                s.take(m.range)
            }
        }

        // 3. One time: "7 in the evening", "at 3pm", "3:30", "15:00", "noon", "half past 4", "at 7".
        if (start == null) s.find(PART_AFTER)?.let { m ->
            val h = m.groups["h"]!!.value.toInt() % 12
            val part = m.groups["p"]!!.value.lowercase()
            start = LocalTime.of(if (part == "morning") h else h + 12, m.groups["n"]?.value?.toInt() ?: 0)
            s.take(m.range)
        }
        if (start == null) (s.find(CLOCK_MIN) ?: s.find(CLOCK_MER))?.let { m ->
            val h = m.groups["h"]!!.value
            val mer = m.groups["m"]?.value
            clock(h, runCatching { m.groups["n"]?.value }.getOrNull(), mer)?.let { t ->
                // "at 2:15" with no am/pm is the afternoon, like a bare "at 2"; "02:15" is meant as written.
                start = if (mer == null && !h.startsWith("0") && t.hour in 1..6) t.plusHours(12) else if (mer == null && !h.startsWith("0")) evening(t, s.text) else t
                s.take(m.range)
            }
        }
        if (start == null) s.find(HALF_QUARTER)?.takeIf { it.groups["h"]!!.value.toInt() <= 23 }?.let { m ->
            val h = m.groups["h"]!!.value.toInt()
            val base = guessHour(h)
            start = when (m.groups["k"]!!.value.lowercase()) {
                "half past" -> base.plusMinutes(30)
                "quarter past" -> base.plusMinutes(15)
                else -> base.minusMinutes(15) // quarter to
            }
            s.take(m.range)
        }
        if (start == null) s.find(NAMED_TIME)?.let { m ->
            start = when (m.groups["w"]!!.value.lowercase()) { "noon", "midday", "lunchtime" -> LocalTime.NOON; else -> LocalTime.MIDNIGHT }
            s.take(m.range)
        }
        // "at 9:60", "at 25" are no time at all, never rolled over to the next hour (7.20).
        if (start == null) s.find(BARE_AT)?.takeIf { m -> m.groups["h"]!!.value.toInt() <= 23 && (m.groups["n"]?.value?.toInt() ?: 0) <= 59 }?.let { m ->
            start = evening(guessHour(m.groups["h"]!!.value.toInt()).plusMinutes((m.groups["n"]?.value?.toLong() ?: 0)), s.text)
            s.take(m.range)
        }
        // "3 in the afternoon", "8 tonight".
        s.find(PART_AFTER)?.let { m ->
            if (start == null) {
                val h = m.groups["h"]!!.value.toInt() % 12
                val part = m.groups["p"]!!.value.lowercase()
                start = LocalTime.of(if (part == "morning") h else h + 12, m.groups["n"]?.value?.toInt() ?: 0)
            }
            s.take(m.range)
        }

        // 4. How long: "for 2 hours", "for an hour and a half", "90 minutes long", "(45 min)".
        var duration: Int? = null
        s.find(DURATION)?.let { m ->
            duration = durationOf(m.value)
            s.take(m.range)
        }

        // 5. All day.
        var allDay = false
        s.find(ALL_DAY)?.let { s.take(it.range); allDay = true }

        // 6. Repeats: "every weekday", "daily", "every other Monday", "Mondays and Thursdays".
        var repeat: Rep? = null
        var every = 1
        var days: List<DayOfWeek> = emptyList()
        var byDay: DayOfWeek? = null
        s.find(EVERY_OTHER)?.let { s.take(it.range); every = 2 }
        s.find(EVERY_N_WEEKS)?.let { m -> s.take(m.range); every = m.groups["n"]!!.value.toIntOrNull() ?: 2; repeat = Rep.WEEKLY }
        // "Monday to Thursday", "Tue through Fri", "from Monday until Wednesday" (7.7.2, the user): every
        // day from the first THROUGH the last, not just the two named. Monday to Friday is weekdays.
        // A move ("from Monday to Thursday") is two days, never a range.
        if (!MOVING.containsMatchIn(s.text)) (s.find(FROM_RANGE) ?: s.find(DAY_RANGE))?.let { m ->
            val a = dayOf(m.groups["a"]!!.value); val b = dayOf(m.groups["b"]!!.value)
            if (a != null && b != null && a != b) {
                val span = generateSequence(a) { it.plus(1) }.takeWhile { it != b }.toList() + b
                s.take(m.range)
                if (span == listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)) repeat = Rep.WEEKDAYS
                else { repeat = Rep.WEEKLY; days = span }
                s.findAll(EVERY_LEAD).forEach { s.take(it.range) }
            }
        }
        when {
            repeat != null -> {}
            s.find(WEEKDAYS) != null -> { s.take(s.find(WEEKDAYS)!!.range); repeat = Rep.WEEKDAYS }
            s.find(DAILY) != null -> { s.take(s.find(DAILY)!!.range); repeat = Rep.DAILY }
            s.find(MONTHLY) != null -> { s.take(s.find(MONTHLY)!!.range); repeat = Rep.MONTHLY }
            s.find(YEARLY) != null -> { s.take(s.find(YEARLY)!!.range); repeat = Rep.YEARLY }
        }
        val ranged = days.isNotEmpty()
        val weekly = s.find(WEEKLY_WORD)?.also { s.take(it.range) } != null
        // Weekdays named: "every Monday", "Mondays and Thursdays", "on Tue and Thu".
        // A day after "by" or "before", next to another day, is the deadline, not a day it repeats
        // on (7.4.0: "call the bank Thursday at 3pm by Friday" was weekly on Thursdays and Fridays).
        // On its own ("submit it by Monday") it's still the day it's due, as before.
        val allDayHits = s.findAll(WEEKDAY)
        val byHits = allDayHits.filter { BY_DAY.containsMatchIn(s.text.substring(0, it.range.first)) }
        val dayHits = if (byHits.isNotEmpty() && byHits.size < allDayHits.size) allDayHits - byHits.toSet() else allDayHits
        if (dayHits.size < allDayHits.size) byHits.forEach { h ->
            BY_DAY.find(s.text.substring(0, h.range.first))?.let { m -> s.take(m.range.first..h.range.last) }
            byDay = byDay ?: dayOf(h.groups["d"]!!.value)
        }
        val named = dayHits.mapNotNull { dayOf(it.groups["d"]!!.value) }.distinct()
        val plural = dayHits.any { it.groups["s"]?.value?.isNotEmpty() == true }
        val everyWord = Regex("""\b(?:every|each)\s+(?:other\s+)?(?:mon|tue|wed|thu|fri|sat|sun)""", RegexOption.IGNORE_CASE).containsMatchIn(s.text)
        if (!ranged && named.isNotEmpty() && (repeat == null || repeat == Rep.WEEKLY) && (plural || everyWord || weekly || named.size >= 2 || every > 1)) {
            repeat = Rep.WEEKLY; days = named
            dayHits.forEach { s.take(it.range) }
            s.findAll(EVERY_LEAD).forEach { s.take(it.range) }
        }
        if (repeat == null && weekly) repeat = Rep.WEEKLY
        // "until Dec 1", "for 6 weeks", "10 times".
        var until: LocalDate? = null
        var count: Int? = null
        s.find(UNTIL)?.let { m -> dateOf(m.groups["d"]!!.value, today)?.let { until = it; s.take(m.range) } }
        // "until the end of the year", "for the rest of the month", "through December", "until next year".
        if (until == null) s.find(UNTIL_PERIOD)?.let { m ->
            s.take(m.range)
            until = when (m.groups["u"]?.value?.lowercase()) {
                "year" -> today.withDayOfYear(today.lengthOfYear())
                "month" -> today.lastDayOfMonth()
                "week" -> today.nextOrSame(DayOfWeek.SUNDAY)
                // A season or a term has no date we can know; the words still aren't the name.
                else -> null
            }
        }
        if (until == null) s.find(UNTIL_NEXT_YEAR)?.let { m -> s.take(m.range); until = today.withDayOfYear(today.lengthOfYear()) }
        if (until == null) s.find(UNTIL_MONTH)?.let { m ->
            val month = MONTHS.indexOf(m.groups["mo"]!!.value.lowercase().take(3)) + 1
            if (month > 0) {
                var first = LocalDate.of(today.year, month, 1)
                if (first.plusMonths(1).isBefore(today)) first = first.plusYears(1)
                // "Until December" said in December can only mean to its end.
                val through = m.groups["k"]!!.value.lowercase().let { it == "through" || it.contains("end") } || !first.isAfter(today)
                until = if (through) first.lastDayOfMonth() else first.minusDays(1)
                s.take(m.range)
            }
        }
        // "For 8 weeks" is that many weeks of it: every day is 7 a week, weekdays 5 (7.7.2; they were 8 times).
        s.find(FOR_WEEKS)?.let { m ->
            if (repeat != null) {
                val perWeek = when (repeat) { Rep.DAILY -> 7 * 1; Rep.WEEKDAYS -> 5; else -> maxOf(1, days.size) }
                count = (numberOf(m.groups["n"]!!.value) ?: 1) * perWeek; s.take(m.range)
            }
        }
        s.find(TIMES)?.let { m -> if (repeat != null) { count = numberOf(m.groups["n"]!!.value); s.take(m.range) } }

        // 7. The day.
        var date: LocalDate? = null
        // "Tuesday next week", "next week on Tuesday", "next week Tuesday".
        s.find(DAY_NEXT_WEEK)?.let { m ->
            val d = dayOf(m.groups["d"]!!.value)!!
            val monday = today.next(DayOfWeek.MONDAY)
            date = monday.nextOrSame(d); s.take(m.range)
        }
        if (date == null) s.find(NEXT_WEEK_DAY)?.let { m ->
            val d = dayOf(m.groups["d"]!!.value)!!
            val monday = today.next(DayOfWeek.MONDAY)
            date = monday.nextOrSame(d); s.take(m.range)
        }
        // "This week I've got a quiz on Wednesday" (7.7.1): the weekday says which day of the week;
        // "this week" alone would have put it on the Friday (or today, on a weekend).
        if (date == null) s.find(THIS_WEEK_ONLY)?.let { tw ->
            s.find(ON_WEEKDAY)?.let { m ->
                dayOf(m.groups["d"]!!.value)?.let { d -> date = today.nextOrSame(d); s.take(tw.range); s.take(m.range) }
            }
        }
        if (date == null) s.find(AFTER_NEXT)?.let { m ->
            val d = dayOf(m.groups["d"]!!.value)!!
            date = today.next(d).plusWeeks(1); s.take(m.range)
        }
        // "A week from Monday": that Monday, then a week on (7.20).
        if (date == null) s.find(WEEK_FROM)?.let { m ->
            date = today.next(dayOf(m.groups["d"]!!.value)!!).plusWeeks(1); s.take(m.range)
        }
        // "On the 31st of next month" (7.20).
        if (date == null) s.find(ORDINAL_NEXT_MONTH)?.let { m ->
            dayInMonth(m.groups["d"]!!.value.toInt(), today.plusMonths(1).withDayOfMonth(1))?.let { date = it; s.take(m.range) }
        }
        if (date == null) s.find(RELATIVE)?.let { m ->
            date = when (m.groups["w"]!!.value.lowercase().replace(Regex("""\s+"""), " ")) {
                "today", "tonight", "this evening", "this afternoon", "this morning" -> today
                "tomorrow", "tmrw", "tmr", "tomorrow morning", "tomorrow afternoon", "tomorrow evening", "tomorrow night" -> today.plusDays(1)
                "the day after tomorrow", "day after tomorrow" -> today.plusDays(2)
                "next week" -> today.next(DayOfWeek.MONDAY)
                // "Sometime this week": by its Friday, or its Sunday once the weekend has come.
                "this week" -> if (today.dayOfWeek.value <= 5) today.nextOrSame(DayOfWeek.FRIDAY) else today.nextOrSame(DayOfWeek.SUNDAY)
                // On a Sunday the weekend is today, and the next one is six days off (7.20).
                "this weekend", "the weekend", "at the weekend", "on the weekend" -> if (today.dayOfWeek == DayOfWeek.SUNDAY) today else today.nextOrSame(DayOfWeek.SATURDAY)
                "next weekend" -> if (today.dayOfWeek == DayOfWeek.SUNDAY) today.next(DayOfWeek.SATURDAY) else today.next(DayOfWeek.SATURDAY).let { if (it.isBefore(today.plusDays(7))) it.plusWeeks(1) else it }
                "next month" -> today.plusMonths(1).withDayOfMonth(1)
                "end of the week", "the end of the week", "end of this week" -> today.nextOrSame(DayOfWeek.FRIDAY)
                "end of next week", "the end of next week" -> today.next(DayOfWeek.MONDAY).plusDays(4)
                "end of the month", "the end of the month", "end of this month" -> today.lastDayOfMonth()
                "in a week", "a week from now", "in one week" -> today.plusWeeks(1)
                "in a fortnight", "in two weeks", "in 2 weeks", "in a couple of weeks" -> today.plusWeeks(2)
                else -> null
            }
            // Parts of the day carry a time too, when no clock time was given.
            val w = m.groups["w"]!!.value.lowercase()
            if (start == null) partTime(w)?.let { start = it }
            if (date != null) s.take(m.range)
        }
        if (date == null) s.find(IN_N)?.let { m ->
            val n = (numberOf(m.groups["n"]!!.value) ?: 1).toLong()
            date = when (m.groups["u"]!!.value.lowercase().trimEnd('s')) { "day" -> today.plusDays(n); "week" -> today.plusWeeks(n); "month" -> today.plusMonths(n); else -> null }
            if (date != null) s.take(m.range)
        }
        if (date == null) s.find(ISO)?.let { m -> runCatching { LocalDate.parse(m.value) }.getOrNull()?.let { date = it; s.take(m.range) } }
        if (date == null) s.find(DAY_MONTH)?.let { m -> monthDay(m.groups["mo"]!!.value, m.groups["d"]!!.value, m.groups["y"]?.value, today)?.let { date = it; s.take(m.range) } }
        if (date == null) s.find(MONTH_DAY)?.let { m -> monthDay(m.groups["mo"]!!.value, m.groups["d"]!!.value, m.groups["y"]?.value, today)?.let { date = it; s.take(m.range) } }
        if (date == null) s.find(SLASH)?.let { m ->
            runCatching {
                val mo = m.groups["a"]!!.value.toInt(); val d = m.groups["b"]!!.value.toInt()
                val y = m.groups["y"]?.value?.toInt()?.let { if (it < 100) 2000 + it else it }
                var dt = LocalDate.of(y ?: today.year, mo, d)
                if (y == null && dt.isBefore(today.minusDays(60))) dt = dt.plusYears(1)
                dt
            }.getOrNull()?.let { date = it; s.take(m.range) }
        }
        if (date == null) s.find(ORDINAL)?.let { m ->
            dayInMonth(m.groups["d"]!!.value.toInt(), today)?.let { date = it; s.take(m.range) }
        }
        if (date == null) s.find(MONTH_ONLY)?.let { m ->
            val month = MONTHS.indexOf(m.groups["mo"]!!.value.lowercase().take(3)) + 1
            var first = LocalDate.of(today.year, month, 1)
            if (first.plusMonths(1).isBefore(today.plusDays(1))) first = first.plusYears(1)
            // "by the end of November" is its last day; "by November", "in November" its first.
            date = if (m.groups["q"]!!.value.lowercase().contains("end")) first.lastDayOfMonth() else maxOf(first, today)
            s.take(m.range)
        }
        // One weekday, not a series: "on Tuesday", "next Tuesday", "this Friday", "Thursday".
        if (date == null && repeat != Rep.WEEKLY) s.find(ONE_WEEKDAY)?.let { m ->
            val d = dayOf(m.groups["d"]!!.value)!!
            val q = m.groups["q"]?.value?.lowercase()
            var target = today.nextOrSame(d)
            if (q == "next" && target == today) target = target.plusWeeks(1)
            // A weekday that is today but whose time has passed means next week's.
            if (target == today && start != null && start!!.isBefore(now) && q != "this") target = target.plusWeeks(1)
            date = target
            s.take(m.range)
            // "Saturday night", "Friday morning": the part of the day goes with the day.
            m.groups["p"]?.value?.let { p -> if (start == null) start = partTime(p.lowercase()) }
        }
        // A repeat with no stated start starts on its first matching day.
        if (date == null && repeat == Rep.WEEKLY && days.isNotEmpty()) {
            date = days.map { today.nextOrSame(it) }.minOrNull()
        }
        if (date == null && repeat == Rep.DAILY) date = today
        // Weekdays start on the next weekday: said on a Sunday, the first one is Monday (7.7.2).
        if (date == null && repeat == Rep.WEEKDAYS) date = generateSequence(today) { it.plusDays(1) }.first { it.dayOfWeek.value <= 5 }

        // Part of the day on its own ("this evening" with no other day word came through above).
        s.find(PART_ALONE)?.let { m ->
            if (start == null) start = partTime(m.value.lowercase())
            s.take(m.range)
        }

        // "December 31st of this year", "the 12th, next year": the year said after a date.
        if (date != null || until != null) s.find(SAID_YEAR)?.let { m ->
            s.take(m.range)
            if (m.value.lowercase().contains("next")) {
                if (until != null && until!!.year == today.year) until = until!!.plusYears(1)
                else if (date != null && date!!.year == today.year) date = date!!.plusYears(1)
            }
        }

        // 8. Place, priority, deadline words.
        var location: String? = null
        location = place(s)
        // The two questions answered together (7.21.1): "important but not urgent" is Schedule, never Do first
        // with "but not" left in the name. A lone "not urgent" or "not important" goes whole too.
        val box = BOXES.firstNotNullOfOrNull { (id, re) -> s.find(re)?.let { s.take(it.range); id } }
        s.findAll(NEGATED).forEach { s.take(it.range) }
        val urgent = box == null && s.findAll(URGENT).onEach { s.take(it.range) }.isNotEmpty()
        val low = s.findAll(LOW).onEach { s.take(it.range) }.isNotEmpty()
        val deadline = s.find(DEADLINE)?.also { s.take(it.range) } != null
        if (!allDay && start == null && WHOLE_DAY_THING.containsMatchIn(s.rest())) allDay = true

        // A time from now stands when no clock time was said; asked to be reminded, the reminder is then.
        fromNow?.let { t ->
            if (start == null && !allDay && (date == null || date == today)) {
                start = t.toLocalTime(); date = t.toLocalDate()
                // Said "in 20 minutes": told then, not some minutes early.
                if (reminder == null) reminder = 0
            }
        }

        // Duration and end, each from the other when only one was said.
        if (start != null && end == null && duration != null) end = start!!.plusMinutes(duration!!.toLong())
        if (start != null && end != null && duration == null) {
            val mins = minutesBetween(start, end).let { if (it <= 0) it + 1440 else it }
            duration = mins.toInt()
        }

        val firstWord = (leadEnd until s.text.length).firstOrNull { !s.text[it].isWhitespace() }
        val factFirst = firstWord != null && s.used[firstWord]
        return Read(
            title = clean(s.rest(), factFirst),
            date = date, start = start, end = end, durationMin = duration, allDay = allDay,
            reminderMin = reminder, days = days, repeat = repeat, every = every, until = until, count = count,
            location = location, urgent = urgent, low = low, box = box, deadline = deadline || byDay != null,
            byDate = byDay?.let { d -> (date ?: today).nextOrSame(d) },
        )
    }

    // ---- the name: what is left, tidied ----

    fun clean(rest: String, factFirst: Boolean = false): String {
        var t = rest.replace(Regex("""\s+"""), " ").trim()
        // Request words at the front — also when the day and time came first and left them there.
        repeat(4) {
            t = t.replace(Regex("""^[,;:–—-]\s*"""), "")
            t = LEAD_FRONT.replace(t, "").trim()
            if (factFirst) t = t.replace(Regex("""(?i)^(?:put|add|schedule|pencil in)\s+"""), "")
            t = LEADS.replace(t, "").trim().let { Refine.stripLead(it) }
        }
        // Never an instruction in a name (7.6.0): whatever a reminder phrase left behind goes, from
        // the instruction to the end ("Lab report. remind be 1" → "Lab report").
        t = INSTRUCTION_TAIL.replace(t, "").trim()
        // Joiners left hanging where facts were taken out.
        var prev: String
        do {
            prev = t
            t = t.replace(Regex("""(?i)(?:^|\s)(?:from|on|at|by|for|to|until|till|between|and|,|-|–|—|with|the|in|starting|starts|that|which|is|it's|its)\s*$"""), "").trim()
            t = t.replace(Regex("""(?i)^(?:and|,|-|–|on|at|then|also|so)\s+"""), "").trim()
            t = t.replace(Regex("""\s*[,;:–—-]\s*(?=[,;:–—-]|$)"""), "").trim()
            t = t.replace(Regex("""\s*[,;:]+\s*(?=[.!?]|$)"""), "").trim()
            t = t.replace(Regex("""\(\s*\)"""), "").trim()
        } while (t != prev)
        if (Regex("""(?i)^an?\s+\S+""").containsMatchIn(t) && t.split(' ').size > 1) t = t.replace(Regex("""(?i)^an?\s+"""), "")
        t = t.replace(Regex("""(?i)[,\s]+(?:thanks|thank you|thx|ty|cheers|please|pls)[.!]*\s*$"""), "")
        t = t.replace(Regex("""(?<=\s|^)@(?=\s|$)"""), " ")
        t = t.replace(Regex("""[\s!.?]*[\p{So}\p{Sk}\x{1F300}-\x{1FAFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]+[\s!.?]*$"""), "").trim()
        t = t.replace(Regex("""\s+([,.!?])"""), "$1").replace(Regex("""\s{2,}"""), " ").trim().trimEnd(',', ';', ':', '-', '–', '—', '.', '!')
        return Naming.polish(t)
    }

    private val INSTRUCTION_TAIL = Regex("""(?i)(?<=\S)[\s,.;:!]+(?:and\s+)?(?:please\s+)?(?:(?:remind|notify|alert|ping|warn)\s+(?:me|be|us|mw)\b|reminders?\b|set (?:a |an )?(?:reminder|alarm)\b|let me know\b|don'?t let me forget\b).*$""")

    // ---- the place ----

    private val PLACE_START = Regex("""(?:^|,\s*|\s)(?<prep>[aA]t|[iI]n|@)\s+(?=\S)""")
    private val PLACE_STOP = setOf(
        "on", "at", "in", "from", "for", "with", "and", "to", "until", "till", "by", "every", "each", "next", "this", "today", "tonight",
        "tomorrow", "remind", "reminder", "before", "after", "then", "around", "about", "between", "due", "all",
    )
    /** "the morning", "the weekend": times, not places. */
    private val NOT_PLACES = setOf(
        "morning", "afternoon", "evening", "night", "weekend", "week", "month", "end", "day", "moment", "meantime", "time", "beginning",
        "middle", "latest", "earliest", "last", "same", "least", "most", "start", "matrix", "calendar", "notes", "list", "app",
    )
    private val PHRASAL_IN = Regex("""(?i)\b(?:hand|hands|handing|turn|turns|turning|fill|filling|check|checking|log|sign|plug|send|sending|pencil|put|drop|pop|move|moving|join|tuck|write|type|key|punch|cash|trade|give|hand it|turn it|fill it|send it)\s*$""")
    private val PLACE_NOUNS = setOf("house", "place", "flat", "apartment", "home", "office", "room", "garden", "farm", "shop", "studio", "cafe", "restaurant")
    /** The app's own places: "put it in Schedule" is a box, not an address. */
    private val APP_PLACES = setOf("schedule", "do", "delegate", "eliminate", "notes", "matrix", "calendar", "quado", "settings", "completed", "trash")

    /**
     * Where it is: "at the library", "at my office", "in Room 204", "at Starbucks", "@ Joe's".
     * Words are taken one at a time and the place stops at the first word already used by
     * another fact ("today", "3pm") or at a joining word, so a place never swallows a time.
     */
    private fun place(s: Sentence): String? {
        for (m in PLACE_START.findAll(s.text)) {
            val prep = m.groups["prep"]!!
            if (!s.free(prep.range)) continue
            // "Hand in the essay", "fill in the form" (7.7.6): the "in" belongs to the verb, so what
            // follows is the thing, not a place (it was a task "Hand" at "the essay").
            if (prep.value.equals("in", true) && PHRASAL_IN.containsMatchIn(s.text.substring(0, prep.range.first))) continue
            val words = Regex("""[\w'&.-]+""").findAll(s.text, m.range.last + 1).toList()
            val taken = mutableListOf<MatchResult>()
            var expectSpace = m.range.last + 1
            for (w in words) {
                // Only words that follow on directly, with nothing but spaces between.
                if (s.text.substring(expectSpace, w.range.first).isNotBlank()) break
                if (!s.free(w.range)) break
                val lower = w.value.lowercase().trimEnd('.', ',')
                if (taken.isNotEmpty() && lower in PLACE_STOP) break
                taken += w
                expectSpace = w.range.last + 1
                if (taken.size >= 4) break
            }
            if (taken.isEmpty()) continue
            val first = taken[0].value
            val ok = when {
                first.lowercase() in setOf("the", "my", "our", "a") ->
                    taken.size >= 2 && taken.drop(1).all { it.value.first().isLetter() } && taken[1].value.lowercase() !in NOT_PLACES
                first.equals("room", true) -> taken.size >= 2
                first[0].isUpperCase() && first.lowercase() !in PLACE_STOP && first.lowercase() !in APP_PLACES -> true
                else -> false
            }
            if (!ok) continue
            // A capitalised place keeps only its capitalised words: "at Central Park tomorrow".
            var keep = if (first[0].isUpperCase() && !first.equals("room", true)) taken.takeWhile { it.value[0].isUpperCase() || it.value[0].isDigit() || it.value.startsWith("'") } else taken
            // "at Jake's house", "at Mum's place": the possessive takes the noun after it.
            if (keep.size < taken.size && keep.last().value.endsWith("'s") && taken[keep.size].value.lowercase() in PLACE_NOUNS) keep = taken.take(keep.size + 1)
            val name = keep.joinToString(" ") { it.value }.trimEnd(',', '.')
            if (name.isBlank()) continue
            s.take(prep.range.first..keep.last().range.last)
            return name
        }
        return null
    }

    // ---- small readers ----

    private fun clock(h: String, n: String?, mer: String?): LocalTime? {
        var hour = h.toIntOrNull() ?: return null
        val minute = n?.toIntOrNull() ?: 0
        val m = mer?.lowercase()?.replace(".", "")?.trim()
        when {
            m == null || m.isEmpty() -> if (hour > 23) return null
            m.startsWith("p") -> { if (hour > 12) return null; if (hour < 12) hour += 12 }
            m.startsWith("a") -> { if (hour > 12) return null; if (hour == 12) hour = 0 }
        }
        if (minute > 59) return null
        return runCatching { LocalTime.of(hour % 24, minute) }.getOrNull()
    }

    /** The first day [d] of a month from [from] on that exists: "the 31st" in November is December's, never a clamped 30th (7.20). */
    private fun dayInMonth(d: Int, from: LocalDate): LocalDate? = if (d !in 1..31) null else
        generateSequence(from.withDayOfMonth(1)) { it.plusMonths(1) }.take(13)
            .mapNotNull { m -> if (d <= m.lengthOfMonth()) m.withDayOfMonth(d) else null }.firstOrNull { !it.isBefore(from) }

    private fun clockWord(w: String?): LocalTime? = when (w?.lowercase()) {
        "noon", "midday" -> LocalTime.NOON; "midnight" -> LocalTime.MIDNIGHT; else -> null
    }

    /** A bare hour as people mean it: seven to eleven is morning, twelve is noon, one to six afternoon. */
    private fun guessHour(h: Int): LocalTime = when (h) {
        in 7..11 -> LocalTime.of(h, 0)
        12 -> LocalTime.NOON
        in 1..6 -> LocalTime.of(h + 12, 0)
        in 13..23 -> LocalTime.of(h, 0)
        else -> LocalTime.of(h % 24, 0)
    }

    /** "9 to 5", "2 to 4", "11 to 1" — neither side said am or pm. */
    private fun guessPair(h1: Int, n1: String?, h2: Int, n2: String?): Pair<LocalTime, LocalTime> {
        val m1 = n1?.toIntOrNull() ?: 0; val m2 = n2?.toIntOrNull() ?: 0
        var a = guessHour(h1).withMinute(m1)
        var b = LocalTime.of(if (h2 in 1..11 && (h2 < h1 || h2 <= 6 || a.hour >= 12)) (h2 + 12) % 24 else h2 % 24, m2)
        if (h1 >= 13) a = LocalTime.of(h1, m1)
        if (h2 >= 13) b = LocalTime.of(h2, m2)
        if (!b.isAfter(a) && b.hour < 12) b = b.plusHours(12)
        return a to b
    }

    /** A bare seven to eleven is the evening when the thing is an evening thing: "dinner at 8", "movie night at 9". */
    private fun evening(t: LocalTime, text: String): LocalTime = when {
        // "Call mom tonight at 8": said to be in the evening, whatever the thing is (7.20).
        t.hour in 1..11 && TONIGHT.containsMatchIn(text) && !MORNING_WORD.containsMatchIn(text) -> t.plusHours(12)
        t.hour in 7..10 && EVENING_THING.containsMatchIn(text) && !MORNING_WORD.containsMatchIn(text) && !Refine.choreVerb(text) -> t.plusHours(12)
        else -> t
    }
    private val TONIGHT = Regex("""(?i)\b(?:tonight|this evening|in the evening)\b""")
    // Only words that are the evening thing itself (the review: "club", "bar", "show" and "ball"
    // also mean book club at ten, the bar exam, show the deck, buy a ball).
    private val EVENING_THING = Regex("""(?i)\b(?:dinner|supper|party|drinks|movie|movies|cinema|concert|gig|theatre|theater|karaoke|bowling|date night|game night|movie night|quiz night|night out|prom|gala|tonight|this evening|in the evening)\b""")
    private val MORNING_WORD = Regex("""(?i)\b(?:morning|breakfast|brunch|am|a\.m\.)\b""")

    private fun partTime(w: String): LocalTime? = when {
        w.contains("morning") -> LocalTime.of(9, 0)
        w.contains("afternoon") -> LocalTime.of(14, 0)
        w.contains("evening") -> LocalTime.of(18, 0)
        // A word of its own: "fortnight" is not night (brain file G14).
        Regex("""\b(?:tonight|night)\b""").containsMatchIn(w) -> LocalTime.of(20, 0)
        else -> null
    }

    private fun minutes(n: String?, unit: String?): Int {
        val w = n?.trim()?.lowercase().orEmpty()
        val k = if (w.startsWith("half")) 0.5 else numberOf(w)?.toDouble() ?: w.toDoubleOrNull() ?: 1.0
        val u = unit?.lowercase().orEmpty()
        return when {
            u.startsWith("h") -> k * 60
            u.startsWith("d") -> k * 1440
            u.startsWith("w") -> k * 10080
            else -> k
        }.toInt()
    }

    private fun durationOf(phrase: String): Int? {
        val p = phrase.lowercase()
        var total = 0.0
        // "1h30": an hour and thirty minutes.
        Regex("""(\d+)h(\d{2})\b""").find(p)?.let { return it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
        Regex("""(\d+(?:\.\d+)?|an?|one|two|three|four|five|six|half an?|half a|a couple of|couple of|a couple|couple|a few|few)\s*(hours?|hrs?|h\b|minutes?|mins?|m\b)""").findAll(p).forEach { m ->
            val n = when (val w = m.groupValues[1]) {
                "a", "an", "one" -> 1.0; "half an", "half a" -> 0.5; "a few", "few" -> 3.0
                else -> numberOf(w.removeSuffix(" of"))?.toDouble() ?: w.toDoubleOrNull() ?: 1.0
            }
            total += if (m.groupValues[2].startsWith("h")) n * 60 else n
        }
        if (p.contains("and a half")) total += 30
        return total.toInt().takeIf { it > 0 }
    }

    fun numberOf(w: String): Int? = w.trim().lowercase().let {
        it.toIntOrNull() ?: mapOf(
            "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
            "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "fifteen" to 15, "twenty" to 20,
            "thirty" to 30, "forty" to 40, "forty-five" to 45, "forty five" to 45, "sixty" to 60, "ninety" to 90, "couple" to 2, "a couple" to 2,
        )[it]
    }

    private fun dayOf(w: String): DayOfWeek? = when (w.lowercase().take(3)) {
        "mon" -> DayOfWeek.MONDAY; "tue" -> DayOfWeek.TUESDAY; "wed" -> DayOfWeek.WEDNESDAY; "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY; "sat" -> DayOfWeek.SATURDAY; "sun" -> DayOfWeek.SUNDAY; else -> null
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun monthDay(mo: String, d: String, y: String?, today: LocalDate): LocalDate? {
        val month = MONTHS.indexOf(mo.lowercase().take(3)) + 1
        if (month == 0) return null
        val year = y?.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
        return runCatching {
            var dt = LocalDate.of(year ?: today.year, month, d.toInt())
            if (year == null && dt.isBefore(today.minusDays(60))) dt = dt.plusYears(1)
            dt
        }.getOrNull()
    }

    private fun dateOf(phrase: String, today: LocalDate): LocalDate? =
        DAY_MONTH.find(phrase)?.let { monthDay(it.groups["mo"]!!.value, it.groups["d"]!!.value, it.groups["y"]?.value, today) }
            ?: MONTH_DAY.find(phrase)?.let { monthDay(it.groups["mo"]!!.value, it.groups["d"]!!.value, it.groups["y"]?.value, today) }
            ?: ISO.find(phrase)?.let { runCatching { LocalDate.parse(it.value) }.getOrNull() }

    // ---- the patterns ----

    private const val I = "(?i)"
    private const val NUM = """(?:\d+(?:\.\d+)?|a couple of|couple of|a couple|a few|an?|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty|forty[- ]five|forty|sixty|ninety|half an?)"""
    private const val UNIT = """(?:minutes?|mins?|min|m|hours?|hrs?|hr|h|days?|weeks?)"""
    private const val MER = """(?:a\.?\s?m\.?|p\.?\s?m\.?|am|pm)"""
    private const val WD = """(?:mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday)?|thu(?:r(?:s(?:day)?)?)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)"""
    private const val MON = """(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"""

    private val NO_REMIND = Regex("""$I\b(?:no|without(?: a)?|don'?t (?:need|want) (?:a )?)\s*reminders?\b|\bdon'?t remind me\b""")
    private val REMIND_AT_TIME = Regex("""$I,?\s*\b(?:remind|alert|notify|ping)(?: me)?\s+(?:at the (?:time|start)|when it (?:starts|begins)|on time)\b""")
    private val REMIND_DAY_BEFORE = Regex("""$I,?\s*\b(?:(?:remind|alert|notify|ping)(?: me)?(?: about it| of it)?\s+)?(?:the |a |one )?(?:day|night) (?:before|ahead|early|earlier|in advance)\b(?:\s+(?:(?:of\s+)?(?:it|them|both|each(?:\s+one)?|all)|each\s+time)\b)?""")
    private val REMIND = Regex("""$I,?\s*\b(?:and\s+)?(?:(?:set|add|give me|with|put|and)\s+(?:an?\s+)?)?(?:remind(?:er)?|alert|notify|ping)(?:\s+me)?(?:\s+for)?(?:\s+(?:about|of)\s+(?:it|them|both|each))?(?:\s+(?:at|about|around))?\s+(?<n>$NUM)\s*(?<u>$UNIT)?\s*(?:before(?:hand)?|prior|early|earlier|ahead|in advance|beforehand)\b(?:\s+(?:(?:of\s+)?(?:it|them|both|each(?:\s+one)?|all|every\s+time)|each\s+time)\b)?""")
    private val REMIND_TAIL = Regex("""$I,\s*(?:and\s+)?(?<n>$NUM)\s*(?<u>$UNIT)\s+(?:before(?:hand)?|early|earlier|ahead|in advance)\s*[.!]?\s*$""")
    private val FROM_NOW = Regex("""$I\bin\s+(?:about\s+|around\s+|roughly\s+|like\s+)?(?:$NUM)\s*(?:hours?|hrs?|minutes?|mins?)\b(?:\s+(?:and\s+)?(?:a half|\d+\s*(?:minutes?|mins?)))?(?:\s+from now)?|\b(?:$NUM)\s*(?:hours?|hrs?|minutes?|mins?)\s+from now\b""")
    private val REMIND_BARE = Regex("""$I[,.;]?\s*\b(?:and\s+)?(?:please\s+)?(?:remind(?:er)?|alert|notify|ping|warn)(?:\s+me)?(?:\s+(?:about|of)\s+(?:it|them))?\s+(?:an?\s+)?(?<n>\d+(?:\.\d+)?|one|two|three|four|five|six|ten|fifteen|twenty|thirty|forty[- ]five|half an?)\s*(?<u>$UNIT)\s*[.!]?\s*$""")
    private val REMIND_AT_CLOCK = Regex("""$I[,.;]?\s*\b(?:and\s+)?(?:please\s+)?(?:remind|alert|notify|ping|warn|nudge)\s+me\b(?=\s+at\s+\d)""")
    private val REMIND_ALONE = Regex("""$I[,.;]?\s*\b(?:and\s+)?(?:please\s+)?(?:(?:remind|alert|notify|ping|warn|nudge)\s+me|set (?:a |an )?(?:reminder|alarm)|with a reminder)\b(?:\s+(?:about|of)\s+(?:it|this|that|them))?\s*[.!]?\s*$""")
    private val REMIND_NOUN = Regex("""$I,?\s*\b(?:with\s+)?(?:an?\s+)?(?<n>$NUM)\s*-?\s*(?<u>$UNIT)\s+reminders?\b|\b(?<n2>$NUM)\s*(?<u2>$UNIT)\s+(?:before(?:hand)?|ahead|in advance)\s+reminders?\b""")

    private val RANGE = Regex(
        """$I\b(?:(?<f>from)|(?<b>between))?\s*(?<h1>\d{1,2})(?::(?<n1>\d{2}))?\s*(?<m1>$MER)?\s*(?<c>-|–|—|to|till|until|and|through)\s*(?:(?<h2>\d{1,2})(?::(?<n2>\d{2}))?\s*(?<m2>$MER)?|(?<w2>noon|midday|midnight))(?!\s*(?:$UNIT|th|st|nd|rd)\b|\s*[%/])""",
    )
    /** Words that make the numbers after them counts, not times: "chapter 3-4", "pages 10 to 20". */
    private val COUNTED = Regex("""$I\b(?:chapters?|ch\.?|pages?|pp?\.|sections?|units?|modules?|questions?|exercises?|problems?|steps?|parts?|items?|seasons?|episodes?|verses?|lines?|slides?|no\.|numbers?|#)\s*$""")
    /** "by November", "end of March": a month with no day. */
    private val MONTH_ONLY = Regex("""$I\b(?<q>by|before|in|during|(?:by\s+)?(?:the\s+)?end of)\s+(?<mo>jan(?:uary)?|feb(?:ruary)?|march|apr(?:il)?|may|june|july|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\b(?!\s*\d)""")
    /** "3:30", "15:00", "3.30pm" — a time with minutes, am/pm optional. */
    private val CLOCK_MIN = Regex("""$I(?:(?:\bat|@|\bfrom|\bstarting(?: at)?|\baround|\babout|\bby)\s+)?\b(?<h>\d{1,2})(?::|\.)(?<n>\d{2})\s*(?<m>$MER)?(?![\w/])""")
    /** "3pm", "3 p.m." — an hour with am/pm. */
    private val CLOCK_MER = Regex("""$I(?:(?:\bat|@|\bfrom|\bstarting(?: at)?|\baround|\babout|\bby)\s+)?\b(?<h>\d{1,2})\s*(?<m>$MER)(?![\w])""")
    private val HALF_QUARTER = Regex("""$I\b(?:at\s+)?(?<k>half past|quarter past|quarter to)\s+(?<h>\d{1,2})\b""")
    private val NAMED_TIME = Regex("""$I\b(?:at\s+|around\s+|by\s+)?(?<w>noon|midday|midnight|lunchtime)\b""")
    private val BARE_AT = Regex("""$I(?:\bat|@|\baround|\babout)\s+(?<h>\d{1,2})(?::(?<n>\d{2}))?(?:\s*o'?clock)?\b(?!\s*(?:$UNIT|th|st|nd|rd)\b|\s*[%/]|\.\d)""")
    // Never the day of a date: "Dec 3 in the morning" is the 3rd, in the morning, not 3 AM (found
    // building the training set, 23 Nov 2026; it also made "December 9 in the afternoon" 9 PM).
    private val PART_AFTER = Regex("""$I\b(?:at\s+)?(?<!(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec|january|february|march|april|june|july|august|september|october|november|december|the)\.?\s{1,2})(?<h>\d{1,2})(?::(?<n>\d{2}))?\s+(?:in the\s+)?(?<p>morning|afternoon|evening|tonight|at night)\b""")
    private val DURATION = Regex("""$I,?\s*\(?\b(?:for|lasting|lasts|takes|about|around)?\s*(?:about\s+)?(?:\d{1,2}h\d{2}|(?:$NUM)\s*(?:hours?|hrs?|h|minutes?|mins?))\b(?:\s*(?:and\s+)?(?:a half|\d+\s*(?:minutes?|mins?|m)\b))?(?:\s+long)?\)?(?!\s*(?:before|ahead|prior|early|earlier|reminder))""")
    private val ALL_DAY = Regex("""$I\b(?:all[- ]day|the whole day|whole day|full day|all of the day)\b""")
    private val EVERY_OTHER = Regex("""$I\bevery (?:other|second)\b""")
    private val EVERY_N_WEEKS = Regex("""$I\bevery (?<n>\d+|two|three|four) weeks\b""")
    /** Text that ends just before a day said as a deadline. */
    private val BY_DAY = Regex("""(?i)\b(?:by|before|no later than|due(?: by| on)?)\s+(?:this\s+|next\s+|the\s+)?$""")
    private val DAY_RANGE = Regex("""$I\b(?:(?:every|each|on)\s+)?(?<a>$WD)s?\s*(?:-|–|—|\bto\b|\bthrough\b|\bthru\b)\s*(?<b>$WD)s?\b""")
    private val FROM_RANGE = Regex("""$I\b(?:(?:every|each)\s+(?:week\s+)?)?from\s+(?<a>$WD)s?\s+(?:until|till|til|to|through|thru)\s+(?<b>$WD)s?\b""")
    // An instruction to move something, said at the start: "Shift at the cafe Tuesday to Saturday" is a shift, not a move.
    private val MOVING = Regex("""$I^\s*(?:(?:hey|ok|okay)\s+)?(?:quado[,:]?\s+)?(?:please\s+)?(?:(?:can|could|would) you\s+(?:please\s+)?)?(?:move|push|shift|reschedule|rebook|change|bump|switch|swap|delay|postpone)\b|\b(?:move|moved|push|pushed|reschedule|rescheduled|rebook|postpone)\b.*\bfrom\s+\w+day\b""")
    private val WEEKDAYS = Regex("""$I\b(?:every weekday|each weekday|on weekdays|weekdays|monday (?:to|through|-) friday|mon(?:day)?\s*-\s*fri(?:day)?)\b""")
    private val DAILY = Regex("""$I\b(?:every day|everyday|daily|each day|every morning|every evening|every night)\b""")
    private val MONTHLY = Regex("""$I\b(?:every month|monthly|each month)\b""")
    private val YEARLY = Regex("""$I\b(?:every year|yearly|annually|each year)\b""")
    private val WEEKLY_WORD = Regex("""$I\b(?:weekly|every week|each week)\b""")
    private val WEEKDAY = Regex("""$I\b(?:(?:on|every|each)\s+(?:other\s+)?)?(?<d>$WD)(?<s>s)?\b""")
    private val EVERY_LEAD = Regex("""$I\b(?:every|each)\b(?=\s*(?:,|and|$))|\b(?:every|each)\s*$""")
    private val UNTIL = Regex("""$I\b(?:until|till|through|ending)\s+(?<d>(?:the\s+)?\d{1,2}(?:st|nd|rd|th)?\s+(?:of\s+)?$MON|$MON\.?\s+\d{1,2}(?:st|nd|rd|th)?|\d{4}-\d{2}-\d{2})\b""")
    private val UNTIL_PERIOD = Regex("""$I\b(?:(?:until|till|through|thru|to)\s+(?:the\s+)?(?:very\s+)?end\s+of|for\s+the\s+rest\s+of|(?:for\s+)?the\s+rest\s+of|for\s+the\s+(?:whole|entire)|all\s+through|throughout)\s+(?:the\s+|this\s+)?(?<u>year|month|week|semester|term|season|school year|summer|winter|spring|fall|autumn)\b""")
    private val UNTIL_NEXT_YEAR = Regex("""$I\b(?:until|till|through)\s+next\s+year\b""")
    private val UNTIL_MONTH = Regex("""$I\b(?<k>until|till|through|thru|until the end of|till the end of|to the end of)\s+(?<mo>jan(?:uary)?|feb(?:ruary)?|march|apr(?:il)?|may|june|july|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\b(?!\s*\d)""")
    private val SAID_YEAR = Regex("""$I,?\s*\b(?:of\s+)?(?:this|next)\s+year\b""")
    private val FOR_WEEKS = Regex("""$I\b(?:for|over)\s+(?:the\s+)?(?:next\s+)?(?<n>\d+|a|one|two|three|four|five|six|eight|ten|twelve)\s+weeks?\b""")
    private val TIMES = Regex("""$I\b(?<n>\d+|two|three|four|five|six|ten|twelve)\s+times\b""")
    private val DAY_NEXT_WEEK = Regex("""$I\b(?:on\s+)?(?<d>$WD)\s+(?:of\s+)?next\s+week\b""")
    private val NEXT_WEEK_DAY = Regex("""$I\bnext\s+week(?:'s)?\s*,?\s*(?:on\s+)?(?<d>$WD)\b""")
    private val THIS_WEEK_ONLY = Regex("""$I\b(?:sometime\s+)?this\s+week\b(?!end)""")
    /** A single weekday said as a day ("on Wednesday", "Wednesday"), never a repeat ("every Wednesday", "Wednesdays"). */
    private val ON_WEEKDAY = Regex("""$I(?<!every\s)(?<!each\s)\b(?:on\s+)?(?<d>$WD)\b(?!s\b)""")
    private val WEEK_FROM = Regex("""$I\b(?:a|one) week from (?:this |next |on )?(?<d>$WD)\b""")
    private val ORDINAL_NEXT_MONTH = Regex("""$I\b(?:on\s+|by\s+|due\s+)?the\s+(?<d>\d{1,2})(?:st|nd|rd|th)\s+(?:of\s+)?next\s+month\b""")
    private val AFTER_NEXT = Regex("""$I\b(?:the\s+)?(?<d>$WD)\s+after\s+next\b""")
    private val RELATIVE = Regex("""$I\b(?:on\s+|by\s+|for\s+|until\s+)?(?<w>the day after tomorrow|day after tomorrow|tomorrow\s+(?:morning|afternoon|evening|night)|tomorrow|tmrw|tmr|today|tonight|this (?:morning|afternoon|evening|weekend|week)|next weekend|next week|next month|(?:at|on) the weekend|the weekend|(?:the )?end of (?:the|this) (?:week|month)|(?:the )?end of next week|in a week|a week from now|in one week|in a fortnight|in two weeks|in 2 weeks|in a couple of weeks)\b""")
    private val IN_N = Regex("""$I\bin\s+(?<n>\d+|a|one|two|three|four|five|six|seven|ten)\s+(?<u>days?|weeks?|months?)\b""")
    private val ISO = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val DAY_MONTH = Regex("""$I\b(?:on\s+|by\s+)?(?:the\s+)?(?<d>\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?(?<mo>$MON)\.?(?:,?\s+(?<y>\d{4}))?\b""")
    private val MONTH_DAY = Regex("""$I\b(?:on\s+|by\s+)?(?<mo>$MON)\.?\s+(?:the\s+)?(?<d>\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(?<y>\d{4}))?\b""")
    private val SLASH = Regex("""\b(?:on\s+|by\s+)?(?<a>\d{1,2})/(?<b>\d{1,2})(?:/(?<y>\d{2,4}))?\b""")
    private val ORDINAL = Regex("""$I\b(?:on\s+|by\s+|due\s+)?the\s+(?<d>\d{1,2})(?:st|nd|rd|th)\b""")
    private val ONE_WEEKDAY = Regex("""$I\b(?:(?:on|by|due|for|until)\s+)?(?:(?<q>this coming|next|this|coming|on)\s+)?(?<d>$WD)\b(?:\s+(?<p>morning|afternoon|evening|night)\b)?""")
    private val PART_ALONE = Regex("""$I\b(?:in the |this |tomorrow )?(?:morning|afternoon|evening)\b|\bat night\b""")
    /** "at the library", "in room 204", "at Starbucks", "@ Joe's" — a place, never a time. */
    private val PLACE = Regex("""(?:,\s*|\s)(?:[aA]t|[iI]n|@)\s+(?<p>(?:the|my|our)\s+[a-z][\w'&-]*(?:\s+[a-z][\w'&-]*){0,2}|[rR]oom\s+\w+|[A-Z][\w'&-]+(?:\s+[A-Z][\w'&-]+){0,3})(?=\s*(?:[,.]|$|\b(?:on|at|from|for|with|remind|every|next|tomorrow|today|this|and)\b))""")
    // "it is important" and "really urgent" go whole (7.0.1): leaving "it is" behind made "Finish the essay, it".
    private val URGENT = Regex("""$I\b(?:(?:it'?s|it is|this is|that'?s|that is|which is)\s+)?(?:(?:really|very|super|quite|so)\s+)?(?:urgent(?:ly)?|asap|a\.s\.a\.p\.|as soon as possible|high priority|top priority|important)\b[!]*""")
    private const val LEAD_IT = """(?:(?:it'?s|it is|this is|that'?s|that is|which is)\s+)?"""
    private const val NOT = """(?:not|isn'?t|is not)\s+(?:that\s+|very\s+|really\s+|too\s+)?"""
    private const val JOIN = """\s*(?:,|and|but|&|though)?\s*(?:(?:it'?s|it is|still)\s+)?"""
    private val BOXES: List<Pair<String, Regex>> = listOf(
        com.quadrant.core.data.Quadrant.ELIMINATE.id to Regex("""$I\b$LEAD_IT(?:neither\s+urgent\s+nor\s+important|neither\s+important\s+nor\s+urgent|${NOT}urgent\s*,?\s*(?:or|nor|and)\s+(?:not\s+)?important|${NOT}important\s*,?\s*(?:or|nor|and)\s+(?:not\s+)?urgent)\b"""),
        com.quadrant.core.data.Quadrant.SCHEDULE.id to Regex("""$I\b$LEAD_IT(?:important$JOIN${NOT}urgent|${NOT}urgent$JOIN(?:but\s+)?important)\b"""),
        com.quadrant.core.data.Quadrant.DELEGATE.id to Regex("""$I\b$LEAD_IT(?:urgent$JOIN${NOT}important|${NOT}important$JOIN(?:but\s+)?urgent)\b"""),
        com.quadrant.core.data.Quadrant.DO.id to Regex("""$I\b$LEAD_IT(?:(?:really\s+|very\s+)?urgent\s*(?:and|&)\s*important|important\s*(?:and|&)\s*urgent)\b"""),
    )
    private val NEGATED = Regex("""$I(?:,\s*|\s)$LEAD_IT$NOT(?:urgent|important|a priority)\b""")
    private val LOW = Regex("""$I\b(?:low priority|no rush|whenever|someday|some day|when i (?:get|have) (?:a )?(?:chance|time))\b""")
    private val DEADLINE = Regex("""$I\b(?:(?:before|by)\s+(?:the\s+)?end of (?:the\s+)?day|by eod|no later than|due(?:\s+(?:on|by))?|deadline(?:\s+(?:is|on))?)\b|(?:^|\s)by(?=\s*$)""")
    /** Things that fill a whole day when no time is given: birthdays, holidays, a day off. */
    private val WHOLE_DAY_THING = Regex("""$I\b(?:birthday|bday|b-day|anniversary|day off|holiday|vacation|bank holiday|public holiday|out of office|ooo)\b""")
    private val LEAD_FRONT = Regex(
        """$I^\s*(?:(?:hey|hi|ok|okay|so|um|uh|erm|please|pls|plz|well|right|quick one|oh)[,\s]+)*(?:quado[,:]?\s+)?(?:please\s+|pls\s+|plz\s+)?(?:(?:can|could|would|will) you(?: please| pls)?\s+)?""" +
            """(?:""" +
            // Request verbs, optionally naming the kind of thing ("add a task to", "schedule an event:").
            """(?:add|create|schedule|set up|put in|put down|pop in|stick in|pencil in|book in|jot down|note down|block out)\b(?:\s+(?:me\s+)?(?:an?|my)\b)?(?:\s+(?:new\s+)?(?:task|event|reminder|appointment|entry|item|to-?do)\b(?:\s*(?:for|to|called|named|about|:|-))?)?""" +
            // "make / put / book a task…", "book a dentist appointment": only with an article.
            """|(?:make|put|pop)\s+(?:me\s+)?(?:an?)\b(?:\s+(?:new\s+)?(?:task|event|reminder|appointment|entry)\b(?:\s*(?:for|to|called|named|about|:|-))?)?""" +
            // "Book a dentist appointment" is the appointment; "book a table" is the booking itself.
            """|book\s+(?:me\s+)?(?:an?)\b(?=\s+(?:new\s+)?(?:\w+\s+)?(?:task|event|reminder|appointment|entry|meeting|session|class|lesson|consultation|check ?up)\b)(?:\s+(?:new\s+)?(?:task|event|reminder|appointment|entry)\b(?:\s*(?:for|to|called|named|about|:|-))?)?""" +
            // The ways people start: "I have", "remind me to", "don't let me forget".
            """|(?:remind|nudge|ping|alert) me (?:to|about)|don'?t (?:let me )?forget (?:to|about)|remember to|make sure (?:i|to)""" +
            """|i (?:also )?(?:have|need|want|must|should|gotta|have got) to|i(?:'ve| have)? got(?:\s+(?:an?|my))?|i have(?:\s+(?:an?|my))?|i'?ve got(?:\s+(?:an?|my))?""" +
            """|there'?s(?:\s+(?:an?|my))?|there is(?:\s+(?:an?|my))?|we have(?:\s+an?)?|i'?m (?:going to|off to|meeting|seeing)|need to|have to|gotta|got to""" +
            """)\b\s*""",
    )
    private val LEADS = Regex("""$I^(?:please\s+|can you\s+|could you\s+|would you\s+|quado,?\s+)?(?:add|create|make|schedule|set up|put|book in|pencil in|new)\s+(?:an?\s+|the\s+)?(?:(?:task|event|reminder|appointment|entry)\s*(?:for|to|called|named|:|-)?\s*)?""")
}
