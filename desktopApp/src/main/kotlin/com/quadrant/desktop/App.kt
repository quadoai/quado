package com.quadrant.desktop

import kotlinx.coroutines.sync.withLock
import com.quadrant.ui.*

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Content
import com.quadrant.core.data.Event
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Quota
import com.quadrant.core.data.Note
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.data.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.quadrant.core.time.*

/** The sections of the app, in the order they sit in the sidebar. */
enum class Pane(val title: String, val glyph: String) {
    MATRIX("Matrix", "▦"),
    CALENDAR("Calendar", "▤"),
    NOTES("Notes", "✎"),
    QUADO("Quado", "◴"),
    SEARCH("Search", "⌕"),
    SETTINGS("Settings", "⚙"),
}

/** An event being edited, together with the day it was opened from (series edits need it). */
data class EventEdit(val event: Event, val onDate: String = event.date, val isNew: Boolean = false)

data class ConfirmSpec(
    val title: String,
    val message: String,
    val confirmLabel: String = "Delete",
    val danger: Boolean = true,
    val onConfirm: () -> Unit,
)

/**
 * What the window is showing and what it has open. Panes read it, overlays are opened
 * through it, and it is the one place that knows how to say something back to the person.
 */
class AppState(
    val content: Content,
    val brain: LocalServerBrain,
    val scope: CoroutineScope,
) {
    /** Pages and tabs of the Workspace and Windows layouts (7.7.7). */
    val ws = Workspace()
    /** The layout in use, set by the app each frame: notes open as pages unless it is Classic. */
    var style by mutableStateOf(com.quadrant.core.data.DesktopStyle.WORKSPACE)
    /** Where the last move came from, so a pane can slide in from the right side. */
    var lastPane by mutableStateOf(Pane.MATRIX)
        private set
    private var currentPane by mutableStateOf(Pane.MATRIX)
    var pane: Pane
        get() = currentPane
        set(value) {
            // In the Workspace and Windows layouts a section is a page: going to one opens it (7.7.7).
            if (style != com.quadrant.core.data.DesktopStyle.CLASSIC && ws.page.kind.pane != value) ws.open(Page(PageKind.of(value)))
            if (value != currentPane) lastPane = currentPane
            currentPane = value
        }
    var editingTask by mutableStateOf<Task?>(null)
    /** The task editor opens on its steps, asking for suggestions (the read view's Add steps, 7.6.0). */
    var stepsNext by mutableStateOf(false)
    /** A task or event opened to read (a clicked reminder), by id so it shows edits as they land. */
    /** The main window is open past the password lock (quick add hides its list otherwise, 7.5.1). */
    var unlockedNow by mutableStateOf(false)
    var viewingTask by mutableStateOf<String?>(null)
    var viewingEvent by mutableStateOf<Pair<String, String?>?>(null)
    var editingEvent by mutableStateOf<EventEdit?>(null)
    var seriesDelete by mutableStateOf<EventEdit?>(null)
    var editingNote by mutableStateOf<Note?>(null)
    /** A chat picked in the sidebar, for Quado's page to open; and a new chat asked for. */
    var openChatId by mutableStateOf<String?>(null)
    var newChatTick by mutableStateOf(0)
    /** The notes library opened on its trash, or asking for a new folder's name (workspace sidebar). */
    var notesTrash by mutableStateOf(false)
    var newFolderAsk by mutableStateOf(false)
    /** A note whose lock is being set up, and a locked note asking for its passcode. */
    var lockingNote by mutableStateOf<Note?>(null)
    var unlockingNote by mutableStateOf<Note?>(null)
    var drawingFor by mutableStateOf<Note?>(null)
    /**
     * A task being carried to another box: which one, and where the pointer is, in window
     * coordinates. The phone does this with a long press; a mouse just picks it up.
     */
    var carrying by mutableStateOf<Task?>(null)
    var carryAt by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    /** Where each quadrant's panel sits on screen right now, so a drop knows where it landed. */
    val dropZones = androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()
    /** The box under the pointer while something is being carried, if any. */
    val hoverZone: String?
        get() = if (carrying == null) null else dropZones.entries.firstOrNull { it.value.contains(carryAt) }?.key

    /** Lets go of whatever is being carried: into the box under the pointer, or back home. */
    fun drop() {
        val task = carrying ?: return
        val target = hoverZone
        carrying = null
        if (target != null && target != task.quadrant) {
            sound(Sound.ADD)
            run { content.moveTask(task.id, target) }
            say("Moved to ${com.quadrant.core.data.boxName(target)}")
        }
    }

    /** A task being dragged onto the week (time blocking), where the pointer is, and the hour cells. */
    var blocking by mutableStateOf<Task?>(null)
    var blockAt by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    val blockZones = androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()
    val blockHover: String?
        get() = if (blocking == null) null else blockZones.entries.firstOrNull { it.value.contains(blockAt) }?.key

    /** Drops the dragged task on the hour under the pointer: that day, that time, a linked event. */
    fun dropBlock() {
        val task = blocking ?: return
        val zone = blockHover
        blocking = null
        val (day, hour) = zone?.split('|')?.let { it[0] to it[1].toInt() } ?: return
        val before = task
        sound(Sound.ADD)
        run { content.saveTaskWithCalendar(task.copy(dueDate = day, dueTime = "%02d:00".format(hour), durationMin = task.durationMin.takeIf { it > 0 } ?: 60), linkToCalendar = true) }
        say("“${task.text}” blocked for ${com.quadrant.core.time.Dates.prettyIso(day)} at ${com.quadrant.core.time.Dates.timeShort("%02d:00".format(hour))}") {
            run {
                content.tasksNow().firstOrNull { it.id == before.id }?.let { now ->
                    // A block made the event: it goes. The task had one already: it goes back with the task (7.6.10).
                    if (now.linkedEventId.isNotBlank() && before.linkedEventId.isBlank()) { content.deleteEventForever(now.linkedEventId); content.updateTask(before) }
                    else if (before.linkedEventId.isNotBlank()) content.saveTaskWithCalendar(before, linkToCalendar = true)
                    else content.updateTask(before)
                }
            }
        }
    }

    /** A loose file whose name is being changed. */
    var renamingFile by mutableStateOf<com.quadrant.core.data.StoredFile?>(null)
    var confirm by mutableStateOf<ConfirmSpec?>(null)
    var nudge by mutableStateOf<Feature?>(null)
    /** When Free's room last turned something away; raises the room card. */
    var roomRefusedAt by mutableStateOf(0L)

    /** Something wasn't made because the room is spent: show the card rather than a toast. */
    fun roomSpent() { roomRefusedAt = nowMillis() }
    var toast by mutableStateOf<String?>(null)
    /** What the toast's Undo does, when it has one. */
    var toastUndo by mutableStateOf<(() -> Unit)?>(null)
    /** Set when Settings should scroll somewhere in particular ("plans"). */
    var settingsJump by mutableStateOf<String?>(null)
    /** The settings category last open, so Settings comes back where it was left. */
    var settingsPage by mutableStateOf("account")
    var focusOpen by mutableStateOf(false)
    var completedOpen by mutableStateOf(false)
    /** "Bring things in", and what an import found, waiting to be reviewed. */
    var importOpen by mutableStateOf(false)
    /** PDF tools, and a PDF being read in the viewer (file + its name). */
    var pdfToolsOpen by mutableStateOf(false)
    var viewingPdf by mutableStateOf<Pair<java.io.File, String>?>(null)
    /** A PDF's password being put on (false) or taken off (true), from its menu (7.6.7). */
    var pdfPassword by mutableStateOf<Pair<com.quadrant.core.data.StoredFile, Boolean>?>(null)
    var importFound by mutableStateOf<com.quadrant.core.data.Importers.Found?>(null)
    var signingPdf by mutableStateOf<java.io.File?>(null)
    var fillingPdf by mutableStateOf<java.io.File?>(null)
    /** A PDF tool waiting on its screen or choices, and photos waiting to be scanned. */
    var pdfJob by mutableStateOf<PdfJob?>(null)
    var scanning by mutableStateOf<DesktopScan?>(null)
    // Habits, templates, the review, the list builder, listening and the vault.
    var habitsOpen by mutableStateOf(false)
    /** The evening Plan tomorrow sheet (7.2.0). */
    var tomorrowOpen by mutableStateOf(false)
    /** The sample task whose menu the tour is holding open (7.2.0), or null. */
    var tourHold by mutableStateOf<String?>(null)
    var templatesOpen by mutableStateOf(false)
    var reviewShown by mutableStateOf<com.quadrant.core.data.WeeklyReview.Review?>(null)
    var listOpen by mutableStateOf(false)
    /** Schedule it (7.7.0): open, the list being written (kept if the window is closed), a tick to read it at once, and what came back checked. */
    var scheduleOpen by mutableStateOf(false)
    /** Quado was asked to open its chats: the pane opens the panel once it's up. */
    var quadoChatsOpen by mutableStateOf(false)
    var scheduleDraft by mutableStateOf("")
    var scheduleCheck by mutableStateOf(0)
    var quadoSchedule by mutableStateOf<Pair<String, com.quadrant.core.assist.Quado.Answer>?>(null)
    fun openSchedule(words: String, check: Boolean) {
        if (words.isNotBlank() || check) scheduleDraft = words
        scheduleCheck = if (check) scheduleCheck + 1 else 0
        scheduleOpen = true
    }
    var listenOpen by mutableStateOf(false)
    /** Which kind of listening the window opens on (7.0.0). */
    var listenMode by mutableStateOf(com.quadrant.core.assist.ListenMode.VOICE_NOTE)
    var vaultOpen by mutableStateOf(false)
    // Accounts (7.9): the QR link (true: this computer gives its account, false: it joins one) and restore.
    var linkShown by mutableStateOf<Boolean?>(null)
    var restoreOpen by mutableStateOf(false)
    var studentOpen by mutableStateOf(false)
    var devicesOpen by mutableStateOf(false)
    var transferOpen by mutableStateOf(false)
    /** Bumped to make the account check in now (a key typed, a checkout opened, an account joined). */
    var accountPoke by mutableStateOf(0)
    /** Bumped when the mail account or its last look changes, so Found for you redraws. */
    var mailTick by mutableStateOf(0)
    var accountFast by mutableStateOf(false)
    /** Something for Quado to send as soon as its pane is up. */
    var quadoPending by mutableStateOf<String?>(null)
    /**
     * The tour's practice step (7.0.5): whether it is up, how many asks it has had (they are typed
     * in Quado's own box), words a shape puts in that box, and where the tour's card ends, in
     * window pixels, so the chat can start below it.
     */
    var tourPracticing by mutableStateOf(false)
    var tourTries by mutableStateOf(0)
    var quadoDraft by mutableStateOf<String?>(null)
    var tourCardBottom by mutableStateOf(0f)
    /**
     * The practice asks: how many still wait for an answer, what they made, and whether the tour
     * ended with one still out (tidied when it lands). Nothing from the tutorial stays (7.0.3).
     */
    var tourAwaiting by mutableStateOf(0)
    val tourMade = androidx.compose.runtime.mutableStateListOf<com.quadrant.core.assist.Suggestion>()
    var tourTidyLate = false
    /** Ticks up to start Quado on a new conversation (the tour clears its practice chat). */
    var quadoClear by mutableStateOf(0)
    fun tidyTour() {
        val made = tourMade.toList()
        tourMade.clear()
        if (made.isNotEmpty()) quadoClear++
        run { content.tidyTourPractice(made) }
    }

    /** Quado (or a chip) asking to go somewhere in the app. */
    fun open(place: com.quadrant.core.assist.AppControl.Place, plan: Plan) {
        when (place) {
            com.quadrant.core.assist.AppControl.Place.MATRIX -> pane = Pane.MATRIX
            com.quadrant.core.assist.AppControl.Place.CALENDAR -> pane = Pane.CALENDAR
            com.quadrant.core.assist.AppControl.Place.NOTES -> pane = Pane.NOTES
            com.quadrant.core.assist.AppControl.Place.QUADO -> pane = Pane.QUADO
            com.quadrant.core.assist.AppControl.Place.SETTINGS -> pane = Pane.SETTINGS
            com.quadrant.core.assist.AppControl.Place.COMPLETED -> completedOpen = true
            com.quadrant.core.assist.AppControl.Place.PERFORMANCE -> { settingsPage = "performance"; pane = Pane.SETTINGS }
            com.quadrant.core.assist.AppControl.Place.PDF_TOOLS -> pdfToolsOpen = true
            com.quadrant.core.assist.AppControl.Place.PLAN -> { settingsJump = "plans"; pane = Pane.SETTINGS }
            com.quadrant.core.assist.AppControl.Place.SYNC -> { settingsPage = "sync"; pane = Pane.SETTINGS }
            com.quadrant.core.assist.AppControl.Place.BACKUP -> { settingsPage = "privacy"; pane = Pane.SETTINGS }
            com.quadrant.core.assist.AppControl.Place.GUIDE -> { settingsPage = "help"; pane = Pane.SETTINGS }
            com.quadrant.core.assist.AppControl.Place.TUTORIAL -> run { content.editSettings { it.copy(seenTutorial = false) } }
            com.quadrant.core.assist.AppControl.Place.FOCUS -> focusOpen = true
            com.quadrant.core.assist.AppControl.Place.LIST -> listOpen = true
            com.quadrant.core.assist.AppControl.Place.SCHEDULE -> openSchedule("", false)
            com.quadrant.core.assist.AppControl.Place.CHATS -> { pane = Pane.QUADO; quadoChatsOpen = true }
            com.quadrant.core.assist.AppControl.Place.LISTEN -> listenOpen = true
            com.quadrant.core.assist.AppControl.Place.HABITS -> habitsOpen = true
            com.quadrant.core.assist.AppControl.Place.TEMPLATES -> templatesOpen = true
            com.quadrant.core.assist.AppControl.Place.VAULT -> if (plan.has(com.quadrant.core.data.Feature.VAULT)) vaultOpen = true else say("The vault comes with Ultra")
            com.quadrant.core.assist.AppControl.Place.REVIEW -> run {
                reviewShown = com.quadrant.core.data.WeeklyReview.build(content.tasksNow(), content.eventsNow(), content.habitsNow(), content.stats.first())
            }
            com.quadrant.core.assist.AppControl.Place.TOMORROW -> tomorrowOpen = true
            com.quadrant.core.assist.AppControl.Place.SCAN -> PdfFlow.quickScan(this)
        }
    }

    /**
     * Tasks on their way off the board: a tick keeps a task where it was for a beat (true),
     * then it folds away (false) and lives only in the Completed list. As on the phone.
     */
    val leaving = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    private val leavingJobs = HashMap<String, kotlinx.coroutines.Job>()

    /** Ticks or un-ticks a task, letting a ticked one linger and fold away. */
    fun toggle(task: Task) {
        leavingJobs.remove(task.id)?.cancel()
        if (!task.done) {
            leaving[task.id] = true
            leavingJobs[task.id] = scope.launch {
                kotlinx.coroutines.delay(650)
                leaving[task.id] = false
                kotlinx.coroutines.delay(400)
                leaving.remove(task.id); leavingJobs.remove(task.id)
            }
        } else leaving.remove(task.id)
        run { content.toggleTask(task.id) }
    }
    /** A date the calendar should open on, set when something else links to a day. */
    var calendarDate by mutableStateOf<String?>(null)

    /** Calendar files coming in (7.1.0): opened with Quado, picked in Quado's import, and the question asked. */
    val incomingIcs = androidx.compose.runtime.mutableStateListOf<String>()
    var pickedIcs by mutableStateOf<String?>(null)
    var icsAsk by mutableStateOf<Pair<com.quadrant.core.ics.IcsMerge.Plan, Boolean>?>(null)

    /** Adds, moves or takes off what a calendar file says, with Undo, and opens its day. */
    fun applyIcs(plan: com.quadrant.core.ics.IcsMerge.Plan, jump: Boolean = true) = run {
        val n = if (plan.added.isNotEmpty()) content.addEvents(plan.added) else 0
        val addedNow = plan.added.take(n)
        plan.updated.forEach { (before, after) -> content.perform(com.quadrant.core.assist.Suggestion.UpdateEvent(before, after, "From a calendar file")) }
        plan.removed.forEach { content.trashEvent(it.id) }
        plan.linked.forEach { content.updateEvent(it) }
        sound(Sound.ADD)
        if (jump) { pane = Pane.CALENDAR; calendarDate = plan.firstDate }
        say(com.quadrant.core.ics.IcsMerge.doneLine(plan, n)) {
            run {
                addedNow.forEach { content.deleteEventForever(it.id) }
                plan.updated.forEach { (before, after) -> content.perform(com.quadrant.core.assist.Suggestion.UpdateEvent(after, before, "Undone")) }
                plan.removed.forEach { content.restoreEvent(it.id) }
            }
        }
    }

    val anythingOpen: Boolean
        get() = editingTask != null || editingEvent != null || editingNote != null || viewingTask != null || viewingEvent != null || lockingNote != null || unlockingNote != null ||
            confirm != null || nudge != null || drawingFor != null || seriesDelete != null ||
            completedOpen || focusOpen || importOpen || importFound != null || pdfToolsOpen || viewingPdf != null ||
            signingPdf != null || fillingPdf != null || pdfJob != null || scanning != null || habitsOpen || templatesOpen || reviewShown != null || listOpen || scheduleOpen || listenOpen || vaultOpen || icsAsk != null

    fun say(text: String, undo: (() -> Unit)? = null) {
        toastUndo = undo
        // The same words twice in a row must still show twice.
        toast = if (toast == text) "$text\u200B" else text
    }

    /** One place for the tones, so a pane never reaches for the player itself. */
    fun sound(sound: Sound) = Sfx.play(sound)

    /** A round of sync, started by hand. */
    suspend fun syncNow(settings: Settings) {
        // Through Quado needs Plus, the person's own server Ultra: a key that has run out stops
        // it, whatever the switch says (7.9: com.quadrant.core.sync.Cloud).
        com.quadrant.core.sync.Cloud.serverBlocked(settings)?.let { say(it); return }
        say("Syncing…")
        val outcome = syncLock.withLock {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.quadrant.core.sync.CloudSync.round(content, settings, settings.deviceId.ifBlank { "this-computer" })
            }
        }
        say(outcome.message)
        sound(if (outcome.ok) Sound.DONE else Sound.NOPE)
    }

    /** A timed round: says something only when it brought something in or failed for a new reason. */
    private var lastQuietError: String? = null
    /** Failed checks in a row: the 5 second check backs off to a minute while offline. */
    var syncMisses = 0
    /** One round at a time (2026-11-28 review): two at once could each write back an older copy. */
    private val syncLock = kotlinx.coroutines.sync.Mutex()
    suspend fun syncQuiet(settings: Settings) {
        // The 30 second check: nothing at all when the server's file hasn't moved since the last round.
        val outcome = syncLock.withLock {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.quadrant.core.sync.CloudSync.quiet(content, settings, settings.deviceId.ifBlank { "this-computer" })
            }
        }
        if (outcome == null) { syncMisses = 0; return }
        syncMisses = if (outcome.ok) 0 else (syncMisses + 1).coerceAtMost(4)
        if (outcome.ok) { lastQuietError = null; if (outcome.pulled > 0) say(outcome.message) }
        else if (outcome.message != lastQuietError) { lastQuietError = outcome.message; say(outcome.message) }
    }

    /** Just the reachability part. */
    suspend fun testSync(settings: Settings) {
        say("Trying the server…")
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.quadrant.core.sync.CloudSync.remoteFor(settings).check()
        }
        say(result.fold({ "The server answered. You're set." }, { it.message ?: "No answer from that address." }))
        sound(if (result.isSuccess) Sound.DONE else Sound.NOPE)
    }

    /** Takes the sealed file off Quado's server (7.9). Every device keeps what it has. */
    suspend fun forgetCloud(settings: Settings) {
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.core.sync.CloudSync.forget(settings) }
        say(result.fold({ "Removed from the server. Everything on your devices stays." }, { it.message ?: "The server didn't answer. Try again later." }))
        sound(if (result.isSuccess) Sound.DONE else Sound.NOPE)
    }

    fun closeTop() {
        when {
            icsAsk != null -> icsAsk = null
            confirm != null -> confirm = null
            seriesDelete != null -> seriesDelete = null
            nudge != null -> nudge = null
            viewingTask != null -> viewingTask = null
            viewingEvent != null -> viewingEvent = null
            drawingFor != null -> drawingFor = null
            editingTask != null -> editingTask = null
            editingEvent != null -> editingEvent = null
            unlockingNote != null -> unlockingNote = null
            lockingNote != null -> lockingNote = null
            editingNote != null -> editingNote = null
            pdfPassword != null -> pdfPassword = null
            viewingPdf != null -> viewingPdf = null
            signingPdf != null -> signingPdf = null
            pdfJob != null -> pdfJob = null
            scanning != null -> scanning = null
            fillingPdf != null -> fillingPdf = null
            vaultOpen -> vaultOpen = false
            listenOpen -> listenOpen = false
            listOpen -> listOpen = false
            scheduleOpen -> scheduleOpen = false
            reviewShown != null -> reviewShown = null
            templatesOpen -> templatesOpen = false
            habitsOpen -> habitsOpen = false
            pdfToolsOpen -> pdfToolsOpen = false
            importFound != null -> importFound = null
            importOpen -> importOpen = false
            completedOpen -> completedOpen = false
            focusOpen -> focusOpen = false
        }
    }

    fun ask(spec: ConfirmSpec) { confirm = spec }

    /** The person's usual reminder, for a new task or event (7.6.9, as on the phone). */
    private fun usualReminder(): Int = usualReminderMin
    /** Kept up to date from the settings (App's composition), so opening an editor never waits on the store. */
    var usualReminderMin: Int = com.quadrant.core.data.Reminder.NONE
    fun edit(task: Task) {
        editingTask = if (task.text.isBlank() && task.reminderMin == com.quadrant.core.data.Reminder.NONE) task.copy(reminderMin = usualReminder()) else task
    }
    fun edit(edit: EventEdit) {
        editingEvent = if (edit.isNew && edit.event.reminderMin == com.quadrant.core.data.Reminder.NONE) edit.copy(event = edit.event.copy(reminderMin = usualReminder())) else edit
    }
    /**
     * A click on a task or an event opens it to read first (6.36.0), as a note does; a click on
     * it, or Edit, goes on to the editor. New ones, and a menu's Edit, go straight to [edit].
     */
    fun open(task: Task) { if (task.text.isBlank()) edit(task) else viewingTask = task.id }
    fun open(edit: EventEdit) { if (edit.isNew || edit.event.isGenerated) edit(edit) else viewingEvent = edit.event.id to edit.onDate }
    /** Opens a note; a locked one asks for its passcode (or this computer's password) first. */
    fun edit(note: Note) {
        when {
            // In the Workspace and Windows layouts a note is a page of its own, in the tab in front.
            !note.isLocked && style != com.quadrant.core.data.DesktopStyle.CLASSIC -> openNote(note)
            !note.isLocked -> editingNote = note
            com.quadrant.core.data.NoteLock.Open.isOpen(note.id) -> editingNote = com.quadrant.core.data.NoteLock.Open.shown(note)
            !NoteLocks.opensHere(note) -> say(com.quadrant.core.data.NoteLock.elsewhere(note))
            else -> unlockingNote = note
        }
    }

    /** A note as a page; a new one waits as a draft until it has words. */
    fun openNote(note: Note, newTab: Boolean = false) {
        if (note.title.isBlank() && note.body.isBlank() && note.attachments.isEmpty()) ws.drafts[note.id] = note
        // A page that is only ink opens as an ink page; typed words with ink open as a note with its ink inside.
        ws.open(Page(if (InkStore.isInk(note) && note.body.isBlank()) PageKind.INK else PageKind.NOTE, note.id), newTab)
    }

    fun run(block: suspend () -> Unit) = scope.launch { block() }
}

@Composable
fun QuadrantApp(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit) {
    val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)
    // First run: the questions, then a walk through the sections.
    var touring by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf(false) }
    SideEffect { state.unlockedNow = unlocked }
    DisposableEffect(Unit) { onDispose { state.unlockedNow = false } }
    if (settings.appLock && !unlocked) {
        LockScreen(state) { unlocked = true }
        return
    }
    // New tasks and events start with the usual reminder (7.6.9); kept here so editors never wait on the store.
    androidx.compose.runtime.SideEffect { state.usualReminderMin = settings.defaultReminderMin }

    // Claude's connection runs only while the person has it on (Connections, 7.7.7).
    // The browser extension rides the same link (2026-11-23), each caller only while it is allowed.
    androidx.compose.runtime.LaunchedEffect(settings.claudeLink, settings.browserLink) {
        ClaudeLink.allowed = { who -> (who == "claude" && settings.claudeLink) || (who == "browser" && settings.browserLink) }
        if (settings.claudeLink || settings.browserLink) ClaudeLink.start(state.content) { tool -> state.run { state.say("Added from " + (if (tool == "quick add") "your browser" else "Claude: " + tool.replace('_', ' '))) } } else ClaudeLink.stop()
    }
    androidx.compose.runtime.CompositionLocalProvider(
        // The shared pieces play their sounds through LocalSfx; on the desktop that's Sfx (7.19.0: they were silent here).
        com.quadrant.ui.LocalSfx provides { s: com.quadrant.ui.Sound -> Sfx.play(Sound.valueOf(s.name)) },
        LocalPlan provides plan,
        LocalNudge provides { f -> state.nudge = f },
        LocalTouch provides settings.touchMode,
    ) {
        // Every press, noted before anything handles it, for the cards that grow out of a click.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) e.changes.firstOrNull()?.let { TapOrigin.at = it.position }
                }
            }
        }) {
            Backdrop()
            // One layout since 2026-11-27: Workspace (pages in tabs, a sidebar). Windows and Classic went in the cuts.
            SideEffect { state.style = com.quadrant.core.data.DesktopStyle.WORKSPACE }
            WorkspaceShell(state, settings, model, onStartModel)

            state.carrying?.let { CarriedTask(state, it) }
            state.blocking?.let { t ->
                Text(
                    t.text, color = contrastOn(Accent), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(state.blockAt.x.toInt() + 10, state.blockAt.y.toInt() + 10) }
                        .clip(RoundedCornerShape(8.dp)).background(Accent).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            // Overlays, newest on top. Editors are panels rather than separate windows so the
            // app keeps one place in the taskbar.
            state.editingTask?.let { TaskEditor(state, it) }
            state.editingEvent?.let { EventEditor(state, it, settings) }
            state.editingNote?.let { NoteEditor(state, it, settings) }
            // However the editor went away (closed, deleted, replaced), an open locked note seals again
            // once its last save has had a moment to land.
            androidx.compose.runtime.LaunchedEffect(state.editingNote?.id) {
                val keep = state.editingNote?.id
                kotlinx.coroutines.delay(1200)
                com.quadrant.core.data.NoteLock.Open.ids().filter { it != keep }.forEach { NoteLocks.close(it) }
            }
            state.lockingNote?.let { LockNoteOverlay(state, it, settings) }
            state.unlockingNote?.let { UnlockNoteOverlay(state, it) }
            state.drawingFor?.let { SketchOverlay(state, it) }
            state.seriesDelete?.let { SeriesDelete(state, it) }
            FocusWatch(state, settings)
            if (state.focusOpen) FocusOverlay(state, settings) { state.focusOpen = false }
            if (state.completedOpen) CompletedOverlay(state) { state.completedOpen = false }
            if (state.importOpen) ImportOverlay(state) { state.importOpen = false }
            if (state.pdfToolsOpen) PdfToolsOverlay(state) { state.pdfToolsOpen = false }
            if (state.habitsOpen) HabitsOverlay(state) { state.habitsOpen = false }
            if (state.tomorrowOpen) TomorrowOverlay(state) { state.tomorrowOpen = false }
            if (state.templatesOpen) TemplatesOverlay(state) { state.templatesOpen = false }
            state.reviewShown?.let { ReviewOverlay(state, it) { state.reviewShown = null } }
            IcsImportHost(state, settings)
            // A long list from the builder is checked over in Schedule it first (7.7.0).
            if (state.listOpen) ListBuilderOverlay(state, onSend = { text ->
                if (com.quadrant.core.assist.ScheduleIt.wants(text)) state.openSchedule(text, true)
                else { state.quadoPending = text; state.pane = Pane.QUADO }
            }) { state.listOpen = false }
            if (settings.onboarded && state.scheduleOpen) ScheduleItOverlay(state) { state.scheduleOpen = false }
            // Lecture notes are Plus: on Free the request becomes the plan nudge instead.
            if (state.listenOpen) {
                if (plan.has(Feature.LECTURE)) ListenOverlay(state) { state.listenOpen = false }
                else LaunchedEffect(Unit) { state.listenOpen = false; state.nudge = Feature.LECTURE }
            }
            if (state.vaultOpen) VaultOverlay(state) { state.vaultOpen = false }
            state.pdfJob?.let { job ->
                when (job.tool) {
                    com.quadrant.core.data.PdfTool.ORGANISE, com.quadrant.core.data.PdfTool.REMOVE,
                    com.quadrant.core.data.PdfTool.EXTRACT, com.quadrant.core.data.PdfTool.ROTATE -> PageGridOverlay(state, job) { state.pdfJob = null }
                    com.quadrant.core.data.PdfTool.ADD_TEXT, com.quadrant.core.data.PdfTool.REDACT -> PageMarkOverlay(state, job) { state.pdfJob = null }
                    else -> PdfOptionsOverlay(state, job) { state.pdfJob = null }
                }
            }
            state.scanning?.let { scan -> ScanOverlay(state, scan) { state.scanning = null } }
            state.signingPdf?.let { f -> SignPdfOverlay(state, f) { state.signingPdf = null } }
            state.fillingPdf?.let { f -> FillFormOverlay(state, f) { state.fillingPdf = null } }
            state.viewingPdf?.let { (f, name) -> PdfViewerOverlay(state, f, name) { state.viewingPdf = null } }
            state.pdfPassword?.let { (f, locked) -> PdfPasswordOverlay(state, f, locked) { state.pdfPassword = null } }
            // A clicked reminder: above whatever was already open, so the click always shows something.
            state.viewingTask?.let { TaskViewOverlay(state, it) }
            state.viewingEvent?.let { (id, day) -> EventViewOverlay(state, id, day) }
            // Plan offers rise in the corner, never as a dialog over the work.
            var roomSeen by remember { mutableStateOf(0L) }
            val roomState = if (state.roomRefusedAt > 0L && state.roomRefusedAt != roomSeen && state.nudge == null)
                remember(state.roomRefusedAt) {
                    Quota.of(settings)
                } else null
            RoomUpsell(roomState, onNotNow = { roomSeen = state.roomRefusedAt }) {
                roomSeen = state.roomRefusedAt; state.settingsJump = "plans"; state.pane = Pane.SETTINGS
            }
            FeatureUpsell(state.nudge, onNotNow = { state.nudge = null }) {
                state.nudge = null; state.settingsJump = "plans"; state.pane = Pane.SETTINGS
            }
            // Plus or Ultra just came on (7.3.0): the celebration, once, over everything.
            // Never for a key typed during onboarding (7.8.2): onboarding and then the tour are drawn
            // above this, so the celebration sat hidden, then covered by the tour with its button out
            // of reach, and the app looked frozen. Onboarding says "Plus unlocked." itself, as the phone does.
            var planBefore by remember { mutableStateOf<Plan?>(null) }
            var celebrating by remember { mutableStateOf<Plan?>(null) }
            LaunchedEffect(plan) {
                if (settings.onboarded && com.quadrant.core.data.Unlocked.isStepUp(planBefore, plan)) { state.nudge = null; celebrating = plan }
                planBefore = plan
            }
            UnlockCelebration(celebrating) { celebrating = null }
            // Accounts (7.9): check ins, the QR link and restore.
            AccountDesk.CheckIns(state)
            state.linkShown?.let { g -> LinkOverlay(state, g) { state.linkShown = null } }
            if (state.restoreOpen) RestoreOverlay(state) { state.restoreOpen = false }
            if (state.studentOpen) StudentOverlay(state) { state.studentOpen = false }
            if (state.devicesOpen) LinkedDevicesOverlay(state) { state.devicesOpen = false }
            // Closed either way (Done or the cross), the computer syncs: everything unless it chose otherwise.
            if (state.transferOpen) TransferOverlay(state) { state.transferOpen = false; state.run { AccountDesk.syncOn(state) } }
            // What's new (7.5.7): once after an update, never during onboarding or the tour.
            val behind = settings.onboarded && settings.seenTutorial && com.quadrant.core.data.WhatsNew.shouldShow(settings.seenVersion)
            var whatsNew by remember { mutableStateOf<List<com.quadrant.core.data.WhatsNew.Release>>(emptyList()) }
            LaunchedEffect(behind) {
                if (!behind) return@LaunchedEffect
                kotlinx.coroutines.delay(900)
                whatsNew = com.quadrant.core.data.WhatsNew.since(settings.seenVersion)
            }
            if (whatsNew.isNotEmpty()) WhatsNewOverlay(whatsNew) {
                whatsNew = emptyList()
                state.run { state.content.editSettings { it.copy(seenVersion = com.quadrant.core.data.WhatsNew.current) } }
            }
            state.confirm?.let { spec ->
                Confirm(spec.title, spec.message, spec.confirmLabel, spec.danger, onConfirm = spec.onConfirm) { state.confirm = null }
            }

            // The command palette and quick switcher, over everything but onboarding (7.7.7).
            if (settings.onboarded) PaletteHost(state, settings)
            // The cold start opening (launch set), once per run, never over onboarding.
            com.quadrant.ui.ColdOpen(enabled = settings.onboarded)
            // Onboarding fades out and the tour fades in over the app; no closing animation.
            androidx.compose.animation.AnimatedVisibility(
                visible = !settings.onboarded,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(250)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450)),
            ) { Onboarding(state, settings) { touring = true } }
            if (!settings.onboarded) {
                // Over onboarding, so what its import step found can be reviewed there.
                state.importFound?.let { f -> ImportReviewOverlay(state, f) { state.importFound = null } }
                if (state.scheduleOpen) ScheduleItOverlay(state) { state.scheduleOpen = false }
            } else if (touring || !settings.seenTutorial) {
                Tour(state) {
                    touring = false
                    state.run { state.content.editSettings { it.copy(seenTutorial = true) } }
                }
            }

            if (settings.onboarded) state.importFound?.let { f -> ImportReviewOverlay(state, f) { state.importFound = null } }
            state.toast?.let { text ->
                LaunchedEffect(text) { delay(if (state.toastUndo != null) 4500 else 2600); if (state.toast == text) { state.toast = null; state.toastUndo = null } }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)) {
                    var up by remember(text) { mutableStateOf(false) }
                    LaunchedEffect(text) { up = true }
                    val rise by androidx.compose.animation.core.animateFloatAsState(
                        if (up || !Motion.essential) 0f else 24f,
                        androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                    )
                    val fade by androidx.compose.animation.core.animateFloatAsState(if (up) 1f else 0f, motionTween(200))
                    // Dragged away with the mouse or a touch screen, like the phone's (7.3.0); a click still closes it.
                    var dx by remember(text) { mutableStateOf(0f) }
                    var dy by remember(text) { mutableStateOf(0f) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .graphicsLayer { translationY = rise + dy; translationX = dx; alpha = fade * (1f - (kotlin.math.abs(dx) / 360f + kotlin.math.abs(dy) / 120f).coerceIn(0f, 0.85f)) }
                            .pointerInput(text) {
                                detectDragGestures(
                                    onDragEnd = {
                                        if (kotlin.math.abs(dx) > 90f || dy > 30f) { state.toast = null; state.toastUndo = null } else { dx = 0f; dy = 0f }
                                    },
                                    onDragCancel = { dx = 0f; dy = 0f },
                                ) { change, amount -> change.consume(); dx += amount.x; dy = (dy + amount.y).coerceAtLeast(-12f) }
                            }
                            .clip(RoundedCornerShape(11.dp)).background(Surface4)
                            .border(1.dp, BorderAccent, RoundedCornerShape(11.dp))
                            .clickable { state.toast = null; state.toastUndo = null }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(text.trimEnd('\u200B'), color = contrastOn(Surface4), fontSize = 12.5.sp)
                        state.toastUndo?.let { undo ->
                            Spacer(Modifier.width(14.dp))
                            Text(
                                "UNDO", color = Accent, fontSize = 11.5.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                    .clickable { undo(); state.toast = null; state.toastUndo = null }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}


/**
 * The mark, worn small by each section: the cells that belong to that section lit, the rest
 * resting. It is the same four squares as the logo, which is the point — the app is made of
 * one shape.
 */
@Composable
private fun NavGlyph(pane: Pane, selected: Boolean) {
    // The phone's icons (7.0.0), and Quado's own mark for Quado, as on the phone's bar.
    if (pane == Pane.QUADO) { QuadrantLogo(18.dp); return }
    val icon = when (pane) {
        Pane.MATRIX -> QIcons.Matrix
        Pane.CALENDAR -> QIcons.Calendar
        Pane.NOTES -> QIcons.Notes
        Pane.SEARCH -> QIcons.Search
        Pane.SETTINGS -> QIcons.Settings
        Pane.QUADO -> QIcons.Quado
    }
    // Matrix, Calendar and Notes wear a cell of the mark each (7.5.2), as on the phone's bar.
    val hue = paneHue(pane)
    val tint by androidx.compose.animation.animateColorAsState(hue?.copy(alpha = if (selected) 1f else 0.75f) ?: if (selected) TextPrimary else TextSecondary, motionTween(160))
    androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
}

/** A section's colour on the rail and bar, or null where it has none (Quado, Search, Settings). */
internal fun paneHue(pane: Pane): Color? = when (pane) {
    Pane.MATRIX -> navHue(com.quadrant.core.data.NavTab.MATRIX)
    Pane.CALENDAR -> navHue(com.quadrant.core.data.NavTab.CALENDAR)
    Pane.NOTES -> navHue(com.quadrant.core.data.NavTab.NOTES)
    else -> null
}

/**
 * The header every pane starts with: a numbered marker in the app's mono voice, the name set
 * large and tight underneath it, and the section's own actions on the right. The number is
 * the section's place in the rail, so the two read as one thing.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PaneHeader(title: String, subtitle: String = "", modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    var shown by remember(title) { mutableStateOf(false) }
    LaunchedEffect(title) { shown = true }
    val drop by androidx.compose.animation.core.animateFloatAsState(
        if (shown || !Motion.decorative) 0f else -10f,
        androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
    )
    val fade by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, motionTween(240))
    // The phone's header (7.0.0): a small line above, the name in sentence case, the actions
    // on the right. They wrap under the name when the window is too narrow for both.
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth().padding(bottom = 18.dp).graphicsLayer { translationY = drop; alpha = fade },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.padding(end = 16.dp)) {
            if (subtitle.isNotBlank()) {
                Marker(subtitle, size = 10)
                Spacer(Modifier.height(3.dp))
            }
            Text(
                title.replaceFirstChar { it.uppercase() },
                color = TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Bottom).padding(bottom = 2.dp),
        ) {
            actions()
        }
    }
}

/** The key that opens each section, shown when the pointer rests on it. */
fun shortcutFor(pane: Pane): String = when (pane) {
    Pane.MATRIX -> "Ctrl+1"
    Pane.CALENDAR -> "Ctrl+2"
    Pane.NOTES -> "Ctrl+3"
    Pane.QUADO -> "Ctrl+4"
    Pane.SEARCH -> "Ctrl+F"
    Pane.SETTINGS -> "Ctrl+,"
}

/** The sections in the order chosen for the phone's bottom bar, Search and Settings at the end. */
fun arrangedPanes(navOrder: String): List<Pane> {
    val chosen = com.quadrant.core.data.NavTab.order(navOrder).mapNotNull { tab ->
        when (tab) {
            com.quadrant.core.data.NavTab.MATRIX -> Pane.MATRIX
            com.quadrant.core.data.NavTab.CALENDAR -> Pane.CALENDAR
            com.quadrant.core.data.NavTab.NOTES -> Pane.NOTES
            com.quadrant.core.data.NavTab.QUADO -> Pane.QUADO
        }
    }
    return chosen + Pane.entries.filter { it !in chosen }
}

/**
 * The sections laid along the top or the bottom of the window, for people who keep their
 * docks there. Everything the rail says, in one line: the mark, the sections, the week's
 * load, the time and whether Quado is awake.
 */

/**
 * The task in the hand: a small card that follows the pointer, tilted a touch and lifted, in
 * the colour of the box it would land in.
 */
@Composable
private fun CarriedTask(state: AppState, task: Task) {
    val target = state.hoverZone?.let { com.quadrant.core.data.Quadrant.fromId(it) }
    val tint = (target ?: com.quadrant.core.data.Quadrant.fromId(task.quadrant)).color()
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(
        Modifier
            .offset {
                androidx.compose.ui.unit.IntOffset(
                    (state.carryAt.x - with(density) { 24.dp.toPx() }).toInt(),
                    (state.carryAt.y - with(density) { 20.dp.toPx() }).toInt(),
                )
            }
            .graphicsLayer { rotationZ = -2.5f; shadowElevation = 24f; shape = RoundedCornerShape(12.dp); clip = true }
            .widthIn(max = 280.dp)
            .background(Surface3)
            .border(1.5.dp, tint, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(tint))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(task.text.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.sp, maxLines = 1)
                Text(
                    if (target != null && target.id != task.quadrant) "Drop into ${target.title.lowercase()}" else "Drag onto another box",
                    color = TextMuted, fontSize = 10.5.sp,
                )
            }
        }
    }
}

