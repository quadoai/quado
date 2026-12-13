package com.quadrant.desktop

// Paraphrase test (7.7.2, the user: "test Quado 10,000 times with difficult and long requests…
// so that when users say different ways of saying the same thing… it produces the same result.
// Use different tests every time").
//
// Each case is one meaning (what, which days, what time, how long, how often, the reminder), said
// three to five different ways. Every wording must give the same thing, and that thing must be the
// meaning. A fresh seed every run, printed, so a failure can be replayed with SEED=n.
//
//   cp tools/quado-paraphrase.kt desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
//   CASES=10000 ./gradlew :desktopApp:probe -q        (SEED=123 to replay, SHOW=40 to print more)
//   HARD=1 adds talk around each wording ("hey quado can you …", "um", "thanks") and CASES/2
//   messages carrying two things at once (an event and a task), both of which must come out right.
//   rm desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.random.Random
import com.quadrant.core.time.*

private val DAYS = DayOfWeek.values().toList()
private fun full(d: DayOfWeek) = d.name.lowercase().replaceFirstChar { it.uppercase() }
private fun short(d: DayOfWeek) = full(d).take(3)

/** What was meant. Days empty and no date means "no day said". */
private data class Meaning(
    val kind: String, val title: String,
    val days: List<DayOfWeek> = emptyList(), val repeat: String = "none",
    val dayOfWeek: DayOfWeek? = null,
    val start: Pair<Int, Int>? = null, val minutes: Int? = null,
    val weeks: Int? = null, val reminder: Int? = null,
)

private data class Got(val kind: String, val title: String, val repeat: String, val days: Set<Int>, val dow: Int?, val time: String, val minutes: Int, val count: Int, val reminder: Int) {
    override fun toString() = "$kind \"$title\" repeat=$repeat days=$days dow=$dow time=$time min=$minutes count=$count rem=$reminder"
}

private fun clock(h: Int, m: Int, r: Random): String {
    val h12 = if (h % 12 == 0) 12 else h % 12
    val ampm = if (h < 12) "am" else "pm"
    val mm = if (m == 0) "" else ":%02d".format(m)
    return when (r.nextInt(4)) {
        0 -> "$h12$mm$ampm"
        1 -> "$h12$mm $ampm"
        2 -> "$h12${if (m == 0) ":00" else mm} $ampm"
        else -> "$h12$mm${ampm.uppercase()}"
    }
}

private val EVENTS = listOf("Work", "Gym", "Math class", "Chemistry lab", "Team meeting", "Piano lesson", "Yoga", "Soccer practice", "Book club", "Biology lecture", "Band practice", "Swim training", "Study group", "Dance class", "Choir rehearsal", "Cafe shift", "Physio appointment", "Spanish class")
private val TASKS = listOf("Finish the essay", "Call the bank", "Buy groceries", "Email the landlord", "Pay the phone bill", "Clean the kitchen", "Submit the lab report", "Book a haircut", "Renew the passport", "Water the plants", "Return the library books", "Pick up the dry cleaning")

/** One meaning and its wordings. */
private fun makeCase(r: Random): Pair<Meaning, List<String>> {
    val type = r.nextInt(100)
    return when {
        type < 70 -> eventCase(r)
        else -> taskCase(r)
    }
}

private fun eventCase(r: Random): Pair<Meaning, List<String>> {
    val title = EVENTS.random(r)
    val shape = r.nextInt(5) // 0 range, 1 two days, 2 weekdays, 3 daily, 4 one weekday
    var days: List<DayOfWeek> = emptyList()
    var repeat = "weekly"
    var one: DayOfWeek? = null
    val dayWords: List<String> = when (shape) {
        0 -> {
            val a = DAYS.random(r); val len = 2 + r.nextInt(3)
            days = generateSequence(a) { it.plus(1) }.take(len + 1).toList()
            if (days == DAYS.take(5)) repeat = "weekdays"
            val b = days.last()
            listOf("${full(a)} to ${full(b)}", "${full(a)} through ${full(b)}", "${full(a)} thru ${full(b)}", "${short(a)}-${short(b)}", "from ${full(a)} until ${full(b)}", "${full(a)}-${full(b)}", "every ${full(a)} to ${full(b)}", "${full(a)} to ${full(b)} every week")
        }
        1 -> {
            val pick = DAYS.shuffled(r).take(2).sortedBy { it.value }
            days = pick
            val (a, b) = pick
            listOf("${full(a)} and ${full(b)}", "${full(a)}s and ${full(b)}s", "every ${full(a)} and ${full(b)}", "on ${full(a)} and ${full(b)}", "${short(a)} and ${short(b)}", "every ${full(a)} and every ${full(b)}")
        }
        2 -> { repeat = "weekdays"; listOf("every weekday", "on weekdays", "weekdays", "Monday to Friday", "Mon-Fri", "Monday through Friday", "every weekday from Monday to Friday".let { "every weekday" }) }
        3 -> { repeat = "daily"; listOf("every day", "daily", "each day", "every single day", "everyday") }
        else -> {
            repeat = "none"; one = DAYS.random(r)
            listOf("on ${full(one)}", full(one), "this ${full(one)}", "on ${short(one)}", "this coming ${full(one)}")
        }
    }
    // Times stay clear of what can only be read one way ("7 to 6" with no am/pm is left out).
    val h = listOf(6, 7, 8, 9, 10, 11, 13, 14, 15, 16, 17, 18, 19).random(r)
    val m = listOf(0, 0, 0, 15, 30, 45).random(r)
    val minutes = listOf(30, 45, 60, 90, 120, 180).random(r)
    val endMin = h * 60 + m + minutes
    val (eh, em) = (endMin / 60) to (endMin % 60)
    val timeWords = buildList {
        add("from ${clock(h, m, r)} to ${clock(eh, em, r)}")
        add("${clock(h, m, r)} to ${clock(eh, em, r)}")
        add("${clock(h, m, r)}-${clock(eh, em, r)}")
        add("between ${clock(h, m, r)} and ${clock(eh, em, r)}")
        val dur = when (minutes) { 30 -> "half an hour"; 45 -> "45 minutes"; 60 -> listOf("an hour", "1 hour", "one hour").random(r); 90 -> listOf("an hour and a half", "90 minutes", "1.5 hours").random(r); 120 -> listOf("2 hours", "two hours").random(r); else -> listOf("3 hours", "three hours").random(r) }
        add("at ${clock(h, m, r)} for $dur")
    }
    val weeks = if (repeat != "none" && r.nextInt(4) == 0) listOf(4, 6, 8, 10, 12).random(r) else null
    val weekWords = weeks?.let { w -> listOf("for $w weeks", "for the next $w weeks") }
    val reminder = if (r.nextInt(3) == 0) listOf(10, 15, 30, 60).random(r) else null
    val remWords = reminder?.let { mn ->
        val amount = if (mn == 60) listOf("an hour", "1 hour").random(r) else "$mn minutes"
        listOf("remind me $amount before", "with a reminder $amount before", "and remind me $amount before")
    }
    val leads = listOf("", "", "I have ", "I've got ", "add ", "put ", "schedule ", "can you add ", "please add ", "I got ")
    val wordings = (0 until 4 + r.nextInt(2)).map {
        val parts = mutableListOf(title.replaceFirstChar { c -> if (r.nextBoolean()) c.lowercaseChar() else c }, dayWords.random(r), timeWords.random(r))
        // Order: what, when, time; or when first; or time before the day.
        val order = when (r.nextInt(3)) { 0 -> listOf(0, 1, 2); 1 -> listOf(1, 0, 2); else -> listOf(0, 2, 1) }
        var s = leads.random(r) + order.joinToString(" ") { parts[it] }
        weekWords?.let { s += " " + it.random(r) }
        remWords?.let { s += (if (r.nextBoolean()) ", " else " ") + it.random(r) }
        s.trim().replace(Regex("""\s+"""), " ")
    }.distinct()
    val meaning = Meaning("event", title, days = days.sortedBy { it.value }, repeat = repeat, dayOfWeek = one, start = h to m, minutes = minutes, weeks = weeks, reminder = reminder)
    return meaning to wordings
}

private fun taskCase(r: Random): Pair<Meaning, List<String>> {
    val title = TASKS.random(r)
    val day = DAYS.random(r)
    val verbLower = title.replaceFirstChar { it.lowercaseChar() }
    val dayWords = listOf("on ${full(day)}", full(day), "this ${full(day)}", "on ${short(day)}")
    val leads = listOf("", "I need to ", "I have to ", "I've got to ", "gotta ", "don't let me forget to ", "add a task to ", "I should ", "make sure I ")
    val wordings = (0 until 4 + r.nextInt(2)).map {
        val lead = leads.random(r)
        val t = if (lead.isEmpty()) title else verbLower
        val d = dayWords.random(r)
        if (r.nextBoolean()) "$lead$t $d".trim() else "${d.replaceFirstChar { it.uppercase() }} $lead$t".trim()
    }.distinct()
    return Meaning("task", title, dayOfWeek = day) to wordings
}

private fun got(s: Suggestion): Got? = when (s) {
    is Suggestion.NewEvent -> s.event.let { e ->
        Got("event", e.title.lowercase(), e.repeat, e.repeatDays.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(),
            if (e.repeat == "none") LocalDate.parse(e.date).dayOfWeek.value else null, e.time, e.durationMin, e.repeatCount, e.reminderMin)
    }
    is Suggestion.NewTask -> s.task.let { t ->
        Got("task", t.text.lowercase(), "none", emptySet(), t.dueDate.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it).dayOfWeek.value }, t.dueTime, t.durationMin, 0, -2)
    }
    else -> null
}

/** Where the result differs from the meaning, in words; empty when it's right. */
private fun wrong(m: Meaning, g: Got): List<String> = buildList {
    if (g.kind != m.kind) add("kind ${g.kind}")
    if (g.title != m.title.lowercase()) add("title \"${g.title}\"")
    if (m.kind == "task") { if (g.dow != m.dayOfWeek?.value) add("due day ${g.dow}"); return@buildList }
    if (g.repeat != m.repeat) add("repeat ${g.repeat}")
    if (m.repeat == "weekly" && g.days != m.days.map { it.value }.toSet()) add("days ${g.days}")
    if (m.repeat == "none" && g.dow != m.dayOfWeek?.value) add("day ${g.dow}")
    m.start?.let { (h, mm) -> if (g.time != "%02d:%02d".format(h, mm)) add("time ${g.time}") }
    m.minutes?.let { if (g.minutes != it) add("length ${g.minutes}") }
    m.weeks?.let { w ->
        val per = when (m.repeat) { "weekly" -> m.days.size; "weekdays" -> 5; "daily" -> 7; else -> 1 }
        if (g.count != w * per) add("count ${g.count}")
    }
    m.reminder?.let { if (g.reminder != it) add("reminder ${g.reminder}") }
}

/** Talk around the request, the way people really type and speak (HARD). */
private fun messy(w: String, r: Random): String {
    var s = w
    // "Can you" only goes before something you'd ask someone to do ("can you add …"), as people say it.
    val asks = Regex("""^(?:add|put|schedule)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)
    if (r.nextInt(3) == 0) s = (if (asks) listOf("hey quado ", "hey quado, can you ", "um ", "ok so ", "quado can you ", "quado ") else listOf("hey quado ", "um ", "ok so ", "so basically ", "quado ")).random(r) + s.replaceFirstChar { it.lowercaseChar() }
    if (r.nextInt(3) == 0) s += listOf(" please", " thanks", " thank you", " pls", "!", ".").random(r)
    return s
}

private val JOINS = listOf(". Also ", " and also ", ". Then ", ", and ", ". Oh and ", ". ")

fun main() {
    val seed = System.getenv("SEED")?.toLongOrNull() ?: System.nanoTime()
    val total = System.getenv("CASES")?.toIntOrNull() ?: 10_000
    val show = System.getenv("SHOW")?.toIntOrNull() ?: 25
    val r = Random(seed)
    var consistent = 0; var right = 0; var asked = 0
    val failures = mutableListOf<String>()
    val reasons = mutableMapOf<String, Int>()
    val hard = System.getenv("HARD") != null
    var pairs = 0; var pairsRight = 0
    val pairFails = mutableListOf<String>()
    kotlinx.coroutines.runBlocking {
        // Two things in one message: both must come out, each right, whatever the order and the joiner.
        if (hard) repeat(total / 2) {
            val (a, aw) = eventCase(r); val (b, bw) = taskCase(r)
            val msg = messy(aw.random(r), r).trimEnd('.', '!') + JOINS.random(r) + bw.random(r).replaceFirstChar { c -> c.lowercaseChar() }.let { if (r.nextBoolean()) it.replaceFirstChar { c -> c.uppercaseChar() } else it }
            val ans = Quado.plan(null, msg, emptyList(), com.quadrant.core.data.Reminder.NONE, tasks = emptyList(), events = emptyList(), notes = emptyList())
            val gots = ans.items.mapNotNull { got(it.suggestion) }
            pairs++
            val ok = gots.size == 2 && gots.any { wrong(a, it).isEmpty() } && gots.any { wrong(b, it).isEmpty() }
            if (ok) pairsRight++ else if (pairFails.size < show) pairFails += "PAIR \"$msg\"\n   -> ${gots.joinToString("\n      ")}${if (ans.options.isNotEmpty()) "\n   asked: " + ans.reply else ""}\n   meant: $a\n          $b"
        }
        repeat(total) {
            val (meaning, plain) = makeCase(r)
            val wordings = if (hard) plain.map { messy(it, r) }.distinct() else plain
            val results = wordings.map { w ->
                val a = Quado.plan(null, w, emptyList(), com.quadrant.core.data.Reminder.NONE, tasks = emptyList(), events = emptyList(), notes = emptyList())
                if (a.items.isEmpty() && a.options.isNotEmpty()) asked++
                w to (a.items.singleOrNull()?.suggestion?.let(::got))
            }
            val same = results.map { it.second }.distinct().size == 1 && results.first().second != null
            if (same) consistent++
            val bad = results.mapNotNull { (w, g) -> val why = if (g == null) listOf("nothing made") else wrong(meaning, g); if (why.isEmpty()) null else Triple(w, g, why) }
            if (same && bad.isEmpty()) right++
            else {
                bad.flatMap { it.third }.map { it.substringBefore(' ').let { k -> if (k == "title") "title" else it.substringBefore(' ') } }.distinct().forEach { reasons[it] = (reasons[it] ?: 0) + 1 }
                if (failures.size < show) failures += buildString {
                    append("MEANT ${meaning}\n")
                    results.forEach { (w, g) -> append("  \"$w\"\n     -> ${g ?: "nothing"}${bad.firstOrNull { it.first == w }?.third?.let { "   ✗ " + it.joinToString(", ") } ?: ""}\n") }
                }
            }
        }
    }
    println("seed=$seed cases=$total")
    println("same result for every wording: $consistent of $total (${"%.1f".format(consistent * 100.0 / total)}%)")
    println("right and the same:            $right of $total (${"%.1f".format(right * 100.0 / total)}%)")
    println("cases where a wording asked a question instead: $asked")
    println("what was wrong, by kind: " + reasons.entries.sortedByDescending { it.value }.joinToString { "${it.key}=${it.value}" })
    if (hard) println("two things in one message, both right: $pairsRight of $pairs (${"%.1f".format(pairsRight * 100.0 / maxOf(1, pairs))}%)")
    failures.forEach { println(it) }
    pairFails.forEach { println(it) }
}
