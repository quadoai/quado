package com.quadrant.core.connect

import com.quadrant.core.data.Content
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLinks
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Subtask
import com.quadrant.core.data.TODO_LIST
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * What Claude may do in Quado once the person connects them (7.7.7, the user: "have the ability to
 * link Quado to Claude as a connection so that way users can directly use claude and then ask
 * claude to send whatever they need to Quado"). Each tool is described the way the Model Context
 * Protocol lists tools: a name, what it does in a sentence or two, and a JSON schema for its
 * arguments. [call] runs one against [Content], the same store the app's own screens write to, so
 * the Free allowance, sync stamps and the trash all behave as if the person had done it by hand.
 *
 * Locked notes are never read or changed; the answer says the note is locked.
 */
object QuadoTools {
    data class Tool(val name: String, val description: String, val schema: JSONObject)
    data class Result(val text: String, val error: Boolean = false)

    private fun obj(vararg props: Pair<String, JSONObject>, required: List<String> = emptyList()) = JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required))
    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun int(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun bool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
    private fun pick(desc: String, vararg options: String) = str(desc).put("enum", JSONArray(options.toList()))
    private fun strings(desc: String) = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", desc)

    private const val BOXES = "Quado sorts tasks into the Eisenhower matrix: do_first (urgent and important), schedule (important, not urgent), delegate (urgent, not important), eliminate (neither), or to_sort (no box yet, the default)."

    val tools: List<Tool> = listOf(
        Tool("add_task", "Adds a task to the person's Quado planner. $BOXES Dates are YYYY-MM-DD, times HH:MM in 24 hours.", obj(
            "title" to str("What needs doing, short, like a to do item."),
            "box" to pick("Which box of the matrix.", "to_sort", "do_first", "schedule", "delegate", "eliminate"),
            "due_date" to str("The day it should be done, YYYY-MM-DD."),
            "due_time" to str("The time it's due, HH:MM."),
            "deadline" to str("A last possible day, if different from the due date, YYYY-MM-DD."),
            "notes" to str("Details to keep with the task."),
            "steps" to strings("Smaller steps, in order, shown as a checklist on the task."),
            "location" to str("Where it happens, in plain words."),
            required = listOf("title"),
        )),
        Tool("add_event", "Puts an event on the person's Quado calendar. Give an end time or a duration; with neither it lasts an hour.", obj(
            "title" to str("The event's name."),
            "date" to str("The day, YYYY-MM-DD."),
            "start_time" to str("Start, HH:MM in 24 hours. Leave out for an all day event."),
            "end_time" to str("End, HH:MM."),
            "duration_minutes" to int("How long it lasts, in minutes."),
            "all_day" to bool("True for an all day event."),
            "location" to str("Where it is."),
            "notes" to str("Anything to keep with it."),
            "reminder_minutes" to int("Minutes before the start to remind the person; 0 means at the start."),
            "repeat" to pick("How it repeats.", "none", "daily", "weekdays", "weekly", "monthly", "yearly"),
            required = listOf("title", "date"),
        )),
        Tool("add_note", "Saves a note in Quado. The body is Markdown: # headings, - points, [ ] checklist items, [[Other note]] links and #tags all work.", obj(
            "title" to str("The note's name."),
            "body" to str("The note itself, in Markdown."),
            "folder" to str("A folder to file it in. Folders inside folders are written Parent/Child."),
            "tags" to strings("Tags to add, without the #."),
            required = listOf("title", "body"),
        )),
        Tool("append_to_note", "Adds text to the end of an existing note, found by its title or id.", obj(
            "note" to str("The note's title, or its id."),
            "text" to str("What to add, in Markdown."),
            required = listOf("note", "text"),
        )),
        Tool("search_notes", "Finds notes whose title or words contain every word of the query. Returns titles, ids and a line from each.", obj(
            "query" to str("Words to look for."),
            "limit" to int("Most results to return, 20 by default."),
            required = listOf("query"),
        )),
        Tool("read_note", "Reads one note in full, found by title or id, with its links, backlinks and tags.", obj(
            "note" to str("The note's title, or its id."),
            required = listOf("note"),
        )),
        Tool("list_tasks", "Lists open tasks, optionally from one box or due by a day.", obj(
            "box" to pick("Only this box.", "to_sort", "do_first", "schedule", "delegate", "eliminate"),
            "due_by" to str("Only tasks due on or before this day, YYYY-MM-DD."),
            "include_done" to bool("Include tasks finished in the last 7 days."),
        )),
        Tool("get_agenda", "What's on the calendar and what's due between two days (today through the next 7 days by default).", obj(
            "from" to str("First day, YYYY-MM-DD."),
            "to" to str("Last day, YYYY-MM-DD."),
        )),
        Tool("complete_task", "Marks an open task as done, found by its title or id.", obj(
            "task" to str("The task's title, or its id."),
            required = listOf("task"),
        )),
    )

    private fun boxOf(key: String?): String = when (key) {
        "do_first" -> Quadrant.DO.id; "schedule" -> Quadrant.SCHEDULE.id; "delegate" -> Quadrant.DELEGATE.id; "eliminate" -> Quadrant.ELIMINATE.id
        else -> TODO_LIST
    }
    private fun boxKey(id: String): String = when (id) {
        Quadrant.DO.id -> "do_first"; Quadrant.SCHEDULE.id -> "schedule"; Quadrant.DELEGATE.id -> "delegate"; Quadrant.ELIMINATE.id -> "eliminate"
        else -> "to_sort"
    }
    private fun day(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it.take(10)).toString() }.getOrNull() }
    private fun time(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { t -> runCatching { LocalTime.parse(if (t.length == 4) "0$t" else t.take(5)).toString().take(5) }.getOrNull() }
    private fun JSONObject.text(k: String): String? = optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }
    private const val FULL = "Quado has no room for more right now: the person's plan allowance is used up. Nothing was added."

    private fun findNote(key: String, notes: List<Note>): Note? =
        notes.firstOrNull { it.id == key } ?: NoteLinks.resolve(key, notes) ?: notes.filter { !it.inTrash }.firstOrNull { it.title.contains(key, ignoreCase = true) }

    suspend fun call(name: String, args: JSONObject, content: Content, today: LocalDate = LocalDate.now()): Result = runCatching {
        when (name) {
            "add_task" -> {
                val title = args.text("title") ?: return Result("A task needs a title.", true)
                val t = Task(
                    text = title, quadrant = boxOf(args.text("box")),
                    dueDate = day(args.text("due_date")).orEmpty(), dueTime = time(args.text("due_time")).orEmpty(),
                    deadline = day(args.text("deadline")).orEmpty(), description = args.text("notes").orEmpty(),
                    location = args.text("location").orEmpty(),
                    subtasks = args.optJSONArray("steps")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() }?.let { s -> Subtask(text = s) } } }.orEmpty(),
                )
                if (!content.addTask(t)) Result(FULL, true)
                else Result("Added the task “${t.text}” to ${com.quadrant.core.data.boxName(t.quadrant)}" + (if (t.dueDate.isNotBlank()) ", due ${Dates.prettyIso(t.dueDate)}" + (if (t.dueTime.isNotBlank()) " at ${Dates.timeShort(t.dueTime)}" else "") else "") + ". Id: ${t.id}")
            }
            "add_event" -> {
                val title = args.text("title") ?: return Result("An event needs a title.", true)
                val date = day(args.text("date")) ?: return Result("An event needs a date as YYYY-MM-DD.", true)
                val start = time(args.text("start_time"))
                val allDay = args.optBoolean("all_day", false) || start == null
                val end = time(args.text("end_time"))
                val minutes = when {
                    allDay -> 24 * 60
                    end != null && start != null -> minutesBetween(LocalTime.parse(start), LocalTime.parse(end)).toInt().let { if (it <= 0) it + 1440 else it }
                    args.has("duration_minutes") -> args.optInt("duration_minutes", 60).coerceIn(5, 1440)
                    else -> 60
                }
                val e = Event(
                    // An all day event is 00:00 for a day, as everywhere else, or the calendar file leaves it out.
                    title = title, date = date, time = if (allDay) "00:00" else start ?: "00:00", durationMin = minutes, allDay = allDay,
                    location = args.text("location").orEmpty(), notes = args.text("notes").orEmpty(),
                    reminderMin = if (args.has("reminder_minutes")) args.optInt("reminder_minutes").coerceAtLeast(0) else com.quadrant.core.data.Reminder.NONE,
                    repeat = Repeat.entries.firstOrNull { it.key == args.text("repeat") }?.key ?: Repeat.NONE.key,
                )
                if (!content.addEvent(e)) Result(FULL, true)
                else Result("Put “${e.title}” on the calendar, ${Dates.prettyIso(e.date)}" + (if (allDay) ", all day" else " at ${Dates.timeShort(e.time)} for $minutes minutes") + ". Id: ${e.id}")
            }
            "add_note" -> {
                val title = args.text("title") ?: return Result("A note needs a title.", true)
                val tags = args.optJSONArray("tags")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().trimStart('#').replace(' ', '_').takeIf { s -> s.isNotEmpty() } } }.orEmpty()
                val body = args.text("body").orEmpty() + if (tags.isEmpty()) "" else "\n\n" + tags.joinToString(" ") { "#$it" }
                val folder = args.text("folder")?.let { com.quadrant.core.data.Folders.clean(it.replace("/", "\u0000")).replace("\u0000", com.quadrant.core.data.Folders.SEP) }.orEmpty()
                val n = Note(title = title, body = body, folder = folder)
                if (folder.isNotBlank()) content.addFolder(folder)
                if (!content.addNote(n)) Result(FULL, true) else Result("Saved the note “${n.title}”" + (if (folder.isNotBlank()) " in $folder" else "") + ". Id: ${n.id}")
            }
            "append_to_note" -> {
                val key = args.text("note") ?: return Result("Say which note.", true)
                val text = args.text("text") ?: return Result("Nothing to add.", true)
                val n = findNote(key, content.notesNow()) ?: return Result("No note called “$key”.", true)
                if (n.isLocked) return Result("“${n.title}” is locked in Quado, so it can't be changed from here.", true)
                content.updateNote(n.copy(body = n.body.trimEnd() + "\n\n" + text))
                Result("Added to “${n.title}”.")
            }
            "search_notes" -> {
                val words = args.text("query")?.lowercase()?.split(Regex("""\s+"""))?.filter { it.isNotBlank() }.orEmpty()
                val limit = args.optInt("limit", 20).coerceIn(1, 100)
                val hits = content.notesNow().filter { !it.inTrash && !it.isLocked }.filter { n -> val hay = (n.title + "\n" + n.body).lowercase(); words.all { it in hay } }
                    .sortedByDescending { it.updatedAt }.take(limit)
                if (hits.isEmpty()) Result("No notes match.")
                else Result(hits.joinToString("\n") { n ->
                    val line = n.body.lineSequence().firstOrNull { l -> words.any { l.lowercase().contains(it) } } ?: n.body.lineSequence().firstOrNull().orEmpty()
                    "- ${n.title.ifBlank { "Untitled" }} (id ${n.id}${if (n.folder.isNotBlank()) ", folder ${n.folder}" else ""}): ${line.take(160)}"
                })
            }
            "read_note" -> {
                val key = args.text("note") ?: return Result("Say which note.", true)
                val notes = content.notesNow()
                val n = findNote(key, notes) ?: return Result("No note called “$key”.", true)
                if (n.isLocked) return Result("“${n.title}” is locked in Quado, so it can't be read from here.", true)
                val back = NoteLinks.backlinks(n, notes).map { it.from.title }
                Result(buildString {
                    append("# ").append(n.title.ifBlank { "Untitled" }).append("\n")
                    if (n.folder.isNotBlank()) append("Folder: ").append(n.folder).append("\n")
                    append("Edited: ").append(Dates.relative(n.updatedAt).removePrefix("Edited ")).append("\n")
                    if (back.isNotEmpty()) append("Linked from: ").append(back.joinToString(", ")).append("\n")
                    append("\n").append(n.body)
                })
            }
            "list_tasks" -> {
                val box = args.text("box")?.let { boxOf(it) }
                val dueBy = day(args.text("due_by"))
                val weekAgo = nowMillis() - 7 * 86_400_000L
                val tasks = content.tasksNow().filter { t ->
                    (!t.done || args.optBoolean("include_done") && t.completedAt > weekAgo) &&
                        (box == null || t.quadrant == box) && (dueBy == null || t.dueDate.isNotBlank() && t.dueDate <= dueBy)
                }.sortedWith(compareBy({ it.done }, { it.dueDate.ifBlank { "9999" } }))
                if (tasks.isEmpty()) Result("No tasks match.")
                else Result(tasks.take(200).joinToString("\n") { t ->
                    "- [${if (t.done) "x" else " "}] ${t.text} (${boxKey(t.quadrant)}" + (if (t.dueDate.isNotBlank()) ", due ${t.dueDate}${if (t.dueTime.isNotBlank()) " " + t.dueTime else ""}" else "") + ", id ${t.id})"
                })
            }
            "get_agenda" -> {
                val from = day(args.text("from"))?.let { LocalDate.parse(it) } ?: today
                val to = (day(args.text("to"))?.let { LocalDate.parse(it) } ?: from.plusDays(7)).let { if (it.isBefore(from)) from else it }
                if (daysBetween(from, to) > 93) return Result("Ask for three months at most.", true)
                val events = Dates.occurrencesBetween(content.eventsNow().filter { !it.inTrash }, from, to)
                val due = content.tasksNow().filter { !it.done && it.dueDate.isNotBlank() && it.dueDate <= to.toString() && (it.dueDate >= from.toString() || from == today) }
                Result(buildString {
                    generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.forEach { d ->
                        val iso = d.toString()
                        val on = events.filter { it.date == iso }.sortedBy { if (it.allDay) "" else it.time }
                        val dueHere = due.filter { it.dueDate == iso || (d == today && it.dueDate < iso) }
                        if (on.isEmpty() && dueHere.isEmpty()) return@forEach
                        append("## ").append(d.format("EEEE d MMMM")).append("\n")
                        on.forEach { e -> append("- ").append(if (e.allDay) "All day" else Dates.timeShort(e.time)).append(": ").append(e.title).append(if (e.location.isNotBlank()) " at ${e.location}" else "").append("\n") }
                        dueHere.forEach { t -> append("- Due").append(if (t.dueDate < iso) " (overdue since ${t.dueDate})" else "").append(": ").append(t.text).append("\n") }
                    }
                }.ifBlank { "Nothing on the calendar or due between $from and $to." })
            }
            "complete_task" -> {
                val key = args.text("task") ?: return Result("Say which task.", true)
                val open = content.tasksNow().filter { !it.done }
                val t = open.firstOrNull { it.id == key } ?: open.firstOrNull { it.text.equals(key, true) } ?: open.filter { it.text.contains(key, true) }.let { if (it.size == 1) it[0] else null }
                    ?: return Result("No single open task matches “$key”. List the tasks and use the id.", true)
                content.toggleTask(t.id)
                Result("Marked “${t.text}” done.")
            }
            else -> Result("Quado has no tool called $name.", true)
        }
    }.getOrElse { Result("That didn't work: ${it.message}", true) }
}
