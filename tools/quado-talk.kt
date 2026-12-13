// Conversation tests for Quado: whole conversations run through the real pipeline (words only,
// no model) against a small sample of tasks, events and notes, each answer applied the way the
// apps apply it, and every reply checked.
//
// Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt, then:
//   TALK=tools/quado-talk.txt ./gradlew :desktopApp:probe -q
// (FILTER=word runs only conversations whose name contains it; VERBOSE=1 prints every turn.)
// Delete the copy afterwards.
//
// The file: "== name" starts a conversation, "> text" is a message, and the lines after it check
// the answer: "? regex" must match what happened, "! regex" must not. What happened is one line:
//   +task "Title" box=… due=… rem=… | ~note "Title": pinned false→true | -event "Title" | ✓task "Title"
//   | setting key=value | open place | reply: … | asks: a / b
// Dates may be written {today}, {+1}, {-1}, {mon}…{sun} (the next one after today). In a message,
// "@task:id" hands a thing over (as Ask Quado does) and "@[id]" is a pick from the @ list.
package com.quadrant.desktop

import com.quadrant.core.assist.AppControl
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

fun main() { runBlocking { talk() } }

private val today: LocalDate = LocalDate.now()

private fun dates(s: String): String {
    var out = s.replace("{today}", today.toString())
    out = Regex("""\{([+-]\d+)\}""").replace(out) { today.plusDays(it.groupValues[1].toLong()).toString() }
    DayOfWeek.entries.forEach { d ->
        val tag = "{" + d.name.take(3).lowercase() + "}"
        if (tag in out) {
            var x = today.plusDays(1); while (x.dayOfWeek != d) x = x.plusDays(1)
            out = out.replace(tag, x.toString())
        }
    }
    return out
}

/** The sample person: a few of each, the way a real week looks. */
private class World {
    val tasks = mutableListOf(
        Task(id = "t-essay", text = "Hand in the essay", quadrant = "do", dueDate = today.plusDays(2).toString(), dueTime = "17:00"),
        Task(id = "t-mom", text = "Call mom", quadrant = "schedule"),
        Task(id = "t-milk", text = "Buy milk", quadrant = "todo"),
        Task(id = "t-flights", text = "Book flights to Denver", quadrant = "schedule", dueDate = today.plusDays(10).toString()),
        Task(id = "t-taxes", text = "File taxes", quadrant = "do", dueDate = today.plusDays(5).toString(), subtasks = listOf(Subtask(text = "Find W2"), Subtask(text = "Fill the form"))),
    )
    val events = mutableListOf(
        Event(id = "e-dentist", title = "Dentist", date = today.plusDays(3).toString(), time = "15:00", durationMin = 60),
        Event(id = "e-standup", title = "Team meeting", date = today.plusDays(1).toString(), time = "10:00", durationMin = 30, repeat = "weekly"),
        Event(id = "e-gym", title = "Gym", date = today.plusDays(1).toString(), time = "07:00", durationMin = 60),
        Event(id = "e-lunch", title = "Lunch with Sam", date = today.toString(), time = "13:00", durationMin = 60, location = "Cafe Rio"),
    )
    val notes = mutableListOf(
        Note(id = "n-groceries", title = "Groceries", body = "[ ] Eggs\n[ ] Milk\n[x] Bread"),
        Note(id = "n-trip", title = "Trip ideas", body = "Denver in spring\nHiking at Red Rocks\nTry the green chile"),
        Note(id = "n-essay", title = "Essay outline", body = "Intro: climate and migration\nBody: three case studies\nConclusion"),
    )
    var settings = Settings(userName = "Sam")
    // Habits and the starter templates (7.6.10), as the apps hand them to Quado.
    val habits = mutableListOf(Habit(id = "h-water", title = "Drink water"))
    val templates = Template.starters
    val turns = mutableListOf<Quado.Turn>()

    fun apply(s: Suggestion) {
        when (s) {
            is Suggestion.NewTask -> tasks += s.task
            is Suggestion.NewEvent -> events += s.event
            is Suggestion.NewNote -> notes += s.note
            is Suggestion.UpdateTask -> tasks.replaceAll { if (it.id == s.after.id) com.quadrant.core.assist.Stuck.counted(it, s.after) else it }
            is Suggestion.UpdateEvent -> events.replaceAll { if (it.id == s.after.id) s.after else it }
            is Suggestion.UpdateNote -> notes.replaceAll { if (it.id == s.after.id) s.after else it }
            is Suggestion.DeleteTask -> tasks.removeAll { it.id == s.task.id }
            is Suggestion.DeleteEvent -> events.removeAll { it.id == s.event.id }
            is Suggestion.DeleteNote -> notes.removeAll { it.id == s.note.id }
            is Suggestion.CompleteTask -> tasks.replaceAll { if (it.id == s.task.id) it.copy(done = !it.done) else it }
            is Suggestion.MoveTask -> tasks.replaceAll { if (it.id == s.task.id) it.copy(quadrant = s.quadrant.id) else it }
            is Suggestion.RescheduleTask -> tasks.replaceAll { if (it.id == s.task.id) com.quadrant.core.assist.Stuck.counted(it, it.copy(dueDate = s.date.toString(), dueTime = s.time?.toString() ?: it.dueTime)) else it }
            is Suggestion.RescheduleEvent -> events.replaceAll { if (it.id == s.event.id) it.copy(date = s.date.toString(), time = s.time?.toString() ?: it.time) else it }
            is Suggestion.ChangeSetting -> settings = AppControl.apply(settings, s.change.key, s.change.value)
            is Suggestion.NewHabit -> habits += s.habit
            is Suggestion.TickHabit -> habits.replaceAll { if (it.id == s.habit.id) it.copy(done = if (s.day.toString() in it.done) it.done - s.day.toString() else it.done + s.day.toString()) else it }
            is Suggestion.UseTemplate -> { tasks += s.tasks; s.note?.let { notes += it } }
            else -> {}
        }
    }
}

private fun q(s: String) = "\"" + s + "\""

private fun diff(a: Any, b: Any, fields: List<Pair<String, (Any) -> Any?>>): String =
    fields.mapNotNull { (n, f) -> val x = f(a); val y = f(b); if (x != y) "$n ${x}→${y}" else null }.joinToString(", ")

private val taskFields: List<Pair<String, (Any) -> Any?>> = listOf(
    "text" to { t -> (t as Task).text }, "box" to { t -> (t as Task).quadrant }, "done" to { t -> (t as Task).done },
    "due" to { t -> (t as Task).dueDate }, "time" to { t -> (t as Task).dueTime }, "rem" to { t -> (t as Task).reminderMin },
    "len" to { t -> (t as Task).durationMin }, "loc" to { t -> (t as Task).location }, "steps" to { t -> (t as Task).subtasks.joinToString("/") { (if (it.done) "x" else "") + it.text } },
    "desc" to { t -> (t as Task).description }, "color" to { t -> (t as Task).color }, "cal" to { t -> (t as Task).linkedEventId.isNotBlank() },
)
private val eventFields: List<Pair<String, (Any) -> Any?>> = listOf(
    "title" to { e -> (e as Event).title }, "date" to { e -> (e as Event).date }, "time" to { e -> (e as Event).time },
    "len" to { e -> (e as Event).durationMin }, "rem" to { e -> (e as Event).reminderMin }, "rep" to { e -> (e as Event).repeat },
    "loc" to { e -> (e as Event).location }, "notes" to { e -> (e as Event).notes }, "allday" to { e -> (e as Event).allDay },
    "color" to { e -> (e as Event).color }, "until" to { e -> (e as Event).repeatUntil },
)
private val noteFields: List<Pair<String, (Any) -> Any?>> = listOf(
    "title" to { n -> (n as Note).title }, "body" to { n -> (n as Note).body.replace("\n", "⏎") }, "pinned" to { n -> (n as Note).pinned },
    "archived" to { n -> (n as Note).archived }, "folder" to { n -> (n as Note).folder }, "color" to { n -> (n as Note).color },
)

private fun show(s: Suggestion): String = when (s) {
    is Suggestion.NewTask -> "+task ${q(s.task.text)} box=${s.task.quadrant} due=${s.task.dueDate} ${s.task.dueTime} rem=${s.task.reminderMin} len=${s.task.durationMin} loc=${s.task.location} steps=${s.task.subtasks.joinToString("/") { it.text }}${if (s.linkCalendar) " cal" else ""}"
    is Suggestion.NewEvent -> "+event ${q(s.event.title)} ${s.event.date} ${if (s.event.allDay) "allday" else s.event.time} len=${s.event.durationMin} rem=${s.event.reminderMin} rep=${s.event.repeat}${if (s.event.repeatDays.isNotBlank()) ":" + s.event.repeatDays else ""} loc=${s.event.location}${s.quadrant?.let { " box=" + it.id } ?: ""}"
    is Suggestion.NewNote -> "+note ${q(s.note.title)} body=${q(s.note.body.replace("\n", "⏎").take(80))}"
    is Suggestion.UpdateTask -> "~task ${q(s.before.text)}: ${diff(s.before, s.after, taskFields)}"
    is Suggestion.UpdateEvent -> "~event ${q(s.before.title)}: ${diff(s.before, s.after, eventFields)}"
    is Suggestion.UpdateNote -> "~note ${q(s.before.title)}: ${diff(s.before, s.after, noteFields)}"
    is Suggestion.DeleteTask -> "-task ${q(s.task.text)}"
    is Suggestion.DeleteEvent -> "-event ${q(s.event.title)}"
    is Suggestion.DeleteNote -> "-note ${q(s.note.title)}"
    is Suggestion.CompleteTask -> "✓task ${q(s.task.text)}"
    is Suggestion.MoveTask -> "~task ${q(s.task.text)}: box ${s.task.quadrant}→${s.quadrant.id}"
    is Suggestion.RescheduleTask -> "~task ${q(s.task.text)}: due ${s.task.dueDate}→${s.date} time ${s.task.dueTime}→${s.time ?: ""}"
    is Suggestion.RescheduleEvent -> "~event ${q(s.event.title)}: date ${s.event.date}→${s.date} time ${s.event.time}→${s.time ?: ""}"
    is Suggestion.LinkTaskToCalendar -> "~task ${q(s.task.text)}: cal false→true"
    is Suggestion.LinkEventToMatrix -> "~event ${q(s.event.title)}: matrix →${s.quadrant.id}"
    is Suggestion.ChangeSetting -> "setting ${s.change.key}=${s.change.value}"
    is Suggestion.OpenPlace -> "open ${s.place.name.lowercase()}"
    is Suggestion.NewHabit -> "+habit ${q(s.habit.title)}"
    is Suggestion.TickHabit -> "✓habit ${q(s.habit.title)}"
    is Suggestion.UseTemplate -> "template ${q(s.template.name)}"
    else -> "${s::class.simpleName} ${q(s.title)}"
}

private class Check(val must: Boolean, val pattern: String)
private class Step(val text: String, val checks: MutableList<Check> = mutableListOf())
private class Talk(val name: String, val steps: MutableList<Step> = mutableListOf())

private fun parse(file: String): List<Talk> {
    val talks = mutableListOf<Talk>()
    java.io.File(file).readLines().forEach { raw ->
        val line = raw.trimEnd()
        when {
            line.startsWith("#") || line.isBlank() -> {}
            line.startsWith("== ") -> talks += Talk(line.removePrefix("== ").trim())
            line.startsWith("> ") -> talks.last().steps += Step(line.removePrefix("> ").replace("\\n", "\n"))
            line.startsWith("? ") -> talks.last().steps.last().checks += Check(true, line.removePrefix("? "))
            line.startsWith("! ") -> talks.last().steps.last().checks += Check(false, line.removePrefix("! "))
        }
    }
    return talks
}

private suspend fun talk() {
    val file = System.getenv("TALK") ?: return
    val filter = System.getenv("FILTER")
    val verbose = System.getenv("VERBOSE") != null
    var checks = 0; var failed = 0; var convos = 0; var badConvos = 0
    for (t in parse(file)) {
        if (filter != null && !t.name.contains(filter, true)) continue
        convos++
        val w = World()
        val log = StringBuilder("══ ${t.name}\n")
        var bad = false
        for (st in t.steps) {
            // "@note:id" / "@task:id" / "@event:id" hands that thing over, as a long press does.
            val said = Regex("""^@(note|task|event):(\S+)$""").find(st.text)?.let { m ->
                when (m.groupValues[1]) {
                    "note" -> w.notes.first { it.id == m.groupValues[2] }.let { com.quadrant.core.assist.NoteHandoff.token(it) }
                    "task" -> w.tasks.first { it.id == m.groupValues[2] }.let { com.quadrant.core.assist.Focus.token(it) }
                    else -> w.events.first { it.id == m.groupValues[2] }.let { com.quadrant.core.assist.Focus.token(it) }
                }
            } ?: st.text
            // "@[id]" is a pick from the @ list: written as "@Title" and handed over as a mention.
            val picks = mutableListOf<Quado.Made>()
            val typed = Regex("""@\[([\w-]+)\]""").replace(said) { m ->
                val id = m.groupValues[1]
                val made = w.tasks.firstOrNull { it.id == id }?.let { Quado.Made("task", it.id, it.text) }
                    ?: w.events.firstOrNull { it.id == id }?.let { Quado.Made("event", it.id, it.title) }
                    ?: w.notes.firstOrNull { it.id == id }?.let { Quado.Made("note", it.id, it.title) }
                if (made == null) m.value else { picks += made; "@" + made.title }
            }
            val a = runCatching {
                Quado.asPlan(com.quadrant.core.data.Plan.ULTRA) { Quado.plan(null, typed, emptyList(), 15, w.tasks.toList(), w.events.toList(), w.notes.toList(), Quado.Profile(name = "Sam"), w.turns.takeLast(4), w.settings, habits = w.habits.toList(), templates = w.templates, mentions = picks) }
            }.getOrElse { e -> Quado.Answer(emptyList(), reply = "CRASH ${e::class.simpleName}: ${e.message}") }
            a.items.forEach { w.apply(it.suggestion) }
            val happened = (a.items.map { show(it.suggestion) } +
                listOf("reply: " + (a.reply ?: "").replace("\n", " ⏎ ")) +
                (if (a.options.isNotEmpty()) listOf("asks: " + a.options.joinToString(" / ")) else emptyList())).joinToString(" | ")
            w.turns += Quado.Turn(st.text, a.reply.orEmpty(), a.asks, a.items.mapNotNull { p ->
                when (val s = p.suggestion) {
                    is Suggestion.NewTask -> Quado.Made("task", s.task.id, s.task.text)
                    is Suggestion.NewEvent -> Quado.Made("event", s.event.id, s.event.title)
                    is Suggestion.NewNote -> Quado.Made("note", s.note.id, s.note.title)
                    else -> null
                }
            }, a.focus)
            log.append("» ${st.text.replace("\n", " ⏎ ")}\n   $happened\n")
            for (c in st.checks) {
                checks++
                val ok = Regex(dates(c.pattern), RegexOption.IGNORE_CASE).containsMatchIn(happened) == c.must
                if (!ok) { failed++; bad = true; log.append("   ✗ ${if (c.must) "expected" else "unwanted"}: ${c.pattern}\n") }
            }
        }
        if (bad) badConvos++
        if (bad || verbose) print(log)
    }
    println("\n$convos conversations, $checks checks, ${checks - failed} passed, $failed failed ($badConvos conversations with a failure)")
    kotlin.system.exitProcess(0)
}
