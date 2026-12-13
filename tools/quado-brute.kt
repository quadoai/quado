// Brute-force check of Quado's reading. Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
// and run `./gradlew :desktopApp:probe -q` (MODE=slots checks the parser alone; MODE=plan the whole pipeline).
package com.quadrant.desktop

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.random.Random
import com.quadrant.core.time.*

private data class Case(
    val text: String, val title: String, val date: LocalDate?, val start: LocalTime?, val end: LocalTime?, val dur: Int?, val rem: Int?,
    val allDay: Boolean, val event: Boolean, val repeat: String? = null, val repDays: String? = null,
)

fun main() { kotlinx.coroutines.runBlocking { run() }; kotlin.system.exitProcess(0) }

private suspend fun run() {
    val today = LocalDate.now()
    if (System.getenv("EXTRA") != null) { runExtra(today); return }
    System.getenv("LECTURE")?.let { path ->
        val o = com.quadrant.core.assist.LectureNotes.organise(java.io.File(path).readText(), today, 48)
        println(o.note.body); println("ACTIONS: ${o.actions} ${o.actionDates}"); return
    }
    System.getenv("TEXT")?.let { texts ->
        texts.split("|").forEach { t ->
            println("» $t\n  slots: ${com.quadrant.core.assist.SlotsProbe.read(t, today)}\n  sg: ${com.quadrant.core.assist.SlotsProbe.signals(t)}")
            val a = Quado.plan(null, t, emptyList(), 15, settings = com.quadrant.core.data.Settings(plan = "student"),
                habits = listOf(com.quadrant.core.data.Habit(title = "Drink water", done = listOf(today.minusDays(1).toString(), today.minusDays(2).toString()))),
                templates = com.quadrant.core.data.Template.starters)
            println("  plan: ${a.reply} :: ${a.items.map { it.details }}")
        }
        return
    }
    val nextMon = today.next(DayOfWeek.MONDAY)
    fun upcoming(d: DayOfWeek) = today.nextOrSame(d)
    val events = listOf("Calculus class", "Dentist appointment", "Team meeting", "Gym session", "Coffee with Ana", "Physics lab", "Book club", "Piano lesson", "Project review", "Lunch with Sam", "Doctor appointment", "Study group", "Job interview", "Yoga class")
    val tasks = listOf("Call mom", "Submit the essay", "Pay rent", "Buy groceries", "Email the professor", "Renew passport", "Clean the kitchen", "Finish the slides")
    val days: List<Pair<String, LocalDate?>> = listOf(
        "" to null, "today" to today, "tomorrow" to today.plusDays(1), "on Monday" to upcoming(DayOfWeek.MONDAY),
        "next Tuesday" to today.next(DayOfWeek.TUESDAY), "Tuesday next week" to nextMon.nextOrSame(DayOfWeek.TUESDAY),
        "next week on Thursday" to nextMon.nextOrSame(DayOfWeek.THURSDAY), "on Thursday" to upcoming(DayOfWeek.THURSDAY),
        "on the 20th" to today.withDayOfMonth(20).let { if (it.isBefore(today)) it.plusMonths(1) else it },
        "on Oct 14" to LocalDate.of(today.year, 10, 14).let { if (it.isBefore(today.minusDays(60))) it.plusYears(1) else it },
        "on 21 October" to LocalDate.of(today.year, 10, 21).let { if (it.isBefore(today.minusDays(60))) it.plusYears(1) else it },
        "in 3 days" to today.plusDays(3), "this Saturday" to upcoming(DayOfWeek.SATURDAY), "the day after tomorrow" to today.plusDays(2),
        "on November 3rd" to LocalDate.of(today.year, 11, 3).let { if (it.isBefore(today.minusDays(60))) it.plusYears(1) else it },
    )
    val t = { h: Int, m: Int -> LocalTime.of(h, m) }
    val times: List<Triple<String, LocalTime?, LocalTime?>> = listOf(
        Triple("", null, null), Triple("at 3pm", t(15, 0), null), Triple("at 9:30am", t(9, 30), null), Triple("from 1pm to 4pm", t(13, 0), t(16, 0)),
        Triple("3pm-4:30pm", t(15, 0), t(16, 30)), Triple("from 10 to 11:30am", t(10, 0), t(11, 30)), Triple("between 2 and 3pm", t(14, 0), t(15, 0)),
        Triple("at noon", t(12, 0), null), Triple("at 7", t(7, 0), null), Triple("from 9 to 5", t(9, 0), t(17, 0)), Triple("at 15:00", t(15, 0), null),
        Triple("at 6:45 pm", t(18, 45), null), Triple("from 11am until 1pm", t(11, 0), t(13, 0)), Triple("8-9am", t(8, 0), t(9, 0)),
    )
    val durs: List<Pair<String, Int?>> = listOf("" to null, "for an hour" to 60, "for 2 hours" to 120, "for 90 minutes" to 90, "for an hour and a half" to 90, "for 45 min" to 45)
    val rems: List<Pair<String, Int?>> = listOf(
        "" to null, "remind me 30 before" to 30, "remind me 30 minutes before" to 30, "remind me an hour before" to 60, "with a 10 minute reminder" to 10,
        "remind me the day before" to 1440, "remind me 15 mins before" to 15, "and remind me 2 hours before" to 120, "no reminder" to -2,
    )
    val leadsE = listOf("", "I have ", "Add ", "Schedule ", "Put in ")
    val leadsT = listOf("", "Remind me to ", "I need to ", "Add a task to ")
    val rnd = Random(42)
    val cases = mutableListOf<Case>()
    if (System.getenv("HARD") != null) cases += hardCases(today, rnd, events, tasks, days.filter { it.second != null }, times, rems)
    else repeat(4000) {
        val isEvent = rnd.nextInt(10) < 7
        val title = if (isEvent) events.random(rnd) else tasks.random(rnd)
        val (dp, date) = days.random(rnd)
        var (tp, st, en) = times.random(rnd)
        var (durP, dur) = durs.random(rnd)
        if (en != null) { durP = ""; dur = null }
        val allDay = isEvent && st == null && rnd.nextInt(5) == 0
        if (allDay) { durP = ""; dur = null }
        val (rp, rem) = rems.random(rnd)
        val lead = if (isEvent) leadsE.random(rnd) else leadsT.random(rnd)
        val parts = mutableListOf(dp, tp, durP, if (allDay) "all day" else "").filter { it.isNotBlank() }.shuffled(rnd)
        val body = (listOf(title) + parts).joinToString(" ")
        val text = (lead + body + (if (rp.isNotBlank()) ", $rp" else "")).trim()
        val expEnd = en ?: if (st != null && dur != null) st.plusMinutes(dur.toLong()) else null
        val expDur = dur ?: if (st != null && en != null) minutesBetween(st, en).toInt() else null
        cases += Case(text, title, date, st, expEnd, expDur, rem, allDay, isEvent)
    }
    val mode = System.getenv("MODE") ?: "slots"
    val fails = mutableMapOf<String, MutableList<String>>()
    fun fail(field: String, c: Case, got: Any?, want: Any?) { fails.getOrPut(field) { mutableListOf() } += "${c.text}  →  got=$got want=$want" }
    for (c in cases) {
        if (mode == "slots") {
            val r = com.quadrant.core.assist.SlotsProbe.read(c.text, today)
            if (!r.title.equals(c.title, true)) fail("title", c, r.title, c.title)
            if (c.date != null && !sameDay(r.date, c.date, c.text)) fail("date", c, r.date, c.date)
            if (c.start != null && r.start != c.start) fail("start", c, r.start, c.start)
            if (c.end != null && r.end != c.end) fail("end", c, r.end, c.end)
            if (c.dur != null && r.durationMin != c.dur) fail("duration", c, r.durationMin, c.dur)
            if (c.rem != null && r.reminderMin != c.rem) fail("reminder", c, r.reminderMin, c.rem)
            if (c.allDay != r.allDay) fail("allDay", c, r.allDay, c.allDay)
        } else {
            val a = Quado.plan(null, c.text, emptyList(), 15, settings = com.quadrant.core.data.Settings())
            val s = a.items.firstOrNull()?.suggestion
            // An appointment with no time and not all day should be asked about, not guessed.
            if (c.event && c.start == null && !c.allDay && a.items.isEmpty() && (a.reply.orEmpty().startsWith("What time") || a.reply.orEmpty().startsWith("When is"))) continue
            if (a.items.size != 1) { fail("items", c, a.items.size.toString() + " " + a.reply, 1); continue }
            when (s) {
                is Suggestion.NewEvent -> {
                    val e = s.event
                    if (!e.title.equals(c.title, true)) fail("title", c, e.title, c.title)
                    if (c.date != null && c.repeat == null && !sameDay(e.date, c.date, c.text)) fail("date", c, e.date, c.date)
                    if (c.start != null && e.time != c.start.toString()) fail("start", c, e.time, c.start)
                    if (c.dur != null && e.durationMin != c.dur) fail("duration", c, e.durationMin, c.dur)
                    if (c.rem != null && c.rem >= 0 && e.reminderMin != c.rem) fail("reminder", c, e.reminderMin, c.rem)
                    if (c.allDay != e.allDay && c.start == null && c.allDay) fail("allDay", c, e.allDay, c.allDay)
                    if (!c.event && c.start == null) fail("kind", c, "event", "task")
                    if (c.repeat != null && e.repeat != c.repeat) fail("repeat", c, e.repeat, c.repeat)
                    if (c.repDays != null && e.repeatDays != c.repDays) fail("repeatDays", c, e.repeatDays, c.repDays)
                }
                is Suggestion.NewTask -> {
                    val k = s.task
                    if (!k.text.equals(c.title, true)) fail("title", c, k.text, c.title)
                    if (c.date != null && !sameDay(k.dueDate, c.date, c.text)) fail("date", c, k.dueDate, c.date)
                    if (c.start != null && k.dueTime != c.start.toString()) fail("start", c, k.dueTime, c.start)
                    if (c.rem != null && c.rem >= 0 && c.date != null && k.reminderMin != c.rem) fail("reminder", c, k.reminderMin, c.rem)
                    if (c.event && (c.start != null || c.allDay || c.repeat != null)) fail("kind", c, "task", "event")
                }
                else -> fail("kind", c, s?.let { it::class.simpleName }, "new item")
            }
        }
    }
    val total = cases.size
    println("MODE=$mode  cases=$total")
    fails.toSortedMap().forEach { (f, list) -> println("  $f: ${list.size} wrong (${"%.1f".format(100.0 * (total - list.size) / total)}% right)") }
    val wrongAny = fails.values.flatten().map { it.substringBefore("  →") }.toSet().size
    println("  fully right: ${total - wrongAny} of $total (${"%.1f".format(100.0 * (total - wrongAny) / total)}%)")
    fails.forEach { (f, list) -> println("── $f"); list.distinctBy { it.substringBefore("  →").replace(Regex("""\b(?:Calculus class|Dentist appointment|Team meeting|Gym session|Coffee with Ana|Physics lab|Book club|Piano lesson|Project review|Lunch with Sam|Doctor appointment|Study group|Job interview|Yoga class|Call mom|Submit the essay|Pay rent|Buy groceries|Email the professor|Renew passport|Clean the kitchen|Finish the slides)\b"""), "X") }.take(12).forEach { println("   $it") } }
}

/** Harder phrasings: date first, deadlines, repeats, birthdays, spoken times, lower case. */
private fun hardCases(
    today: LocalDate, rnd: Random, events: List<String>, tasks: List<String>, days: List<Pair<String, LocalDate?>>,
    times: List<Triple<String, LocalTime?, LocalTime?>>, rems: List<Pair<String, Int?>>,
): List<Case> {
    val t = { h: Int, m: Int -> LocalTime.of(h, m) }
    val spoken = listOf(
        Triple("at half past 3", t(15, 30), null), Triple("at quarter to 5", t(16, 45), null), Triple("at 3 in the afternoon", t(15, 0), null),
        Triple("at 8 in the morning", t(8, 0), null), Triple("at 7 in the evening", t(19, 0), null), Triple("at quarter past 10", t(10, 15), null),
        Triple("at 2:15", t(14, 15), null), Triple("at 11:30", t(11, 30), null), Triple("at 4 pm", t(16, 0), null), Triple("at 10 a.m.", t(10, 0), null),
        Triple("from 2 to 3:30", t(14, 0), t(15, 30)), Triple("from 9am till noon", t(9, 0), t(12, 0)), Triple("1-2pm", t(13, 0), t(14, 0)),
        Triple("at 12:30pm", t(12, 30), null), Triple("at 5:45", t(17, 45), null),
    )
    val allTimes = times.filter { it.second != null } + spoken
    val moreRems = rems + listOf(
        "remind me 30 min early" to 30, "set a reminder 1 hour before" to 60, "alert me 10 minutes before" to 10, "notify me a day before" to 1440,
        "remind me 2 days before" to 2880, "remind me half an hour before" to 30, "with a reminder 20 min before" to 20, "remind me 5 minutes ahead" to 5,
    )
    val durs = listOf("for half an hour" to 30, "for 3 hrs" to 180, "for 1h30" to 90, "for a couple of hours" to 120, "for 20 minutes" to 20, "for 2.5 hours" to 150)
    val names = listOf("Ana", "Sam", "Mom", "Dad", "Leila", "Grandma")
    val dayNames = DayOfWeek.values().toList()
    fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
    fun dn(d: DayOfWeek) = d.name.lowercase().replaceFirstChar { it.uppercase() }
    val out = mutableListOf<Case>()
    repeat(4000) {
        val (rp, rem) = moreRems.random(rnd)
        val remTail = if (rp.isNotBlank()) ", $rp" else ""
        when (rnd.nextInt(7)) {
            0 -> { // Date first, conversational: "On Tuesday at 3pm I have Calculus class"
                val e = events.random(rnd); val (dp, d) = days.random(rnd); val (tp, st, en) = allTimes.random(rnd)
                val lead = listOf("I have", "there's", "I've got", "put").random(rnd)
                val text = cap("$dp $tp $lead $e") + remTail
                out += Case(text, e, d, st, en, en?.let { minutesBetween(st!!, it).toInt() }, rem, false, true)
            }
            1 -> { // Deadline: "Submit the essay by Friday"
                val k = tasks.random(rnd); val (dp, d) = days.random(rnd)
                val word = listOf("by", "due", "before end of day", "no later than").random(rnd)
                val dayPart = dp.removePrefix("on ")
                val text = if (word == "before end of day") "$k $dp before end of day" else "$k $word $dayPart"
                out += Case(text.trim() + remTail, k, d, null, null, null, rem, false, false)
            }
            2 -> { // Repeats
                val e = events.random(rnd); val (tp, st, en) = allTimes.random(rnd)
                val pick = rnd.nextInt(5)
                val ds = dayNames.shuffled(rnd).take(if (pick == 1) 2 else 1).sorted()
                val (phrase, rep, rd) = when (pick) {
                    0 -> Triple("every ${dn(ds[0])}", "weekly", ds.map { it.value }.joinToString(","))
                    1 -> Triple("every ${dn(ds[0])} and ${dn(ds[1])}", "weekly", ds.map { it.value }.joinToString(","))
                    2 -> Triple("on ${dn(ds[0])}s", "weekly", ds.map { it.value }.joinToString(","))
                    3 -> Triple("every weekday", "weekdays", null)
                    else -> Triple("every day", "daily", null)
                }
                val text = (if (rnd.nextBoolean()) "$e $phrase $tp" else "$e $tp $phrase") + remTail
                out += Case(text, e, null, st, en, en?.let { minutesBetween(st!!, it).toInt() }, rem, false, true, rep, rd)
            }
            3 -> { // Birthdays and whole days
                val n = names.random(rnd); val (dp, d) = days.random(rnd)
                val what = listOf("$n's birthday", "$n's anniversary", "Day off", "Holiday").random(rnd)
                out += Case("$what $dp".trim(), what, d, null, null, null, null, true, true)
            }
            4 -> { // Spoken times and odd lengths, any order
                val e = events.random(rnd); val (dp, d) = days.random(rnd); val (tp, st, en) = spoken.random(rnd)
                val (durP, dur) = if (en == null && rnd.nextBoolean()) durs.random(rnd) else ("" to null)
                val parts = listOf(dp, tp, durP).filter { it.isNotBlank() }.shuffled(rnd)
                val text = (listOf(e) + parts).joinToString(" ") + remTail
                val expDur = dur ?: en?.let { minutesBetween(st!!, it).toInt() }
                out += Case(text, e, d, st, en ?: dur?.let { st!!.plusMinutes(it.toLong()) }, expDur, rem, false, true)
            }
            5 -> { // All lower case, no punctuation, typed fast
                val e = events.random(rnd); val (dp, d) = days.random(rnd); val (tp, st, en) = allTimes.random(rnd)
                val text = ("$e ${dp.removePrefix("on ")} $tp" + remTail.replace(",", "")).lowercase()
                out += Case(text, e, d, st, en, en?.let { minutesBetween(st!!, it).toInt() }, rem, false, true)
            }
            else -> { // Tasks at a time: "Remind me to call mom tomorrow at 6"
                val k = tasks.random(rnd); val (dp, d) = days.random(rnd); val (tp, st, _) = allTimes.filter { it.third == null }.random(rnd)
                val lead = listOf("Remind me to", "Don't forget to", "I must", "Need to", "Gotta").random(rnd)
                val text = "$lead ${k.replaceFirstChar { it.lowercase() }} $dp $tp".replace("  ", " ")
                out += Case(text, k, d, st, null, null, null, false, false)
            }
        }
    }
    return out
}

// ---- EXTRA: notes, several things at once, repeats with limits, places, priority, parts of day ----

data class Exp(
    val kind: String, val title: String, val date: LocalDate? = null, val start: LocalTime? = null, val dur: Int? = null,
    val rem: Int? = null, val allDay: Boolean? = null, val repeat: String? = null, val every: Int? = null, val count: Int? = null,
    val until: LocalDate? = null, val location: String? = null, val quadrant: String? = null, val days: String? = null,
)
data class XCase(val text: String, val exp: List<Exp>)

/**
 * "Monday at 9am" said on a Monday evening means next Monday: Quado moves a weekday that is
 * today to next week once its time has passed. The expected dates are worked out without the
 * clock, so accept that one move.
 */
fun sameDay(got: Any?, want: Any?, text: String): Boolean {
    if (got?.toString() == want?.toString()) return true
    val w = runCatching { LocalDate.parse(want.toString()) }.getOrNull() ?: return false
    val today = LocalDate.now()
    val name = today.dayOfWeek.name.lowercase()
    return w == today && got?.toString() == today.plusWeeks(1).toString() && text.lowercase().contains(name)
}

fun extraCases(today: LocalDate, rnd: Random): List<XCase> {
    fun upcoming(d: DayOfWeek) = today.nextOrSame(d)
    fun dn(d: DayOfWeek) = d.name.lowercase().replaceFirstChar { it.uppercase() }
    val t = { h: Int, m: Int -> LocalTime.of(h, m) }
    val events = listOf("Calculus class", "Team meeting", "Gym session", "Coffee with Ana", "Physics lab", "Piano lesson", "Lunch with Sam", "Yoga class", "Doctor appointment", "Study group")
    val tasks = listOf("Call mom", "Submit the essay", "Pay rent", "Buy groceries", "Email the professor", "Renew passport", "Clean the kitchen", "Finish the slides", "Book flights", "Water the plants")
    val notes = listOf("wifi password is hunter2", "gift ideas for Sam", "questions for the tutor", "books to read this summer", "parking spot is level 3", "recipe for banana bread")
    val days = listOf(
        "today" to today, "tomorrow" to today.plusDays(1), "on Monday" to upcoming(DayOfWeek.MONDAY), "on Thursday" to upcoming(DayOfWeek.THURSDAY),
        "next Tuesday" to today.next(DayOfWeek.TUESDAY), "on the 20th" to today.withDayOfMonth(20).let { if (it.isBefore(today)) it.plusMonths(1) else it },
        "on Oct 14" to LocalDate.of(today.year, 10, 14).let { if (it.isBefore(today.minusDays(60))) it.plusYears(1) else it },
        "in 3 days" to today.plusDays(3),
    )
    val times = listOf("at 3pm" to t(15, 0), "at 9:30am" to t(9, 30), "at noon" to t(12, 0), "at 6:45 pm" to t(18, 45), "at 11am" to t(11, 0), "at 4:15pm" to t(16, 15))
    val out = mutableListOf<XCase>()
    fun eventPiece(): Pair<String, Exp> {
        val e = events.random(rnd); val (dp, d) = days.random(rnd); val (tp, st) = times.random(rnd)
        return "$e $dp $tp" to Exp("event", e, d, st)
    }
    fun taskPiece(): Pair<String, Exp> {
        val k = tasks.random(rnd); val (dp, d) = days.random(rnd)
        return when (rnd.nextInt(3)) {
            0 -> "$k $dp" to Exp("task", k, d)
            1 -> "${k.replaceFirstChar { it.lowercase() }} by ${dp.removePrefix("on ")}" to Exp("task", k, d)
            else -> "remind me to ${k.replaceFirstChar { it.lowercase() }} $dp" to Exp("task", k, d)
        }
    }
    repeat(300) {
        val n = notes.random(rnd)
        val (text, title) = when (rnd.nextInt(5)) {
            0 -> "Note: $n" to n
            1 -> "Jot down $n" to n
            2 -> "Make a note: $n" to n
            3 -> "Note to self: $n" to n
            else -> "Write down $n" to n
        }
        out += XCase(text, listOf(Exp("note", title)))
    }
    repeat(1200) {
        val k = 2 + rnd.nextInt(3)
        val pieces = (0 until k).map { if (rnd.nextBoolean()) eventPiece() else taskPiece() }.toMutableList()
        val withNote = rnd.nextInt(4) == 0
        val sep = listOf(", ", " and ", ". ", "; ", "\n", ". Then ", ", and also ").random(rnd)
        var text = pieces.joinToString(sep) { it.first }.replaceFirstChar { it.uppercase() }
        val exps = pieces.map { it.second }.toMutableList()
        if (withNote) { val n = notes.random(rnd); text += "\nNote: $n"; exps += Exp("note", n) }
        out += XCase(text, exps)
    }
    repeat(600) {
        val e = events.random(rnd); val (tp, st) = times.random(rnd); val d = DayOfWeek.entries.random(rnd)
        when (rnd.nextInt(4)) {
            0 -> out += XCase("$e every other ${dn(d)} $tp", listOf(Exp("event", e, start = st, repeat = "weekly", every = 2, days = d.value.toString())))
            1 -> { val n = 2 + rnd.nextInt(8); out += XCase("$e every ${dn(d)} $tp for $n weeks", listOf(Exp("event", e, start = st, repeat = "weekly", count = n, days = d.value.toString()))) }
            2 -> { val u = today.plusDays(30L + rnd.nextInt(60)); val m = u.month.name.lowercase().replaceFirstChar { it.uppercase() }
                out += XCase("$e every ${dn(d)} $tp until $m ${u.dayOfMonth}", listOf(Exp("event", e, start = st, repeat = "weekly", until = u, days = d.value.toString()))) }
            else -> { val n = 3 + rnd.nextInt(10); out += XCase("$e daily $tp $n times", listOf(Exp("event", e, start = st, repeat = "daily", count = n))) }
        }
    }
    repeat(400) {
        val e = events.random(rnd); val (dp, d) = days.random(rnd); val (tp, st) = times.random(rnd)
        val (pp, place) = listOf("at Starbucks" to "Starbucks", "at the library" to "the library", "in Room 204" to "Room 204", "at Central Park" to "Central Park", "at my office" to "my office").random(rnd)
        val text = if (rnd.nextBoolean()) "$e $pp $dp $tp" else "$e $dp $tp $pp"
        out += XCase(text, listOf(Exp("event", e, d, st, location = place)))
    }
    repeat(300) {
        val k = tasks.random(rnd); val (dp, d) = days.random(rnd)
        when (rnd.nextInt(4)) {
            0 -> out += XCase("Urgent: ${k.replaceFirstChar { it.lowercase() }} $dp", listOf(Exp("task", k, d, quadrant = "do")))
            1 -> out += XCase("$k $dp asap", listOf(Exp("task", k, d, quadrant = "do")))
            2 -> out += XCase("$k $dp, it's important", listOf(Exp("task", k, d, quadrant = "do")))
            else -> out += XCase("$k someday, no rush", listOf(Exp("task", k, quadrant = "eliminate")))
        }
    }
    repeat(300) {
        val e = events.random(rnd)
        val (pp, d, st) = listOf(
            Triple("tomorrow morning", today.plusDays(1), t(9, 0)), Triple("tonight", today, t(20, 0)),
            Triple("this evening", today, t(18, 0)), Triple("tomorrow afternoon", today.plusDays(1), t(14, 0)),
            Triple("tomorrow at 8 in the evening", today.plusDays(1), t(20, 0)),
        ).random(rnd)
        out += XCase("$e $pp", listOf(Exp("event", e, d, st)))
    }
    // Messy, the way people really type.
    repeat(800) {
        val e = events.random(rnd)
        val (dp, d) = listOf(
            "tmrw" to today.plusDays(1), "tmr" to today.plusDays(1), "thurs" to upcoming(DayOfWeek.THURSDAY), "on wednsday" to upcoming(DayOfWeek.WEDNESDAY),
            "on tuesdy" to upcoming(DayOfWeek.TUESDAY), "fri" to upcoming(DayOfWeek.FRIDAY), "tomorrow" to today.plusDays(1), "on monday" to upcoming(DayOfWeek.MONDAY),
        ).random(rnd)
        val (tp, st) = listOf("at 3 o'clock" to t(15, 0), "at 3 p.m." to t(15, 0), "at 3:00 PM" to t(15, 0), "at 10 a.m." to t(10, 0), "@ 4pm" to t(16, 0), "at 9" to t(9, 0)).random(rnd)
        val text = when (rnd.nextInt(5)) {
            0 -> "hey quado can you please add ${e.lowercase()} $dp $tp thanks"
            1 -> "$e $dp $tp!!"
            2 -> "$e $dp $tp 🎉"
            3 -> "pls put ${e.lowercase()} in for $dp $tp"
            else -> "um so i have ${e.lowercase()} $dp $tp"
        }
        // A weekday that is today but whose time has gone means next week's.
        val dd = if (d == today && st.isBefore(LocalTime.now())) d.plusWeeks(1) else d
        out += XCase(text, listOf(Exp("event", e, dd, st)))
    }
    repeat(200) {
        val k = tasks.random(rnd); val (dp, d) = days.random(rnd); val (tp, st) = times.random(rnd); val (rp, r) = listOf("10 minutes before" to 10, "an hour before" to 60, "the day before" to 1440).random(rnd)
        out += XCase("Remind me to ${k.replaceFirstChar { it.lowercase() }} $dp $tp, $rp", listOf(Exp("task", k, d, st, rem = r)))
    }
    return out
}

suspend fun runExtra(today: LocalDate) {
    val cases = extraCases(today, Random(7))
    val fails = mutableMapOf<String, MutableList<String>>()
    fun fail(f: String, c: XCase, got: Any?, want: Any?) { fails.getOrPut(f) { mutableListOf() } += "${c.text.replace("\n", " ⏎ ")}  →  got=$got want=$want" }
    for (c in cases) {
        val a = Quado.plan(null, c.text, emptyList(), 15, settings = com.quadrant.core.data.Settings())
        val asking = a.reply.orEmpty().let { it.contains("What time") || it.contains("When is") }
        if (a.items.size != c.exp.size && !asking) { fail("items", c, "${a.items.size} ${a.reply?.replace("\n", " | ")}", c.exp.size); continue }
        a.items.zip(c.exp).forEach { (p, e) ->
            val s = p.suggestion
            val kind = when (s) { is Suggestion.NewTask -> "task"; is Suggestion.NewEvent -> "event"; is Suggestion.NewNote -> "note"; else -> s::class.simpleName }
            if (kind != e.kind) { fail("kind", c, "$kind “${s.title}”", "${e.kind} “${e.title}”"); return@forEach }
            if (!s.title.equals(e.title, true)) fail("title", c, s.title, e.title)
            when (s) {
                is Suggestion.NewEvent -> {
                    val v = s.event
                    if (e.date != null && !sameDay(v.date, e.date, c.text)) fail("date", c, v.date, e.date)
                    if (e.start != null && v.time != e.start.toString()) fail("start", c, v.time, e.start)
                    if (e.repeat != null && v.repeat != e.repeat) fail("repeat", c, v.repeat, e.repeat)
                    if (e.every != null && v.repeatEvery != e.every) fail("every", c, v.repeatEvery, e.every)
                    if (e.count != null && v.repeatCount != e.count) fail("count", c, v.repeatCount, e.count)
                    if (e.until != null && v.repeatUntil != e.until.toString()) fail("until", c, v.repeatUntil, e.until)
                    if (e.days != null && v.repeatDays != e.days) fail("days", c, v.repeatDays, e.days)
                    if (e.location != null && !v.location.equals(e.location, true)) fail("location", c, v.location, e.location)
                }
                is Suggestion.NewTask -> {
                    val k = s.task
                    if (e.date != null && !sameDay(k.dueDate, e.date, c.text)) fail("date", c, k.dueDate, e.date)
                    if (e.start != null && k.dueTime != e.start.toString()) fail("start", c, k.dueTime, e.start)
                    if (e.rem != null && k.reminderMin != e.rem) fail("reminder", c, k.reminderMin, e.rem)
                    if (e.quadrant != null && k.quadrant != e.quadrant) fail("quadrant", c, k.quadrant, e.quadrant)
                }
                else -> {}
            }
        }
    }
    val wrong = fails.values.flatten().map { it.substringBefore("  →") }.toSet().size
    println("MODE=extra  cases=${cases.size}")
    fails.toSortedMap().forEach { (f, l) -> println("  $f: ${l.size}") }
    println("  fully right: ${cases.size - wrong} of ${cases.size} (${"%.1f".format(100.0 * (cases.size - wrong) / cases.size)}%)")
    fails.forEach { (f, l) -> println("── $f"); l.distinct().take(14).forEach { println("   $it") } }
}
