package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import com.quadrant.core.data.CaptureList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.quadrant.core.assist.Quado
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Settings
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.time.*

/**
 * A small window off the tray: one line, read by Quado, added wherever it belongs. It is
 * what the phone's quick-add widget is for — getting something out of your head without
 * opening the whole app.
 *
 * Like the phone's quick capture (7.5.0), it keeps a list of what it added ([CaptureList]):
 * drag a row to put the list in your own order, place a task in a box from its chip, click a
 * row to open it in the main window, × to take it off the list.
 */
@Composable
fun QuickAddWindow(state: AppState, settings: Settings, onShow: () -> Unit = {}, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var said by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // What the last line did, so it can be taken back from here too (as the phone's widgets can).
    var lastDone by remember { mutableStateOf<List<com.quadrant.core.assist.Suggestion>>(emptyList()) }
    // A delete never happens from one line typed in passing: it waits here for a click, as on the
    // phone and in Quado's pane (docs/quado-model-training.md, H2).
    var held by remember { mutableStateOf<List<com.quadrant.core.assist.Suggestion>>(emptyList()) }
    var entries by remember { mutableStateOf(DesktopCaptures.load()) }
    fun keep(list: List<CaptureList.Entry>) { entries = list; DesktopCaptures.save(list) }
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    // Behind the password lock, the window only adds: the list waits for the main window to be unlocked.
    val private = settings.appLock && !state.unlockedNow
    val shown = remember(entries, tasks, events, notes, private) { if (private) emptyList() else CaptureList.shown(entries, tasks, events, notes) }

    Window(
        onCloseRequest = onClose,
        title = "Quick add",
        state = rememberWindowState(width = 520.dp, height = 470.dp, position = WindowPosition(Alignment.Center)),
        alwaysOnTop = true,
        resizable = true,
        icon = MarkPainter,
    ) {
        QuadrantTheme(
            mode = ThemeMode.fromKey(settings.themeMode),
            palette = AppPalette.fromKey(settings.palette),
            animations = AnimationLevel.fromKey(settings.animations),
        ) {
            Column(Modifier.fillMaxSize().background(AppBg).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuadrantLogo(18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Add something", color = TextPrimary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
                Field(
                    text, { text = it; if (it.isNotEmpty()) { said = ""; lastDone = emptyList() } },
                    placeholder = "“Dentist Thursday 3pm”, “Note: gift ideas”, “Email Mum”",
                    modifier = Modifier.fillMaxWidth(), fontSize = 14,
                    onEnter = {
                        val request = text.trim()
                        if (request.isNotBlank() && !busy) {
                            busy = true
                            state.run {
                                val answer = Quado.plan(
                                    // The same model the window uses, when one is running.
                                    brain = state.brain.takeIf { it.ready }, text = request,
                                    calendars = state.content.calendarsNow(),
                                    defaultReminder = settings.defaultReminderMin,
                                    tasks = state.content.tasksNow(), events = state.content.eventsNow(), notes = state.content.notesNow(),
                                    profile = Quado.Profile(settings.quadoProfile, Purpose.fromKey(settings.purpose), settings.userName),
                                )
                                val all = answer.items.map { it.suggestion }
                                // Behind the lock it only adds: no deletes waiting, no changes to what's there.
                                val locked = settings.appLock && !state.unlockedNow
                                held = if (locked) emptyList() else all.filter { it.isDelete() }
                                val made = if (locked) all.filter { it.isAddition() } else all - held.toSet()
                                made.forEach { state.content.perform(it) }
                                lastDone = made
                                keep(made.mapNotNull { CaptureList.entryOf(it) }.reversed().fold(entries) { l, e -> CaptureList.add(l, e) })
                                // The same line the phone's widgets show, with the time it happened.
                                val time = kotlinx.datetime.LocalTime.now().format("h:mm a")
                                said = when {
                                    // Nothing of what's stored is read back while locked, not even Quado's reply.
                                    locked -> if (made.isNotEmpty()) "Added \u00b7 $time" else "Nothing was added. Unlock Quado to do more."
                                    held.isNotEmpty() -> "Delete " + held.joinToString(" and ") { "\u201c" + it.title + "\u201d" } + "? It waits for you."
                                    else -> com.quadrant.core.assist.Confirm.of(made)?.let { "$it \u00b7 $time" } ?: answer.reply.orEmpty().ifBlank { "I couldn't read that one." }
                                }
                                text = ""
                                busy = false
                            }
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(said.ifBlank { "Enter adds it. Quado reads the day, the time and the rest." }, color = if (said.isBlank()) TextMuted else Accent, fontSize = 11.5.sp)
                    Spacer(Modifier.weight(1f))
                    if (held.isNotEmpty()) {
                        Chip("Delete") {
                            val go = held; held = emptyList()
                            state.run { go.forEach { state.content.perform(it) } }
                            lastDone = lastDone + go
                            said = com.quadrant.core.assist.Confirm.of(go) ?: "Deleted."
                        }
                        Spacer(Modifier.width(6.dp))
                        Chip("Keep it") { held = emptyList(); said = "Kept. Nothing was deleted." }
                        Spacer(Modifier.width(6.dp))
                    }
                    if (lastDone.isNotEmpty() && held.isEmpty()) {
                        Chip("Undo") {
                            val undo = lastDone; lastDone = emptyList()
                            state.run { undo.forEach { state.content.undo(it) } }
                            said = "Undone: " + (com.quadrant.core.assist.Confirm.of(undo)?.replaceFirstChar { it.lowercase() } ?: "that")
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Chip("Close", onClick = onClose)
                }
                if (shown.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    EmblemHeader(QIcons.ListBullets, "Added", Accent) {
                        Text("Clear", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.clickable { keep(emptyList()) }.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    CapturedRows(
                        state, shown,
                        onMove = { from, to ->
                            val a = entries.indexOfFirst { it.id == shown[from].entry.id }
                            val b = entries.indexOfFirst { it.id == shown[to].entry.id }
                            entries = CaptureList.move(entries, a, b)
                        },
                        onSettled = { keep(entries) },
                        onRemove = { id -> keep(CaptureList.remove(entries, id)) },
                        onOpen = { c ->
                            onShow()
                            c.task?.let { state.pane = Pane.MATRIX; state.open(it) }
                            c.event?.let { state.pane = Pane.CALENDAR; state.open(EventEdit(it)) }
                            c.note?.let { state.pane = Pane.NOTES; state.edit(it) }
                        },
                    )
                    Text("Drag a row to move it. A task's chip places it in a box.", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** The list's order on this computer (a convenience over the store: not synced or backed up). */
object DesktopCaptures {
    private val prefs = java.util.prefs.Preferences.userRoot().node("com/quado/desktop")
    fun load(): List<CaptureList.Entry> = runCatching { CaptureList.decode(prefs.get("capture", null)) }.getOrDefault(emptyList())
    fun save(list: List<CaptureList.Entry>) { runCatching { prefs.put("capture", CaptureList.encode(list)); prefs.flush() } }
}

@Composable
private fun CapturedRows(
    state: AppState,
    shown: List<CaptureList.Shown>,
    onMove: (Int, Int) -> Unit,
    onSettled: () -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (CaptureList.Shown) -> Unit,
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val reorder = rememberReorderState(listState, onMove = onMove, onSettled = onSettled)
    androidx.compose.foundation.lazy.LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        itemsIndexed(shown, key = { _, c -> c.entry.id }) { i, c ->
            val task = c.task; val event = c.event; val note = c.note
            val tint = when {
                task != null -> taskTint(task.color, task.quadrant)
                event != null -> com.quadrant.core.data.TaskColor.fromKey(event.color).takeIf { it != com.quadrant.core.data.TaskColor.NONE }?.color() ?: EventKindTint
                else -> com.quadrant.core.data.TaskColor.fromKey(note?.color).takeIf { it != com.quadrant.core.data.TaskColor.NONE }?.color() ?: NoteKindTint
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().then(if (reorder.isHeld(c.entry.id)) Modifier else Modifier.animateItem()).reorderVisuals(reorder, c.entry.id).reorderable(reorder, c.entry.id)
                    .clip(RoundedCornerShape(12.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable { onOpen(c) }
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { KindMark(c.entry.kind, tint, 12.dp) }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(c.line, color = TextMuted, fontSize = 10.5.sp, maxLines = 1)
                }
                if (task != null && !task.done) {
                    MenuButton(
                        com.quadrant.core.data.boxName(task.quadrant) + " ▾",
                        items = CaptureList.PLACES.map { (id, name) -> name to { state.run { state.content.moveTask(task.id, id) }; Unit } },
                    )
                }
                Text(
                    "×", color = TextMuted, fontSize = 15.sp,
                    modifier = Modifier.clip(CircleShape).pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable { onRemove(c.entry.id) }.padding(horizontal = 9.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private fun com.quadrant.core.assist.Suggestion.isAddition(): Boolean =
    this is com.quadrant.core.assist.Suggestion.NewTask || this is com.quadrant.core.assist.Suggestion.NewEvent ||
        this is com.quadrant.core.assist.Suggestion.NewNote || this is com.quadrant.core.assist.Suggestion.NewHabit

private fun com.quadrant.core.assist.Suggestion.isDelete(): Boolean =
    this is com.quadrant.core.assist.Suggestion.DeleteTask || this is com.quadrant.core.assist.Suggestion.DeleteEvent || this is com.quadrant.core.assist.Suggestion.DeleteNote
