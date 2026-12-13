package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CorePlugin
import com.quadrant.core.data.Note
import com.quadrant.core.data.Settings
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/** Bigger rows and targets for fingers on a touch screen (Settings → Look → Touch mode, 7.7.7). */
val LocalTouch = staticCompositionLocalOf { false }

/** The workspace's own surfaces, read from the theme so every palette and accent works. */
object Ws {
    val sidebar: Color @Composable get() = if (IsDarkTheme) Surface1 else Surface2
    val page: Color @Composable get() = LocalWsPage.current ?: if (IsDarkTheme) AppBg else Color(0xFFFCFCFD).takeIf { !BlackAndWhite.on } ?: Surface1
    val hover: Color @Composable get() = TextPrimary.copy(alpha = 0.055f)
    val picked: Color @Composable get() = TextPrimary.copy(alpha = 0.085f)
    val line: Color @Composable get() = BorderColor.copy(alpha = 0.7f)
    val row: Dp @Composable get() = if (LocalTouch.current) 38.dp else 27.dp
}

/** A row in a sidebar: an icon, words, and something at the end; it answers the pointer. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SideRow(
    label: String,
    icon: ImageVector? = null,
    selected: Boolean = false,
    indent: Int = 0,
    tint: Color? = null,
    dot: Color? = null,
    muted: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onMiddle: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val (source, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().height(Ws.row).clip(RoundedCornerShape(7.dp))
            .background(if (selected) Ws.picked else if (hovered.value) Ws.hover else Color.Transparent)
            .hoverable(source)
            .onPointerEvent(PointerEventType.Press) { e -> if (e.button == PointerButton.Tertiary) onMiddle?.invoke() }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .padding(start = (8 + indent * 14).dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            dot != null -> Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.5.dp)).background(dot)) }
            icon != null -> Icon(icon, null, tint = tint ?: TextSecondary, modifier = Modifier.size(16.dp))
        }
        if (icon != null || dot != null) Spacer(Modifier.width(9.dp))
        Text(
            label, color = if (muted) TextMuted else if (selected) TextPrimary else TextPrimary.copy(alpha = 0.86f),
            fontSize = if (LocalTouch.current) 14.5.sp else 13.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun SideHeading(text: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** A category in the sidebar: its name opens and closes it, and it remembers which way it was left. */
@Composable
fun Category(ws: Workspace, name: String, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    val open = ws.closedSections[name] != true
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp).clip(RoundedCornerShape(6.dp)).clickable { ws.closedSections[name] = open }
            .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = TextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        action?.invoke()
        Icon(if (open) QIcons.ExpandMore else QIcons.ChevronRight, if (open) "Close $name" else "Open $name", tint = TextMuted, modifier = Modifier.size(13.dp))
    }
    if (open) content()
}

@Composable
fun SubHeading(text: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextMuted.copy(alpha = 0.8f), fontSize = 11.sp, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** A small round button with an icon and a tooltip. */
@Composable
fun IconBtn(icon: ImageVector, tip: String, size: Dp = 28.dp, selected: Boolean = false, badge: Int = 0, enabled: Boolean = true, tint: Color? = null, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Tip(tip) {
        Box(
            Modifier.size(if (LocalTouch.current) size + 10.dp else size).clip(RoundedCornerShape(7.dp))
                .background(if (selected) Ws.picked else if (hovered.value && enabled) Ws.hover else Color.Transparent)
                .hoverable(source)
                .clickable(enabled = enabled, interactionSource = source, indication = null, onClick = onClick)
                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, tip, tint = (tint ?: if (selected) TextPrimary else TextSecondary).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(17.dp))
            if (badge > 0) Box(
                Modifier.align(Alignment.TopEnd).padding(1.dp).size(15.dp).clip(CircleShape).background(Color(0xFFE5484D)),
                contentAlignment = Alignment.Center,
            ) { Text(if (badge > 9) "9+" else "$badge", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** What a page is called in its tab and its header. */
fun pageTitle(p: Page, notes: List<Note>, drafts: Map<String, Note>): String = when (p.kind) {
    PageKind.NOTE, PageKind.INK -> (notes.firstOrNull { it.id == p.id } ?: drafts[p.id])?.let { com.quadrant.core.data.NoteLock.shownTitle(it).ifBlank { "Untitled" } } ?: "Untitled"
    else -> p.kind.title
}

fun pageIcon(p: Page): ImageVector = when (p.kind) {
    PageKind.HOME -> QIcons.Home
    PageKind.BOARD -> QIcons.Board
    PageKind.MATRIX -> QIcons.Matrix
    PageKind.CALENDAR -> QIcons.Calendar
    PageKind.NOTES -> QIcons.Library
    PageKind.NOTE -> QIcons.Note
    PageKind.INK -> QIcons.Ink
    PageKind.QUADO -> QIcons.Quado
    PageKind.SEARCH -> QIcons.Search
    PageKind.SETTINGS -> QIcons.Settings
    PageKind.CONNECT -> QIcons.Plug
    PageKind.FOUND -> QIcons.Inbox
}

/**
 * The Workspace layout: a sidebar of pages and spaces on the left, tabs along the top, and the
 * page in front filling the rest. Laid out the way note apps for desk work are (the user's
 * screenshot): Home and the quick icons at the top, what's coming up, the spaces, the notes as a
 * tree, recent chats with Quado, the library and trash at the foot, and New chat at the bottom.
 */
@Composable
fun WorkspaceShell(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit) {
    val ws = state.ws
    Row(Modifier.fillMaxSize().background(Ws.page)) {
        androidx.compose.animation.AnimatedVisibility(
            ws.sidebarOpen,
            enter = androidx.compose.animation.expandHorizontally(), exit = androidx.compose.animation.shrinkHorizontally(),
        ) { WsSidebar(state, settings) }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            WsTabStrip(state, settings)
            Box(Modifier.fillMaxSize()) { PageHost(state, settings, model, onStartModel) }
        }
    }
}

@Composable
private fun WsSidebar(state: AppState, settings: Settings) {
    val ws = state.ws
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    LaunchedEffect(Unit) { com.quadrant.core.assist.QuadoChatStore.attach(java.io.File(FileStore.defaultLocation().parentFile, "quado-chats.json")) }
    val chats by com.quadrant.core.assist.QuadoChatStore.chats.collectAsState()
    val page = ws.page
    val toSort = tasks.count { !it.done && it.quadrant == com.quadrant.core.data.TODO_LIST }
    Column(
        Modifier.width(if (LocalTouch.current) 290.dp else 244.dp).fillMaxHeight().background(Ws.sidebar)
            .border(width = 0.dp, color = Color.Transparent).padding(horizontal = 8.dp),
    ) {
        // Who and where: the mark, the name, and the sidebar's own buttons.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).clickable { ws.open(Page(PageKind.SETTINGS)); state.settingsPage = "account" }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuadoMarkSmall(20.dp)
                Spacer(Modifier.width(8.dp))
                Text(settings.userName.trim().substringBefore(' ').ifBlank { "Quado" }.let { "$it's Quado" }, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconBtn(QIcons.Sidebar, "Hide the sidebar  Ctrl \\") { ws.sidebarOpen = false }
            IconBtn(QIcons.Edit, "New note  Ctrl N") { state.edit(Note(title = "", body = "")) }
        }
        // The quick icons: Home in a pill, then Quado, the calendar, To sort and search.
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val home = page.kind == PageKind.HOME
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(if (home) Ws.picked else Color.Transparent)
                    .clickable { ws.open(Page(PageKind.HOME)) }.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(QIcons.Home, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Home", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            IconBtn(QIcons.Quado, "Quado  Ctrl 4", selected = page.kind == PageKind.QUADO) { ws.open(Page(PageKind.QUADO)) }
            IconBtn(QIcons.Calendar, "Calendar  Ctrl 2", selected = page.kind == PageKind.CALENDAR) { ws.open(Page(PageKind.CALENDAR)) }
            IconBtn(QIcons.Inbox, "To sort: tasks in no box yet", badge = toSort, selected = page.kind == PageKind.BOARD) { ws.open(Page(PageKind.BOARD)) }
            IconBtn(QIcons.Search, "Search  Ctrl O for notes, Ctrl P for anything") { ws.switcher = true }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Coming up: the next few things today and tomorrow.
            val today = LocalDate.now()
            val now = LocalTime.now().toString().take(5)
            // Connected calendars' meetings too (7.19.0): knowing what's next is the point of connecting one.
            val linked by LinkedDesk.events.collectAsState()
            val upcoming = remember(events, linked, today) {
                Dates.occurrencesBetween(events.filter { !it.inTrash } + linked, today, today.plusDays(1))
                    .filter { it.allDay || it.date != today.toString() || it.time >= now }
                    .sortedWith(compareBy({ it.date }, { if (it.allDay) "" else it.time })).take(4)
            }
            if (upcoming.isNotEmpty()) Category(ws, "Coming up") {
                upcoming.forEach { e ->
                    SideRow(e.title.ifBlank { "Event" }, dot = eventTint(e.color), trailing = {
                        Text((if (e.date != today.toString()) "Tmrw " else "") + if (e.allDay) "All day" else Dates.timeShort(e.time), color = TextMuted, fontSize = 11.sp)
                    }) { if (com.quadrant.core.data.LinkedCalendars.isLinked(e)) takeNotes(state, e) else state.open(EventEdit(e, e.date)) }
                }
            }
            // The app's parts by what they are for (7.7.8, the user: "organize the features in their respective categories").
            Category(ws, "Plan") {
                if (CorePlugin.on(settings, CorePlugin.BOARD)) SideRow("Task board", QIcons.Board, selected = page.kind == PageKind.BOARD, onMiddle = { ws.open(Page(PageKind.BOARD), true) }) { ws.open(Page(PageKind.BOARD)) }
                SideRow("Matrix", QIcons.Matrix, selected = page.kind == PageKind.MATRIX, onMiddle = { ws.open(Page(PageKind.MATRIX), true) }) { ws.open(Page(PageKind.MATRIX)) }
                SideRow("Calendar", QIcons.Calendar, selected = page.kind == PageKind.CALENDAR, onMiddle = { ws.open(Page(PageKind.CALENDAR), true) }) { ws.open(Page(PageKind.CALENDAR)) }
                SideRow("Habits and goals", QIcons.Flame) { state.habitsOpen = true }
                SideRow("Focus timer", QIcons.Timer) { state.focusOpen = true }
                SideRow("Plan tomorrow", QIcons.Review) { state.tomorrowOpen = true }
            }
            Category(ws, "Notes", action = { IconBtn(QIcons.Add, "New note  Ctrl N", size = 22.dp) { state.edit(Note(title = "", body = "")) } }) {
                if (CorePlugin.on(settings, CorePlugin.DAILY)) SideRow("Today's note", QIcons.Event) { openDaily(state, LocalDate.now()) }
                SideRow("All notes and files", QIcons.Library, selected = page.kind == PageKind.NOTES) { ws.open(Page(PageKind.NOTES)) }
                if (CorePlugin.on(settings, CorePlugin.INK)) SideRow("New ink page", QIcons.Pen) { newInkPage(state) }
                SideRow("Templates", QIcons.Template) { state.templatesOpen = true }
                val pinned = notes.filter { it.pinned && !it.inTrash && !it.archived }
                if (pinned.isNotEmpty()) {
                    SubHeading("Bookmarks")
                    pinned.take(8).forEach { n -> NoteRow(state, n, page, 0) }
                }
                NotesTree(state, settings, notes, page)
            }
            Category(ws, "Study") {
                SideRow("Lecture or meeting notes", QIcons.Mic) { state.listenOpen = true }
            }
            Category(ws, "Quado", action = { IconBtn(QIcons.NewChat, "New chat  Ctrl J", size = 22.dp) { newChat(state) } }) {
                SideRow("Ask Quado", QIcons.Quado, tint = Accent, selected = page.kind == PageKind.QUADO) { ws.open(Page(PageKind.QUADO)) }
                SideRow("Schedule it", QIcons.ListBullets) { state.openSchedule("", false) }
                // Found for you (2026-11-29): offers from the connected mail, with how many wait.
                val finds by state.content.finds.collectAsState(emptyList())
                val waiting = finds.count { it.status == "new" }
                SideRow("Found for you", QIcons.Inbox, selected = page.kind == PageKind.FOUND, dot = if (waiting > 0) Accent else null,
                    trailing = if (waiting > 0) ({ Text("$waiting", color = Accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }) else null) { ws.open(Page(PageKind.FOUND)) }
                chats.take(4).forEach { c -> SideRow(c.title, QIcons.History, indent = 1) { ws.open(Page(PageKind.QUADO)); state.openChatId = c.id } }
                if (chats.size > 4) SideRow("More chats", QIcons.More, muted = true, indent = 1) { ws.open(Page(PageKind.QUADO)); state.quadoChatsOpen = true }
            }
            Category(ws, "Tools") {
                SideRow("PDF tools", QIcons.Pdf) { state.pdfToolsOpen = true }
                SideRow("Search everything", QIcons.Search, selected = page.kind == PageKind.SEARCH) { ws.open(Page(PageKind.SEARCH)) }
                SideRow("Import or export", QIcons.Download) { state.importOpen = true }
                SideRow("Connections", QIcons.Plug, selected = page.kind == PageKind.CONNECT) { ws.open(Page(PageKind.CONNECT)) }
            }
            Spacer(Modifier.height(10.dp))
        }
        // Sync at a glance (2026-11-29): a dot and a few words, so a sync that stopped can't go unnoticed.
        // Click: sync now, or the Sync page when it's off.
        run {
            val last by state.content.syncState.collectAsState(null)
            val tick = remember { androidx.compose.runtime.mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(5_000); tick.intValue++ } }
            tick.intValue
            val l = last
            val dot = when { !settings.syncEnabled -> TextMuted; l == null -> Accent; l.first -> Color(0xFF4CAF7D); else -> Danger }
            val words = when {
                !settings.syncEnabled -> "Sync is off"
                l == null -> "Syncing soon"
                l.first -> "Synced " + com.quadrant.core.time.Dates.relative(l.third)
                else -> "Sync stopped: " + l.second
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp))
                    .clickable { if (settings.syncEnabled) state.run { state.syncNow(state.content.settingsNow()) } else { ws.open(Page(PageKind.SETTINGS)); state.settingsPage = "sync" } }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
                Text(words, color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The app itself, kept small at the foot: plugins, help, trash, settings.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconBtn(QIcons.Puzzle, "Plugins") { ws.open(Page(PageKind.SETTINGS)); state.settingsPage = "plugins" }
            IconBtn(QIcons.Help, "Help and the guide") { ws.open(Page(PageKind.SETTINGS)); state.settingsPage = "help" }
            IconBtn(QIcons.Trash, "Trash") { ws.open(Page(PageKind.NOTES)); state.notesTrash = true }
            IconBtn(QIcons.Settings, "Settings  Ctrl ,", selected = page.kind == PageKind.SETTINGS) { ws.open(Page(PageKind.SETTINGS)) }
        }

        // New chat, and a new note beside it.
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val (source, hovered) = rememberHover()
            Row(
                Modifier.weight(1f).height(if (LocalTouch.current) 46.dp else 38.dp).clip(RoundedCornerShape(19.dp))
                    .background(if (hovered.value) Surface3 else Ws.page).border(1.dp, Ws.line, RoundedCornerShape(19.dp))
                    .hoverable(source).clickable(interactionSource = source, indication = null) { newChat(state) }
                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuadoMarkSmall(15.dp)
                Spacer(Modifier.width(8.dp))
                Text("New chat", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("Ctrl J", color = TextMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(if (LocalTouch.current) 46.dp else 38.dp).clip(CircleShape).background(Ws.page).border(1.dp, Ws.line, CircleShape)
                    .clickable { state.edit(Note(title = "", body = "")) }.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand),
                contentAlignment = Alignment.Center,
            ) { Icon(QIcons.Edit, "New note", tint = TextSecondary, modifier = Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun NoteRow(state: AppState, n: Note, page: Page, indent: Int) {
    val ink = n.attachments.any { it.name.startsWith(InkStore.PREFIX) }
    SideRow(
        com.quadrant.core.data.NoteLock.shownTitle(n).ifBlank { "Untitled" },
        if (ink) QIcons.Ink else if (n.isLocked) QIcons.Lock else QIcons.Note,
        selected = (page.kind == PageKind.NOTE || page.kind == PageKind.INK) && page.id == n.id, indent = indent,
        onMiddle = { if (!n.isLocked) state.openNote(n, newTab = true) },
    ) { state.edit(n) }
}

/** The notes as a tree: folders that open in place, and notes without a folder underneath. */
@Composable
private fun NotesTree(state: AppState, settings: Settings, notes: List<Note>, page: Page) {
    val live = notes.filter { !it.inTrash && !it.archived }
    val paths = remember(live, settings.folders) { com.quadrant.core.data.Folders.expand(live.mapNotNull { it.folder.ifBlank { null } } + settings.folders) }
    SubHeading("Folders") { IconBtn(QIcons.Folder, "New folder", size = 22.dp) { state.ws.open(Page(PageKind.NOTES)); state.newFolderAsk = true } }
    @Composable
    fun folder(path: String, depth: Int) {
        val open = state.ws.openFolders[path] == true
        val inside = live.filter { it.folder == path }.sortedByDescending { it.updatedAt }
        SideRow(
            com.quadrant.core.data.Folders.name(path), if (open) QIcons.ExpandMore else QIcons.ChevronRight, indent = depth,
            trailing = { Text("${inside.size}", color = TextMuted, fontSize = 11.sp) },
        ) { state.ws.openFolders[path] = !open }
        if (open) {
            com.quadrant.core.data.Folders.children(paths, path).sorted().forEach { folder(it, depth + 1) }
            inside.take(30).forEach { NoteRow(state, it, page, depth + 1) }
        }
    }
    com.quadrant.core.data.Folders.children(paths, "").sorted().forEach { folder(it, 0) }
    live.filter { it.folder.isBlank() }.sortedByDescending { it.updatedAt }.take(12).forEach { NoteRow(state, it, page, 0) }
}

/** The tabs: back and forward, one tab per open page, and a new tab. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun WsTabStrip(state: AppState, settings: Settings) {
    val ws = state.ws
    val notes by state.content.notes.collectAsState(emptyList())
    Row(
        Modifier.fillMaxWidth().height(if (LocalTouch.current) 48.dp else 40.dp).background(Ws.sidebar).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!ws.sidebarOpen) IconBtn(QIcons.Sidebar, "Show the sidebar  Ctrl \\") { ws.sidebarOpen = true }
        IconBtn(QIcons.ChevronLeft, "Back  Alt Left", enabled = ws.tab.canBack) { ws.back() }
        IconBtn(QIcons.ChevronRight, "Forward  Alt Right", enabled = ws.tab.canForward) { ws.forward() }
        Spacer(Modifier.width(6.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
            ws.tabs.forEachIndexed { i, t ->
                val on = i == ws.active
                val (source, hovered) = rememberHover()
                // Right click a tab: show it beside or below the page in front, or close it (7.7.8).
                androidx.compose.foundation.ContextMenuArea(items = {
                    listOf(
                        androidx.compose.foundation.ContextMenuItem("Show beside") { ws.showBeside(i) },
                        androidx.compose.foundation.ContextMenuItem("Show below") { ws.showBeside(i, below = true) },
                        androidx.compose.foundation.ContextMenuItem("Close tab") { ws.close(i) },
                    )
                }) {
                Row(
                    Modifier.padding(top = 6.dp).widthIn(min = 120.dp, max = 220.dp).height(if (LocalTouch.current) 42.dp else 34.dp)
                        .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))
                        .background(if (on) Ws.page else if (hovered.value) Ws.hover else Color.Transparent)
                        .hoverable(source)
                        .onPointerEvent(PointerEventType.Press) { e -> if (e.button == PointerButton.Tertiary) ws.close(i) }
                        .clickable(interactionSource = source, indication = null) { ws.active = i }
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(pageIcon(t.page), null, tint = if (on) TextPrimary else TextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(pageTitle(t.page, notes, ws.drafts), color = if (on) TextPrimary else TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (on || hovered.value) IconBtn(QIcons.Close, "Close tab  Ctrl W", size = 20.dp) { ws.close(i) } else Spacer(Modifier.width(20.dp))
                }
                }
            }
            IconBtn(QIcons.Add, "New tab  Ctrl T") { ws.newTab() }
        }
        SplitMenu(state)
        // What the page in front can do from up here.
        val p = ws.page
        if (p.kind == PageKind.NOTE) {
            val n = notes.firstOrNull { it.id == p.id }
            if (n != null) {
                IconBtn(QIcons.Star, if (n.pinned) "Remove the bookmark" else "Bookmark it", selected = n.pinned, tint = if (n.pinned) Color(0xFFE0B66A) else null) {
                    state.run { state.content.updateNote(n.copy(pinned = !n.pinned)) }
                }
                IconBtn(QIcons.Outline, if (ws.sidePanel) "Hide links and outline" else "Show links and outline", selected = ws.sidePanel) { ws.sidePanel = !ws.sidePanel }
            }
        }
        IconBtn(QIcons.Command, "Command palette  Ctrl P") { ws.palette = true }
    }
}

/** The page in front, drawn by what kind it is. The Classic sections are pages here too. */
@Composable
fun PageHost(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit) {
    if (state.ws.split == Split.ONE || state.ws.paneKeys.size < 2) PageView(state, settings, model, onStartModel, state.ws.page, focused = true)
    else SplitHost(state, settings, model, onStartModel)
}

/** One page, drawn by its kind. Only the pane in front keeps the old section switch in step. */
@Composable
fun PageView(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit, page: Page, focused: Boolean) {
    // Keep the old section switch in step: a page that is a section makes it the current one, and
    // code that sets `state.pane` opens that page (AppState.pane).
    LaunchedEffect(page, focused) { if (focused) page.kind.pane?.let { if (state.pane != it) state.pane = it } }
    androidx.compose.animation.Crossfade(page, animationSpec = androidx.compose.animation.core.tween(motionDuration(140))) { p ->
        Box(Modifier.fillMaxSize().background(Ws.page)) {
            when (p.kind) {
                PageKind.HOME -> HomePage(state, settings)
                PageKind.BOARD -> BoardPage(state, settings)
                PageKind.MATRIX -> PaneFrame { MatrixPane(state, settings) }
                PageKind.CALENDAR -> PaneFrame { CalendarPane(state, settings) }
                PageKind.NOTES -> PaneFrame { NotesPane(state, settings) }
                PageKind.NOTE -> NotePage(state, settings, p.id)
                PageKind.INK -> InkPage(state, settings, p.id)
                PageKind.QUADO -> PaneFrame { QuadoPane(state, settings, model) }
                PageKind.SEARCH -> PaneFrame { SearchPane(state, settings) }
                PageKind.SETTINGS -> PaneFrame { SettingsPane(state, settings, model, onStartModel) }
                PageKind.CONNECT -> ConnectPage(state, settings)
                PageKind.FOUND -> FoundPage(state, settings)
            }
        }
    }
}

/** A Classic section inside a page: the same section, with the page's own colour behind it. */
@Composable
private fun PaneFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) { content() }
}

/** Today's (or [day]'s) daily note, made from the day's template the first time. */
fun openDaily(state: AppState, day: LocalDate) {
    state.run {
        val notes = state.content.notesNow()
        val found = com.quadrant.core.data.NoteLinks.daily(day, notes)
        if (found != null) { state.openNote(found); return@run }
        val n = com.quadrant.core.data.NoteLinks.newDaily(day)
        state.content.addFolder(com.quadrant.core.data.NoteLinks.DAILY_FOLDER)
        if (state.content.addNote(n)) state.openNote(n) else state.roomSpent()
    }
}

fun newChat(state: AppState) {
    state.ws.open(Page(PageKind.QUADO))
    state.newChatTick++
}

/** The four cells of the mark, small: the workspace's logo and the Quado rows' icon. */
@Composable
fun QuadoMarkSmall(size: Dp) {
    val cell = size * 0.44f
    val gap = size * 0.12f
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Box(Modifier.size(cell).clip(RoundedCornerShape(cell * 0.32f)).background(QuadrantColors["do"] ?: Accent))
            Box(Modifier.size(cell).clip(RoundedCornerShape(cell * 0.32f)).background(QuadrantColors["schedule"] ?: Accent))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Box(Modifier.size(cell).clip(RoundedCornerShape(cell * 0.32f)).background(QuadrantColors["delegate"] ?: Accent))
            Box(Modifier.size(cell).clip(RoundedCornerShape(cell * 0.32f)).background(QuadrantColors["eliminate"] ?: Accent))
        }
    }
}
