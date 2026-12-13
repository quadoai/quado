package com.quadrant.core.data

import com.quadrant.core.assist.Suggestion
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*

/**
 * Quick capture's list (7.5.0, the user: "have quick capture be a list of things that was added
 * and the list of quick capture be organized by the user"). Every task, event and note saved
 * through quick capture is remembered here by kind and id, newest first, and the person puts the
 * list in whatever order they like. The list only points at things: what it shows is read from
 * the live items, so an edit anywhere shows here, and something deleted drops out.
 *
 * Kept per device (phone SharedPreferences, desktop preferences), like the widgets' feedback
 * line: it is a convenience over the store, not part of it.
 */
object CaptureList {
    const val MAX = 60

    data class Entry(val kind: String, val id: String)

    /** One entry as shown: the live thing it points at. */
    data class Shown(val entry: Entry, val title: String, val line: String, val task: Task? = null, val event: Event? = null, val note: Note? = null)

    fun decode(json: String?): List<Entry> = runCatching {
        val a = JSONArray(json ?: return emptyList())
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> Entry(o.optString("kind"), o.optString("id")).takeIf { it.id.isNotBlank() } } }
    }.getOrDefault(emptyList())

    fun encode(list: List<Entry>): String = JSONArray().apply { list.forEach { put(JSONObject().put("kind", it.kind).put("id", it.id)) } }.toString()

    /** What a saved suggestion made, as an entry; null for anything that made nothing. */
    fun entryOf(s: Suggestion): Entry? = when (s) {
        is Suggestion.NewTask -> Entry(TASK, s.task.id)
        is Suggestion.NewEvent -> Entry(EVENT, s.event.id)
        is Suggestion.NewNote -> Entry(NOTE, s.note.id)
        else -> null
    }

    /** A new capture goes on top. */
    fun add(list: List<Entry>, e: Entry): List<Entry> = (listOf(e) + list.filterNot { it.id == e.id }).take(MAX)

    fun move(list: List<Entry>, from: Int, to: Int): List<Entry> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun remove(list: List<Entry>, id: String): List<Entry> = list.filterNot { it.id == id }

    /** The entries whose things still exist, read from the live lists, in the person's order. */
    fun shown(list: List<Entry>, tasks: List<Task>, events: List<Event>, notes: List<Note>): List<Shown> {
        val t = tasks.associateBy { it.id }; val ev = events.associateBy { it.id }; val n = notes.associateBy { it.id }
        return list.mapNotNull { e ->
            when (e.kind) {
                TASK -> t[e.id]?.let { x ->
                    val line = listOfNotNull(
                        if (x.done) "Done" else boxName(x.quadrant),
                        x.dueDate.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.prettyIso(it) + if (x.dueTime.isBlank()) "" else " at " + com.quadrant.core.time.Dates.time12(x.dueTime) },
                    ).joinToString(" · ")
                    Shown(e, x.text, line, task = x)
                }
                EVENT -> ev[e.id]?.let { x ->
                    Shown(e, x.title, com.quadrant.core.time.Dates.prettyIso(x.date) + if (x.allDay) ", all day" else " at " + com.quadrant.core.time.Dates.time12(x.time), event = x)
                }
                NOTE -> n[e.id]?.takeIf { it.trashedAt == 0L && it.lock.isBlank() }?.let { x ->
                    Shown(e, x.title.ifBlank { x.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(60) }.ifBlank { "Untitled note" },
                        listOfNotNull("Note", x.folder.takeIf { it.isNotBlank() }?.let { Folders.name(it) }).joinToString(" · "), note = x)
                }
                else -> null
            }
        }
    }

    const val TASK = "task"
    const val EVENT = "event"
    const val NOTE = "note"

    /** Where a task can be put from the list: the to do list, then the four boxes. */
    val PLACES: List<Pair<String, String>> = listOf(TODO_LIST to boxName(TODO_LIST)) + Quadrant.entries.map { it.id to it.title }
}
