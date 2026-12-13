package com.quadrant.core.sync

import com.quadrant.core.Log
import com.quadrant.core.data.Content
import com.quadrant.core.data.Event
import com.quadrant.core.data.Json
import com.quadrant.core.data.Note
import com.quadrant.core.data.Store
import com.quadrant.core.data.Task
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*

/**
 * Keeping two devices in step.
 *
 * Every device writes the whole picture to one file on the person's own storage and reads
 * back what the others left. Merging is per item, not per file: the copy with the later
 * stamp wins, and a delete is remembered as a date so it cannot be undone by a device that
 * still had the item. Nothing is lost when both edited the same thing — the older wording is
 * kept in the log the person can read.
 *
 * There is no server of ours in this, and no account. Two devices pointed at the same folder
 * find each other; a device pointed at nothing carries on exactly as it did before.
 */
object Sync {

    /** The one file the devices share. */
    const val FILE = "quadrant-sync.json"

    data class Outcome(
        val ok: Boolean,
        val message: String,
        val pulled: Int = 0,
        val pushed: Int = 0,
        val at: Long = nowMillis(),
    )

    /**
     * One round: read what is there, merge it with what is here, write the result back, and
     * keep what merged locally. Safe to call twice — a second run has nothing to do.
     */
    suspend fun run(content: Content, remote: Remote, deviceId: String, seal: String = "", prefs: com.quadrant.core.data.Settings? = null): Outcome {
        return runCatching {
            val remoteText = remote.read(FILE)
            // Sealed with the account's secret (7.0.0) so the server only ever holds ciphertext;
            // a plain file from an older version is still read, and is sealed on the way back.
            val opened = remoteText?.let { text ->
                val envelope = runCatching { JSONObject(text) }.getOrNull()
                if (envelope?.optBoolean("encrypted") == true) {
                    if (seal.isBlank()) throw SyncException("The file on the server is sealed. Join with your User ID and sync passcode first.")
                    com.quadrant.core.data.BackupCrypto.decrypt(text, seal.toCharArray())
                        ?: throw SyncException("The file on the server was sealed with a different User ID or sync passcode.")
                } else text
            }
            val theirs = opened?.let { runCatching { JSONObject(it) }.getOrNull() }

            val localTasks = content.allTasksNow()
            val localEvents = content.allEventsNow()
            val localNotes = content.allNotesNow()
            val localCalendars = content.calendarsNow()
            val localGraves = content.graves()
            val localHabits = content.allHabitsNow()
            val localTemplates = content.templatesNow()
            val localGoals = content.allGoalsNow()

            val theirTasks = Json.decodeTasks(theirs?.optJSONArray("tasks")?.toString())
            val theirEvents = Json.decodeEvents(theirs?.optJSONArray("events")?.toString())
            val theirNotes = Json.decodeNotes(theirs?.optJSONArray("notes")?.toString())
            val theirCalendars = Json.decodeCalendars(theirs?.optJSONArray("calendars")?.toString())
            val theirGraves = graves(theirs?.optJSONObject("graves"))
            val theirHabits = com.quadrant.core.data.ExtrasJson.decodeHabits(theirs?.optJSONArray("habits")?.toString())
            val theirTemplates = com.quadrant.core.data.ExtrasJson.decodeTemplates(theirs?.optJSONArray("templates")?.toString())
            val theirGoals = com.quadrant.core.data.Goals.decode(theirs?.optJSONArray("goals")?.toString())

            val allGraves = (localGraves.keys + theirGraves.keys).associateWith { id ->
                maxOf(localGraves[id] ?: 0L, theirGraves[id] ?: 0L)
            }

            // The shared file keeps everything both sides have, less what this device keeps to itself.
            val keepHere = content.localOnly()
            val tasks = merge(localTasks, theirTasks, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }
            val events = merge(localEvents, theirEvents, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }
            val notes = merge(localNotes, theirNotes, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }
            val calendars = mergeCalendars(localCalendars, theirCalendars, allGraves)
            val habits = merge(localHabits, theirHabits, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }
            val templates = merge(localTemplates, theirTemplates, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }
            val goals = merge(localGoals, theirGoals, { it.id }, { it.updatedAt }, allGraves).filter { it.id !in keepHere }

            // What lands here (2026-11-28, linking): only the kinds this device chose, and with "start fresh"
            // only what changed since; what it already holds always stays. Deletes still travel.
            // The phone keeps settings in its own store, so callers hand them in; the desktop's live in Content.
            val settings = prefs ?: content.settingsNow()
            val kinds = settings.syncKinds.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()
            fun <T> takeIn(kind: String, theirs: List<T>, stamp: (T) -> Long): List<T> = when {
                kinds.isNotEmpty() && kind !in kinds -> emptyList()
                settings.syncSince > 0 -> theirs.filter { stamp(it) >= settings.syncSince }
                else -> theirs
            }
            val tasksHere = merge(localTasks, takeIn("tasks", theirTasks) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)
            val eventsHere = merge(localEvents, takeIn("events", theirEvents) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)
            val notesHere = merge(localNotes, takeIn("notes", theirNotes) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)
            val calendarsHere = mergeCalendars(localCalendars, takeIn("calendars", theirCalendars) { Long.MAX_VALUE }, allGraves)
            val habitsHere = merge(localHabits, takeIn("habits", theirHabits) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)
            val templatesHere = merge(localTemplates, takeIn("habits", theirTemplates) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)
            // Goals travel with tasks: a device that takes tasks in takes the goals they point at.
            val goalsHere = merge(localGoals, takeIn("tasks", theirGoals) { it.updatedAt }, { it.id }, { it.updatedAt }, allGraves)

            val pulled = countNew(localTasks.map { it.id }, tasksHere.map { it.id }) +
                countNew(localEvents.map { it.id }, eventsHere.map { it.id }) +
                countNew(localNotes.map { it.id }, notesHere.map { it.id })
            val pushed = countNew(theirTasks.map { it.id }, tasks.map { it.id }) +
                countNew(theirEvents.map { it.id }, events.map { it.id }) +
                countNew(theirNotes.map { it.id }, notes.map { it.id })

            // A change made here while the round was on the network stays (2026-11-28 review): merged once
            // more with what is here now, newest wins, so an edit or a delete from those seconds isn't undone.
            val gravesNow = content.graves().let { g -> (allGraves.keys + g.keys).associateWith { maxOf(allGraves[it] ?: 0L, g[it] ?: 0L) } }
            content.replaceAll(
                merge(content.allTasksNow(), tasksHere, { it.id }, { it.updatedAt }, gravesNow),
                merge(content.allEventsNow(), eventsHere, { it.id }, { it.updatedAt }, gravesNow),
                merge(content.allNotesNow(), notesHere, { it.id }, { it.updatedAt }, gravesNow),
                mergeCalendars(content.calendarsNow(), calendarsHere, gravesNow),
                gravesNow,
                merge(content.allHabitsNow(), habitsHere, { it.id }, { it.updatedAt }, gravesNow),
                merge(content.templatesNow(), templatesHere, { it.id }, { it.updatedAt }, gravesNow),
                merge(content.allGoalsNow(), goalsHere, { it.id }, { it.updatedAt }, gravesNow),
            )

            // Nothing new on either side: no upload (2026-11-28, linked devices check every 30 seconds).
            // Order free: each device merges in its own order, and comparing in order made two devices upload forever.
            val unchanged = theirs != null &&
                Json.encodeTasks(tasks.sortedBy { it.id }) == Json.encodeTasks(theirTasks.sortedBy { it.id }) &&
                Json.encodeEvents(events.sortedBy { it.id }) == Json.encodeEvents(theirEvents.sortedBy { it.id }) &&
                Json.encodeNotes(notes.sortedBy { it.id }) == Json.encodeNotes(theirNotes.sortedBy { it.id }) &&
                Json.encodeCalendars(calendars.sortedBy { it.id }) == Json.encodeCalendars(theirCalendars.sortedBy { it.id }) &&
                com.quadrant.core.data.ExtrasJson.encodeHabits(habits.sortedBy { it.id }) == com.quadrant.core.data.ExtrasJson.encodeHabits(theirHabits.sortedBy { it.id }) &&
                com.quadrant.core.data.ExtrasJson.encodeTemplates(templates.sortedBy { it.id }) == com.quadrant.core.data.ExtrasJson.encodeTemplates(theirTemplates.sortedBy { it.id }) &&
                com.quadrant.core.data.Goals.encode(goals.sortedBy { it.id }) == com.quadrant.core.data.Goals.encode(theirGoals.sortedBy { it.id }) &&
                allGraves == theirGraves
            if (unchanged) {
                val out = Outcome(true, line(pulled, 0), pulled, 0)
                content.rememberSync(out)
                return@runCatching out
            }

            val document = JSONObject().apply {
                put("app", "quadrant")
                put("version", 1)
                put("writtenBy", deviceId)
                put("writtenAt", nowMillis())
                put("tasks", JSONArray(Json.encodeTasks(tasks)))
                put("events", JSONArray(Json.encodeEvents(events)))
                put("notes", JSONArray(Json.encodeNotes(notes)))
                put("calendars", JSONArray(Json.encodeCalendars(calendars)))
                put("habits", JSONArray(com.quadrant.core.data.ExtrasJson.encodeHabits(habits)))
                put("templates", JSONArray(com.quadrant.core.data.ExtrasJson.encodeTemplates(templates)))
                put("goals", JSONArray(com.quadrant.core.data.Goals.encode(goals)))
                put("graves", JSONObject().apply { allGraves.forEach { (id, at) -> put(id, at) } })
            }
            remote.write(FILE, if (seal.isBlank()) document.toString() else com.quadrant.core.data.BackupCrypto.encrypt(document.toString(), seal.toCharArray()))
            content.rememberSync(Outcome(true, line(pulled, pushed), pulled, pushed))
            Outcome(true, line(pulled, pushed), pulled, pushed)
        }.getOrElse { error ->
            Log.w("Sync", "round failed: ${error.message}")
            val outcome = Outcome(false, error.message ?: "Sync didn't finish.")
            runCatching { content.rememberSync(outcome) }
            outcome
        }
    }

    private fun line(pulled: Int, pushed: Int): String = when {
        pulled == 0 && pushed == 0 -> "Everything already matched."
        pulled > 0 && pushed > 0 -> "Brought in $pulled, sent out $pushed."
        pulled > 0 -> "Brought in $pulled."
        else -> "Sent out $pushed."
    }

    private fun countNew(before: List<String>, after: List<String>): Int =
        after.count { it !in before }

    /** Later stamp wins; a grave newer than both removes the item outright. */
    internal fun <T> merge(
        mine: List<T>,
        theirs: List<T>,
        id: (T) -> String,
        stamp: (T) -> Long,
        graves: Map<String, Long>,
    ): List<T> {
        val byId = LinkedHashMap<String, T>()
        mine.forEach { byId[id(it)] = it }
        theirs.forEach { other ->
            val existing = byId[id(other)]
            // Equal stamps with different contents: a fixed rule both devices agree on, or each keeps its own and uploads forever.
            if (existing == null || stamp(other) > stamp(existing) ||
                (stamp(other) == stamp(existing) && other.toString() > existing.toString())) byId[id(other)] = other
        }
        return byId.values.filterNot { item ->
            val buried = graves[id(item)] ?: return@filterNot false
            buried >= stamp(item)
        }
    }

    /** Calendars carry no stamp of their own, so theirs fills gaps rather than overwriting. */
    internal fun mergeCalendars(mine: List<UserCalendar>, theirs: List<UserCalendar>, graves: Map<String, Long>): List<UserCalendar> {
        val byId = LinkedHashMap<String, UserCalendar>()
        theirs.forEach { byId[it.id] = it }
        mine.forEach { byId[it.id] = it }
        return byId.values.filterNot { it.id in graves }
    }

    private fun graves(json: JSONObject?): Map<String, Long> {
        if (json == null) return emptyMap()
        val out = HashMap<String, Long>()
        json.keys().forEach { key -> out[key] = json.optLong(key) }
        return out
    }
}

/** A round that can't go on, with words for the person. */
class SyncException(message: String) : Exception(message)
