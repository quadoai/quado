package com.quadrant.core.data

import com.quadrant.core.time.Dates
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * A habit: something done most days, ticked off each time, with a streak — the run of
 * scheduled days in a row it was done. Days it isn't meant for neither add to nor break it.
 */
data class Habit(
    val id: String = com.quadrant.core.newId(),
    val title: String,
    /** [TaskColor.key]; empty for the accent. */
    val color: String = "",
    /** ISO day numbers it's meant for ("1,3,5"); empty means every day. */
    val days: String = "",
    /** ISO dates it was done on. */
    val done: List<String> = emptyList(),
    /** HH:mm for a nudge, or empty for none. */
    val remindAt: String = "",
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = createdAt,
    val trashedAt: Long = 0L,
) {
    val inTrash: Boolean get() = trashedAt > 0L
    val dayNumbers: Set<Int> get() = days.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
    fun isFor(d: LocalDate): Boolean = dayNumbers.isEmpty() || d.dayOfWeek.value in dayNumbers
    fun doneOn(d: LocalDate): Boolean = d.toString() in done

    /**
     * Scheduled days in a row, ending today — or yesterday, while today is still open. An easy day
     * ([Gentle.restDays], 7.21.0) pauses the streak: missed, it neither breaks it nor counts.
     */
    fun streak(today: LocalDate = LocalDate.now(), rest: Set<String> = Gentle.restDays): Int {
        val set = done.toSet()
        var d = today
        if (d.toString() !in set) d = d.minusDays(1)
        var n = 0
        var guard = 0
        while (guard++ < 3700) {
            if (isFor(d)) { if (d.toString() in set) n++ else if (d.toString() !in rest) break }
            d = d.minusDays(1)
        }
        return n
    }

    /** The longest run there has ever been. */
    fun best(rest: Set<String> = Gentle.restDays): Int {
        if (done.isEmpty()) return 0
        val sorted = done.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.distinct().sorted()
        if (sorted.isEmpty()) return 0
        val dates = sorted.toHashSet()
        var best = 0; var run = 0
        var d = sorted.first()
        val end = sorted.last()
        while (!d.isAfter(end)) {
            if (isFor(d)) { if (d in dates) { run++; best = maxOf(best, run) } else if (d.toString() !in rest) run = 0 }
            d = d.plusDays(1)
        }
        return best
    }

    /** "Every day", "Mon, Wed, Fri". */
    val schedule: String get() = if (dayNumbers.isEmpty() || dayNumbers.size == 7) "Every day" else
        if (dayNumbers == setOf(1, 2, 3, 4, 5)) "Weekdays" else
            dayNumbers.sorted().joinToString(", ") { dayOfWeekOf(it).name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } }
}

/** One task a template makes: what, where, and when relative to the day it's used. */
data class TemplateTask(val text: String, val quadrant: String = Quadrant.SCHEDULE.id, val dayOffset: Int? = null, val time: String = "")

/**
 * Something used again and again: a note (a meeting note, a packing list) or a set of tasks
 * (a weekly reset). Using one copies it in fresh; the template itself never changes.
 */
data class Template(
    val id: String = com.quadrant.core.newId(),
    val name: String,
    /** "note" or "tasks". */
    val kind: String,
    val noteTitle: String = "",
    val noteBody: String = "",
    val tasks: List<TemplateTask> = emptyList(),
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = createdAt,
) {
    val isNote: Boolean get() = kind == "note"
    val summary: String get() = if (isNote) noteBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: "Empty note"
    else "${tasks.size} task${if (tasks.size == 1) "" else "s"}"

    /** What using it on [day] makes. */
    fun tasksFor(day: LocalDate): List<Task> = tasks.map { t ->
        Task(
            text = t.text, quadrant = t.quadrant,
            dueDate = t.dayOffset?.let { day.plusDays(it.toLong()).toString() }.orEmpty(),
            dueTime = if (t.dayOffset != null) t.time else "",
        )
    }

    fun noteFor(day: LocalDate): Note = Note(
        title = noteTitle.replace("{date}", Dates.prettyIsoLong(day.toString())).ifBlank { name },
        body = noteBody.replace("{date}", Dates.prettyIsoLong(day.toString())),
    )

    companion object {
        /** A few to start from, so the screen is never empty and the idea is obvious. Stamped 0 so any real edit or removal wins when two devices merge. */
        val starters: List<Template> = listOf(
            Template(
                id = "starter-meeting", createdAt = 0L, updatedAt = 0L, name = "Meeting note", kind = "note", noteTitle = "Meeting on {date}",
                noteBody = "Attendees:\n\nAgenda\n[ ] \n\nNotes\n\nDecisions\n\nAction items\n[ ] ",
            ),
            Template(
                id = "starter-lecture", createdAt = 0L, updatedAt = 0L, name = "Lecture note", kind = "note", noteTitle = "Lecture on {date}",
                noteBody = "Course:\nTopic:\n\nKey ideas\n- \n\nQuestions\n- \n\nTo review\n[ ] ",
            ),
            Template(
                id = "starter-packing", createdAt = 0L, updatedAt = 0L, name = "Packing list", kind = "note", noteTitle = "Packing",
                noteBody = "[ ] Passport / ID\n[ ] Phone charger\n[ ] Toothbrush\n[ ] Clothes\n[ ] Medication\n[ ] Headphones",
            ),
            Template(
                id = "starter-reset", createdAt = 0L, updatedAt = 0L, name = "Weekly reset", kind = "tasks",
                tasks = listOf(
                    TemplateTask("Review the week ahead", Quadrant.SCHEDULE.id, 0, "18:00"),
                    TemplateTask("Clear the inbox", Quadrant.DO.id, 0),
                    TemplateTask("Plan meals and shop", Quadrant.SCHEDULE.id, 1),
                    TemplateTask("Tidy the desk", Quadrant.ELIMINATE.id),
                ),
            ),
            Template(
                id = "starter-exam", createdAt = 0L, updatedAt = 0L, name = "Exam prep", kind = "tasks",
                tasks = listOf(
                    TemplateTask("Gather notes and past papers", Quadrant.SCHEDULE.id, 0),
                    TemplateTask("Make a summary sheet", Quadrant.SCHEDULE.id, 2),
                    TemplateTask("Do a timed past paper", Quadrant.SCHEDULE.id, 4),
                    TemplateTask("Review mistakes", Quadrant.DO.id, 5),
                ),
            ),
        )
    }
}

/** A document kept in the vault. The bytes live encrypted beside the app's other files. */
data class VaultItem(
    val id: String = com.quadrant.core.newId(),
    val name: String,
    /** MIME type, for opening it again. */
    val mime: String,
    val bytes: Long,
    val addedAt: Long = nowMillis(),
)

object ExtrasJson {
    fun encodeHabits(list: List<Habit>): String = JSONArray().apply {
        list.forEach { h ->
            put(JSONObject().apply {
                put("id", h.id); put("title", h.title); put("color", h.color); put("days", h.days)
                put("done", JSONArray(h.done)); put("remindAt", h.remindAt)
                put("createdAt", h.createdAt); put("updatedAt", h.updatedAt); put("trashedAt", h.trashedAt)
            })
        }
    }.toString()

    fun decodeHabits(raw: String?): List<Habit> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o ->
                Habit(
                    id = o.optString("id", com.quadrant.core.newId()), title = o.optString("title"), color = o.optString("color"),
                    days = o.optString("days"), done = o.optJSONArray("done")?.let { d -> (0 until d.length()).map { d.optString(it) } }.orEmpty(),
                    remindAt = o.optString("remindAt"), createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"), trashedAt = o.optLong("trashedAt"),
                )
            }
        }
    }.getOrDefault(emptyList())

    fun encodeTemplates(list: List<Template>): String = JSONArray().apply {
        list.forEach { t ->
            put(JSONObject().apply {
                put("id", t.id); put("name", t.name); put("kind", t.kind); put("noteTitle", t.noteTitle); put("noteBody", t.noteBody)
                put("tasks", JSONArray().apply {
                    t.tasks.forEach { k ->
                        put(JSONObject().put("text", k.text).put("quadrant", k.quadrant).put("time", k.time).apply { k.dayOffset?.let { put("dayOffset", it) } })
                    }
                })
                put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
            })
        }
    }.toString()

    fun decodeTemplates(raw: String?): List<Template> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o ->
                Template(
                    id = o.optString("id", com.quadrant.core.newId()), name = o.optString("name"), kind = o.optString("kind", "note"),
                    noteTitle = o.optString("noteTitle"), noteBody = o.optString("noteBody"),
                    tasks = o.optJSONArray("tasks")?.let { ts ->
                        (0 until ts.length()).mapNotNull { k ->
                            ts.optJSONObject(k)?.let { x -> TemplateTask(x.optString("text"), x.optString("quadrant", Quadrant.SCHEDULE.id), if (x.has("dayOffset")) x.optInt("dayOffset") else null, x.optString("time")) }
                        }
                    }.orEmpty(),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
                )
            }
        }
    }.getOrDefault(emptyList())

    fun encodeVault(list: List<VaultItem>): String = JSONArray().apply {
        list.forEach { v -> put(JSONObject().put("id", v.id).put("name", v.name).put("mime", v.mime).put("bytes", v.bytes).put("addedAt", v.addedAt)) }
    }.toString()

    fun decodeVault(raw: String?): List<VaultItem> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> VaultItem(o.optString("id"), o.optString("name"), o.optString("mime"), o.optLong("bytes"), o.optLong("addedAt")) } }
    }.getOrDefault(emptyList())
}

/**
 * The day ahead in a few lines, for the morning summary: what's due, what's on, what slipped,
 * and the habits for today. Null when there is truly nothing to say.
 */
object MorningSummary {
    data class Summary(val title: String, val body: String)

    fun build(tasks: List<Task>, events: List<Event>, habits: List<Habit>, name: String, today: LocalDate = LocalDate.now()): Summary? {
        val open = tasks.filter { !it.done && !it.inTrash }
        val due = open.filter { it.dueDate == today.toString() }
        val overdue = open.filter { it.dueDate.isNotBlank() && it.dueDate < today.toString() }
        val on = Dates.occurrencesBetween(events.filter { !it.inTrash && !it.isGenerated }, today, today).sortedBy { if (it.allDay) "" else it.time }
        val habitsToday = habits.filter { !it.inTrash && it.isFor(today) }
        if (due.isEmpty() && overdue.isEmpty() && on.isEmpty() && habitsToday.isEmpty()) return null
        val hello = if (name.isBlank()) "Good morning" else "Good morning, $name"
        val parts = buildList {
            if (on.isNotEmpty()) add(on.take(4).joinToString(", ") { (if (it.allDay) "" else Dates.timeShort(it.time) + " ") + it.title } + if (on.size > 4) " and ${on.size - 4} more" else "")
            if (due.isNotEmpty()) add("${due.size} due: " + due.take(3).joinToString(", ") { it.text } + if (due.size > 3) "…" else "")
            if (overdue.isNotEmpty()) add("${overdue.size} overdue")
            if (habitsToday.isNotEmpty()) add("Habits: " + habitsToday.take(3).joinToString(", ") { it.title })
        }
        val count = on.size + due.size
        return Summary("$hello. ${if (count == 0) "A light day" else "$count thing${if (count == 1) "" else "s"} today"}", parts.joinToString(" · "))
    }
}

/**
 * Quado's look back at the week: what was finished, what slipped, what's coming, how the
 * habits went, and a suggestion or two — all worked out here from the person's own things.
 */
object WeeklyReview {
    data class Review(val title: String, val sections: List<Pair<String, List<String>>>, val suggestions: List<String>) {
        /** As one block of text, for a reply or a note. */
        fun text(): String = buildString {
            sections.forEach { (h, lines) ->
                if (lines.isNotEmpty()) { append("## ").append(h).append('\n'); lines.forEach { append("- ").append(it).append('\n') } }
            }
            if (suggestions.isNotEmpty()) { append("## What I'd do next\n"); suggestions.forEach { append("- ").append(it).append('\n') } }
            if (isEmpty()) append("A quiet week. Nothing finished, nothing slipped, nothing ahead yet.")
        }.trim()
    }

    fun build(tasks: List<Task>, events: List<Event>, habits: List<Habit>, stats: Stats, today: LocalDate = LocalDate.now()): Review {
        val start = today.previousOrSame(DayOfWeek.MONDAY)
        val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
        val fromMs = start.startMillis(zone)
        val live = tasks.filter { !it.inTrash }
        val finished = live.filter { it.done && it.completedAt >= fromMs }
        val slipped = live.filter { !it.done && it.dueDate.isNotBlank() && it.dueDate < today.toString() }
        val doFirst = live.filter { !it.done && it.quadrant == Quadrant.DO.id }
        val nextWeekStart = start.plusWeeks(1)
        val coming = Dates.occurrencesBetween(events.filter { !it.inTrash && !it.isGenerated }, today.plusDays(1), nextWeekStart.plusDays(6))
        val dueSoon = live.filter { !it.done && it.dueDate.isNotBlank() && it.dueDate > today.toString() && it.dueDate <= nextWeekStart.plusDays(6).toString() }
        val pastEvents = Dates.occurrencesBetween(events.filter { !it.inTrash && !it.isGenerated }, start, today)
        val activeHabits = habits.filter { !it.inTrash }
        val habitLines = activeHabits.map { h ->
            val scheduled = (0..daysBetween(start, today).toInt()).map { start.plusDays(it.toLong()) }.filter { h.isFor(it) }
            val hit = scheduled.count { h.doneOn(it) }
            "${h.title}: $hit of ${scheduled.size}" + (if (h.streak(today) >= 3) " · ${h.streak(today)} day streak" else "")
        }
        val activeThisWeek = stats.activeDays.count { it >= start.toString() && it <= today.toString() }

        val sections = listOf(
            "Finished this week (${finished.size})" to finished.sortedByDescending { it.completedAt }.take(8).map { it.text } +
                (if (finished.size > 8) listOf("…and ${finished.size - 8} more") else emptyList()),
            "Still open (${slipped.size})" to slipped.sortedBy { it.dueDate }.take(6).map { "${it.text}, from ${Dates.prettyIso(it.dueDate)}" },
            "On the calendar this week (${pastEvents.size})" to pastEvents.take(6).map { "${Dates.prettyIso(it.date)}: ${it.title}" },
            "Habits" to habitLines,
            "Coming up" to (coming.take(6).map { "${Dates.prettyIso(it.date)}${if (it.allDay) "" else " " + Dates.timeShort(it.time)}: ${it.title}" } +
                dueSoon.sortedBy { it.dueDate }.take(5).map { "${it.text}, due ${Dates.prettyIso(it.dueDate)}" }),
        )
        val suggestions = buildList {
            if (slipped.size >= 3) add("${slipped.size} things slipped. Push them to days that have room, or let the least important go.")
            else if (slipped.isNotEmpty()) add("“${slipped.first().text}” slipped; give it a new day.")
            if (doFirst.size > 5) add("Do first holds ${doFirst.size}. If everything is urgent, nothing is. Move a few to Schedule.")
            val busiest = coming.groupBy { it.date }.maxByOrNull { it.value.size }
            if (busiest != null && busiest.value.size >= 4) add("${Dates.prettyIsoLong(busiest.key)} has ${busiest.value.size} things on. Keep it light around them.")
            activeHabits.filter { it.streak(today) == 0 && it.done.isNotEmpty() }.take(1).forEach { add("“${it.title}” is ready to start again. One tick today does it.") }
            if (finished.size >= 10) add("${finished.size} finished. That's a strong week.")
            if (activeThisWeek <= 1 && finished.isEmpty()) add("A quiet week. Pick one thing for tomorrow and start there.")
        }
        val title = "Your week, ${Dates.prettyIso(start.toString())} to ${Dates.prettyIso(today.toString())}"
        return Review(title, sections, suggestions)
    }
}
