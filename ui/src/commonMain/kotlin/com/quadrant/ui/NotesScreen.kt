package com.quadrant.ui

import com.quadrant.ui.AlertDialog

import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import com.quadrant.core.time.Dates
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import com.quadrant.core.data.Note
import com.quadrant.core.data.preview
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.TaskColor
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** What a multi-select toolbar button (or a menu item) does to a set of notes. */
sealed interface BulkAction {
    data class Pin(val pinned: Boolean) : BulkAction
    data class Colour(val color: TaskColor) : BulkAction
    data class Archive(val archived: Boolean) : BulkAction
    data class Folder(val name: String) : BulkAction
    data object Trash : BulkAction
    data object Restore : BulkAction
    data object DeleteForever : BulkAction
}

class NotesActions(
    val onImport: () -> Unit,
    val onExport: () -> Unit,
    /** Persist a hand-arranged order, top first. */
    val onReorder: (List<String>) -> Unit,
    /** New note, in the folder currently being looked at ("" for none). */
    val onAdd: (folder: String) -> Unit,
    val onOpen: (Note) -> Unit,
    /** Single-note delete: to the trash, with Undo on the banner. */
    val onDelete: (Note) -> Unit,
    val onPin: (Note, Boolean) -> Unit,
    val onColor: (Note, TaskColor) -> Unit,
    val onViewChange: (NotesView) -> Unit,
    val onBulk: (BulkAction, Set<String>) -> Unit,
    val onEmptyTrash: () -> Unit,
    val onRenameFolder: (from: String, to: String) -> Unit,
    val onTrashDays: (Int) -> Unit,
    /** Trashed tasks and events live in the same trash as notes. */
    val onRestoreTasks: (Set<String>) -> Unit,
    val onDeleteTasksForever: (Set<String>) -> Unit,
    val onRestoreEvents: (Set<String>) -> Unit,
    val onDeleteEventsForever: (Set<String>) -> Unit,
    val onSaveFilter: (com.quadrant.core.data.SavedFilter) -> Unit,
    val onDeleteFilter: (String) -> Unit,
    /** Makes a folder that exists before anything is in it. */
    val onNewFolder: (String) -> Unit = {},
    val onDeleteFolder: (String) -> Unit = {},
    /** A folder dropped into another, or "" for the top (7.4.0). */
    val onMoveFolder: (folder: String, into: String) -> Unit = { _, _ -> },
    /** Brings in a file that lives in the folder itself, not inside a note. */
    val onAddFile: (folder: String) -> Unit = {},
    /** PDF tools: view, make from pictures, turn into a note. */
    val onPdfTools: () -> Unit = {},
    /** Quick scan (7.5.0): the camera at once, the PDF into Files (and the open folder). */
    val onQuickScan: (folder: String) -> Unit = {},
    /** Quick capture's sheet, with the list of what it has saved (7.5.0). */
    val onQuickCapture: () -> Unit = {},
    val onOpenFile: (com.quadrant.core.data.StoredFile) -> Unit = {},
    /** Search's task and event results open their usual sheets. */
    val onOpenTask: (com.quadrant.core.data.Task) -> Unit = {},
    val onOpenEvent: (com.quadrant.core.data.Event) -> Unit = {},
    val onRenameFile: (com.quadrant.core.data.StoredFile, String) -> Unit = { _, _ -> },
    /** Hands a file to another app, under the name it has here (7.7.6). */
    val onShareFile: (com.quadrant.core.data.StoredFile) -> Unit = {},
    val onMoveFile: (com.quadrant.core.data.StoredFile, String) -> Unit = { _, _ -> },
    val onTrashFile: (com.quadrant.core.data.StoredFile) -> Unit = {},
    val onRestoreFile: (com.quadrant.core.data.StoredFile) -> Unit = {},
    val onDeleteFileForever: (com.quadrant.core.data.StoredFile) -> Unit = {},
    /** A PDF's password put on or taken off (7.6.7); the flag says whether it has one now. */
    val onFilePassword: (com.quadrant.core.data.StoredFile, Boolean) -> Unit = { _, _ -> },
    /** Notes and task sets used again and again. */
    val onTemplates: () -> Unit = {},
    /** Record a voice note, written down as you speak. */
    val onVoiceNote: () -> Unit = {},
    /** A recording from elsewhere, heard and written up as a voice note (7.0.7). */
    val onImportRecording: () -> Unit = {},
    /** Every voice note's recording, out in one zip. */
    val onExportRecordings: () -> Unit = {},
    /** The locked folder (Ultra). */
    val onVault: () -> Unit = {},
)

/** Which slice of the notes is on screen. Stored as a key so it survives rotation. */
private sealed interface Scope {
    data object All : Scope
    data class Folder(val name: String) : Scope
    /** The shelf: every folder, with what is in it. */
    data object Folders : Scope
    data object Archived : Scope
    data object Trash : Scope

    val key: String get() = when (this) { All -> ""; is Folder -> "f:$name"; Folders -> "folders"; Archived -> "archived"; Trash -> "trash" }

    companion object {
        fun fromKey(k: String): Scope = when {
            k == "archived" -> Archived
            k == "trash" -> Trash
            k == "folders" -> Folders
            k.startsWith("f:") -> Folder(k.removePrefix("f:"))
            else -> All
        }
    }
}

/** Selection mode: which ids are ticked, and how a card toggles itself. */
private class Selection(val ids: Set<String>, val toggle: (String) -> Unit)

private data class NoteGroup(val title: String, val notes: List<Note>)

@Composable
fun NotesScreen(
    notes: List<Note>,
    view: NotesView,
    trashKeepDays: Int,
    trashedTasks: List<com.quadrant.core.data.Task>,
    trashedEvents: List<com.quadrant.core.data.Event>,
    actions: NotesActions,
    savedFilters: List<com.quadrant.core.data.SavedFilter> = emptyList(),
    /** Files kept in a folder rather than inside a note. */
    files: List<com.quadrant.core.data.StoredFile> = emptyList(),
    /** Folders the person made, whether or not anything is in one yet. */
    madeFolders: List<String> = emptyList(),
    /** Live tasks and events, for Search (it reaches everything but settings, 7.18.1). */
    tasks: List<com.quadrant.core.data.Task> = emptyList(),
    events: List<com.quadrant.core.data.Event> = emptyList(),
) {
    var viewMenu by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf(false) }
    var research by rememberSaveable { mutableStateOf(false) }
    var scopeKey by rememberSaveable { mutableStateOf("") }
    val scope = Scope.fromKey(scopeKey)
    var collapsed by rememberSaveable { mutableStateOf(setOf<String>()) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(setOf<String>()) }
    var folderDialogFor by remember { mutableStateOf<Set<String>?>(null) }   // ids to move; empty set = new folder from the chip
    var renameFolder by remember { mutableStateOf<String?>(null) }
    var renameFile by remember { mutableStateOf<com.quadrant.core.data.StoredFile?>(null) }
    var moveFileTo by remember { mutableStateOf<com.quadrant.core.data.StoredFile?>(null) }
    var trashDaysDialog by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    // Which shelf of this place is showing: everything, or only voice notes, PDFs and so on (7.0.0).
    var shelfKey by rememberSaveable { mutableStateOf("") }
    val shelf = com.quadrant.core.data.Shelf.fromKey(shelfKey)
    // Reset only when the scope really changes: the first run after an activity recreate (font size,
    // language) wiped the saved shelf and selection (2026-12-06 audit).
    var seenScope by rememberSaveable { mutableStateOf(scopeKey) }
    LaunchedEffect(scopeKey) { if (seenScope != scopeKey) shelfKey = "" }

    // A folder exists because it was made, or because something is filed under it. Either
    // way it belongs in the list — a new folder must not vanish the moment you leave it.
    // Every folder as a path ("Work/Projects"), the ones only implied by a path counted too (7.4.0).
    val folders = remember(notes, files, madeFolders) {
        com.quadrant.core.data.Folders.expand(madeFolders + notes.filter { !it.inTrash }.map { it.folder } + files.filter { !it.inTrash }.map { it.folder })
            .sortedBy { it.lowercase() }
    }
    // The folders shown here: the top ones, or the ones inside the folder that's open.
    val hereFolders = remember(folders, scopeKey) { com.quadrant.core.data.Folders.children(folders, (scope as? Scope.Folder)?.name.orEmpty()) }
    val liveFiles = remember(files) { files.filter { !it.inTrash } }
    var deleteFolder by remember { mutableStateOf<String?>(null) }
    val folderLabel: (String) -> String = { f ->
        val n = notes.count { !it.inTrash && !it.archived && it.folder == f }
        val k = liveFiles.count { it.folder == f }
        val sub = com.quadrant.core.data.Folders.children(folders, f).size
        listOfNotNull(
            sub.takeIf { it > 0 }?.let { "$it folder${if (it == 1) "" else "s"}" },
            n.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
            k.takeIf { it > 0 }?.let { "$it file${if (it == 1) "" else "s"}" },
        ).joinToString(" · ").ifBlank { "Empty" }
    }
    // Something carried onto a folder (7.4.0): a note or a file is filed there, a folder moves inside.
    val dropInto: (Dragged, String) -> Unit = { d, f ->
        when (d.kind) {
            "note" -> actions.onBulk(BulkAction.Folder(f), setOf(d.id))
            "file" -> liveFiles.firstOrNull { it.id == d.id }?.let { actions.onMoveFile(it, f) }
            "folder" -> { actions.onMoveFolder(d.id, f); if ((scope as? Scope.Folder)?.name == d.id) scopeKey = com.quadrant.core.data.Folders.moveInto(d.id, f)?.let { "f:$it" } ?: scopeKey }
        }
    }
    val acceptsInto: (Dragged, String) -> Boolean = { d, f -> if (d.kind == "folder") com.quadrant.core.data.Folders.moveInto(d.id, f) != null else true }
    val dd = remember { DragDrop() }
    var notesOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val trashedFiles = remember(files) { files.filter { it.inTrash } }
    val archivedCount = remember(notes) { notes.count { !it.inTrash && it.archived } }
    val trashCount = remember(notes, trashedTasks, trashedEvents, trashedFiles) {
        notes.count { it.inTrash } + trashedTasks.size + trashedEvents.size + trashedFiles.size
    }

    // The notes this scope shows, pinned first, then the user's own arrangement, then newest.
    val stored = remember(notes, scopeKey, shelfKey) {
        notes.filter { n ->
            when (scope) {
                Scope.All -> !n.inTrash && !n.archived
                Scope.Folders -> false
                is Scope.Folder -> !n.inTrash && !n.archived && n.folder == scope.name
                Scope.Archived -> !n.inTrash && n.archived
                Scope.Trash -> n.inTrash
            } && when {
                shelf == com.quadrant.core.data.Shelf.ALL || scope == Scope.Trash || scope == Scope.Archived -> true
                shelf.forFiles -> false
                else -> com.quadrant.core.data.Shelf.of(n) == shelf
            }
        }.sortedWith(compareByDescending<Note> { it.pinned }.thenBy { it.sortIndex }.thenByDescending { if (scope == Scope.Trash) it.trashedAt else it.updatedAt })
    }
    // A local copy so a drag reads as instant; it is written back when the finger lifts.
    var order by remember(stored) { mutableStateOf(stored) }

    val groups = remember(order, scope) {
        when (scope) {
            Scope.Archived -> listOf(NoteGroup("Archived", order))
            Scope.Trash -> listOf(NoteGroup("Trash", order))
            // Voice notes on a shelf of their own, after anything pinned (7.0.0).
            else -> listOfNotNull(
                order.filter { it.pinned }.takeIf { it.isNotEmpty() }?.let { NoteGroup("Pinned", it) },
                order.filter { !it.pinned && com.quadrant.core.data.Shelf.of(it) == com.quadrant.core.data.Shelf.VOICE }.takeIf { it.isNotEmpty() }?.let { NoteGroup("Voice notes", it) },
                order.filter { !it.pinned && com.quadrant.core.data.Shelf.of(it) != com.quadrant.core.data.Shelf.VOICE }.takeIf { it.isNotEmpty() }?.let { NoteGroup("Notes", it) },
            )
        }
    }
    val visible = groups.filter { it.title !in collapsed }.flatMap { it.notes }

    // Leave selection mode when the scope changes or everything selected has gone.
    LaunchedEffect(scopeKey) { if (seenScope != scopeKey) { selecting = false; selectedIds = emptySet(); seenScope = scopeKey } }
    LaunchedEffect(notes) { selectedIds = selectedIds.filter { id -> notes.any { it.id == id } }.toSet() }
    BackHandler(enabled = selecting && LocalPageShown.current) { selecting = false; selectedIds = emptySet() }

    val selection = if (selecting) Selection(selectedIds) { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id } else null
    fun bulk(action: BulkAction) { actions.onBulk(action, selectedIds); selecting = false; selectedIds = emptySet() }
    fun startSelecting(first: String) { selecting = true; selectedIds = setOf(first) }

    androidx.compose.runtime.CompositionLocalProvider(LocalDragDrop provides dd) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { notesOrigin = it.positionInRoot() }) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (selecting) {
            SelectionBar(
                count = selectedIds.size,
                scope = scope,
                allSelected = selectedIds.size == visible.size && visible.isNotEmpty(),
                onClose = { selecting = false; selectedIds = emptySet() },
                onSelectAll = { selectedIds = if (selectedIds.size == visible.size) emptySet() else visible.map { it.id }.toSet() },
                onPin = { bulk(BulkAction.Pin(!order.filter { it.id in selectedIds }.all { it.pinned })) },
                onArchive = { bulk(BulkAction.Archive(scope != Scope.Archived)) },
                onColour = { c -> bulk(BulkAction.Colour(c)) },
                onFolder = { folderDialogFor = selectedIds },
                onDelete = { bulk(if (scope == Scope.Trash) BulkAction.DeleteForever else BulkAction.Trash) },
                onRestore = { bulk(BulkAction.Restore) },
            )
        } else {
            val title = if (research) "Search" else when (scope) { Scope.All -> "Notes"; is Scope.Folder -> com.quadrant.core.data.Folders.name(scope.name); Scope.Folders -> "Folders"; Scope.Archived -> "Archived"; Scope.Trash -> "Trash" }
            val eyebrow = when {
                research -> "Tasks, events, notes, files"
                scope == Scope.Folders -> "${hereFolders.size} ${if (hereFolders.size == 1) "folder" else "folders"}"
                // Inside a folder in a folder: where it sits, so it never feels lost.
                scope is Scope.Folder && com.quadrant.core.data.Folders.parent(scope.name).isNotEmpty() -> "In " + com.quadrant.core.data.Folders.parent(scope.name).replace("/", " › ")
                else -> "${order.size} ${if (order.size == 1) "note" else "notes"} · ${view.label}"
            }
            PageHeader(title = title, eyebrow = eyebrow, collapseTitle = viewMenu) {
                // The Search bar below is the way into search; here only the way back out.
                if (research) IconChip(QIcons.Note, "Back to notes", filled = true, onClick = { research = false; viewMenu = false })
                if (!research) ViewSelector(
                    expanded = viewMenu,
                    onExpandedChange = { viewMenu = it },
                    icon = QIcons.Agenda,
                    options = NotesView.entries.map { it.label },
                    selected = view.ordinal,
                    onSelect = { actions.onViewChange(NotesView.entries[it]) },
                )
                if (!viewMenu && !research) {
                    // Everything else Notes can do, in one place instead of a row of buttons.
                    var more by remember { mutableStateOf(false) }
                    Box {
                        IconChip(QIcons.More, "More", onClick = { more = true })
                        QMenu(expanded = more, onDismissRequest = { more = false }) {
                            @Composable
                            fun item(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, run: () -> Unit) = QMenuItem(label, onClick = { more = false; run() }, icon = icon)
                            // Voice note, Add a file, PDF tools and Vault are the tiles on the page itself.
                            if (scope != Scope.Trash) item(QIcons.Template, "Templates") { actions.onTemplates() }
                            if (scope != Scope.Trash) item(QIcons.Folders, "New folder") { folderDialogFor = emptySet() }
                            if (order.isNotEmpty()) item(QIcons.Checklist, "Select notes") { selecting = true; selectedIds = emptySet() }
                            item(QIcons.SwapVert, "Import or export") { transfer = true }
                        }
                    }
                    if (scope != Scope.Trash) IconChip(QIcons.Add, "New note", filled = true, modifier = Modifier.tutorialAnchor("notes.new"), onClick = { actions.onAdd((scope as? Scope.Folder)?.name.orEmpty()) })
                }
            }
        }

        if (research) {
            ResearchView(
                notes = notes, onOpen = actions.onOpen, saved = savedFilters, onSaveFilter = actions.onSaveFilter, onDeleteFilter = actions.onDeleteFilter,
                tasks = tasks, events = events, files = files,
                onOpenTask = actions.onOpenTask, onOpenEvent = actions.onOpenEvent, onOpenFile = actions.onOpenFile,
            )
            return@Column
        }

        // Files that live in a folder rather than inside a note. A folder is a place for
        // documents as much as for writing, and a PDF should not have to be stapled to a
        // note before it is allowed in.
        val hereFiles = remember(liveFiles, trashedFiles, scopeKey, shelfKey) {
            when (scope) {
                // A file in a folder is shown in that folder; All shows only the loose ones,
                // unless a kind of file was picked: then every one of that kind, wherever it is.
                Scope.All -> liveFiles.filter { if (shelf.forFiles) com.quadrant.core.data.Shelf.of(it) == shelf else it.folder.isBlank() }
                is Scope.Folder -> liveFiles.filter { it.folder == scope.name && (!shelf.forFiles || com.quadrant.core.data.Shelf.of(it) == shelf) }
                Scope.Trash -> trashedFiles
                else -> emptyList()
            }.filter { shelf == com.quadrant.core.data.Shelf.ALL || shelf.forFiles }.sortedByDescending { it.updatedAt }
        }
        // One page (7.3.1, the user: "the scrolling only scrolls under the notes section … the whole
        // screen should be scrolled"): everything above the notes slides up and away as they scroll,
        // and comes back once they're scrolled back to the top.
        CollapsingTop(
            modifier = Modifier.weight(1f),
            top = {
                Column {
                // Search is the thing that makes a pile of notes usable, so it gets a bar of its own
                // at the top of the page rather than hiding behind an icon.
                if (scope != Scope.Trash && !selecting) {
                    val gate = rememberGate()
                    ResearchBar(
                        notes = notes.count { !it.inTrash },
                        saved = savedFilters.size,
                        onClick = { if (gate(com.quadrant.core.data.Feature.RESEARCH)) { research = true; viewMenu = false } },
                    )
                }

                // Where you are: everything, the folders, or the trash. One bar edge to edge with three
                // equal parts (7.1.0, the user: the chips were small and annoying to hit); the highlight
                // slides to the one that's open. Archived lives in the folders menu.
                NotesScopeBar(
                    scope = scope,
                    trashCount = trashCount,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    onAll = { scopeKey = "" },
                    onTrash = { scopeKey = "trash" },
                    // Straight to the folders (7.4.0, the user: no drop down; New folder stays on that page).
                    onFolders = { scopeKey = "folders" },
                    )
                    // Inside a folder, while something is carried: a place to drop it to take it out a level.
                    if (scope is Scope.Folder && dd.item != null) {
                        val up = com.quadrant.core.data.Folders.parent(scope.name)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                                .dropTarget("out:${scope.name}", { d -> d.id != scope.name }, { d -> dropInto(d, up) })
                                .clip(RoundedCornerShape(16.dp)).background(Accent.copy(alpha = if (isDropHover("out:${scope.name}")) 0.18f else 0.08f))
                                .border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Icon(QIcons.ArrowUp, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (up.isEmpty()) "Drop here to take it out of ${com.quadrant.core.data.Folders.name(scope.name)}" else "Drop here to move it up to ${com.quadrant.core.data.Folders.name(up)}", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                // Everything below the bar eases to its new height and fades in when the scope or
                // the kind changes, so All, Folders and Trash never cut over (7.5.2).
                Column(Modifier.fillMaxWidth().animateContentSize(motionTween(260)).enterOn(listOf(scopeKey, shelf))) {
                // What's here, by kind, with how many of each: tap one to see only that (7.0.0).
                val shelfNotes = remember(notes, scopeKey) { notes.filter { !it.inTrash && !it.archived && (scope !is Scope.Folder || it.folder == scope.name) } }
                val shelfFiles = remember(liveFiles, scopeKey) { liveFiles.filter { scope !is Scope.Folder || it.folder == scope.name } }
                val shelves = remember(shelfNotes, shelfFiles) { com.quadrant.core.data.Shelf.counts(shelfNotes, shelfFiles) }
                // A kind that has emptied lets go, so the page never sticks on a filter it can't show.
                LaunchedEffect(shelves, shelfKey) { if (shelf != com.quadrant.core.data.Shelf.ALL && shelves.none { it.first == shelf }) shelfKey = "" }
                if ((scope == Scope.All || scope is Scope.Folder) && !selecting && (shelves.size >= 2 || shelf != com.quadrant.core.data.Shelf.ALL)) {
                    SegmentedBar(
                        listOf(Seg("Everything")) + shelves.map { (sh, n) -> Seg("${sh.label} · $n") },
                        if (shelf == com.quadrant.core.data.Shelf.ALL) 0 else shelves.indexOfFirst { it.first == shelf }.let { if (it < 0) -1 else it + 1 },
                        { i -> shelfKey = if (i == 0) "" else shelves[i - 1].first.key },
                        Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        scroll = shelves.size + 1 > 4,
                    )
                }

                // The four things people come to Notes for besides writing, where they can be seen.
                if ((scope == Scope.All || scope is Scope.Folder) && !selecting && shelf == com.quadrant.core.data.Shelf.ALL) {
                    val folderName = (scope as? Scope.Folder)?.name.orEmpty()
                    NoteTools(
                        folder = folderName,
                        onVoiceNote = actions.onVoiceNote,
                        onAddFile = { actions.onAddFile(folderName) },
                        onPdfTools = actions.onPdfTools,
                        onVault = actions.onVault,
                        onQuickScan = { actions.onQuickScan(folderName) },
                        onQuickCapture = actions.onQuickCapture,
                        compact = notes.isNotEmpty(),
                    )
                }

                if (scope == Scope.Trash) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "Removed for good after $trashKeepDays days.",
                            color = TextMuted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                        )
                        Text("Change", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { trashDaysDialog = true }.padding(6.dp))
                        if (trashCount > 0) Text("Empty trash", color = Danger, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmEmpty = true }.padding(6.dp))
                    }
                }

                // Where the folders are: a row of them at the top of everything, each with what's inside.
                if ((scope == Scope.All || scope is Scope.Folder) && shelf == com.quadrant.core.data.Shelf.ALL && hereFolders.isNotEmpty() && !selecting) {
                    FolderShelf(hereFolders, folderLabel, onOpen = { f -> scopeKey = "f:$f" }, onSeeAll = { scopeKey = "folders" }, acceptsInto = acceptsInto, onDropInto = dropInto)
                }
                if ((scope == Scope.All || scope is Scope.Folder) && hereFiles.isNotEmpty()) {
                    // One row per kind: PDFs, pictures, then anything else.
                    val byKind = hereFiles.groupBy { com.quadrant.core.data.Shelf.of(it) }
                    listOf(com.quadrant.core.data.Shelf.PDFS, com.quadrant.core.data.Shelf.PICTURES, com.quadrant.core.data.Shelf.FILES).forEach { k ->
                        val these = byKind[k].orEmpty()
                        if (these.isNotEmpty()) FileStrip(
                            title = k.label,
                            files = these,
                            showFolder = scope == Scope.All && shelf.forFiles,
                            grid = shelf.forFiles,
                            onAdd = { actions.onAddFile((scope as? Scope.Folder)?.name.orEmpty()) },
                            onPdfTools = actions.onPdfTools,
                            onOpen = actions.onOpenFile,
                            onRename = { f -> renameFile = f },
                            onMove = { f -> moveFileTo = f },
                            onTrash = actions.onTrashFile,
                            onPassword = actions.onFilePassword,
                            onShare = actions.onShareFile,
                        )
                    }
                }


                }
                }
            },
        ) {
        // A new scope, view or shelf fades in rather than cutting over (7.5.2).
        Box(Modifier.fillMaxSize().enterOn(listOf(scopeKey, view, shelf))) {
            if (scope == Scope.Folders) {
                FolderBrowser(
                    folders = hereFolders,
                    countOf = folderLabel,
                    archivedCount = archivedCount,
                    onArchived = { scopeKey = "archived" },
                    acceptsInto = acceptsInto,
                    onDropInto = dropInto,
                    unfiled = notes.count { !it.inTrash && !it.archived && it.folder.isBlank() },
                    onOpen = { f -> scopeKey = if (f.isBlank()) "" else "f:$f" },
                    onRename = { f -> renameFolder = f },
                    onDelete = { f -> deleteFolder = f },
                    onNew = { folderDialogFor = emptySet() },
                )
            }

            if (scope != Scope.Folders) {
                if (scope == Scope.Trash && (order.isNotEmpty() || trashedTasks.isNotEmpty() || trashedEvents.isNotEmpty() || trashedFiles.isNotEmpty())) {
                    val host = NoteHost(actions, scope, selection, onSelect = ::startSelecting, onFolder = { })
                    TrashView(order, trashedTasks, trashedEvents, trashedFiles, host, collapsed, { g -> collapsed = if (g in collapsed) collapsed - g else collapsed + g })
                } else if (order.isEmpty() && !(scope == Scope.Trash && trashedFiles.isNotEmpty()) && !((scope == Scope.All || scope is Scope.Folder) && hereFiles.isNotEmpty())) {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val (h, sub) = when (scope) {
                            Scope.Trash -> "Trash is empty" to "Deleted notes, events and tasks wait here for $trashKeepDays days."
                            Scope.Archived -> "Nothing archived" to "Archive a note to tuck it away without deleting it."
                            is Scope.Folder -> "Nothing in ${com.quadrant.core.data.Folders.name(scope.name)}" to "Tap + to write a note here."
                            Scope.Folders -> "No folders yet" to "Make one and drag notes into it."
                            Scope.All -> if (shelf != com.quadrant.core.data.Shelf.ALL) "No ${shelf.label.lowercase()} yet" to "Pick Everything to see the rest." else "No notes yet" to "Your first note is one tap away. Or import a Markdown file from the menu."
                        }
                        // Nothing in Notes at all: one big way to start, which goes once there is a note
                        // and leaves only the + at the top right (7.0.0, the user).
                        val first = scope == Scope.All && shelf == com.quadrant.core.data.Shelf.ALL && notes.none { !it.inTrash } && liveFiles.isEmpty()
                        if (first) {
                            Box(
                                Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(Accent)
                                    .clickable { actions.onAdd("") },
                                contentAlignment = Alignment.Center,
                            ) { Icon(QIcons.Add, contentDescription = "Write your first note", tint = OnAccent, modifier = Modifier.size(38.dp)) }
                            Spacer(Modifier.height(16.dp))
                            Text("Write your first note", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text(h, color = TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(sub, color = TextMuted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
                    }
                } else {
                    val moveNote: (String, String) -> Unit = { fromId, toId ->
                        val from = order.indexOfFirst { it.id == fromId }; val to = order.indexOfFirst { it.id == toId }
                        if (from >= 0 && to >= 0 && order[from].pinned == order[to].pinned) {
                            order = order.toMutableList().apply { add(to, removeAt(from)) }
                        }
                    }
                    val settle: () -> Unit = { actions.onReorder(order.map { it.id }) }
                    val toggleGroup: (String) -> Unit = { g -> collapsed = if (g in collapsed) collapsed - g else collapsed + g }
                    val host = NoteHost(actions, scope, selection, onSelect = ::startSelecting, onFolder = { id -> folderDialogFor = setOf(id) })

                    when (view) {
                        NotesView.COMPACT -> NoteList(groups, collapsed, toggleGroup, host, dense = true, onMove = moveNote, onSettled = settle)
                        NotesView.DETAILED -> DetailedList(groups, collapsed, toggleGroup, host, onMove = moveNote, onSettled = settle)
                        NotesView.STACKED -> StackedList(order, host)
                        NotesView.BOXES -> BoxesGrid(groups, collapsed, toggleGroup, host)
                    }
                }
            }
        }
        }
    }
    DragGhost(dd, notesOrigin)
    }
    }

    if (transfer) {
        TransferDialog(
            noun = "notes",
            importBlurb = "Read notes in from a Markdown file",
            exportBlurb = "Save every note out to a Markdown file",
            choices = emptyList(),
            onDismiss = { transfer = false },
            onImport = actions.onImport,
            onExport = { actions.onExport() },
            extras = listOf(
                TransferExtra(QIcons.Mic, "Import a recording", "Quado listens to it on this phone and writes it up as a voice note", actions.onImportRecording),
                TransferExtra(QIcons.Wave, "Export recordings", "Save every voice note's recording into one zip file", actions.onExportRecordings),
            ),
        )
    }
    folderDialogFor?.let { ids ->
        FolderDialog(
            folders = folders,
            title = if (ids.isEmpty()) "New folder" else "Move to folder",
            onDismiss = { folderDialogFor = null },
            onPick = { picked ->
                // A new name made inside an open folder is made inside it; a pick from the list is a whole path.
                val name = if (picked in folders || picked.isBlank()) picked
                    else listOf((scope as? Scope.Folder)?.name.orEmpty(), com.quadrant.core.data.Folders.clean(picked)).filter { it.isNotBlank() }.joinToString("/")
                // A folder made here exists straight away, empty, and stays in the list.
                actions.onNewFolder(name)
                if (ids.isEmpty()) { scopeKey = "f:$name" }
                else { actions.onBulk(BulkAction.Folder(name), ids); selecting = false; selectedIds = emptySet() }
                folderDialogFor = null
            },
        )
    }
    deleteFolder?.let { f ->
        val inside = folderLabel(f)
        AlertDialog(
            onDismissRequest = { deleteFolder = null },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Delete “$f”?", style = MaterialTheme.typography.titleLarge) },
            text = { Text(if (inside == "Empty") "The folder is empty." else "What's inside ($inside) stays in Notes, just outside any folder.", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { actions.onDeleteFolder(f); if ((scope as? Scope.Folder)?.name == f) scopeKey = ""; deleteFolder = null }) { Text("Delete folder", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { deleteFolder = null }) { Text("Keep", color = TextSecondary) } },
        )
    }
    renameFolder?.let { from ->
        RenameFolderDialog(name = com.quadrant.core.data.Folders.name(from), onDismiss = { renameFolder = null }) { newName ->
            // The new name stays where the folder is (7.4.0): only its own part changes.
            val to = if (newName.isBlank()) "" else listOf(com.quadrant.core.data.Folders.parent(from), com.quadrant.core.data.Folders.clean(newName)).filter { it.isNotBlank() }.joinToString("/")
            if (to.isBlank()) actions.onDeleteFolder(from) else actions.onRenameFolder(from, to)
            if (scope == Scope.Folder(from)) scopeKey = if (to.isBlank()) "" else "f:$to"
            renameFolder = null
        }
    }
    renameFile?.let { f ->
        RenameFolderDialog(name = f.label, title = "Name this file", onDismiss = { renameFile = null }) { to ->
            if (to.isNotBlank()) actions.onRenameFile(f, to)
            renameFile = null
        }
    }
    moveFileTo?.let { f ->
        FolderDialog(
            folders = folders,
            title = "Move to folder",
            onDismiss = { moveFileTo = null },
            onPick = { name ->
                actions.onNewFolder(name)
                actions.onMoveFile(f, name)
                moveFileTo = null
            },
        )
    }
    if (trashDaysDialog) {
        // The same choices Settings offers, so the two never disagree.
        AlertDialog(
            onDismissRequest = { trashDaysDialog = false },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Keep in the trash for", style = MaterialTheme.typography.titleLarge) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30, 90).forEach { d ->
                        Text(
                            "$d days", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = if (d == trashKeepDays) OnAccent else TextPrimary,
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (d == trashKeepDays) Accent else Surface2)
                                .clickable { actions.onTrashDays(d); trashDaysDialog = false }.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { trashDaysDialog = false }) { Text("Done", color = TextSecondary) } },
        )
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Empty the trash?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("$trashCount ${if (trashCount == 1) "thing" else "things"} in the trash will be removed for good. This can't be undone.", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { actions.onEmptyTrash(); confirmEmpty = false }) { Text("Empty", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel", color = TextSecondary) } },
        )
    }
}

/** Everything a card needs to know about its context: actions, where it is, and selection. */
private class NoteHost(
    val actions: NotesActions,
    val scope: Scope,
    val selection: Selection?,
    val onSelect: (String) -> Unit,
    val onFolder: (String) -> Unit,
) {
    fun open(note: Note) { if (selection != null) selection.toggle(note.id) else actions.onOpen(note) }
}

/** Replaces the header while notes are being selected. */
@Composable
private fun SelectionBar(
    count: Int,
    scope: Scope,
    allSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onColour: (TaskColor) -> Unit,
    onFolder: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
) {
    var colours by remember { mutableStateOf(false) }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        ) {
            IconChip(QIcons.Close, "Stop selecting", onClick = onClose)
            Spacer(Modifier.width(12.dp))
            Text("$count", style = MaterialTheme.typography.headlineSmall, color = TextPrimary, modifier = Modifier.weight(1f))
            IconChip(if (allSelected) QIcons.Deselect else QIcons.SelectAll, if (allSelected) "Select none" else "Select all", onClick = onSelectAll)
            Spacer(Modifier.width(6.dp))
            if (scope == Scope.Trash) {
                IconChip(QIcons.Restore, "Restore", onClick = onRestore)
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Trash, "Delete for good", onClick = onDelete)
            } else {
                IconChip(QIcons.Pin, "Pin or unpin", onClick = onPin)
                Spacer(Modifier.width(6.dp))
                IconChip(if (scope == Scope.Archived) QIcons.Unarchive else QIcons.Archive, if (scope == Scope.Archived) "Unarchive" else "Archive", onClick = onArchive)
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Palette, "Colour", filled = colours, onClick = { colours = !colours })
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Folder, "Move to folder", onClick = onFolder)
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Trash, "Delete", onClick = onDelete)
            }
        }
        AnimatedVisibility(visible = colours) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                TaskColor.entries.forEach { c ->
                    Box(
                        modifier = Modifier.size(26.dp).clip(CircleShape)
                            .background(if (c == TaskColor.NONE) Surface3 else c.color())
                            .border(1.dp, BorderAccent, CircleShape)
                            .clickable { onColour(c); colours = false },
                    )
                }
            }
        }
    }
}

/** "Pinned  ⌃" style header that folds its group away. */
@Composable
private fun GroupHeader(title: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(if (collapsed) 180f else 0f, label = "groupChevron")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onToggle).padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Text(title, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text("$count", color = TextMuted, fontSize = 12.sp)
        Spacer(Modifier.width(6.dp))
        Icon(QIcons.ExpandLess, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation })
    }
}

/** The tick a card shows while selecting. */
@Composable
private fun SelectMark(on: Boolean) {
    Box(
        modifier = Modifier.size(22.dp).clip(CircleShape)
            .background(eased(if (on) Accent else Color.Transparent))
            .border(1.5.dp, eased(if (on) Accent else BorderAccent), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(QIcons.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(14.dp))
    }
}

private sealed interface FlatRow {
    data class Header(val group: NoteGroup) : FlatRow
    data class Item(val note: Note) : FlatRow
}

private fun flatten(groups: List<NoteGroup>, collapsed: Set<String>): List<FlatRow> =
    groups.flatMap { g -> listOf(FlatRow.Header(g)) + if (g.title in collapsed) emptyList() else g.notes.map { FlatRow.Item(it) } }

// ---- Layouts ----

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteList(
    groups: List<NoteGroup>,
    collapsed: Set<String>,
    onToggleGroup: (String) -> Unit,
    host: NoteHost,
    dense: Boolean,
    onMove: (String, String) -> Unit,
    onSettled: () -> Unit,
) {
    val rows = remember(groups, collapsed) { flatten(groups, collapsed) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val reorder = rememberReorderState(
        listState,
        onMove = { from, to ->
            val a = rows.getOrNull(from) as? FlatRow.Item; val b = rows.getOrNull(to) as? FlatRow.Item
            if (a != null && b != null) onMove(a.note.id, b.note.id)
        },
        onSettled = onSettled,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
    ) {
        itemsIndexed(rows, key = { _, r -> if (r is FlatRow.Item) r.note.id else "h-" + (r as FlatRow.Header).group.title }) { index, row ->
            when (row) {
                is FlatRow.Header -> Glide { GroupHeader(row.group.title, row.group.notes.size, row.group.title in collapsed) { onToggleGroup(row.group.title) } }
                is FlatRow.Item -> {
                    val note = row.note
                    NoteMenuHost(
                        note, host,
                        modifier = Modifier
                            .then(if (reorder.isHeld(note.id)) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                            .reorderVisuals(reorder, note.id)
                            .tourArrival(note.id),
                    ) { openMenu ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .reorderable(reorder, note.id, enabled = host.selection == null && host.scope != Scope.Trash, onLongPressOnly = openMenu, carry = Dragged("note", note.id, com.quadrant.core.data.NoteLock.shownTitle(note)))
                                .then(if (host.selection != null || host.scope == Scope.Trash) Modifier.combinedClickable(onClick = { host.open(note) }, onLongClick = openMenu) else Modifier.clickable { host.open(note) })
                                .padding(horizontal = 6.dp, vertical = if (dense) 9.dp else 12.dp),
                        ) {
                            host.selection?.let { SelectMark(note.id in it.ids); Spacer(Modifier.width(10.dp)) }
                            ColorDot(note)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }, color = TextPrimary, fontSize = if (dense) 14.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!dense) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(preview(note), color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            NoteBadges(note, host.scope)
                            Text(shortDate(if (host.scope == Scope.Trash) note.trashedAt else note.updatedAt), color = TextMuted, fontSize = 11.5.sp)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailedList(
    groups: List<NoteGroup>,
    collapsed: Set<String>,
    onToggleGroup: (String) -> Unit,
    host: NoteHost,
    onMove: (String, String) -> Unit,
    onSettled: () -> Unit,
) {
    val rows = remember(groups, collapsed) { flatten(groups, collapsed) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val reorder = rememberReorderState(
        listState,
        onMove = { from, to ->
            val a = rows.getOrNull(from) as? FlatRow.Item; val b = rows.getOrNull(to) as? FlatRow.Item
            if (a != null && b != null) onMove(a.note.id, b.note.id)
        },
        onSettled = onSettled,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(rows, key = { _, r -> if (r is FlatRow.Item) r.note.id else "h-" + (r as FlatRow.Header).group.title }) { index, row ->
            when (row) {
                is FlatRow.Header -> Glide { GroupHeader(row.group.title, row.group.notes.size, row.group.title in collapsed) { onToggleGroup(row.group.title) } }
                is FlatRow.Item -> {
                    val note = row.note
                    NoteMenuHost(
                        note, host,
                        modifier = Modifier
                            .then(if (reorder.isHeld(note.id)) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                            .reorderVisuals(reorder, note.id)
                            .tourArrival(note.id),
                    ) { openMenu ->
                        val shape = RoundedCornerShape(18.dp)
                        val tint = noteTint(note)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(Surface1)
                                .background(Brush.verticalGradient(listOf((tint ?: Color.White).copy(alpha = if (tint == null) 0.025f else 0.10f), Color.Transparent)))
                                .border(1.dp, tint?.copy(alpha = 0.35f) ?: BorderColor, shape)
                                .reorderable(reorder, note.id, enabled = host.selection == null && host.scope != Scope.Trash, onLongPressOnly = openMenu, carry = Dragged("note", note.id, com.quadrant.core.data.NoteLock.shownTitle(note)))
                                .then(if (host.selection != null || host.scope == Scope.Trash) Modifier.combinedClickable(onClick = { host.open(note) }, onLongClick = openMenu) else Modifier.clickable { host.open(note) })
                                .padding(16.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                host.selection?.let { SelectMark(note.id in it.ids); Spacer(Modifier.width(10.dp)) }
                                Text(com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                NoteBadges(note, host.scope)
                            }
                            if (note.body.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(cardBody(note), color = TextPrimary.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 10, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(Dates.relative(note.updatedAt), color = TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/** Notes grouped by when they were edited, each group drawn as one flush stack of rows. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StackedList(notes: List<Note>, host: NoteHost) {
    val groups = remember(notes) { groupNotes(notes) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        groups.forEach { (label, group) ->
            item(key = "h-$label") { Glide {
                SectionLabel(label)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface1)
                        .border(1.dp, BorderColor, RoundedCornerShape(16.dp)),
                ) {
                    group.forEachIndexed { i, note ->
                        NoteMenuHost(note, host, modifier = Modifier.tourArrival(note.id, cornerDp = 0f)) { openMenu ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // Held and moved, carried onto a folder (7.4.0); held and let go, its menu.
                                    .then(
                                        if (host.selection == null && host.scope != Scope.Trash) Modifier.dragSource(Dragged("note", note.id, com.quadrant.core.data.NoteLock.shownTitle(note)), onHoldOnly = openMenu).clickable { host.open(note) }
                                        else Modifier.combinedClickable(onClick = { host.open(note) }, onLongClick = openMenu),
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                host.selection?.let { SelectMark(note.id in it.ids); Spacer(Modifier.width(10.dp)) }
                                ColorDot(note)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(2.dp))
                                    Row {
                                        Text(shortDate(note.updatedAt), color = TextMuted, fontSize = 12.sp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(preview(note), color = TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                NoteBadges(note, host.scope)
                            }
                        }
                        if (i < group.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(BorderColor))
                    }
                }
            } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxesGrid(
    groups: List<NoteGroup>,
    collapsed: Set<String>,
    onToggleGroup: (String) -> Unit,
    host: NoteHost,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        groups.forEach { group ->
            item(key = "h-${group.title}", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                GroupHeader(group.title, group.notes.size, group.title in collapsed) { onToggleGroup(group.title) }
            }
            if (group.title !in collapsed) items(group.notes, key = { it.id }) { note ->
                NoteMenuHost(note, host, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).tourArrival(note.id, cornerDp = 16f)) { openMenu ->
                    val shape = RoundedCornerShape(16.dp)
                    val tint = noteTint(note)
                    val picked = host.selection?.let { note.id in it.ids } == true
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .drawnOutline(picked, shape)
                            .clip(shape)
                            .background(tint?.copy(alpha = if (IsDarkTheme) 0.16f else 0.22f) ?: Surface1)
                            .border(1.dp, tint?.copy(alpha = 0.4f) ?: BorderColor, shape)
                            // Held and moved, it's carried onto a folder (7.4.0); held and let go, its menu.
                            .then(
                                if (host.selection == null && host.scope != Scope.Trash) Modifier.dragSource(Dragged("note", note.id, com.quadrant.core.data.NoteLock.shownTitle(note)), onHoldOnly = openMenu).clickable { host.open(note) }
                                else Modifier.combinedClickable(onClick = { host.open(note) }, onLongClick = openMenu),
                            )
                            .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                            if (host.selection != null) SelectMark(picked) else NoteBadges(note, host.scope)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(cardBody(note), color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(shortDate(if (host.scope == Scope.Trash) note.trashedAt else note.updatedAt), color = TextMuted, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}

/** The trash, in three folds: notes (with their menu), then events, then tasks. */
@Composable
private fun TrashView(
    notes: List<Note>,
    tasks: List<com.quadrant.core.data.Task>,
    events: List<com.quadrant.core.data.Event>,
    files: List<com.quadrant.core.data.StoredFile>,
    host: NoteHost,
    collapsed: Set<String>,
    onToggle: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
    ) {
        if (notes.isNotEmpty()) {
            item(key = "h-notes") { Glide { GroupHeader("Notes", notes.size, "Notes" in collapsed) { onToggle("Notes") } } }
            if ("Notes" !in collapsed) items(notes, key = { it.id }) { note -> Glide {
                NoteMenuHost(note, host) { openMenu ->
                    TrashRow(
                        title = com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" },
                        sub = preview(note),
                        `when` = note.trashedAt,
                        onRestore = { host.actions.onBulk(BulkAction.Restore, setOf(note.id)) },
                        onForever = { host.actions.onBulk(BulkAction.DeleteForever, setOf(note.id)) },
                        onLongClick = openMenu,
                        picked = host.selection?.let { note.id in it.ids },
                        onTap = { host.open(note) },
                    )
                }
            } }
        }
        if (events.isNotEmpty()) {
            item(key = "h-events") { Glide { GroupHeader("Events", events.size, "Events" in collapsed) { onToggle("Events") } } }
            if ("Events" !in collapsed) items(events, key = { "e-" + it.id }) { e -> Glide {
                TrashRow(
                    title = e.title,
                    sub = Dates.prettyIsoLong(e.date) + if (e.allDay) " · all day" else " · ${Dates.time12(e.time)}",
                    `when` = e.trashedAt,
                    onRestore = { host.actions.onRestoreEvents(setOf(e.id)) },
                    onForever = { host.actions.onDeleteEventsForever(setOf(e.id)) },
                )
            } }
        }
        if (tasks.isNotEmpty()) {
            item(key = "h-tasks") { Glide { GroupHeader("Tasks", tasks.size, "Tasks" in collapsed) { onToggle("Tasks") } } }
            if ("Tasks" !in collapsed) items(tasks, key = { "t-" + it.id }) { t -> Glide {
                TrashRow(
                    title = t.text,
                    sub = com.quadrant.core.data.boxName(t.quadrant) + if (t.dueDate.isNotBlank()) " · " + Dates.prettyIsoLong(t.dueDate) else "",
                    `when` = t.trashedAt,
                    onRestore = { host.actions.onRestoreTasks(setOf(t.id)) },
                    onForever = { host.actions.onDeleteTasksForever(setOf(t.id)) },
                )
            } }
        }
        if (files.isNotEmpty()) {
            item(key = "h-files") { Glide { GroupHeader("Files", files.size, "Files" in collapsed) { onToggle("Files") } } }
            if ("Files" !in collapsed) items(files, key = { "f-" + it.id }) { f -> Glide {
                TrashRow(
                    title = f.label,
                    sub = (if (f.folder.isNotBlank()) f.folder + " · " else "") + sizeLabel(f.bytes),
                    `when` = f.trashedAt,
                    onRestore = { host.actions.onRestoreFile(f) },
                    onForever = { host.actions.onDeleteFileForever(f) },
                )
            } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrashRow(
    title: String,
    sub: String,
    `when`: Long,
    onRestore: () -> Unit,
    onForever: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    picked: Boolean? = null,
    onTap: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onTap != null || onLongClick != null) Modifier.combinedClickable(onClick = { onTap?.invoke() }, onLongClick = onLongClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 10.dp),
    ) {
        if (picked != null) { SelectMark(picked); Spacer(Modifier.width(10.dp)) }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Deleted " + Dates.relative(`when`), color = TextMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        IconChip(QIcons.Restore, "Restore", onClick = onRestore)
        Spacer(Modifier.width(6.dp))
        IconChip(QIcons.Trash, "Delete for good", onClick = onForever)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
}

// ---- Shared bits ----

/** Pin, checklist and folder markers on a card. */
@Composable
private fun NoteBadges(note: Note, scope: Scope) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (note.isLocked) Icon(QIcons.Lock, contentDescription = "Locked", tint = Accent, modifier = Modifier.size(13.dp))
        if (note.attachments.isNotEmpty()) Icon(QIcons.Attach, contentDescription = "${note.attachments.size} attached", tint = TextMuted, modifier = Modifier.size(13.dp))
        if (note.hasChecklist) Icon(QIcons.Checklist, contentDescription = "Checklist", tint = TextMuted, modifier = Modifier.size(13.dp))
        if (note.folder.isNotBlank() && scope !is Scope.Folder) Icon(QIcons.Folder, contentDescription = note.folder, tint = TextMuted, modifier = Modifier.size(13.dp))
        if (note.pinned) Icon(QIcons.Pin, contentDescription = "Pinned", tint = TextMuted, modifier = Modifier.size(13.dp))
        if (note.isLocked || note.pinned || note.hasChecklist || (note.folder.isNotBlank() && scope !is Scope.Folder)) Spacer(Modifier.width(2.dp))
    }
}

/** Long-press menu (select, pin, archive, folder, colour, delete; restore in the trash) wrapped around any note layout. */
@Composable
private fun NoteMenuHost(
    note: Note,
    host: NoteHost,
    modifier: Modifier = Modifier,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val actions = host.actions
    Box(modifier = modifier) {
        content { open = true }
        QMenu(expanded = open, onDismissRequest = { open = false }) {
            if (host.scope == Scope.Trash) {
                QMenuItem("Restore", onClick = { actions.onBulk(BulkAction.Restore, setOf(note.id)); open = false }, icon = QIcons.Restore)
                QMenuItem("Delete for good", onClick = { actions.onBulk(BulkAction.DeleteForever, setOf(note.id)); open = false }, icon = QIcons.Trash, danger = true)
                return@QMenu
            }
            // Quado first, in its own colours. A locked note's words are sealed, from Quado too.
            val ask = LocalAskQuado.current
            if (ask != null && !note.isLocked) AskQuadoMenuItem { open = false; ask(com.quadrant.core.assist.NoteHandoff.token(note)) }
            QMenuItem("Select", onClick = { host.onSelect(note.id); open = false }, icon = QIcons.Checklist)
            QMenuItem(if (note.pinned) "Unpin" else "Pin", onClick = { actions.onPin(note, !note.pinned); open = false }, icon = QIcons.Pin)
            QMenuItem(if (note.archived) "Unarchive" else "Archive", onClick = { actions.onBulk(BulkAction.Archive(!note.archived), setOf(note.id)); open = false }, icon = if (note.archived) QIcons.Unarchive else QIcons.Archive)
            QMenuItem(if (note.folder.isBlank()) "Move to folder" else "Folder: ${com.quadrant.core.data.Folders.name(note.folder)}", onClick = { host.onFolder(note.id); open = false }, icon = QIcons.Folder)
            Row(
                modifier = Modifier.widthIn(max = 260.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskColor.entries.forEach { c ->
                    val swatch = if (c == TaskColor.NONE) Surface4 else c.color()
                    Box(
                        modifier = Modifier
                            .chosenMark(note.color == c.key, if (c == TaskColor.NONE) TextPrimary else c.color())
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(if (note.color == c.key) 2.dp else 1.dp, if (note.color == c.key) TextPrimary else BorderAccent, CircleShape)
                            .clickable { actions.onColor(note, c); open = false },
                    )
                }
            }
            QMenuItem("Delete", onClick = { actions.onDelete(note); open = false }, icon = QIcons.Trash, danger = true)
        }
    }
}

/** Pick an existing folder, type a new one, or clear it. */
@Composable
private fun FolderDialog(folders: List<String>, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                QField(name, { name = it.take(30) }, "New folder name", fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth(), onSubmit = { if (name.isNotBlank()) onPick(name.trim()) }, autoFocus = title == "New folder")
                if (folders.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SectionLabel("Or pick one")
                    Spacer(Modifier.height(6.dp))
                    folders.forEach { f ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(f) }.padding(vertical = 9.dp, horizontal = 4.dp),
                        ) {
                            Icon(QIcons.Folder, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(f.replace("/", " › "), color = TextPrimary, fontSize = 14.5.sp)
                        }
                    }
                }
                if (title != "New folder") {
                    Spacer(Modifier.height(4.dp))
                    PickerFooterRow("No folder") { onPick("") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onPick(name.trim()) }) {
                Text(if (title == "New folder") "Create" else "Move", color = if (name.isNotBlank()) Accent else TextMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

@Composable
private fun RenameFolderDialog(
    name: String,
    title: String = "Rename folder",
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var value by remember { mutableStateOf(name) }
    val isFolder = title == "Rename folder"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                QField(value, { value = it.take(60) }, if (isFolder) "Folder name" else "Name", fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth())
                if (isFolder) {
                    Spacer(Modifier.height(8.dp))
                    Text("Clearing the name removes the folder; what was in it stays.", color = TextMuted, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onRename(value.trim()) }) { Text("Save", color = Accent, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

@Composable
private fun ColorDot(note: Note) {
    val tint = noteTint(note)
    if (tint != null) {
        Box(Modifier.size(8.dp).background(tint, CircleShape))
        Spacer(Modifier.width(10.dp))
    }
}

private fun noteTint(note: Note): Color? = TaskColor.fromKey(note.color).takeIf { it != TaskColor.NONE }?.color()

/** Body text for a card: checklist markers drawn as boxes rather than brackets. */
private fun cardBody(note: Note): String = if (note.isLocked) LOCKED_LINE else
    com.quadrant.core.data.NoteLock.shownBody(note).preview().replace(Regex("""(?m)^\[ \] """), "\u2610 ").replace(Regex("""(?m)^\[(x|X)\] """), "\u2611 ")

/** What a locked note's card says in place of its words. */
private const val LOCKED_LINE = "Locked. Open it to read."

private fun preview(note: Note): String = if (note.isLocked) LOCKED_LINE else
    com.quadrant.core.data.NoteLock.shownBody(note).preview().lineSequence().map { it.trim().removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ") }.firstOrNull { it.isNotBlank() } ?: "No additional text"

private fun shortDate(ms: Long): String {
    if (ms <= 0L) return ""
    val d = Dates.parseIso(Dates.isoFromMillis(ms)) ?: return ""
    return when (d) {
        LocalDate.now() -> dateTimeOfMillis(ms).toLocalTime().let { Dates.time12(it.toString().take(5)) }
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> Dates.prettyIsoLong(d.toString())
    }
}

private fun groupNotes(notes: List<Note>): List<Pair<String, List<Note>>> {
    val today = LocalDate.now()
    val buckets = linkedMapOf<String, MutableList<Note>>()
    notes.forEach { n ->
        val d = Dates.parseIso(Dates.isoFromMillis(n.updatedAt)) ?: today
        val key = when {
            n.pinned -> "Pinned"
            d == today -> "Today"
            d == today.minusDays(1) -> "Yesterday"
            d.isAfter(today.minusDays(7)) -> "Previous 7 days"
            d.isAfter(today.minusDays(30)) -> "Previous 30 days"
            d.year == today.year -> d.month.fullName()
            else -> "${d.year}"
        }
        buckets.getOrPut(key) { mutableListOf() } += n
    }
    return buckets.map { it.key to it.value }
}

// ---- Editor ----

/** The Settings that shape the editor, passed in so it stays a plain composable. */
data class NotesPrefs(
    val autosave: Boolean = true,
    val openPreview: Boolean = true,
    val cursorInBody: Boolean = true,
    val scrollTopOnUncheck: Boolean = false,
)

/**
 * Full-screen note editor with two modes. Read mode renders the note and makes checklist
 * lines ("[ ] milk") tappable; Edit mode is the plain text fields. New, empty notes open
 * straight into Edit. Saves as you type when autosave is on; otherwise on Save and on
 * leaving, so nothing typed is ever lost either way.
 */
/**
 * Where the note stands. While the words are still settling it says so; the moment they are
 * written it says that, with a tick, and then it goes quiet and turns back into the time the
 * note was last touched. The point is that nobody closes a note wondering.
 */
@Composable
private fun SaveState(dirty: Boolean, savedAt: Long, autosave: Boolean, updatedAt: Long) {
    var justSaved by remember { mutableStateOf(false) }
    LaunchedEffect(savedAt) {
        if (savedAt == 0L) return@LaunchedEffect
        justSaved = true
        delay(2200)
        justSaved = false
    }
    val state = when {
        dirty && autosave -> "saving"
        dirty -> "unsaved"
        justSaved -> "saved"
        else -> "quiet"
    }
    androidx.compose.animation.AnimatedContent(
        targetState = state,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "saveState",
    ) { shown ->
        when (shown) {
            "saving" -> Text("Saving…", color = TextMuted, fontSize = 12.sp)
            "unsaved" -> Text("Not saved yet", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            "saved" -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text("Saved", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            else -> Text(Dates.relative(updatedAt), color = TextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun NoteEditor(
    note: Note?,
    prefs: NotesPrefs,
    onSave: (id: String, title: String, body: String) -> Unit,
    onPin: (Note, Boolean) -> Unit,
    onColor: (Note, TaskColor) -> Unit,
    onDelete: (Note) -> Unit,
    onClose: () -> Unit,
    onArchive: (Note, Boolean) -> Unit = { _, _ -> },
    /** Hands the note's words to the phone's share sheet. */
    onShare: (Note) -> Unit = {},
    /** The note as a PDF, to the share sheet. */
    onSharePdf: (Note) -> Unit = {},
    /** The note's words on the clipboard. */
    onCopy: (Note) -> Unit = {},
    /** The note to the printer (as its PDF). */
    onPrint: (Note) -> Unit = {},
    /** The note's words to Quado, to be put where they belong. */
    onSendToQuado: (Note) -> Unit = {},
    onSaveTemplate: (Note) -> Unit = {},
    /** An event made from the note: its title, its words, and any day or time it mentions. */
    onAddToCalendar: (Note) -> Unit = {},
    onAddImage: (Note) -> Unit = {},
    onAddPdf: (Note) -> Unit = {},
    onScan: (Note) -> Unit = {},
    onDraw: (Note) -> Unit = {},
    onOpenAttachment: (Note, com.quadrant.core.data.Attachment) -> Unit = { _, _ -> },
    onRemoveAttachment: (Note, com.quadrant.core.data.Attachment) -> Unit = { _, _ -> },
    /** A line under a picture, in the person's own words. */
    onCaptionAttachment: (Note, com.quadrant.core.data.Attachment, String) -> Unit = { _, _, _ -> },
    /** How large the note draws a picture: 1 small, 2 a band, 3 the width of the page. */
    onSizeAttachment: (Note, com.quadrant.core.data.Attachment, Int) -> Unit = { _, _, _ -> },
    /** Locks the note (as shown, with its words); null when this phone can't lock notes. */
    onLock: ((Note) -> Unit)? = null,
    /** Takes the lock off an open locked note for good. */
    onRemoveLock: (Note) -> Unit = {},
) {
    val visible = note != null
    // Keep the last note around so the exit animation has content to draw.
    var current by remember { mutableStateOf(note) }
    if (note != null) current = note

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 6 } + fadeIn(),
        exit = slideOutVertically { it / 6 } + fadeOut(),
    ) {
        val n = current ?: return@AnimatedVisibility
        val sfx = com.quadrant.ui.LocalSfx.current
        // Same treatment as the sheets: the keyboard leaves with the editor, not after it.
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val latestClose by androidx.compose.runtime.rememberUpdatedState(onClose)
        val close: () -> Unit = remember { { keyboard?.hide(); focusManager.clearFocus(); latestClose() } }
        BackHandler(onBack = close)

        var title by remember(n.id) { mutableStateOf(n.title) }
        // TextFieldValue rather than a String so the checklist button can park the cursor on
        // the new line it just made.
        var bodyValue by remember(n.id) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(n.body)) }
        val body = bodyValue.text
        fun setBody(text: String, cursorAtEnd: Boolean = false) {
            bodyValue = if (cursorAtEnd) androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length)) else androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length)) // a whole new text: no stale selection or composition (audit)
        }
        var dirty by remember(n.id) { mutableStateOf(false) }
        val fresh = n.title.isBlank() && n.body.isBlank()
        var editing by remember(n.id) { mutableStateOf(!prefs.openPreview || fresh) }
        val titleFocus = remember { FocusRequester() }
        val bodyFocus = remember { FocusRequester() }
        val scroll = rememberScrollState()
        val coroutine = rememberCoroutineScope()

        // What the note is doing, said plainly: nobody should have to guess whether their
        // words made it before they leave.
        var savedAt by remember(n.id) { mutableStateOf(0L) }
        fun save() {
            onSave(n.id, title, bodyValue.text)
            dirty = false
            savedAt = nowMillis()
        }

        // Debounced autosave; the final write always happens on close.
        LaunchedEffect(title, body, prefs.autosave) {
            if (!dirty || !prefs.autosave) return@LaunchedEffect
            delay(450)
            save()
        }
        DisposableEffect(n.id) {
            // Read the state itself: `body` is a plain value from the first composition and would
            // write the note back as it was when it opened.
            onDispose { if (dirty) onSave(n.id, title, bodyValue.text) }
        }
        LaunchedEffect(n.id, editing) {
            if (fresh && editing) {
                delay(120)
                runCatching { (if (prefs.cursorInBody) bodyFocus else titleFocus).requestFocus() }
            }
        }

        // Read mode: flip a "[ ] " line to "[x] " and back, saving straight away.
        fun toggleLine(lineIndex: Int) {
            val lines = body.split("\n").toMutableList()
            val line = lines.getOrNull(lineIndex) ?: return
            val wasChecked = line.startsWith("[x] ") || line.startsWith("[X] ")
            lines[lineIndex] = when {
                wasChecked -> "[ ] " + line.drop(4)
                line.startsWith("[ ] ") -> "[x] " + line.drop(4)
                else -> return
            }
            sfx(if (wasChecked) com.quadrant.ui.Sound.TAP else com.quadrant.ui.Sound.DONE)
            // Save the new text directly: `body` is the value captured at composition and is stale here.
            val next = lines.joinToString("\n")
            setBody(next)
            onSave(n.id, title, next)
            dirty = false
            if (wasChecked && prefs.scrollTopOnUncheck) coroutine.launch { scroll.animateScrollTo(0) }
        }

        PageBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconChip(QIcons.ArrowBack, "Back", onClick = { if (dirty) save(); close() })
                    Spacer(Modifier.weight(1f))
                    if (!prefs.autosave && dirty) {
                        Text(
                            "Save", color = OnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable { save(); keyboard?.hide() }.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    // A locked note's words stay sealed, even from Quado.
                    if (n.isLocked) Icon(QIcons.Lock, contentDescription = "Locked", tint = Accent, modifier = Modifier.size(20.dp))
                    else AskQuadoChip(label = "Quado", onClick = { if (dirty) save(); keyboard?.hide(); onSendToQuado(n.copy(title = title, body = body)); close() })
                    IconChip(if (editing) QIcons.Eye else QIcons.Edit, if (editing) "Read" else "Edit", filled = editing, onClick = {
                        if (editing) { if (dirty) save(); keyboard?.hide(); focusManager.clearFocus() }
                        editing = !editing
                    })
                    IconChip(if (n.pinned) QIcons.Pin else QIcons.Pin, if (n.pinned) "Unpin" else "Pin", filled = n.pinned, onClick = { onPin(n, !n.pinned) })
                    // Everything else a note can do, in one menu.
                    Box {
                        var more by remember { mutableStateOf(false) }
                        var colours by remember { mutableStateOf(false) }
                        IconChip(QIcons.More, "More", onClick = { more = true })
                        val isChecklist = remember(body) { body.lines().filter { it.isNotBlank() }.let { ls -> ls.isNotEmpty() && ls.all { it.startsWith("[ ] ") || it.startsWith("[x] ") || it.startsWith("[X] ") } } }
                        QMenu(expanded = more, onDismissRequest = { more = false; colours = false }) {
                            @Composable
                            fun item(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, premium: Boolean = false, onClick: () -> Unit) =
                                QMenuItem(label, onClick = onClick, icon = icon, danger = danger, premium = premium)
                            item(QIcons.Palette, "Note colour") { colours = !colours }
                            if (colours) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                    TaskColor.entries.forEach { c ->
                                        Box(
                                            Modifier.chosenMark(n.color == c.key, if (c == TaskColor.NONE) TextPrimary else c.color()).size(24.dp).clip(CircleShape).background(if (c == TaskColor.NONE) Surface3 else c.color())
                                                .border(if (n.color == c.key) 2.dp else 1.dp, if (n.color == c.key) TextPrimary else BorderAccent, CircleShape)
                                                .clickable { onColor(n, c); colours = false; more = false },
                                        )
                                    }
                                }
                            }
                            item(QIcons.Checklist, if (isChecklist) "Convert to plain text" else "Convert to checklist") {
                                more = false
                                val next = if (isChecklist) body.lines().joinToString("\n") { it.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ") }
                                    else body.lines().joinToString("\n") { line ->
                                        val t = line.trimStart().removePrefix("- ").removePrefix("* ").removePrefix("• ")
                                        if (t.isBlank() || t.startsWith("[ ] ") || t.startsWith("[x] ", ignoreCase = true)) t else "[ ] $t"
                                    }
                                setBody(next)
                                onSave(n.id, title, next)
                                dirty = false
                            }
                            androidx.compose.material3.HorizontalDivider(color = BorderColor)
                            item(QIcons.Calendar, "Add to calendar") { more = false; if (dirty) save(); onAddToCalendar(n.copy(title = title, body = body)) }
                            item(QIcons.Copy, "Copy text") { more = false; onCopy(n.copy(title = title, body = body)) }
                            item(QIcons.Upload, "Share as text") { more = false; if (dirty) save(); onShare(n.copy(title = title, body = body)) }
                            item(QIcons.Pdf, "Share as PDF") { more = false; if (dirty) save(); onSharePdf(n.copy(title = title, body = body)) }
                            item(QIcons.Print, "Print") { more = false; if (dirty) save(); onPrint(n.copy(title = title, body = body)) }
                            androidx.compose.material3.HorizontalDivider(color = BorderColor)
                            if (!n.isLocked) item(QIcons.Quado, "Ask Quado about it") { more = false; if (dirty) save(); onSendToQuado(n.copy(title = title, body = body)); close() }
                            item(QIcons.Template, "Save as template") { more = false; if (dirty) save(); onSaveTemplate(n.copy(title = title, body = body)) }
                            androidx.compose.material3.HorizontalDivider(color = BorderColor)
                            if (n.isLocked) item(QIcons.Unlock, "Remove the lock") { more = false; if (dirty) save(); onRemoveLock(n.copy(title = title, body = body)) }
                            else onLock?.let { lock -> item(QIcons.Lock, "Lock this note", premium = locked(com.quadrant.core.data.Feature.NOTE_LOCK)) { more = false; if (dirty) save(); lock(n.copy(title = title, body = body)) } }
                            item(if (n.archived) QIcons.Unarchive else QIcons.Archive, if (n.archived) "Unarchive" else "Archive") { more = false; if (dirty) save(); onArchive(n, !n.archived); close() }
                            item(QIcons.Trash, "Delete", danger = true) { more = false; onDelete(n); close() }
                        }
                    }
                }
                // When it was edited and how long it is, on a line of its own under the buttons:
                // squeezed in beside them it was one letter wide on a narrow phone (6.36.1).
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SaveState(dirty = dirty, savedAt = savedAt, autosave = prefs.autosave, updatedAt = n.updatedAt)
                    val words = remember(body) { body.split(Regex("\\s+")).count { it.isNotBlank() } }
                    Text(
                        listOfNotNull(
                            "",
                            n.folder.takeIf { it.isNotBlank() },
                            if (words == 1) "1 word" else "$words words",
                        ).joinToString(" · "),
                        color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }

                // Writing and reading want different scrolling. Reading scrolls the whole page.
                // Writing cannot: a text field taller than the screen swallows every drag for
                // text selection, so the page never moves and long notes become a trap. While
                // editing, the body takes the space that is left and scrolls inside itself.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // The editor is drawn above the app's own layout, so it keeps clear of the keyboard itself.
                        .imePadding()
                        .then(if (editing) Modifier else Modifier.verticalScroll(scroll))
                        .padding(horizontal = 22.dp)
                        .padding(bottom = if (editing) 10.dp else 40.dp),
                ) {
                    if (editing) {
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it; dirty = true },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = LocalNoteFont.current, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
                            cursorBrush = SolidColor(Accent),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(titleFocus),
                            decorationBox = { inner ->
                                if (title.isEmpty()) Text("Title", color = TextMuted, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                                inner()
                            },
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                        ) {
                            // Checklist: drop a fresh "[ ] " line at the end.
                            ChoiceChip(
                                label = "Checklist item", selected = false,
                                onClick = {
                                    setBody(if (body.isBlank()) "[ ] " else body.trimEnd('\n') + "\n[ ] ", cursorAtEnd = true)
                                    dirty = true
                                    runCatching { bodyFocus.requestFocus() }
                                },
                                leading = { Icon(QIcons.Checklist, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp)) },
                            )
                            // Colour: a palette button that drops down the swatches.
                            Box {
                                var open by remember { mutableStateOf(false) }
                                val tint = noteTint(n)
                                ChoiceChip(
                                    label = "Colour", selected = false, onClick = { open = true },
                                    leading = {
                                        if (tint != null) Box(Modifier.size(14.dp).clip(CircleShape).background(tint))
                                        else Icon(QIcons.Palette, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                                    },
                                )
                                QMenu(expanded = open, onDismissRequest = { open = false }) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TaskColor.entries.chunked(4).forEach { rowColours ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                rowColours.forEach { c ->
                                                    val swatch = if (c == TaskColor.NONE) Surface3 else c.color()
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                            .background(swatch)
                                                            .border(if (n.color == c.key) 2.dp else 1.dp, if (n.color == c.key) TextPrimary else BorderAccent, CircleShape)
                                                            .clickable { onColor(n, c); open = false },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (c == TaskColor.NONE) Icon(QIcons.Close, contentDescription = "No colour", tint = TextMuted, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            // Attach: one button, three ways to bring something in.
                            Box {
                                var open by remember { mutableStateOf(false) }
                                val gateScan = rememberGate()
                                ChoiceChip(
                                    label = "Add", selected = false, onClick = { open = true },
                                    leading = { Icon(QIcons.Attach, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp)) },
                                )
                                QMenu(expanded = open, onDismissRequest = { open = false }) {
                                    QMenuItem("Image", onClick = { open = false; onAddImage(n) }, icon = QIcons.Image)
                                    QMenuItem("PDF", onClick = { open = false; onAddPdf(n) }, icon = QIcons.Pdf)
                                    QMenuItem("Scan a document", onClick = { open = false; if (gateScan(com.quadrant.core.data.Feature.SCAN)) onScan(n) }, icon = QIcons.Scanner, premium = locked(com.quadrant.core.data.Feature.SCAN))
                                    QMenuItem("Drawing", onClick = { open = false; onDraw(n) }, icon = QIcons.Draw)
                                }
                            }
                        }
                        Column(modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        AttachmentGallery(
                            n.id, n.attachments, editable = true,
                            onOpenPdf = { onOpenAttachment(n, it) },
                            onView = { onOpenAttachment(n, it) },
                            onRemove = { onRemoveAttachment(n, it) },
                            onCaption = { att, text -> onCaptionAttachment(n, att, text) },
                            onSize = { att, size -> onSizeAttachment(n, att, size) },
                        )
                        }
                        val checkTint = Accent
                        BasicTextField(
                            value = bodyValue,
                            onValueChange = { raw ->
                                // A delete that lands in a hidden "[ ] " takes the whole marker; Enter
                                // carries a checklist, a point or a numbered step on to the next line.
                                bodyValue = ChecklistEdit.settle(ChecklistEdit.typing(bodyValue, ChecklistEdit.repair(bodyValue, raw)))
                                dirty = true
                            },
                            visualTransformation = remember(checkTint) { ChecklistTransformation(checkTint) },
                            textStyle = TextStyle(fontFamily = LocalNoteFont.current, color = TextPrimary, fontSize = 15.5.sp, lineHeight = 24.sp),
                            cursorBrush = SolidColor(Accent),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 140.dp).focusRequester(bodyFocus),
                            decorationBox = { inner ->
                                if (body.isEmpty()) Text("Write something…", color = TextMuted, fontSize = 15.5.sp)
                                inner()
                            },
                        )
                    } else {
                        Text(
                            title.ifBlank { "Untitled" },
                            color = if (title.isBlank()) TextMuted else TextPrimary,
                            fontFamily = LocalNoteFont.current,
                            fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { editing = true },
                        )
                        Spacer(Modifier.height(6.dp))
                        AttachmentGallery(
                            n.id, n.attachments, editable = false,
                            onOpenPdf = { onOpenAttachment(n, it) },
                            onView = { onOpenAttachment(n, it) },
                            onRemove = { onRemoveAttachment(n, it) },
                            onCaption = { att, text -> onCaptionAttachment(n, att, text) },
                            onSize = { att, size -> onSizeAttachment(n, att, size) },
                        )
                        if (body.isBlank()) {
                            Text("Tap to write.", color = TextMuted, fontSize = 15.5.sp, modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { editing = true })
                        }
                        RichNoteBody(body, onToggleLine = { toggleLine(it) }, tint = noteTint(n) ?: Accent, onTapText = { editing = true })
                    }
                }
            }
        }
    }
}

/**
 * The way into Search, given the room it deserves.
 *
 * Search hidden behind an icon gets used once a month; a bar you can see gets used every day,
 * and Search is the difference between a pile of notes and something you can actually ask
 * questions of.
 */
@Composable
private fun ResearchBar(notes: Int, saved: Int, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) 0.985f else 1f, tween(120), label = "researchPress")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Accent.copy(alpha = 0.16f), Accent.copy(alpha = 0.05f))))
            // Free since 6.31.0, so not in the paid outline: that marks only what Plus or Ultra adds.
            .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .tutorialAnchor("notes.research")
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(CircleShape).background(Accent),
            contentAlignment = Alignment.Center,
        ) { Icon(QIcons.Search, contentDescription = null, tint = OnAccent, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Search", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
            Text(
                if (saved > 0) "Words, tags, dates · $saved saved ${if (saved == 1) "search" else "searches"}"
                else "Tasks, events, notes and files",
                color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(QIcons.ChevronRight, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FolderBrowser(
    folders: List<String>,
    countOf: (String) -> String,
    unfiled: Int,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit,
    archivedCount: Int = 0,
    onArchived: () -> Unit = {},
    acceptsInto: (Dragged, String) -> Boolean = { _, _ -> false },
    onDropInto: (Dragged, String) -> Unit = { _, _ -> },
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // New folder first, where it's seen (7.4.0).
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Accent.copy(alpha = 0.08f))
                    .border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .clickable { onNew() }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Icon(QIcons.Add, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("New folder", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        items(folders, key = { it }) { f -> Glide {
            FolderRow(
                name = com.quadrant.core.data.Folders.name(f), count = countOf(f), onOpen = { onOpen(f) }, onRename = { onRename(f) }, onDelete = { onDelete(f) },
                modifier = Modifier.dropTarget("folder:$f", { d -> acceptsInto(d, f) }, { d -> onDropInto(d, f) }),
                drag = Dragged("folder", f, com.quadrant.core.data.Folders.name(f)),
                lit = isDropHover("folder:$f"),
            )
        } }
        if (archivedCount > 0) {
            item { FolderRow(name = "Archived", count = "$archivedCount note${if (archivedCount == 1) "" else "s"}", muted = true, icon = QIcons.Archive, onOpen = onArchived) }
        }
        if (unfiled > 0) {
            item {
                FolderRow(name = "Not in a folder", count = "$unfiled note${if (unfiled == 1) "" else "s"}", muted = true, onOpen = { onOpen("") })
            }
        }
        item {
            Text(
                "Hold a folder and drag it onto another to put it inside. Hold a note or a file and drag it onto a folder to file it. Use ⋯ to rename or delete a folder; deleting one keeps what was inside.",
                color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(
    name: String, count: String, muted: Boolean = false, onOpen: () -> Unit, onRename: (() -> Unit)? = null, onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier, drag: Dragged? = null, lit: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector = QIcons.Folder,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (lit) Accent.copy(alpha = 0.16f) else Surface1)
            .border(1.dp, if (lit) Accent else BorderColor, RoundedCornerShape(16.dp))
            .then(if (drag != null) Modifier.dragSource(drag, onHoldOnly = { onRename?.invoke() }).clickable { onOpen() } else Modifier.combinedClickable(onLongClick = { onRename?.invoke() }) { onOpen() })
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (muted) TextMuted else Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(name, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(count, color = TextMuted, fontSize = 12.5.sp)
        Spacer(Modifier.width(4.dp))
        if (onRename != null || onDelete != null) {
            var menu by remember { mutableStateOf(false) }
            Box {
                Icon(QIcons.More, contentDescription = "Folder options", tint = TextMuted, modifier = Modifier.size(32.dp).clip(CircleShape).clickable { menu = true }.padding(8.dp))
                QMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    onRename?.let { QMenuItem("Rename", onClick = { menu = false; it() }, icon = QIcons.Edit) }
                    onDelete?.let { QMenuItem("Delete folder", onClick = { menu = false; it() }, icon = QIcons.Trash, danger = true) }
                }
            }
        } else Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
    }
}

/** Which part of the bar is lit. */
private enum class ScopePart { ALL, FOLDERS, TRASH }

/**
 * All, Folders and Trash as one bar from edge to edge, each part a third of it and tall enough
 * to hit without looking. The Folders part carries the folder you're in, and opens the folders
 * menu ([FoldersMenu]) when tapped again.
 */
@Composable
private fun NotesScopeBar(
    scope: Scope,
    trashCount: Int,
    onAll: () -> Unit,
    onTrash: () -> Unit,
    /** The folders page, where New folder lives (7.4.0: no menu). */
    onFolders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val part = when (scope) {
        Scope.Trash -> ScopePart.TRASH
        Scope.All -> ScopePart.ALL
        else -> ScopePart.FOLDERS
    }
    Column(modifier.fillMaxWidth()) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(16.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(4.dp),
    ) {
        val third = maxWidth / 3
        val x by androidx.compose.animation.core.animateDpAsState(third * part.ordinal, motionTween(260), label = "scopeBar")
        // The highlight under the open part.
        // Each move draws the theme picker's outline round it again once it lands (7.5.7).
        Box(Modifier.offset(x = x).width(third).fillMaxHeight().drawnOutline(true, RoundedCornerShape(12.dp), width = 1.5.dp, replay = part).clip(RoundedCornerShape(12.dp)).background(Surface1).border(1.dp, BorderAccent, RoundedCornerShape(12.dp)))
        Row(Modifier.fillMaxSize()) {
            ScopeSegment("All", QIcons.Note, part == ScopePart.ALL, Modifier.weight(1f), onAll)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val name = (scope as? Scope.Folder)?.name?.let { com.quadrant.core.data.Folders.name(it) } ?: if (scope == Scope.Archived) "Archived" else "Folders"
                ScopeSegment(name, if (scope == Scope.Archived) QIcons.Archive else QIcons.Folders, part == ScopePart.FOLDERS, Modifier.fillMaxSize(), onFolders)
            }
            ScopeSegment(if (trashCount > 0) "Trash · $trashCount" else "Trash", QIcons.Trash, part == ScopePart.TRASH, Modifier.weight(1f), onTrash)
        }
    }
    // The mark under the open part (7.6.8).
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 5.dp)) {
        val px = with(androidx.compose.ui.platform.LocalDensity.current) { (4.dp + (maxWidth - 8.dp) / 3 * (part.ordinal + 0.5f)).toPx() }
        StretchMark(px)
    }
    }
}

@Composable
private fun ScopeSegment(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink by androidx.compose.animation.animateColorAsState(if (on) TextPrimary else TextSecondary, motionTween(200), label = "scopeInk")
    Row(
        modifier = modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = ink, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FileStrip(
    title: String,
    files: List<com.quadrant.core.data.StoredFile>,
    showFolder: Boolean = false,
    grid: Boolean = false,
    onAdd: () -> Unit,
    onPdfTools: () -> Unit,
    onOpen: (com.quadrant.core.data.StoredFile) -> Unit,
    onRename: (com.quadrant.core.data.StoredFile) -> Unit,
    onMove: (com.quadrant.core.data.StoredFile) -> Unit,
    onTrash: (com.quadrant.core.data.StoredFile) -> Unit,
    onPassword: (com.quadrant.core.data.StoredFile, Boolean) -> Unit = { _, _ -> },
    onShare: (com.quadrant.core.data.StoredFile) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text(
                if (files.isEmpty()) title else "$title · ${files.size}",
                color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
        }
        if (grid) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) { files.forEach { file -> FileCard(file, onOpen, onRename, onMove, onTrash, showFolder, onPassword, onShare) } }
        } else Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            files.forEach { file -> FileCard(file, onOpen, onRename, onMove, onTrash, showFolder, onPassword, onShare) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCard(
    file: com.quadrant.core.data.StoredFile,
    onOpen: (com.quadrant.core.data.StoredFile) -> Unit,
    onRename: (com.quadrant.core.data.StoredFile) -> Unit,
    onMove: (com.quadrant.core.data.StoredFile) -> Unit,
    onTrash: (com.quadrant.core.data.StoredFile) -> Unit,
    showFolder: Boolean = false,
    onPassword: (com.quadrant.core.data.StoredFile, Boolean) -> Unit = { _, _ -> },
    onShare: (com.quadrant.core.data.StoredFile) -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    val platform = LocalPlatform.current
    // A PDF with a password wears a lock and never shows its pages until it is opened with it.
    val locked by produceState(false, file.id, file.updatedAt) {
        value = file.isPdf && platform.pdfLocked(file)
    }
    val preview = remember(file.id, file.name) {
        if (file.isImage) platform.thumbnail(file, 320) else null
    }
    Box {
        Column(
            modifier = Modifier
                .width(132.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Surface2)
                .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                // Held and moved, it's carried onto a folder (7.4.0); held and let go, its menu.
                .dragSource(Dragged("file", file.id, file.label), onHoldOnly = { menu = true })
                .clickable { onOpen(file) }
                .padding(10.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)).background(Surface3),
                contentAlignment = Alignment.Center,
            ) {
                if (preview != null) {
                    androidx.compose.foundation.Image(
                        bitmap = preview,
                        contentDescription = file.label,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Icon(
                        if (file.isPdf) QIcons.Pdf else QIcons.Attach,
                        contentDescription = null,
                        tint = if (file.isPdf) Danger else TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (locked) Box(
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp).clip(CircleShape).background(Surface1),
                    contentAlignment = Alignment.Center,
                ) { Icon(QIcons.Lock, contentDescription = "Has a password", tint = Accent, modifier = Modifier.size(12.dp)) }
            }
            Spacer(Modifier.height(6.dp))
            Text(file.label, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
            Text(
                listOfNotNull(sizeLabel(file.bytes), if (showFolder) com.quadrant.core.data.Folders.name(file.folder).ifBlank { "Not in a folder" } else null).joinToString(" · "),
                color = TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
            // Every row has its icon, like every other menu in the app; Share sends it under its name here (7.7.6).
            QMenuItem("Open", onClick = { menu = false; onOpen(file) }, icon = if (file.isPdf) QIcons.Pdf else QIcons.Attach)
            QMenuItem("Share", onClick = { menu = false; onShare(file) }, icon = QIcons.Share)
            QMenuItem("Rename", onClick = { menu = false; onRename(file) }, icon = QIcons.Edit)
            QMenuItem("Move to folder", onClick = { menu = false; onMove(file) }, icon = QIcons.Folders)
            if (file.isPdf) QMenuItem(if (locked) "Remove the password" else "Add a password", onClick = { menu = false; onPassword(file, locked) }, icon = if (locked) QIcons.Unlock else QIcons.Lock)
            QMenuItem("Delete", onClick = { menu = false; onTrash(file) }, icon = QIcons.Trash, danger = true)
        }
    }
}

/**
 * Voice note, Quick scan, Add a file, PDF tools, Quick capture and Vault as six tiles in three
 * neat rows: each says what it does, so nobody has to open a menu to find them.
 */
@Composable
private fun NoteTools(folder: String, onVoiceNote: () -> Unit, onAddFile: () -> Unit, onPdfTools: () -> Unit, onVault: () -> Unit, onQuickScan: () -> Unit, onQuickCapture: () -> Unit, compact: Boolean = false) {
    data class Tool(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val hint: String, val run: () -> Unit, val premium: Boolean = false, val short: String = title.substringBefore(' '))
    val tools = listOf(
        Tool(QIcons.Mic, "Voice note", "Speak it, keep it", onVoiceNote),
        Tool(QIcons.Scanner, "Quick scan", if (folder.isBlank()) "Camera to PDF" else "Into ${com.quadrant.core.data.Folders.name(folder)}", onQuickScan, premium = locked(com.quadrant.core.data.Feature.SCAN), short = "Scan"),
        Tool(QIcons.Attach, "Add a file", if (folder.isBlank()) "PDF, photo, any file" else "Into ${com.quadrant.core.data.Folders.name(folder)}", onAddFile, short = "File"),
        Tool(QIcons.Pdf, "PDF tools", "Merge, sign, compress", onPdfTools),
        Tool(QIcons.Add, "Quick capture", "Your captured list", onQuickCapture, short = "Capture"),
        Tool(QIcons.Lock, "Vault", "Locked documents", onVault, premium = locked(com.quadrant.core.data.Feature.VAULT)),
    )
    // Narrow (a small phone, a large text size): the six become two rows of icons with their
    // names under them, so no name is cut short (7.0.0).
    val density = androidx.compose.ui.platform.LocalDensity.current
    var narrow by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().onSizeChanged { narrow = with(density) { it.width.toDp() } < 330.dp }.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Once there are notes, the six fold into one row of icons so the notes come up the page (7.18.3).
        if (narrow || compact) {
            tools.chunked(if (narrow) 3 else 6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Surface2)
                            .then(if (t.premium) Modifier.premiumGlow(RoundedCornerShape(16.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(16.dp)))
                            .clickable(onClick = t.run).padding(vertical = 10.dp, horizontal = 4.dp),
                    ) {
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            Icon(t.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(t.short, color = TextPrimary, fontSize = if (narrow) 11.5.sp else 10.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            }
            return@Column
        }
        tools.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Surface2)
                            .then(if (t.premium) Modifier.premiumGlow(RoundedCornerShape(16.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(16.dp)))
                            .clickable(onClick = t.run)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            Icon(t.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(t.hint, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** The folders as a row of small cards at the top of Notes, each saying what's in it. */
@Composable
private fun FolderShelf(
    folders: List<String>, countOf: (String) -> String, onOpen: (String) -> Unit, onSeeAll: () -> Unit,
    acceptsInto: (Dragged, String) -> Boolean = { _, _ -> false }, onDropInto: (Dragged, String) -> Unit = { _, _ -> },
) {
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text("Folders · ${folders.size}", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("See all", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSeeAll).padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            folders.forEach { f ->
                // Each folder takes what's dropped on it, and can itself be carried into another (7.4.0).
                val lit = isDropHover("shelf:$f")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(min = 120.dp, max = 200.dp)
                        .dropTarget("shelf:$f", { d -> acceptsInto(d, f) }, { d -> onDropInto(d, f) })
                        .clip(RoundedCornerShape(14.dp)).background(if (lit) Accent.copy(alpha = 0.16f) else Surface2)
                        .border(1.dp, if (lit) Accent else BorderColor, RoundedCornerShape(14.dp))
                        .dragSource(Dragged("folder", f, com.quadrant.core.data.Folders.name(f)))
                        .clickable { onOpen(f) }.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(QIcons.Folder, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(com.quadrant.core.data.Folders.name(f), color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(countOf(f), color = TextMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * A header that scrolls away with the content under it, and back (7.3.1). The content's own
 * scrolling (a list, a grid) drives it: scrolling up first slides the header off, scrolling down
 * brings it back once the content is at its top. The content always fills what's left.
 */
@Composable
fun CollapsingTop(modifier: Modifier = Modifier, top: @Composable () -> Unit, content: @Composable () -> Unit) {
    var headerH by remember { mutableIntStateOf(0) }
    var shift by remember { mutableFloatStateOf(0f) }
    val connection = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y >= 0f) return androidx.compose.ui.geometry.Offset.Zero
                val next = (shift + available.y).coerceAtLeast(-headerH.toFloat())
                val used = next - shift; shift = next
                return androidx.compose.ui.geometry.Offset(0f, used)
            }
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y <= 0f) return androidx.compose.ui.geometry.Offset.Zero
                val next = (shift + available.y).coerceAtMost(0f)
                val used = next - shift; shift = next
                return androidx.compose.ui.geometry.Offset(0f, used)
            }
        }
    }
    androidx.compose.ui.layout.Layout(
        content = { Box { top() }; Box { content() } },
        modifier = modifier.fillMaxWidth().clipToBounds().nestedScroll(connection),
    ) { measurables, c ->
        val head = measurables[0].measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        if (head.height != headerH) { headerH = head.height; shift = shift.coerceIn(-headerH.toFloat(), 0f) }
        val y = shift.toInt().coerceIn(-head.height, 0)
        val bodyH = (c.maxHeight - head.height - y).coerceAtLeast(0)
        val body = measurables[1].measure(c.copy(minHeight = bodyH, maxHeight = bodyH))
        layout(c.maxWidth, c.maxHeight) {
            head.place(0, y)
            body.place(0, head.height + y)
        }
    }
}
