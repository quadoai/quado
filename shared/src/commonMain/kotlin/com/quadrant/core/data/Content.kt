package com.quadrant.core.data

import com.quadrant.core.assist.Suggestion
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Tasks, events and notes over any [Store]. This is the part of the app that is the same
 * everywhere: what the lists are, what adding and removing means, and how the assistant's
 * proposals are carried out. Platforms keep their own extras around it — Android its
 * widgets and reminders, the desktop its window.
 */
class Content(private val store: Store) {

    private companion object {
        const val LOCK_PHRASE = "quadrant-lock"
        /** Settings that never travel in a backup, and never come back from one. */
        val PRIVATE_KEYS = listOf("deviceId", "syncPassword", "lanCode", "lanPin", "lanTrusted", "licenceKey", "freeWindowStart", "freeAllowance", "freeUsed", "quotaPlan", "seenVersion",
            // Per device choices: a restore must not turn the app lock on without its sealed password (S22).
            "syncKinds", "syncSince", "claudeLink", "browserLink", "readNotifications", "deviceName", "appLock",
            // A key's confirmation and a key set aside belong to this device (7.21.2).
            "keyVerified", "pendingKey")
    }


    // Nothing is handed out twice under one id: Compose keys its lists by id and throws if it
    // sees one repeated, which takes the app down while it draws — where nothing inside the
    // app can put it right. The guarantee is made here, at the door every screen reads through.
    val allTasks: Flow<List<Task>> = store.watch(Store.TASKS).map { Json.decodeTasks(it).distinctBy { t -> t.id } }
    val allEvents: Flow<List<Event>> = store.watch(Store.EVENTS).map { Json.decodeEvents(it).distinctBy { e -> e.id } }
    val allNotes: Flow<List<Note>> = store.watch(Store.NOTES).map { Json.decodeNotes(it).distinctBy { n -> n.id } }

    val tasks: Flow<List<Task>> = allTasks.map { list -> list.filter { !it.inTrash } }
    val events: Flow<List<Event>> = allEvents.map { list -> list.filter { !it.inTrash } }
    val notes: Flow<List<Note>> = allNotes.map { list -> list.filter { !it.inTrash } }
    val calendars: Flow<List<UserCalendar>> = store.watch(Store.CALENDARS).map { Json.decodeCalendars(it).distinctBy { c -> c.id } }
    val trashedTasks: Flow<List<Task>> = allTasks.map { list -> list.filter { it.inTrash } }
    val trashedEvents: Flow<List<Event>> = allEvents.map { list -> list.filter { it.inTrash } }
    val trashedNotes: Flow<List<Note>> = allNotes.map { list -> list.filter { it.inTrash } }
    val settings: Flow<Settings> = store.watch(Store.SETTINGS).map { SettingsJson.decode(it) }
    val stats: Flow<Stats> = store.watch(Store.STATS).map { Json.decodeStats(it) }

    suspend fun tasksNow(): List<Task> = tasks.first()
    suspend fun eventsNow(): List<Event> = events.first()
    suspend fun notesNow(): List<Note> = notes.first()
    suspend fun calendarsNow(): List<UserCalendar> = calendars.first()
    suspend fun settingsNow(): Settings = settings.first()

    // ---- Goals (7.21.0) ----

    val allGoals: Flow<List<Goal>> = store.watch(Store.GOALS).map { Goals.decode(it).distinctBy { g -> g.id } }
    val goals: Flow<List<Goal>> = allGoals.map { list -> list.filter { !it.inTrash } }
    suspend fun allGoalsNow(): List<Goal> = allGoals.first()

    private suspend fun editGoals(block: (List<Goal>) -> List<Goal>) = store.update(Store.GOALS) { Goals.encode(block(Goals.decode(it))) }

    suspend fun saveGoal(g: Goal) = editGoals { list ->
        val stamped = g.copy(updatedAt = nowMillis())
        if (list.any { it.id == g.id }) list.map { if (it.id == g.id) stamped else it } else list + stamped
    }

    /** A goal leaves for the trash; goals under it move up to its parent, and its tasks simply lose the link. */
    suspend fun trashGoal(id: String) {
        val now = nowMillis()
        val parent = allGoalsNow().firstOrNull { it.id == id }?.parentId.orEmpty()
        editGoals { list -> list.map { g -> when { g.id == id -> g.copy(trashedAt = now, updatedAt = now); g.parentId == id -> g.copy(parentId = parent, updatedAt = now); else -> g } } }
        editTasks { list -> list.map { if (it.goalId == id) it.copy(goalId = "") else it } }
    }

    // ---- Habits ----

    val allHabits: Flow<List<Habit>> = store.watch(Store.HABITS).map { ExtrasJson.decodeHabits(it).distinctBy { h -> h.id } }
    val habits: Flow<List<Habit>> = allHabits.map { list -> list.filter { !it.inTrash } }
    suspend fun habitsNow(): List<Habit> = habits.first()
    suspend fun allHabitsNow(): List<Habit> = allHabits.first()

    private suspend fun editHabits(block: (List<Habit>) -> List<Habit>) =
        store.update(Store.HABITS) { ExtrasJson.encodeHabits(block(ExtrasJson.decodeHabits(it))) }

    suspend fun saveHabit(h: Habit) = editHabits { list ->
        val stamped = h.copy(updatedAt = nowMillis())
        if (list.any { it.id == h.id }) list.map { if (it.id == h.id) stamped else it } else list + stamped
    }

    /** Ticks [id] for [day], or unticks it if it was already done. */
    suspend fun toggleHabit(id: String, day: kotlinx.datetime.LocalDate = kotlinx.datetime.LocalDate.now()) = editHabits { list ->
        list.map { h ->
            if (h.id != id) h else {
                val key = day.toString()
                h.copy(done = if (key in h.done) h.done - key else (h.done + key).takeLast(2000), updatedAt = nowMillis())
            }
        }
    }

    suspend fun deleteHabit(id: String) {
        editHabits { list -> list.filterNot { it.id == id } }
        bury(listOf(id))
    }

    // ---- Templates ----

    /** The person's own templates; the starters show until they make or change one. */
    val templates: Flow<List<Template>> = store.watch(Store.TEMPLATES).map { raw ->
        if (raw == null) Template.starters else ExtrasJson.decodeTemplates(raw).distinctBy { t -> t.id }
    }
    suspend fun templatesNow(): List<Template> = templates.first()

    private suspend fun editTemplates(block: (List<Template>) -> List<Template>) =
        store.update(Store.TEMPLATES) { raw -> ExtrasJson.encodeTemplates(block(if (raw == null) Template.starters else ExtrasJson.decodeTemplates(raw))) }

    suspend fun saveTemplate(t: Template) = editTemplates { list ->
        val stamped = t.copy(updatedAt = nowMillis())
        if (list.any { it.id == t.id }) list.map { if (it.id == t.id) stamped else it } else list + stamped
    }

    suspend fun deleteTemplate(id: String) {
        editTemplates { list -> list.filterNot { it.id == id } }
        bury(listOf(id))
    }

    /** Copies a template in fresh: a note into Notes, or its tasks into the matrix. Returns a line about it. */
    suspend fun useTemplate(t: Template, day: kotlinx.datetime.LocalDate = kotlinx.datetime.LocalDate.now()): String =
        if (t.isNote) { addNote(t.noteFor(day)); "“${t.name}” is a new note" }
        else { t.tasksFor(day).forEach { addTask(it) }; "${t.tasks.size} task${if (t.tasks.size == 1) "" else "s"} from “${t.name}”" }

    /** A note kept as a template. */
    suspend fun noteAsTemplate(n: Note) = saveTemplate(Template(name = n.title.ifBlank { "Note" }, kind = "note", noteTitle = n.title, noteBody = n.body))

    // ---- writing ----

    // Every edit stamps what it changed. Sync keeps the newer copy by that stamp, so an edit
    // left unstamped never travels, and can even be undone by the other device's copy.
    private suspend fun editTasks(block: (List<Task>) -> List<Task>) =
        store.update(Store.TASKS) { raw ->
            val list = Json.decodeTasks(raw)
            val before = list.associateBy { it.id }
            val now = nowMillis()
            Json.encodeTasks(block(list).map { t ->
                val old = before[t.id]
                // A day pushed later is counted (Stuck, 7.9.0) where every edit is stamped.
                val c = if (old != null) com.quadrant.core.assist.Stuck.counted(old, t) else t
                // An older copy written back (undo) is restamped too, or sync brings the edit back.
                if (old != null && old != c && c.updatedAt <= old.updatedAt) c.copy(updatedAt = now) else c
            })
        }

    private suspend fun editEvents(block: (List<Event>) -> List<Event>) =
        store.update(Store.EVENTS) { raw ->
            val list = Json.decodeEvents(raw)
            val before = list.associateBy { it.id }
            val now = nowMillis()
            Json.encodeEvents(block(list).map { e ->
                val old = before[e.id]
                if (old != null && old != e && e.updatedAt <= old.updatedAt) e.copy(updatedAt = now) else e
            })
        }

    /** Everything stored, the trash included: what a delete for good must record. */
    private suspend fun rawTasks(): List<Task> = Json.decodeTasks(store.read(Store.TASKS))
    private suspend fun rawEvents(): List<Event> = Json.decodeEvents(store.read(Store.EVENTS))
    private suspend fun rawNotes(): List<Note> = Json.decodeNotes(store.read(Store.NOTES))

    // ---- Folders and loose files ----

    /** Files kept in a folder rather than inside a note. */
    val files: Flow<List<StoredFile>> = store.watch(Store.FILES).map { Json.decodeFiles(it).distinctBy { f -> f.id } }

    suspend fun filesNow(): List<StoredFile> = files.first()

    private suspend fun editFiles(block: (List<StoredFile>) -> List<StoredFile>) =
        store.update(Store.FILES) { Json.encodeFiles(block(Json.decodeFiles(it))) }

    suspend fun addFile(file: StoredFile) = editFiles { it + file }

    suspend fun renameFile(id: String, label: String) = editFiles { list ->
        list.map { if (it.id == id) it.copy(label = label.trim().ifBlank { it.name }, updatedAt = nowMillis()) else it }
    }

    /** Its bytes were replaced in place (a password put on or taken off, 7.6.7). */
    suspend fun fileChanged(id: String, bytes: Long) = editFiles { list ->
        list.map { if (it.id == id) it.copy(bytes = bytes, updatedAt = nowMillis()) else it }
    }

    suspend fun moveFile(id: String, folder: String) = editFiles { list ->
        list.map { if (it.id == id) it.copy(folder = folder.trim(), updatedAt = nowMillis()) else it }
    }

    suspend fun trashFile(id: String) = editFiles { list ->
        list.map { if (it.id == id) it.copy(trashedAt = nowMillis(), updatedAt = nowMillis()) else it }
    }

    suspend fun restoreFile(id: String) = editFiles { list ->
        list.map { if (it.id == id) it.copy(trashedAt = 0L, updatedAt = nowMillis()) else it }
    }

    suspend fun forgetFile(id: String) = editFiles { list -> list.filterNot { it.id == id } }

    /**
     * Makes a folder that exists before anything is in it — folders used to be inferred from
     * whatever mentioned them, so a new one vanished the moment you left it.
     */
    suspend fun addFolder(name: String) = editSettings { s ->
        val clean = name.trim()
        if (clean.isBlank() || s.folders.any { it.equals(clean, ignoreCase = true) }) s
        else s.copy(folders = s.folders + clean)
    }

    /** Renames it everywhere; a blank new name dissolves the folder and keeps its contents. */
    suspend fun renameFolder(from: String, to: String) {
        // The folders inside it go with it (7.4.0, [Folders]).
        val clean = to.trim()
        editNotes { list -> list.map { val f = Folders.renamed(it.folder, from, clean); if (f != it.folder) it.copy(folder = f, updatedAt = nowMillis()) else it } }
        editFiles { list -> list.map { val f = Folders.renamed(it.folder, from, clean); if (f != it.folder) it.copy(folder = f, updatedAt = nowMillis()) else it } }
        editSettings { s ->
            s.copy(folders = (s.folders.map { Folders.renamed(it, from, clean) }.filter { it.isNotBlank() } + listOfNotNull(clean.takeIf { it.isNotBlank() })).distinct())
        }
    }

    /** A folder dropped into another (or "" for the top), with all it holds. */
    suspend fun moveFolder(folder: String, into: String) {
        val to = Folders.moveInto(folder, into) ?: return
        renameFolder(folder, to)
    }

    private suspend fun editNotes(block: (List<Note>) -> List<Note>) =
        store.update(Store.NOTES) { raw ->
            val list = Json.decodeNotes(raw)
            val before = list.associateBy { it.id }
            val now = nowMillis()
            Json.encodeNotes(NoteLock.guard(list, block(list)).map { n ->
                val old = before[n.id]
                if (old != null && old != n && n.updatedAt <= old.updatedAt) n.copy(updatedAt = now) else n
            })
        }

    /**
     * Spends [n] of the plan's allowance, or refuses — the desktop's copy of the ceiling
     * the phone enforces in its repository. Above Free it always says yes.
     */
    suspend fun charge(n: Int): Boolean {
        var allowed = false
        editSettings { s ->
            val state = Quota.of(s)
            if (state.unlimited) { allowed = true; return@editSettings s }
            if (state.left < n) { allowed = false; return@editSettings s }
            allowed = true
            s.copy(freeWindowStart = state.windowStart, freeAllowance = state.allowance, freeUsed = state.used + n, quotaPlan = state.plan.key)
        }
        return allowed
    }

    /** Hands [n] back: only for what the app made and took away itself (the tour's practice asks). */
    suspend fun refund(n: Int) {
        if (n <= 0) return
        editSettings { s -> s.copy(freeUsed = (s.freeUsed - n).coerceAtLeast(0)) }
    }

    /**
     * Takes away everything the tour's practice asks made (7.0.3): the items, the calendar or
     * matrix copies they brought, and their cost to the allowance. Settings they changed go back
     * too (7.0.4).
     */
    suspend fun tidyTourPractice(made: List<Suggestion>) {
        if (made.isEmpty()) return
        TourPractice.settingsBack(made).forEach { (key, was) ->
            editSettings { com.quadrant.core.assist.AppControl.apply(it, key, was) }
        }
        val left = TourPractice.leftovers(made, allTasks.first(), allEvents.first(), notes.first(), habits.first())
        if (left.isEmpty) return
        left.tasks.forEach { deleteTaskForever(it) }
        left.events.forEach { deleteEventForever(it) }
        left.notes.forEach { deleteNoteForever(it) }
        left.habits.forEach { deleteHabit(it) }
        refund(left.counted)
    }

    /** What Free has left right now. */
    suspend fun quota(): Quota.State = Quota.of(settingsNow())

    /** False when Free's allowance is spent and nothing was made. */
    suspend fun addTask(task: Task): Boolean {
        if (!charge(1)) return false
        editTasks { listOf(task) + it }
        bump { it.copy(tasksCreated = it.tasksCreated + 1) }
        return true
    }

    suspend fun addEvent(event: Event): Boolean {
        if (!charge(1)) return false
        editEvents { listOf(event) + it }
        bump { it.copy(eventsCreated = it.eventsCreated + 1) }
        return true
    }

    suspend fun addNote(note: Note): Boolean {
        if (!charge(1)) return false
        editNotes { listOf(note) + it }
        bump { it.copy(notesCreated = it.notesCreated + 1) }
        return true
    }

    suspend fun updateTask(task: Task) = editTasks { list -> list.map { if (it.id == task.id) task else it } }
    /** Ticks one step of a task inside the one edit, so two quick ticks can't undo each other. */
    suspend fun toggleStep(id: String, index: Int) = editTasks { list ->
        list.map { t ->
            if (t.id != id || index !in t.subtasks.indices) t
            else t.copy(subtasks = t.subtasks.mapIndexed { j, s -> if (j == index) s.copy(done = !s.done) else s }, updatedAt = nowMillis())
        }
    }
    /** The task stays, no longer tied to its event (7.6.9). */
    suspend fun unlinkTask(id: String) = editTasks { list -> list.map { if (it.id == id) it.copy(linkedEventId = "") else it } }

    /** Saves [event]; its task in the matrix, if it has one, keeps step with it (7.6.9, as on the phone). */
    suspend fun updateEvent(event: Event) {
        val before = eventsNow().firstOrNull { it.id == event.id }
        editEvents { list -> list.map { if (it.id == event.id) event else it } }
        if (event.linkedTaskId.isNotBlank()) editTasks { list -> list.map { t -> if (t.id == event.linkedTaskId) t.mirroring(event, before) else t } }
    }

    suspend fun toggleTask(id: String) {
        val before = allTasks.first().firstOrNull { it.id == id }
        editTasks { list ->
            list.map { if (it.id == id) it.copy(done = !it.done, completedAt = if (it.done) 0L else nowMillis()) else it }
        }
        // Finishing something counts; un-ticking it (Undo, Restore) takes the count back, so a
        // mis-click or a restored task never counts twice. The phone keeps the same tally.
        if (before != null && !before.done) {
            bump { s ->
                s.copy(
                    tasksCompleted = s.tasksCompleted + 1,
                    completedByQuadrant = s.completedByQuadrant + (before.quadrant to ((s.completedByQuadrant[before.quadrant] ?: 0) + 1)),
                )
            }
        } else if (before != null && before.completedAt > 0L) {
            bump { s ->
                s.copy(
                    tasksCompleted = (s.tasksCompleted - 1).coerceAtLeast(0),
                    completedByQuadrant = s.completedByQuadrant + (before.quadrant to ((s.completedByQuadrant[before.quadrant] ?: 0) - 1).coerceAtLeast(0)),
                )
            }
        }
    }

    /** A finished focus session, counted for the year's figures. */
    /**
     * A focus session ended (7.21.0): every minute counts, finished or stopped early; it counts as a
     * session once it ran five minutes or was finished; the minutes go on the task for learned pace.
     */
    suspend fun recordFocus(minutes: Int, taskId: String = "", completed: Boolean = true) {
        if (minutes <= 0) return
        val counts = completed || minutes >= 5
        bump { it.copy(focusSessions = it.focusSessions + if (counts) 1 else 0, focusMinutes = it.focusMinutes + minutes) }
        if (counts) editSettings { it.copy(focusDay = Gentle.focusDayAfter(it.focusDay, LocalDate.now())) }
        if (taskId.isNotBlank()) editTasks { list -> list.map { if (it.id == taskId) it.copy(spentMin = it.spentMin + minutes) else it } }
    }

    suspend fun moveTask(id: String, quadrant: String) = editTasks { list ->
        list.map { if (it.id == id) it.copy(quadrant = quadrant) else it }
    }

    /** Deleting is reversible: things sit in the trash until they are cleared out. */
    suspend fun trashTask(id: String) = editTasks { list ->
        list.map { if (it.id == id) it.copy(trashedAt = nowMillis()) else it }
    }

    suspend fun trashEvent(id: String) = editEvents { list ->
        list.map { if (it.id == id) it.copy(trashedAt = nowMillis()) else it }
    }

    suspend fun trashNote(id: String) = editNotes { list ->
        list.map { if (it.id == id) it.copy(trashedAt = nowMillis()) else it }
    }

    suspend fun deleteTaskForever(id: String) {
        editTasks { list -> list.filterNot { it.id == id } }
        bury(listOf(id))
    }

    suspend fun deleteEventForever(id: String) {
        editEvents { list -> list.filterNot { it.id == id } }
        bury(listOf(id))
    }

    suspend fun deleteNoteForever(id: String) {
        editNotes { list -> list.filterNot { it.id == id } }
        bury(listOf(id))
    }

    // ---- the assistant ----

    /** Carries out one of Quado's proposals and says, in a few words, what happened. */
    suspend fun perform(action: Suggestion): String = when (action) {
        is Suggestion.NewTask -> { addTask(action.task); "Added to ${com.quadrant.core.data.boxName(action.task.quadrant)}" }
        is Suggestion.NewEvent -> { addEvent(action.event); "Event added" }
        is Suggestion.NewNote -> { addNote(action.note); "Note added" }
        is Suggestion.CompleteTask -> { if (!action.task.done) toggleTask(action.task.id); "Done: ${action.task.text}" }
        is Suggestion.DeleteTask -> { trashTask(action.task.id); "Task deleted" }
        is Suggestion.DeleteEvent -> { trashEvent(action.event.id); "Event deleted" }
        is Suggestion.DeleteNote -> { trashNote(action.note.id); "Note moved to trash" }
        is Suggestion.MoveTask -> { moveTask(action.task.id, action.quadrant.id); "Moved to ${action.quadrant.title}" }
        is Suggestion.RescheduleTask -> {
            // Through reviseTask, so a task on the calendar takes its event along (7.6.9).
            reviseTask(action.task.copy(dueDate = action.date.toString(), dueTime = action.time?.toString()?.take(5) ?: action.task.dueTime))
            "Rescheduled"
        }
        is Suggestion.RescheduleEvent -> {
            updateEvent(action.event.copy(date = action.date.toString(), time = action.time?.toString()?.take(5) ?: action.event.time))
            "Event moved"
        }
        is Suggestion.BlockTask -> {
            // The task as it is now (it may have changed since the plan was made), given its block.
            val now = tasksNow().firstOrNull { it.id == action.task.id } ?: action.task
            saveTaskWithCalendar(now.copy(dueDate = action.date.toString(), dueTime = action.time.toString().take(5), durationMin = action.minutes), linkToCalendar = true)
            "Blocked for ${com.quadrant.core.time.Dates.timeShort(action.time.toString())}"
        }
        is Suggestion.UpdateTask -> { reviseTask(action.after); "Updated" }
        is Suggestion.UpdateEvent -> { reviseEvent(action.after); "Updated" }
        is Suggestion.UpdateNote -> { updateNote(action.after); "Note updated" }
        is Suggestion.ChangeSetting -> { editSettings { com.quadrant.core.assist.AppControl.apply(it, action.change.key, action.change.value) }; action.change.said }
        is Suggestion.OpenPlace -> "Opened ${action.place.label}"
        is Suggestion.NewHabit -> { saveHabit(action.habit); "Habit added" }
        is Suggestion.NewGoal -> { saveGoal(action.goal); "Goal set" }
        is Suggestion.TickHabit -> { toggleHabit(action.habit.id, action.day); "“${action.habit.title}” ticked" }
        is Suggestion.UseTemplate -> {
            action.note?.let { addNote(it) }
            action.tasks.forEach { addTask(it) }
            "Used “${action.template.name}”"
        }
        is Suggestion.LinkTaskToCalendar -> {
            saveTaskWithCalendar(action.task, linkToCalendar = true)
            "“${action.task.text}” is on the calendar too"
        }
        is Suggestion.LinkEventToMatrix -> {
            val task = Task(text = action.event.title, quadrant = action.quadrant.id).mirroring(action.event)
            addTask(task)
            updateEvent(action.event.copy(linkedTaskId = task.id))
            "“${action.event.title}” is in ${action.quadrant.title}"
        }
    }

    /** A task changed by Quado: its calendar copy, if it has one, keeps step with it. */
    private suspend fun reviseTask(task: Task) =
        if (task.linkedEventId.isNotBlank() && task.dueDate.isNotBlank()) saveTaskWithCalendar(task, linkToCalendar = true) else updateTask(task)

    /** An event changed by Quado: its task in the matrix, if it has one, keeps step with it ([updateEvent] does that). */
    private suspend fun reviseEvent(event: Event) = updateEvent(event)

    /** Takes back something that was just done, by id so a namesake is never touched. */
    suspend fun undo(action: Suggestion) {
        when (action) {
            is Suggestion.NewTask -> deleteTaskForever(action.task.id)
            is Suggestion.NewEvent -> deleteEventForever(action.event.id)
            is Suggestion.NewNote -> deleteNoteForever(action.note.id)
            is Suggestion.CompleteTask -> if (tasksNow().firstOrNull { it.id == action.task.id }?.done == true) toggleTask(action.task.id)
            is Suggestion.DeleteTask -> editTasks { list -> list.map { if (it.id == action.task.id) it.copy(trashedAt = 0L) else it } }
            is Suggestion.DeleteEvent -> editEvents { list -> list.map { if (it.id == action.event.id) it.copy(trashedAt = 0L) else it } }
            is Suggestion.DeleteNote -> editNotes { list -> list.map { if (it.id == action.note.id) it.copy(trashedAt = 0L) else it } }
            is Suggestion.MoveTask -> moveTask(action.task.id, action.task.quadrant)
            is Suggestion.RescheduleTask -> reviseTask(action.task)
            is Suggestion.RescheduleEvent -> updateEvent(action.event)
            is Suggestion.BlockTask -> tasksNow().firstOrNull { it.id == action.task.id }?.let { t ->
                // The event the block made goes; one the task already had keeps step with it.
                if (t.linkedEventId.isNotBlank() && action.task.linkedEventId.isBlank()) deleteEventForever(t.linkedEventId)
                if (action.task.linkedEventId.isNotBlank()) saveTaskWithCalendar(action.task, linkToCalendar = true) else updateTask(action.task)
            }
            is Suggestion.UpdateTask -> reviseTask(action.before)
            is Suggestion.UpdateEvent -> reviseEvent(action.before)
            is Suggestion.UpdateNote -> updateNote(action.before)
            is Suggestion.ChangeSetting -> editSettings { com.quadrant.core.assist.AppControl.apply(it, action.change.key, action.change.previous) }
            is Suggestion.OpenPlace -> Unit
            is Suggestion.NewHabit -> deleteHabit(action.habit.id)
            is Suggestion.NewGoal -> trashGoal(action.goal.id)
            is Suggestion.TickHabit -> toggleHabit(action.habit.id, action.day)
            is Suggestion.UseTemplate -> {
                action.note?.let { deleteNoteForever(it.id) }
                action.tasks.forEach { deleteTaskForever(it.id) }
            }
            is Suggestion.LinkTaskToCalendar -> {
                tasksNow().firstOrNull { it.id == action.task.id }?.let { t ->
                    if (t.linkedEventId.isNotBlank()) deleteEventForever(t.linkedEventId)
                    updateTask(t.copy(linkedEventId = ""))
                }
            }
            is Suggestion.LinkEventToMatrix -> {
                eventsNow().firstOrNull { it.id == action.event.id }?.let { e ->
                    if (e.linkedTaskId.isNotBlank()) deleteTaskForever(e.linkedTaskId)
                    updateEvent(e.copy(linkedTaskId = ""))
                }
            }
        }
    }

    // ---- settings ----

    /** Changes one or more preferences. The block is given the current settings. */
    suspend fun editSettings(block: (Settings) -> Settings) =
        store.update(Store.SETTINGS) { SettingsJson.encode(block(SettingsJson.decode(it))) }

    /** Applies a purpose's bundle of looks in one go; everything stays adjustable after. */
    suspend fun applyPurpose(purpose: Purpose) = editSettings {
        it.copy(
            purpose = purpose.key, palette = purpose.palette.key,
            calendarView = purpose.calendarView, notesView = purpose.notesView, matrixMode = purpose.matrixMode,
        )
    }

    // ---- counters ----

    /** Clears the tally without touching what was made; the first-use date stays. */
    suspend fun resetStats() = store.update(Store.STATS) { raw ->
        Json.encodeStats(Stats(firstUseAt = Json.decodeStats(raw).firstUseAt))
    }

    private suspend fun bump(block: (Stats) -> Stats) = store.update(Store.STATS) { raw ->
        var next = block(Json.decodeStats(raw))
        val today = LocalDate.now().toString()
        if (today !in next.activeDays) next = next.copy(activeDays = (next.activeDays + today).takeLast(400))
        if (next.firstUseAt == 0L) next = next.copy(firstUseAt = nowMillis())
        Json.encodeStats(next)
    }

    // ---- calendars ----

    private suspend fun editCalendars(block: (List<UserCalendar>) -> List<UserCalendar>) =
        store.update(Store.CALENDARS) { Json.encodeCalendars(block(Json.decodeCalendars(it))) }

    suspend fun addCalendar(calendar: UserCalendar) = editCalendars { it + calendar }
    suspend fun updateCalendar(calendar: UserCalendar) = editCalendars { list -> list.map { if (it.id == calendar.id) calendar else it } }

    /** Removing a calendar leaves its events in place, on the default calendar. */
    suspend fun deleteCalendar(id: String) {
        bury(listOf(id))
        editCalendars { list -> list.filterNot { it.id == id } }
        editEvents { list -> list.map { if (it.calendarId == id) it.copy(calendarId = "") else it } }
    }

    suspend fun toggleCalendarVisible(id: String) = editCalendars { list ->
        list.map { if (it.id == id) it.copy(visible = !it.visible) else it }
    }

    // ---- tasks, events and notes: the rest of what the screens need ----

    /**
     * The tour's own props: made and unmade inside a minute, so they are written straight
     * past Free's allowance — being shown how the app works should not cost a week of it.
     */
    suspend fun addDemo(
        tasks: List<Task> = emptyList(),
        events: List<Event> = emptyList(),
        notes: List<Note> = emptyList(),
    ) {
        // The props carry fixed ids and a step can be shown twice, so anything already here
        // is skipped rather than repeated.
        if (tasks.isNotEmpty()) editTasks { have -> have + tasks.filter { t -> have.none { it.id == t.id } } }
        if (events.isNotEmpty()) editEvents { have -> have + events.filter { e -> have.none { it.id == e.id } } }
        if (notes.isNotEmpty()) editNotes { have -> notes.filter { n -> have.none { it.id == n.id } } + have }
    }


    /** Imported tasks, as many as the plan has room for. Returns how many went in. */
    suspend fun addTasks(list: List<Task>): Int {
        val fits = if (quota().unlimited) list.size else minOf(list.size, quota().left)
        if (fits <= 0) return 0
        charge(fits)
        editTasks { it + list.take(fits) }
        bump { it.copy(tasksCreated = it.tasksCreated + fits) }
        return fits
    }

    /** Imported notes, as many as the plan has room for. Returns how many went in. */
    suspend fun addNotes(list: List<Note>): Int {
        val fits = if (quota().unlimited) list.size else minOf(list.size, quota().left)
        if (fits <= 0) return 0
        charge(fits)
        editNotes { list.take(fits) + it }
        bump { it.copy(notesCreated = it.notesCreated + fits) }
        return fits
    }

    /** Adds what fits of the allowance and says how many that was. */
    suspend fun addEvents(list: List<Event>): Int {
        val fits = if (quota().unlimited) list.size else minOf(list.size, quota().left)
        if (fits <= 0) return 0
        charge(fits)
        editEvents { it + list.take(fits) }
        bump { it.copy(eventsCreated = it.eventsCreated + fits) }
        return fits
    }
    suspend fun updateNote(note: Note) = editNotes { list -> list.map { if (it.id == note.id) note.copy(updatedAt = nowMillis()) else it } }

    suspend fun restoreTask(id: String) = editTasks { list -> list.map { if (it.id == id) it.copy(trashedAt = 0L) else it } }
    suspend fun restoreEvent(id: String) = editEvents { list -> list.map { if (it.id == id) it.copy(trashedAt = 0L) else it } }
    suspend fun restoreNote(id: String) = editNotes { list -> list.map { if (it.id == id) it.copy(trashedAt = 0L) else it } }

    suspend fun togglePinned(id: String) = editNotes { list ->
        list.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
    }

    suspend fun toggleArchived(id: String) = editNotes { list ->
        list.map { if (it.id == id) it.copy(archived = !it.archived) else it }
    }


    suspend fun setNoteColor(id: String, color: String) = editNotes { list ->
        list.map { if (it.id == id) it.copy(color = color) else it }
    }

    /** Writes the order the person dragged the notes into; everything gets a real index. */
    suspend fun reorderNotes(idsInOrder: List<String>) = editNotes { list ->
        val position = idsInOrder.withIndex().associate { (i, id) -> id to i }
        list.map { position[it.id]?.let { p -> it.copy(sortIndex = p) } ?: it }
    }

    /**
     * Anything trashed longer ago than the person's keep-days is removed for good. Called on
     * launch, so the trash empties itself the way they expect rather than growing forever.
     */
    suspend fun purgeTrash(keepDays: Int) {
        if (keepDays <= 0) return
        val cutoff = nowMillis() - keepDays * 24L * 60 * 60 * 1000
        // Graves first, or the next sync brings them back.
        bury(rawTasks().filter { it.inTrash && it.trashedAt < cutoff }.map { it.id } +
            rawEvents().filter { it.inTrash && it.trashedAt < cutoff }.map { it.id } +
            rawNotes().filter { it.inTrash && it.trashedAt < cutoff }.map { it.id })
        editTasks { list -> list.filterNot { it.inTrash && it.trashedAt < cutoff } }
        editEvents { list -> list.filterNot { it.inTrash && it.trashedAt < cutoff } }
        editNotes { list -> list.filterNot { it.inTrash && it.trashedAt < cutoff } }
    }

    /** Empties the trash now, whatever its age. */
    suspend fun emptyTrash() {
        bury(rawTasks().filter { it.inTrash }.map { it.id } + rawEvents().filter { it.inTrash }.map { it.id } + rawNotes().filter { it.inTrash }.map { it.id })
        editTasks { list -> list.filterNot { it.inTrash } }
        editEvents { list -> list.filterNot { it.inTrash } }
        editNotes { list -> list.filterNot { it.inTrash } }
    }

    /** Clears every task, event and note. Settings, calendars and counters are left alone. */
    suspend fun deleteAllContent() {
        bury(rawTasks().map { it.id } + rawEvents().map { it.id } + rawNotes().map { it.id })
        store.write(Store.TASKS, "[]")
        store.write(Store.EVENTS, "[]")
        store.write(Store.NOTES, "[]")
    }

    // ---- a task and its mirror on the calendar ----

    /**
     * Saves a task, optionally keeping a calendar event in step with it. Ticking the box off
     * again removes the mirror, so the calendar never keeps an event nothing points at.
     */
    suspend fun saveTaskWithCalendar(task: Task, linkToCalendar: Boolean) {
        val existingTasks = allTasks.first()
        val isNew = existingTasks.none { it.id == task.id }
        var saved = task
        if (linkToCalendar && task.dueDate.isNotBlank()) {
            val events = allEvents.first()
            val existing = events.firstOrNull { it.id == task.linkedEventId }
            // A repeating event keeps its own days: the task names the series, it doesn't move it (7.6.10).
            val series = existing != null && Repeat.fromKey(existing.repeat) != Repeat.NONE
            val mirrored = (existing ?: Event(title = task.text, date = task.dueDate, time = task.effectiveTime)).copy(
                title = task.text, notes = task.description, color = task.color, reminderMin = task.reminderMin,
                location = task.location, linkedTaskId = task.id,
            ).let { e ->
                if (series) e else e.copy(
                    date = task.dueDate, time = task.effectiveTime, allDay = task.allDayNow,
                    durationMin = if (task.allDayNow) 24 * 60 else if (task.durationMin > 0) task.durationMin else 30,
                )
            }
            // The event alone: updateEvent would copy the event's values back onto the task.
            if (existing == null) addEvent(mirrored) else editEvents { list -> list.map { if (it.id == mirrored.id) mirrored else it } }
            saved = task.copy(linkedEventId = mirrored.id)
        } else if (task.linkedEventId.isNotBlank()) {
            deleteEventForever(task.linkedEventId)
            saved = task.copy(linkedEventId = "")
        }
        if (isNew) addTask(saved) else updateTask(saved)
    }

    // ---- recurring series ----

    /** Drops the given occurrence dates from a series ("delete just this one" / "these"). */
    suspend fun skipOccurrences(id: String, dates: Set<String>) = editEvents { list ->
        list.map { if (it.id == id) it.copy(skipDates = (it.skipSet + dates).sorted().joinToString(",")) else it }
    }

    /** Ends a series before [date] ("this and everything after"); deletes it if nothing remains. */
    suspend fun endSeriesBefore(id: String, date: String) {
        val ev = eventsNow().firstOrNull { it.id == id } ?: return
        if (date <= ev.date) { trashEvent(id); return }
        updateEvent(ev.copy(repeatUntil = LocalDate.parse(date).minusDays(1).toString(), repeatCount = 0))
    }

    /**
     * Moves one thing later. A one-off simply gets the new date and time; one occurrence of a
     * series is skipped and a single copy placed at the new date, so the series itself stands.
     */
    /** A task moved later; one on the calendar takes its event along (7.6.9). */
    suspend fun delayTask(id: String, date: String, time: String? = null) {
        val t = tasksNow().firstOrNull { it.id == id } ?: return
        reviseTask(t.copy(dueDate = date, dueTime = time ?: t.dueTime))
    }

    suspend fun delayEvent(event: Event, occurrenceDate: String, date: String, time: String? = null) {
        val stored = eventsNow().firstOrNull { it.id == event.id } ?: return
        if (Repeat.fromKey(stored.repeat) == Repeat.NONE) {
            updateEvent(stored.copy(date = date, time = time ?: stored.time))
        } else {
            skipOccurrences(stored.id, setOf(occurrenceDate))
            // One occurrence moving is not a new thing: the series was counted when it was
            // made, so the copy is placed rather than added.
            editEvents {
                it + stored.copy(
                    id = com.quadrant.core.newId(), date = date, time = time ?: stored.time,
                    repeat = Repeat.NONE.key, repeatEvery = 1, repeatDays = "", repeatUntil = "",
                    repeatCount = 0, skipDates = "", linkedTaskId = "",
                )
            }
        }
    }

    // ---- syncing ----

    suspend fun allTasksNow(): List<Task> = allTasks.first()
    suspend fun allEventsNow(): List<Event> = allEvents.first()
    suspend fun allNotesNow(): List<Note> = allNotes.first()

    /** Ids of things deleted for good, and when — so a delete reaches the other devices. */
    /** Ids this device keeps to itself: sync never sends them (linking's "keep what's here on this device"). */
    suspend fun localOnly(): Set<String> = runCatching {
        JSONArray(store.read(Store.LOCAL_ONLY) ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
    }.getOrDefault(emptySet())

    suspend fun keepLocal(ids: Set<String>) {
        store.update(Store.LOCAL_ONLY) { raw ->
            val have = runCatching { JSONArray(raw ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } }.getOrDefault(emptySet())
            JSONArray((have + ids).toList()).toString()
        }
    }

    suspend fun graves(): Map<String, Long> {
        val raw = store.read(Store.GRAVES) ?: return emptyMap()
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.optLong(it) }
    }

    /** Records that these ids are gone, which is what stops another device resurrecting them. */
    suspend fun bury(ids: Collection<String>) {
        if (ids.isEmpty()) return
        store.update(Store.GRAVES) { raw ->
            val json = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
            val now = nowMillis()
            ids.forEach { json.put(it, now) }
            json.toString()
        }
    }

    /** Puts a merged picture in place in one write, so no screen sees a half-merged app. */
    suspend fun replaceAll(
        tasks: List<Task>,
        events: List<Event>,
        notes: List<Note>,
        calendars: List<UserCalendar>,
        graves: Map<String, Long>,
        habits: List<Habit>? = null,
        templates: List<Template>? = null,
        goals: List<Goal>? = null,
    ) {
        // Only what the round changed is written (7.6.10): a sync that found nothing new
        // doesn't wake every list, widget and reminder on the device for nothing.
        suspend fun put(key: String, value: String) { if (store.read(key) != value) store.write(key, value) }
        habits?.let { put(Store.HABITS, ExtrasJson.encodeHabits(it)) }
        goals?.let { put(Store.GOALS, Goals.encode(it)) }
        templates?.let { put(Store.TEMPLATES, ExtrasJson.encodeTemplates(it)) }
        put(Store.TASKS, Json.encodeTasks(tasks))
        put(Store.EVENTS, Json.encodeEvents(events))
        put(Store.NOTES, Json.encodeNotes(notes))
        put(Store.CALENDARS, Json.encodeCalendars(calendars))
        put(Store.GRAVES, JSONObject().apply { graves.forEach { (id, at) -> put(id, at) } }.toString())
    }

    // ---- Found for you (2026-11-29): offers read from mail and notifications, kept on this device ----
    val finds: Flow<List<com.quadrant.core.assist.Finder.Find>> = store.watch(Store.FINDS).map { com.quadrant.core.assist.Finder.decode(it) }
    suspend fun findsNow(): List<com.quadrant.core.assist.Finder.Find> = com.quadrant.core.assist.Finder.decode(store.read(Store.FINDS))
    /** Keeps [f] unless the same message is there already; true when it was new. */
    suspend fun addFind(f: com.quadrant.core.assist.Finder.Find): Boolean {
        var added = false
        store.update(Store.FINDS) { raw ->
            val now = com.quadrant.core.assist.Finder.decode(raw)
            val next = com.quadrant.core.assist.Finder.with(now, f)
            added = next.size != now.size || next.lastOrNull()?.id == f.id && now.none { it.id == f.id }
            com.quadrant.core.assist.Finder.encode(next)
        }
        return added
    }
    suspend fun setFindStatus(id: String, status: String) = store.update(Store.FINDS) { raw ->
        com.quadrant.core.assist.Finder.encode(com.quadrant.core.assist.Finder.decode(raw).map { if (it.id == id) it.copy(status = status) else it })
    }
    /** Says yes to a find: the event or task is made, and the find is marked added. */
    suspend fun acceptFind(f: com.quadrant.core.assist.Finder.Find): Boolean {
        val ok = if (f.kind == "event") addEvent(Event(title = f.title, date = f.date, time = f.time, durationMin = findMinutes(f.time, f.endTime), notes = "From ${f.from.ifBlank { f.app }}: ${f.snippet}"))
        else addTask(Task(text = f.title, quadrant = TODO_LIST, dueDate = f.date, dueTime = f.time, description = "From ${f.from.ifBlank { f.app }}: ${f.snippet}"))
        if (ok) setFindStatus(f.id, "added")
        return ok
    }

    private fun findMinutes(start: String, end: String): Int = runCatching {
        val a = kotlinx.datetime.LocalTime.parse(start); val b = kotlinx.datetime.LocalTime.parse(end)
        (b.toSecondOfDay() - a.toSecondOfDay()) / 60
    }.getOrNull()?.takeIf { it in 5..720 } ?: 60

    /** What the last round did, kept for the line in Settings. */
    suspend fun rememberSync(outcome: com.quadrant.core.sync.Sync.Outcome) {
        store.write(
            Store.SYNC_STATE,
            JSONObject().apply {
                put("ok", outcome.ok)
                put("message", outcome.message)
                put("at", outcome.at)
            }.toString(),
        )
    }

    val syncState: Flow<Triple<Boolean, String, Long>?> = store.watch(Store.SYNC_STATE).map { raw ->
        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@map null
        Triple(json.optBoolean("ok"), json.optString("message"), json.optLong("at"))
    }

    // ---- the lock ----

    /**
     * The password that opens the app, kept only as a sealed phrase: the password is never
     * stored, and the check is whether it can open what was sealed with it. The phone asks the
     * device for a fingerprint or its PIN instead; a desktop has no such thing to ask.
     */
    suspend fun setLock(password: String?) =
        store.write(Store.LOCK, password?.takeIf { it.isNotBlank() }?.let { BackupCrypto.encrypt(LOCK_PHRASE, it.toCharArray()) })


    suspend fun unlocks(password: String): Boolean {
        // The lock switched on with no sealed password (an old restore) opens for nothing.
        val sealed = store.read(Store.LOCK) ?: return !settingsNow().appLock
        return BackupCrypto.decrypt(sealed, password.toCharArray()) == LOCK_PHRASE
    }

    // ---- backup ----

    /** Everything the person made, as one JSON document — the same shape on either platform. */
    suspend fun exportAll(includeSettings: Boolean = true): String = JSONObject().apply {
        put("app", "quadrant"); put("version", 1); put("exportedAt", nowMillis())
        put("tasks", JSONArray(store.read(Store.TASKS) ?: "[]"))
        put("events", JSONArray(store.read(Store.EVENTS) ?: "[]"))
        put("notes", JSONArray(store.read(Store.NOTES) ?: "[]"))
        put("files", JSONArray(store.read(Store.FILES) ?: "[]"))
        put("calendars", JSONArray(store.read(Store.CALENDARS) ?: "[]"))
        put("stats", JSONObject(store.read(Store.STATS) ?: "{}"))
        put("habits", JSONArray(store.read(Store.HABITS) ?: "[]"))
        put("goals", JSONArray(store.read(Store.GOALS) ?: "[]"))
        store.read(Store.TEMPLATES)?.let { put("templates", JSONArray(it)) }
        if (includeSettings) {
            val s = SettingsJson.decode(store.read(Store.SETTINGS))
            // Credentials, the key, trust and the Free counters belong to the device, not the
            // file: they are left out entirely, so a restore keeps the device's own.
            put("settings", JSONObject(SettingsJson.encode(s)).apply { PRIVATE_KEYS.forEach { remove(it) } })
        }
    }.toString(2)

    /** Replaces everything with the backup's contents. False when the file isn't ours. */
    suspend fun importAll(json: String): Boolean {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return false
        if (o.optString("app") != "quadrant") return false
        // What comes back is stamped now and its graves are dug up, or the next sync deletes
        // or overwrites what was just restored.
        val now = nowMillis()
        val back = mutableListOf<String>()
        o.optJSONArray("tasks")?.let { a -> store.write(Store.TASKS, Json.encodeTasks(Json.decodeTasks(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        o.optJSONArray("events")?.let { a -> store.write(Store.EVENTS, Json.encodeEvents(Json.decodeEvents(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        o.optJSONArray("notes")?.let { a -> store.write(Store.NOTES, Json.encodeNotes(Json.decodeNotes(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        o.optJSONArray("files")?.let { store.write(Store.FILES, it.toString()) }
        o.optJSONArray("calendars")?.let { a -> store.write(Store.CALENDARS, a.toString()); back += Json.decodeCalendars(a.toString()).map { it.id } }
        o.optJSONObject("stats")?.let { store.write(Store.STATS, it.toString()) }
        o.optJSONArray("habits")?.let { a -> store.write(Store.HABITS, ExtrasJson.encodeHabits(ExtrasJson.decodeHabits(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        o.optJSONArray("goals")?.let { a -> store.write(Store.GOALS, Goals.encode(Goals.decode(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        o.optJSONArray("templates")?.let { a -> store.write(Store.TEMPLATES, ExtrasJson.encodeTemplates(ExtrasJson.decodeTemplates(a.toString()).map { back += it.id; it.copy(updatedAt = now) })) }
        if (back.isNotEmpty()) store.update(Store.GRAVES) { raw ->
            val json = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
            back.forEach { json.remove(it) }
            json.toString()
        }
        // A backup from the phone carries only the settings it knew about; the rest stay.
        o.optJSONObject("settings")?.let { st ->
            // Older backups carry these as blanks: never let them wipe the device's own.
            PRIVATE_KEYS.forEach { st.remove(it) }
            editSettings { SettingsJson.merge(it, st).copy(onboarded = true) }
        }
        return true
    }
}

