package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CorePlugin
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLinks
import com.quadrant.core.data.Settings
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.time.*

// The command palette and the page tint, kept from the Windows layout when it went (2026-11-27: one layout, Workspace).

/** The tint a page is drawn on: set by a shell, read by Ws.page. */
val LocalWsPage = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }

private data class Command(val label: String, val hint: String, val icon: ImageVector, val run: () -> Unit)

/**
 * Ctrl P: every action in one box (7.7.7, like a note app's command palette). Ctrl O: open any note
 * by typing a part of its name, or make it. Arrow keys move, Enter runs, Escape closes. Typing
 * something no command matches offers to ask Quado.
 */
@Composable
fun PaletteHost(state: AppState, settings: Settings) {
    val ws = state.ws
    if (!ws.palette && !ws.switcher) return
    val notes by state.content.notes.collectAsState(emptyList())
    val notesMode = ws.switcher
    var query by remember(notesMode) { mutableStateOf("") }
    var pick by remember(query) { mutableStateOf(0) }
    fun close() { ws.palette = false; ws.switcher = false }
    val commands = remember(settings) {
        listOf(
            Command("New note", "Ctrl N", QIcons.Edit) { state.edit(Note(title = "", body = "")) },
            Command("Today's note", "Ctrl D", QIcons.Event) { openDaily(state, kotlinx.datetime.LocalDate.now()) },
            Command("New ink page", "Write with a pen or finger", QIcons.Pen) { newInkPage(state) },
            Command("New task", "", QIcons.Check) { state.edit(com.quadrant.core.data.Task(text = "", quadrant = com.quadrant.core.data.TODO_LIST)) },
            Command("New event", "", QIcons.Calendar) { state.edit(EventEdit(com.quadrant.core.data.Event(title = "", date = kotlinx.datetime.LocalDate.now().toString(), time = "09:00"), isNew = true)) },
            Command("New chat with Quado", "Ctrl J", QIcons.Quado) { newChat(state) },
            Command("Schedule it", "A whole schedule at once", QIcons.ListBullets) { state.openSchedule("", false) },
            Command("Open the task board", "", QIcons.Board) { ws.open(Page(PageKind.BOARD)) },
            Command("Open the matrix", "Ctrl 1", QIcons.Matrix) { ws.open(Page(PageKind.MATRIX)) },
            Command("Open the calendar", "Ctrl 2", QIcons.Calendar) { ws.open(Page(PageKind.CALENDAR)) },
            Command("Open the notes library", "Ctrl 3", QIcons.Library) { ws.open(Page(PageKind.NOTES)) },
            Command("Connections", "Claude and other apps", QIcons.Plug) { ws.open(Page(PageKind.CONNECT)) },
            Command("Settings", "Ctrl ,", QIcons.Settings) { ws.open(Page(PageKind.SETTINGS)) },
            Command("Plugins", "Switch parts of Quado on or off", QIcons.Puzzle) { ws.open(Page(PageKind.SETTINGS)); state.settingsPage = "plugins" },
            Command("Toggle the sidebar", "Ctrl \\", QIcons.Sidebar) { ws.sidebarOpen = !ws.sidebarOpen },
            Command("Toggle links and outline", "", QIcons.Outline) { ws.sidePanel = !ws.sidePanel },
            Command("New tab", "Ctrl T", QIcons.Add) { ws.newTab() },
            Command("Close tab", "Ctrl W", QIcons.Close) { ws.close(ws.active) },
            Command("Split: side by side", "Two tabs at once", QIcons.Pages) { ws.useSplit(Split.SIDE) },
            Command("Split: top and bottom", "", QIcons.Pages) { ws.useSplit(Split.STACK) },
            Command("Split: one and two", "", QIcons.Pages) { ws.useSplit(Split.THREE) },
            Command("Split: quarters", "Four tabs at once", QIcons.Pages) { ws.useSplit(Split.QUAD) },
            Command("One page", "Back to a single page", QIcons.Pages) { ws.useSplit(Split.ONE) },
            Command("Focus timer", "", QIcons.Timer) { state.focusOpen = true },
            Command("Habits", "", QIcons.Flame) { state.habitsOpen = true },
            Command("Goals", "", QIcons.Star) { state.habitsOpen = true },
            Command("Templates", "", QIcons.Template) { state.templatesOpen = true },
            Command("Plan tomorrow", "", QIcons.Review) { state.tomorrowOpen = true },
            Command("Listen to a lecture", "", QIcons.Mic) { state.listenOpen = true },
            Command("PDF tools", "", QIcons.Pdf) { state.pdfToolsOpen = true },
            Command("Touch mode: " + if (settings.touchMode) "off" else "on", "Bigger targets for fingers", QIcons.Tip) { state.run { state.content.editSettings { it.copy(touchMode = !it.touchMode) } } },
            Command("Dark mode", "", QIcons.Eye) { state.run { state.content.editSettings { it.copy(themeMode = ThemeMode.DARK.key) } } },
            Command("Light mode", "", QIcons.Sun) { state.run { state.content.editSettings { it.copy(themeMode = ThemeMode.LIGHT.key) } } },
        )
    }
    val q = query.trim()
    // Tasks, events and files too (7.18.1, parity with the phone's Search: everything but settings).
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val files by state.content.files.collectAsState(emptyList())
    val thingHits = remember(q, tasks, events, files, notesMode) {
        if (notesMode || q.length < 2) emptyList() else buildList {
            tasks.filter { !it.inTrash && (it.text.contains(q, true) || it.description.contains(q, true)) }.sortedBy { it.done }.take(4).forEach { t ->
                add(Command(t.text, listOfNotNull("Task", t.dueDate.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.prettyIso(it) }, "done".takeIf { t.done }).joinToString(" · "), QIcons.Check) { state.viewingTask = t.id })
            }
            events.filter { !it.inTrash && !it.isGenerated && (it.title.contains(q, true) || it.location.contains(q, true) || it.notes.contains(q, true)) }.sortedByDescending { it.date }.take(4).forEach { e ->
                add(Command(e.title, "Event · " + com.quadrant.core.time.Dates.prettyIso(e.date), QIcons.Calendar) { state.viewingEvent = e.id to null })
            }
            files.filter { !it.inTrash && (it.label.contains(q, true) || it.name.contains(q, true)) }.take(4).forEach { f ->
                add(Command(f.label.ifBlank { f.name }, if (f.isPdf) "PDF" else "File", QIcons.Pdf) {
                    if (f.isPdf) state.viewingPdf = Attachments.file("file-" + f.id, f.name) to f.label.ifBlank { f.name } else Attachments.openFile(f)
                })
            }
        }
    }
    val noteHits = remember(q, notes, notesMode) { if (notesMode) NoteLinks.suggest(q, notes, 12) else if (q.isBlank()) emptyList() else NoteLinks.suggest(q, notes, 5) }
    val cmdHits = remember(q, notesMode) {
        if (notesMode) emptyList() else if (q.isBlank()) commands.take(12)
        else commands.filter { c -> c.label.contains(q, true) || NoteLinks.fuzzy(q.lowercase(), c.label.lowercase()) }.take(12)
    }
    val rows: List<Command> = buildList {
        cmdHits.forEach { add(it) }
        noteHits.forEach { n -> add(Command(n.title.ifBlank { "Untitled" }, n.folder.ifBlank { "Note" }, if (n.attachments.any { it.name == InkStore.PICTURE }) QIcons.Ink else QIcons.Note) {
            state.edit(n)
        }) }
        thingHits.forEach { add(it) }
        if (q.isNotBlank() && notesMode && noteHits.none { NoteLinks.key(it.title) == NoteLinks.key(q) }) add(Command("Make the note “$q”", "New note", QIcons.Add) {
            val n = Note(title = q, body = ""); state.run { if (state.content.addNote(n)) state.openNote(n) else state.roomSpent() }
        })
        if (q.isNotBlank() && !notesMode) add(Command("Ask Quado: $q", "Quado reads it like a message", QIcons.Quado) { ws.open(Page(PageKind.QUADO)); state.quadoPending = q })
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(notesMode) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { close() }, contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(top = 90.dp).widthIn(max = 620.dp).fillMaxWidth(0.9f).shadow(24.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Surface1)
                .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).clickable(enabled = false) { },
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (notesMode) QIcons.Search else QIcons.Command, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(if (notesMode) "Find or make a note" else "Search everything, run a command, or ask Quado", color = TextMuted, fontSize = 16.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp, fontFamily = LocalAppFont.current), cursorBrush = SolidColor(Accent),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> { if (rows.isNotEmpty()) pick = (pick + 1) % rows.size; true }
                                Key.DirectionUp -> { if (rows.isNotEmpty()) pick = (pick - 1 + rows.size) % rows.size; true }
                                Key.Enter -> { rows.getOrNull(pick)?.let { close(); it.run() }; true }
                                Key.Escape -> { close(); true }
                                else -> false
                            }
                        },
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(6.dp)) {
                if (rows.isEmpty()) Text("Nothing matches.", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                rows.forEachIndexed { i, c ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (i == pick) Ws.picked else Color.Transparent)
                            .clickable { close(); c.run() }.padding(horizontal = 12.dp, vertical = if (LocalTouch.current) 13.dp else 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(c.icon, null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(c.label, color = TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (c.hint.isNotBlank()) Text(c.hint, color = TextMuted, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}
