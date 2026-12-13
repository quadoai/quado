// The training set's teacher (docs/quado-model-training.md, Stage B, run 1).
//
// Every conversation in the given talk files is replayed through the real pipeline with no model
// (Quado.plan(null, …)), turn by turn, against a sample world, on a pinned "today" (core.time.Now),
// and each turn is written as one JSON line: the exact prompt the app would send the model
// (Quado.prompt) and the four field answer the model should give ({"intent","title","target",
// "reply"}, or an array of them), read off what the code did. Turns the code can't label (it asked a
// question, it fell back to "I could only work from the words", it changed a setting) go to the pile
// file for hand labelling instead.
//
//   cp tools/quado-dataset.kt desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
//   DATA="src:path,src:path,…" OUT=/dir RUNS=2 ./gradlew :desktopApp:probe -q
//   rm desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
//
// A source named blind* is held back: its lines go to blind.jsonl only, never train or val. Splits
// are by family (a conversation's name up to its first "|"), so every wording of one meaning lands
// in the same split. "# world=gen" in a file gives each conversation one of 40 generated worlds, and
// {T0}..{T5} {E0}..{E3} {N0}..{N2} (or lower case {t0}…) in its messages name that world's things.
package com.quadrant.desktop

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Scope
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.*
import com.quadrant.core.time.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toInstant
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

fun main() { runBlocking { dataset() } }

private class Convo(val source: String, val family: String, val name: String, val gen: Boolean, val turns: MutableList<String> = mutableListOf())

private fun read(source: String, path: String): List<Convo> {
    val out = mutableListOf<Convo>()
    var gen = false
    for (line in File(path).readLines()) {
        when {
            line.trim() == "# world=gen" -> gen = true
            line.startsWith("== ") -> {
                val name = line.removePrefix("== ").trim()
                out += Convo(source, source + ":" + name.substringBefore("|").trim(), name, gen)
            }
            line.startsWith("> ") && out.isNotEmpty() -> out.last().turns += line.removePrefix("> ").replace("\\n", "\n")
        }
    }
    return out.filter { it.turns.isNotEmpty() }
}

// ---- worlds ----

private val TASKS = listOf("Hand in the essay", "Call mom", "Buy milk", "Book flights to Denver", "File taxes", "Renew passport", "Pay rent",
    "Email Professor Kim", "Fix the bike", "Clean the garage", "Order printer ink", "Send the invoice", "Pick up dry cleaning", "Water the plants",
    "Finish the slides", "Return library books", "Schedule a haircut", "Back up the laptop", "Write thank you cards", "Update my resume",
    "Plan the birthday party", "Read chapter 6", "Cancel the gym trial", "Book a vet visit", "Study for the chem quiz", "Reply to Jordan",
    "Buy a gift for Ana", "Change the oil", "Submit the timesheet", "Sort old photos", "Practice piano", "Prep the client pitch")
private val EVENTS = listOf("Dentist", "Team meeting", "Gym", "Lunch with Sam", "Yoga", "Physics lecture", "Doctor appointment", "Dinner with Alex",
    "Soccer practice", "Book club", "Parent teacher meeting", "Haircut", "Standup", "Study group", "Therapy", "Piano lesson", "Coffee with Mia",
    "Flight to Chicago", "Interview with Acme", "Date night", "Office hours", "Climbing", "Choir rehearsal", "Lab session")
private val NOTES = listOf("Groceries", "Trip ideas", "Essay outline", "Gift ideas", "Packing list", "Meeting notes", "Recipes to try",
    "Books to read", "Wifi passwords", "Garden plan", "Budget", "Questions for the doctor", "Workout plan", "Movie list")
private val NAMES = listOf("Sam", "Alex", "Jordan", "Priya", "Mateo", "Lena", "Kofi", "Hana", "Noor", "Diego", "Maya", "Theo")

private class World(seed: Int?, today: LocalDate) {
    val tasks = mutableListOf<Task>()
    val events = mutableListOf<Event>()
    val notes = mutableListOf<Note>()
    val name: String
    var settings: Settings
    val habits = mutableListOf(Habit(id = "h-water", title = "Drink water"))
    val turns = mutableListOf<Quado.Turn>()
    init {
        if (seed == null) {
            // The talk harness's sample person, so the hand written conversations name real things.
            name = "Sam"
            tasks += listOf(
                Task(id = "t-essay", text = "Hand in the essay", quadrant = "do", dueDate = today.plusDays(2).toString(), dueTime = "17:00"),
                Task(id = "t-mom", text = "Call mom", quadrant = "schedule"),
                Task(id = "t-milk", text = "Buy milk", quadrant = "todo"),
                Task(id = "t-flights", text = "Book flights to Denver", quadrant = "schedule", dueDate = today.plusDays(10).toString()),
                Task(id = "t-taxes", text = "File taxes", quadrant = "do", dueDate = today.plusDays(5).toString(), subtasks = listOf(Subtask(text = "Find W2"), Subtask(text = "Fill the form"))),
            )
            events += listOf(
                Event(id = "e-dentist", title = "Dentist", date = today.plusDays(3).toString(), time = "15:00", durationMin = 60),
                Event(id = "e-standup", title = "Team meeting", date = today.plusDays(1).toString(), time = "10:00", durationMin = 30, repeat = "weekly"),
                Event(id = "e-gym", title = "Gym", date = today.plusDays(1).toString(), time = "07:00", durationMin = 60),
                Event(id = "e-lunch", title = "Lunch with Sam", date = today.toString(), time = "13:00", durationMin = 60, location = "Cafe Rio"),
            )
            notes += listOf(
                Note(id = "n-groceries", title = "Groceries", body = "[ ] Eggs\n[ ] Milk\n[x] Bread"),
                Note(id = "n-trip", title = "Trip ideas", body = "Denver in spring\nHiking at Red Rocks\nTry the green chile"),
                Note(id = "n-essay", title = "Essay outline", body = "Intro: climate and migration\nBody: three case studies\nConclusion"),
            )
        } else {
            val r = kotlin.random.Random(seed)
            name = NAMES[r.nextInt(NAMES.size)]
            val boxes = listOf("do", "schedule", "delegate", "eliminate", "todo")
            TASKS.shuffled(r).take(6 + r.nextInt(8)).forEachIndexed { i, t ->
                val due = if (r.nextInt(3) > 0) today.plusDays(r.nextInt(-2, 14).toLong()).toString() else ""
                tasks += Task(id = "t$i", text = t, quadrant = boxes[r.nextInt(boxes.size)], dueDate = due, dueTime = if (due.isNotEmpty() && r.nextBoolean()) "%02d:00".format(r.nextInt(8, 20)) else "")
            }
            EVENTS.shuffled(r).take(4 + r.nextInt(6)).forEachIndexed { i, e ->
                events += Event(id = "e$i", title = e, date = today.plusDays(r.nextInt(0, 10).toLong()).toString(), time = "%02d:%02d".format(r.nextInt(7, 20), listOf(0, 30)[r.nextInt(2)]), durationMin = listOf(30, 60, 90)[r.nextInt(3)], repeat = if (r.nextInt(4) == 0) "weekly" else "none")
            }
            NOTES.shuffled(r).take(2 + r.nextInt(4)).forEachIndexed { i, n -> notes += Note(id = "n$i", title = n, body = "") }
        }
        settings = Settings(userName = name)
    }

    fun fill(text: String): String {
        var s = text
        tasks.forEachIndexed { i, t -> s = s.replace("{T$i}", t.text).replace("{t$i}", t.text.replaceFirstChar { it.lowercase() }) }
        events.forEachIndexed { i, e -> s = s.replace("{E$i}", e.title).replace("{e$i}", e.title.replaceFirstChar { it.lowercase() }) }
        notes.forEachIndexed { i, n -> s = s.replace("{N$i}", n.title).replace("{n$i}", n.title.replaceFirstChar { it.lowercase() }) }
        return s
    }

    fun apply(s: Suggestion) {
        when (s) {
            is Suggestion.NewTask -> tasks += s.task
            is Suggestion.NewEvent -> events += s.event
            is Suggestion.NewNote -> notes += s.note
            is Suggestion.UpdateTask -> tasks.replaceAll { if (it.id == s.after.id) s.after else it }
            is Suggestion.UpdateEvent -> events.replaceAll { if (it.id == s.after.id) s.after else it }
            is Suggestion.UpdateNote -> notes.replaceAll { if (it.id == s.after.id) s.after else it }
            is Suggestion.DeleteTask -> tasks.removeAll { it.id == s.task.id }
            is Suggestion.DeleteEvent -> events.removeAll { it.id == s.event.id }
            is Suggestion.DeleteNote -> notes.removeAll { it.id == s.note.id }
            is Suggestion.CompleteTask -> tasks.replaceAll { if (it.id == s.task.id) it.copy(done = !it.done) else it }
            is Suggestion.MoveTask -> tasks.replaceAll { if (it.id == s.task.id) it.copy(quadrant = s.quadrant.id) else it }
            is Suggestion.RescheduleTask -> tasks.replaceAll { if (it.id == s.task.id) it.copy(dueDate = s.date.toString(), dueTime = s.time?.toString() ?: it.dueTime) else it }
            is Suggestion.RescheduleEvent -> events.replaceAll { if (it.id == s.event.id) it.copy(date = s.date.toString(), time = s.time?.toString() ?: it.time) else it }
            is Suggestion.ChangeSetting -> settings = com.quadrant.core.assist.AppControl.apply(settings, s.change.key, s.change.value)
            is Suggestion.NewHabit -> habits += s.habit
            else -> {}
        }
    }
}

// ---- labels ----

private fun field(intent: String, title: String?, target: String?, reply: String?) =
    JSONObject().put("intent", intent).put("title", title ?: JSONObject.NULL).put("target", target ?: JSONObject.NULL).put("reply", reply ?: JSONObject.NULL)

/** The four field answer for what the code did, or why it can't be one. */
private fun label(text: String, a: Quado.Answer): Pair<Any?, String> {
    if (a.items.isEmpty()) {
        val r = a.reply ?: return null to "no reply"
        if (r == Scope.REFUSAL) return field("offtopic", null, null, Scope.REFUSAL) to "offtopic"
        if (a.options.isNotEmpty()) return null to "asks"
        if (r.startsWith("I could only work from the words") || r.startsWith("I couldn't") || r.startsWith("I can't") || r.startsWith("CRASH")) return null to "fallback"
        if (SMALL_TALK.containsMatchIn(text.trim())) return null to "small talk (code only)"
        // Only something asked is a question; a request the code answered with words is for a person to label.
        if (!ASKED.containsMatchIn(text.trim())) return null to "answered in words"
        return field("question", null, null, null) to "question"
    }
    val objs = a.items.map { p ->
        when (val s = p.suggestion) {
            is Suggestion.NewTask -> field("task", s.task.text, null, null)
            is Suggestion.NewEvent -> field("event", s.event.title, null, null)
            is Suggestion.NewNote -> field("note", s.note.title, null, null)
            is Suggestion.CompleteTask -> field("done", null, s.task.text, null)
            is Suggestion.DeleteTask -> field("delete", null, s.task.text, null)
            is Suggestion.DeleteEvent -> field("delete", null, s.event.title, null)
            is Suggestion.DeleteNote -> field("delete", null, s.note.title, null)
            is Suggestion.MoveTask -> field("move", null, s.task.text, null)
            is Suggestion.RescheduleTask -> field("reschedule", null, s.task.text, null)
            is Suggestion.RescheduleEvent -> field("reschedule", null, s.event.title, null)
            is Suggestion.UpdateTask -> if (s.before.dueDate != s.after.dueDate || s.before.dueTime != s.after.dueTime) field("reschedule", null, s.before.text, null) else null
            is Suggestion.UpdateEvent -> if (s.before.date != s.after.date || s.before.time != s.after.time) field("reschedule", null, s.before.title, null) else null
            else -> null
        }
    }
    if (objs.any { it == null }) return null to "code only (" + a.items.joinToString { it.suggestion::class.simpleName.orEmpty() } + ")"
    return (if (objs.size == 1) objs[0] else JSONArray(objs)) to "labelled"
}

private val ASKED = Regex("""(?i)\?\W*$|^(?:hey quado\s+|ok so\s+|um\s+)?(?:what|when|where|which|who|how|why|am i|do i|did i|is|are|was|have i|can i|should i)\b""")
private val SMALL_TALK = Regex("""(?i)^(?:hi|hey|hello|yo|thanks|thank you|thx|good (?:morning|night|evening)|who are you|what can you do|sorry|ok|okay|cool|great)\b[\s!,.?a-z]{0,20}$""")

/**
 * Labels the teacher got wrong in a way a rule can see are not taught: a new thing named by an edit
 * ("Change the duration") or carrying "is done" in its name. They go to the pile with the reason.
 */
private val EDIT_TITLE = Regex("""(?i)^(?:change|move|push|reschedule|delete|remove|cancel|mark|tick|complete|make it|actually|no|never mind|it'?s|that'?s|put it|remind|am i|what|when|where)\b|\b(?:on|this|next) (?:mon|tue|wed|thu|fri|sat|sun|dec|nov|jan)\w*$|\b(?:tomorrow|tonight|today)$""")
private val DONE_TITLE = Regex("""(?i)\b(?:is|are) (?:done|finished|complete)\b|\bi (?:finished|did) it\b|^(?:one|it|that|this)$|^(?:get rid of|bin|ditch|scrap)\b|\b(?:isn'?t|aren'?t|can wait|is now|go in|goes in)\b|\b(?:done|sorted|now)$|\b(?:finished|did) it\b|\binstead$|^i already did\b|^(?:ticked|already sorted)\b""")
/** A verb that also starts real chores ("Cancel the magazine subscription"): suspect only when it names one of their things. */
private val CHORE_EDIT = Regex("""(?i)^(?:change|move|push|delete|remove|cancel|complete|mark|tick)\b\s*(.*)$""")
private fun suspect(l: Pair<Any?, String>, w: World): Pair<Any?, String> {
    val objs = when (val t = l.first) { is JSONObject -> listOf(t); is JSONArray -> (0 until t.length()).map { t.getJSONObject(it) }; else -> return l }
    val theirs = (w.tasks.map { it.text } + w.events.map { it.title } + w.notes.map { it.title }).flatMap { Regex("""[a-z]{4,}""").findAll(it.lowercase()).map { m -> m.value } }.toSet()
    fun editsTheirs(t: String) = CHORE_EDIT.matchEntire(t)?.let { m -> Regex("""[a-z]{4,}""").findAll(m.groupValues[1].lowercase()).any { it.value in theirs } || m.groupValues[1].isBlank() }
    val bad = objs.any { o -> o.optString("intent") in setOf("task", "event") && o.optString("title").let { t ->
        (editsTheirs(t) ?: EDIT_TITLE.containsMatchIn(t)) || DONE_TITLE.containsMatchIn(t) || t.startsWith("@") } }
    return if (bad) null to "suspect title" else l
}

// ---- the tool call envelope (brain file 6.1, run 2): every answer the code gives, as calls ----

private fun JSONObject.opt(k: String, v: Any?, skip: Any? = null): JSONObject { if (v != null && v != skip && v != "" && v != -1) put(k, v); return this }
private fun call(tool: String, args: JSONObject = JSONObject()) = JSONObject().put("tool", tool).put("args", args)
private val BOX = mapOf("do" to "do_first", "schedule" to "schedule", "delegate" to "delegate", "eliminate" to "eliminate", "todo" to "to_sort")

private fun taskArgs(t: Task) = JSONObject().put("title", t.text).opt("box", BOX[t.quadrant]).opt("due", t.dueDate).opt("time", t.dueTime)
    .opt("deadline", t.deadline).opt("reminder_min", t.reminderMin).opt("duration_min", t.durationMin, 0).opt("location", t.location)
    .apply { if (t.subtasks.isNotEmpty()) put("steps", JSONArray(t.subtasks.map { it.text })) }
private fun eventArgs(e: Event) = JSONObject().put("title", e.title).put("date", e.date).apply { if (e.allDay) put("all_day", true) else put("start_time", e.time) }
    .opt("duration_min", e.durationMin, 60).opt("repeat", e.repeat, "none").opt("repeat_days", e.repeatDays).opt("repeat_until", e.repeatUntil)
    .opt("reminder_min", e.reminderMin).opt("location", e.location)

/** What changed between two versions of a thing, as the fields a model would set. */
private fun changed(a: Map<String, Any?>, b: Map<String, Any?>) = JSONObject().apply { b.forEach { (k, v) -> if (a[k] != v) put(k, v ?: JSONObject.NULL) } }
private fun tf(t: Task) = mapOf("title" to t.text, "box" to BOX[t.quadrant], "due" to t.dueDate, "time" to t.dueTime, "deadline" to t.deadline, "reminder_min" to t.reminderMin,
    "duration_min" to t.durationMin, "location" to t.location, "done" to t.done, "description" to t.description, "color" to t.color, "steps" to t.subtasks.joinToString(" | ") { (if (it.done) "x " else "") + it.text })
private fun ef(e: Event) = mapOf("title" to e.title, "date" to e.date, "start_time" to e.time, "duration_min" to e.durationMin, "repeat" to e.repeat, "repeat_days" to e.repeatDays,
    "repeat_until" to e.repeatUntil, "reminder_min" to e.reminderMin, "location" to e.location, "all_day" to e.allDay, "notes" to e.notes, "color" to e.color)
private fun nf(n: Note) = mapOf("title" to n.title, "body" to n.body, "pinned" to n.pinned, "archived" to n.archived, "folder" to n.folder, "color" to n.color)

private fun envelope(a: Quado.Answer): JSONObject? {
    val calls = JSONArray()
    for (p in a.items) {
        val c = when (val s = p.suggestion) {
            is Suggestion.NewTask -> call("add_task", taskArgs(s.task).apply { if (s.linkCalendar) put("on_calendar", true) })
            is Suggestion.NewEvent -> call("add_event", eventArgs(s.event).apply { s.quadrant?.let { put("box", BOX[it.id]) } })
            is Suggestion.NewNote -> call("add_note", JSONObject().put("title", s.note.title).put("body", s.note.body))
            is Suggestion.CompleteTask -> call("complete_task", JSONObject().put("task", s.task.text))
            is Suggestion.DeleteTask -> call("delete_task", JSONObject().put("task", s.task.text))
            is Suggestion.DeleteEvent -> call("delete_event", JSONObject().put("event", s.event.title))
            is Suggestion.DeleteNote -> call("delete_note", JSONObject().put("note", s.note.title))
            is Suggestion.MoveTask -> call("move_task_to_box", JSONObject().put("task", s.task.text).put("box", BOX[s.quadrant.id]))
            is Suggestion.RescheduleTask -> call("reschedule_task", JSONObject().put("task", s.task.text).put("due", s.date.toString()).opt("time", s.time?.toString()))
            is Suggestion.RescheduleEvent -> call("reschedule_event", JSONObject().put("event", s.event.title).put("date", s.date.toString()).opt("start_time", s.time?.toString()))
            is Suggestion.UpdateTask -> call("update_task", JSONObject().put("task", s.before.text).put("set", changed(tf(s.before), tf(s.after))))
            is Suggestion.UpdateEvent -> call("update_event", JSONObject().put("event", s.before.title).put("set", changed(ef(s.before), ef(s.after))))
            is Suggestion.UpdateNote -> call("update_note", JSONObject().put("note", s.before.title).put("set", changed(nf(s.before), nf(s.after))))
            is Suggestion.ChangeSetting -> call("change_setting", JSONObject().put("key", s.change.key).put("value", s.change.value))
            is Suggestion.OpenPlace -> call("open_place", JSONObject().put("place", s.place.name.lowercase()))
            is Suggestion.NewHabit -> call("add_habit", JSONObject().put("title", s.habit.title).opt("remind_at", s.habit.remindAt))
            is Suggestion.TickHabit -> call("tick_habit", JSONObject().put("habit", s.habit.title).put("day", s.day.toString()))
            is Suggestion.UseTemplate -> call("use_template", JSONObject().put("template", s.template.name))
            is Suggestion.LinkTaskToCalendar -> call("link_task_to_calendar", JSONObject().put("task", s.task.text))
            is Suggestion.LinkEventToMatrix -> call("link_event_to_matrix", JSONObject().put("event", s.event.title).put("box", BOX[s.quadrant.id]))
            is Suggestion.BlockTask -> call("block_task", JSONObject().put("task", s.task.text).put("date", s.date.toString()).put("start_time", s.time.toString()).opt("duration_min", s.minutes))
            else -> return null // a kind with no tool yet: the pile
        }
        calls.put(c)
    }
    val r = a.reply.orEmpty()
    if (a.items.isEmpty()) when {
        r == Scope.REFUSAL -> calls.put(call("refuse"))
        a.asks -> calls.put(call("ask", JSONObject().put("question", r).put("options", JSONArray(a.options))))
        r.startsWith("I could only work from the words") || r.startsWith("CRASH") -> return null
        r.isNotBlank() -> calls.put(call("answer"))
        else -> return null
    }
    return JSONObject().put("calls", calls).put("reply", JSONObject.NULL)
}

private fun hash(s: String): Int = s.fold(7) { h, c -> h * 31 + c.code } and 0x7fffffff

private suspend fun dataset() {
    val out = File(System.getenv("OUT") ?: "/tmp/quado-dataset").apply { mkdirs() }
    val runs = System.getenv("RUNS")?.toInt() ?: 2
    val sources = (System.getenv("DATA") ?: error("DATA=src:path,…")).split(",").map { it.substringBefore(":") to it.substringAfter(":") }
    val writers = listOf("train", "val", "blind", "pile").associateWith { File(out, "$it.jsonl").bufferedWriter() }
    val counts = mutableMapOf<String, Int>()
    val base = LocalDate(2026, 11, 23) // a Monday; day offsets walk the week
    val hours = listOf(8, 13, 18, 22)
    for ((src, path) in sources) for (c in read(src, path)) for (run in 0 until runs) {
        val h = hash(c.family + "#" + c.name + "#" + run)
        val today = base.plusDays((h % 7).toLong())
        val at = LocalDateTime(today, LocalTime(hours[(h / 7) % 4], (h / 28) % 60))
        Now.fixed = at.toInstant(zone())
        val split = when {
            src.startsWith("blind") -> "blind"
            hash(c.family) % 100 < 8 -> "val"
            else -> "train"
        }
        val worldSeed = if (c.gen) (h / 3) % 40 else null
        val w = World(worldSeed, today)
        for ((i, raw) in c.turns.withIndex()) {
            // The talk files' shorthand, read the way tools/quado-talk.kt reads it: "@task:id" hands a
            // thing over (as a long press does; the model never sees these), "@[id]" is a pick from
            // the @ list, written "@Title" and handed over as a mention.
            val handed = Regex("""^@(note|task|event):(\S+)$""").find(raw.trim())?.let { m ->
                when (m.groupValues[1]) {
                    "note" -> w.notes.firstOrNull { it.id == m.groupValues[2] }?.let { com.quadrant.core.assist.NoteHandoff.token(it) }
                    "task" -> w.tasks.firstOrNull { it.id == m.groupValues[2] }?.let { com.quadrant.core.assist.Focus.token(it) }
                    else -> w.events.firstOrNull { it.id == m.groupValues[2] }?.let { com.quadrant.core.assist.Focus.token(it) }
                }
            }
            val picks = mutableListOf<Quado.Made>()
            val text = handed ?: Regex("""@\[([\w-]+)\]""").replace(w.fill(raw)) { m ->
                val id = m.groupValues[1]
                val made = w.tasks.firstOrNull { it.id == id }?.let { Quado.Made("task", it.id, it.text) }
                    ?: w.events.firstOrNull { it.id == id }?.let { Quado.Made("event", it.id, it.title) }
                    ?: w.notes.firstOrNull { it.id == id }?.let { Quado.Made("note", it.id, it.title) }
                if (made == null) m.value else { picks += made; "@" + made.title }
            }
            val prompt = Quado.prompt(text, emptyList(), w.tasks.filter { !it.done }, w.events, w.notes, Quado.Profile(name = w.name), w.turns.takeLast(4))
            val a = runCatching {
                Quado.asPlan(com.quadrant.core.data.Plan.ULTRA) { Quado.plan(null, text, emptyList(), 15, w.tasks.toList(), w.events.toList(), w.notes.toList(), Quado.Profile(name = w.name), w.turns.takeLast(4), w.settings, habits = w.habits.toList(), mentions = picks) }
            }.getOrElse { e -> Quado.Answer(emptyList(), reply = "CRASH ${e::class.simpleName}: ${e.message}") }
            val (target, why) = when {
                handed != null -> null to "hand over (code only)"
                // A thing picked from the @ list is acted on by code (Focus), never the model.
                picks.isNotEmpty() -> null to "mention (code only)"
                // Built as something outside the app (tools/quado-dataset.py): outside, whatever the code made of it
                // (the code misses "draft a cover letter…"; the brain file says writing for them is outside).
                c.name.startsWith("offtopic-") && c.gen && label(text, a).second != "offtopic" -> field("offtopic", null, null, Scope.REFUSAL) to "outside by construction"
                // A later turn of a follow up is about the thing just made; the code refusing it ("it can wait",
                // "scratch that one") is a gap in the words, not an outside ask, and run 6 learned to refuse from it.
                // A new task or event there is the code missing the "it" ("I've done it" → a task "I've done it").
                i > 0 && c.gen && Regex("""^(?:follow|chain|correct)-""").containsMatchIn(c.name) &&
                    (label(text, a).second == "offtopic" || a.items.any { it.suggestion is Suggestion.NewTask || it.suggestion is Suggestion.NewEvent }) -> null to "follow missed (code gap)"
                else -> suspect(label(text, a), w)
            }
            val rec = JSONObject()
                .put("id", "${c.family}#${hash(c.name)}#$run#$i").put("source", src).put("family", c.family).put("split", split)
                .put("today", at.toString()).put("world", worldSeed?.let { "w$it" } ?: "talk")
                .put("history", JSONArray(w.turns.takeLast(4).map { JSONObject().put("user", it.user).put("quado", it.quado) }))
                .put("text", text).put("prompt", prompt)
                .put("target", target?.toString() ?: JSONObject.NULL).put("why", why)
                // Never taught where the four field label was judged wrong or the code fell back.
                .put("target_calls", (if (handed != null || picks.isNotEmpty() || why == "suspect title" || why == "fallback") null else envelope(a))?.toString() ?: JSONObject.NULL)
                .put("teacher", JSONObject().put("reply", a.reply ?: "").put("items", JSONArray(a.items.map { it.suggestion::class.simpleName + " " + it.suggestion.title })))
            // Run 2: a long message that is one thing is one line for Quado.segmentPrompt (Stage D found
            // models cutting such requests into their facts). Never written for the blind split.
            if (why == "labelled" && a.items.size == 1 && split != "blind" && Quado.looksLikeMany(text)) {
                val seg = JSONObject().put("id", "${c.family}#${hash(c.name)}#$run#$i#seg").put("source", src).put("family", c.family).put("split", split)
                    .put("text", text).put("prompt", Quado.segmentPrompt(text)).put("target", text).put("why", "segment one")
                writers.getValue(split).apply { write(seg.toString()); newLine() }
                counts.merge("$split:segment one", 1, Int::plus)
            }
            val calls = rec.opt("target_calls")
            val dest = if (target == null && (calls == null || calls == JSONObject.NULL) && split != "blind") "pile" else split
            writers.getValue(dest).apply { write(rec.toString()); newLine() }
            counts.merge("$dest:$why".substringBefore(" ("), 1, Int::plus)
            counts.merge(dest, 1, Int::plus)
            a.items.forEach { w.apply(it.suggestion) }
            w.turns += Quado.Turn(text, a.reply.orEmpty(), a.asks, a.items.mapNotNull { p ->
                when (val s = p.suggestion) {
                    is Suggestion.NewTask -> Quado.Made("task", s.task.id, s.task.text)
                    is Suggestion.NewEvent -> Quado.Made("event", s.event.id, s.event.title)
                    is Suggestion.NewNote -> Quado.Made("note", s.note.id, s.note.title)
                    else -> null
                }
            }, a.focus)
        }
    }
    Now.fixed = null
    // Run 2: several things in one line, split known by construction (tools/quado-dataset.py segments.txt).
    System.getenv("SEGMENTS")?.let { path ->
        File(path).readLines().filter { it.isNotBlank() }.forEachIndexed { i, line ->
            val parts = line.split("\t")
            val split = if (hash(parts[0]) % 100 < 8) "val" else "train"
            val seg = JSONObject().put("id", "segments#$i").put("source", "segments").put("family", "segments:$i").put("split", split)
                .put("text", parts[0]).put("prompt", Quado.segmentPrompt(parts[0])).put("target", parts.drop(1).joinToString("\n")).put("why", "segment many")
            writers.getValue(split).apply { write(seg.toString()); newLine() }
            counts.merge("$split:segment many", 1, Int::plus)
        }
    }
    writers.values.forEach { it.close() }
    counts.toSortedMap().forEach { (k, v) -> println("%-40s %6d".format(k, v)) }
    kotlin.system.exitProcess(0)
}
