package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.quadrant.core.data.Attachment
import com.quadrant.core.data.ImageMode
import com.quadrant.core.data.Note
import com.quadrant.core.data.preview
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Shelf as Kind
import com.quadrant.core.data.TaskColor
import com.quadrant.core.time.Dates
import kotlinx.coroutines.delay

/** Which slice of the notes is on screen. */
private enum class Shelf { LIVE, ARCHIVED, TRASH }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesPane(state: AppState, settings: Settings) {
    val notes by state.content.notes.collectAsState(emptyList())
    val trashed by state.content.trashedNotes.collectAsState(emptyList())
    val trashedTasks by state.content.trashedTasks.collectAsState(emptyList())
    val trashedEvents by state.content.trashedEvents.collectAsState(emptyList())
    var shelf by remember { mutableStateOf(Shelf.LIVE) }
    // The workspace's Trash and New folder rows open this page on them (7.7.7).
    LaunchedEffect(state.notesTrash) { if (state.notesTrash) { shelf = Shelf.TRASH; state.notesTrash = false } }
    // What kind of thing is showing: everything, or only voice notes, PDFs and so on (7.0.0).
    var kind by remember { mutableStateOf(Kind.ALL) }
    var folder by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var newFolder by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.newFolderAsk) { if (state.newFolderAsk) { newFolder = ""; state.newFolderAsk = false } }
    var renamingFolder by remember { mutableStateOf<String?>(null) }
    val view = NotesView.fromKey(settings.notesView)

    val allFiles by state.content.files.collectAsState(emptyList())
    val liveFiles = remember(allFiles) { allFiles.filter { !it.inTrash } }
    val trashedFiles = remember(allFiles) { allFiles.filter { it.inTrash } }
    // A folder exists because it was made, or because something is filed under it — it does
    // not wait for a note before it admits to existing.
    // Folders as paths, folders inside folders counted too (7.4.0, [com.quadrant.core.data.Folders]).
    val folders = remember(notes, liveFiles, settings.folders) {
        com.quadrant.core.data.Folders.expand(settings.folders + notes.map { it.folder } + liveFiles.map { it.folder }).sortedBy { it.lowercase() }
    }
    // Something carried onto a folder: filed there, or a folder moved inside it.
    val dd = remember { DragDrop() }
    var paneOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    fun acceptsInto(d: Dragged, f: String): Boolean = if (d.kind == "folder") com.quadrant.core.data.Folders.moveInto(d.id, f) != null else true
    fun dropInto(d: Dragged, f: String) {
        state.run {
            when (d.kind) {
                "note" -> state.content.notesNow().firstOrNull { it.id == d.id }?.let { n -> state.content.updateNote(n.copy(folder = f)); state.say(if (f.isBlank()) "Taken out of its folder" else "Moved to ${com.quadrant.core.data.Folders.name(f)}", undo = { state.run { state.content.updateNote(n) } }) }
                "file" -> liveFiles.firstOrNull { it.id == d.id }?.let { file -> state.content.moveFile(file.id, f); state.say(if (f.isBlank()) "Taken out of its folder" else "Moved to ${com.quadrant.core.data.Folders.name(f)}", undo = { state.run { state.content.moveFile(file.id, file.folder) } }) }
                "folder" -> com.quadrant.core.data.Folders.moveInto(d.id, f)?.let { to ->
                    state.content.moveFolder(d.id, f)
                    if (folder == d.id) folder = to
                    state.say(if (f.isBlank()) "${com.quadrant.core.data.Folders.name(d.id)} is a top folder now" else "${com.quadrant.core.data.Folders.name(d.id)} moved into ${com.quadrant.core.data.Folders.name(f)}", undo = { state.run { state.content.renameFolder(to, d.id) } })
                }
            }
        }
    }
    val hereFiles = remember(liveFiles, trashedFiles, folder, shelf, kind) {
        when (shelf) {
            Shelf.TRASH -> trashedFiles
            else -> liveFiles.filter { (folder.isBlank() || it.folder == folder) && (kind == Kind.ALL || Kind.of(it) == kind) }
        }.sortedByDescending { it.updatedAt }
    }
    val kinds = remember(notes, liveFiles, folder) {
        Kind.counts(notes.filter { !it.archived && (folder.isBlank() || it.folder == folder) }, liveFiles.filter { folder.isBlank() || it.folder == folder })
    }
    // A kind that has emptied lets go, so the page never sticks on a filter it can't show.
    androidx.compose.runtime.LaunchedEffect(kinds, kind) { if (kind != Kind.ALL && kinds.none { it.first == kind }) kind = Kind.ALL }
    val shown = remember(notes, trashed, shelf, folder, query, kind) {
        val pool = when (shelf) {
            Shelf.LIVE -> notes.filter { !it.archived }
            Shelf.ARCHIVED -> notes.filter { it.archived }
            Shelf.TRASH -> trashed
        }
        pool.filter { folder.isBlank() || it.folder == folder }
            .filter { shelf != Shelf.LIVE || kind == Kind.ALL || !kind.forFiles && Kind.of(it) == kind }
            .filter { query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true) }
            .sortedWith(com.quadrant.core.data.NotesOrder)
    }

    fun addFiles() {
        val picked = Attachments.choose("Add files to this folder", emptyList())
        state.run {
            picked.forEach { f ->
                val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Attachments.importFile(f, folder) }
                if (made != null) state.content.addFile(made) else state.say("${f.name} could not be read")
            }
            if (picked.isNotEmpty()) { state.sound(Sound.ADD); state.say(if (picked.size == 1) "File added" else "${picked.size} files added") }
        }
    }
    fun openVault() {
        if (com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.VAULT)) state.vaultOpen = true else state.nudge = com.quadrant.core.data.Feature.VAULT
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDragDrop provides dd) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { paneOrigin = it.positionInRoot() }) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        PaneHeader("Notes", "${notes.count { !it.archived }} notes · ${folders.size} folders") {
            // A short header: how notes look, everything else Notes can do, and a new note.
            MenuButton("View: ${view.label}", items = NotesView.entries.map { v -> v.label to { state.run { state.content.editSettings { it.copy(notesView = v.key) } }; Unit } })
            // The main tools are buttons on the page below; the rest live here.
            MenuButton("⋯", items = listOf(
                "New folder" to { newFolder = "" },
                "New ink page" to { newInkPage(state) },
                "Templates" to { state.templatesOpen = true },
            ))
            Btn("New note") {
                state.edit(Note(title = "", body = "", folder = folder, color = settings.notesDefaultColor))
            }
        }
        // The phone's tools under Search; on the computer, listening stands in for voice notes.
        val scanGate = rememberGate()
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Listen and write it up", "Voice notes, meetings, lectures, your journal") { state.listenOpen = true },
                Triple(if (folder.isBlank()) "Add a file" else "Add a file to $folder", "A PDF, a picture, anything") { addFiles() },
                Triple("Quick scan", if (folder.isBlank()) "Photos of pages to a PDF" else "Into ${com.quadrant.core.data.Folders.name(folder)}") { if (scanGate(com.quadrant.core.data.Feature.SCAN)) PdfFlow.quickScan(state, folder) },
                Triple("PDF tools", "Merge, sign, compress") { state.pdfToolsOpen = true },
                Triple("Vault", "Locked documents") { openVault() },
            ).forEach { (title, hint, run) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Surface2)
                        .then(if ((title == "Vault" && locked(com.quadrant.core.data.Feature.VAULT)) || (title == "Quick scan" && locked(com.quadrant.core.data.Feature.SCAN))) Modifier.premiumGlow(RoundedCornerShape(12.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(12.dp)))
                        .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable { run() }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(hint, color = TextMuted, fontSize = 10.5.sp, maxLines = 1)
                }
            }
        }
        // Search gets a bar of its own here too: it is what turns a pile of notes into
        // something you can ask questions of, and an icon hides that.
        val researchGate = rememberGate()
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Accent.copy(alpha = 0.12f))
                // Free since 6.31.0, so not in the paid outline: that marks only what Plus or Ultra adds.
                .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .clickable { if (researchGate(com.quadrant.core.data.Feature.RESEARCH)) state.pane = Pane.SEARCH }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("⌕", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Search", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Search ${notes.size} ${if (notes.size == 1) "note" else "notes"} by word, tag, folder or date",
                    color = TextMuted, fontSize = 11.sp,
                )
            }
            Text("›", color = Accent, fontSize = 15.sp)
        }

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Folders and shelves
            Card(Modifier.width(190.dp).fillMaxHeight(), padding = 12) {
                Column {
                    SectionTitle("Shelves")
                    Spacer(Modifier.height(6.dp))
                    listOf(Shelf.LIVE to "All notes", Shelf.ARCHIVED to "Archived", Shelf.TRASH to "Trash").forEach { (s, label) ->
                        Text(
                            label, color = if (shelf == s) TextPrimary else TextSecondary, fontSize = 12.5.sp,
                            fontWeight = if (shelf == s) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (shelf == s) Surface2 else Color.Transparent)
                                .clickable { shelf = s }.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    if (shelf == Shelf.LIVE && (kinds.size >= 2 || kind != Kind.ALL)) {
                        Spacer(Modifier.height(14.dp))
                        SectionTitle("Kinds")
                        Spacer(Modifier.height(6.dp))
                        (listOf(Kind.ALL to 0) + kinds).forEach { (k, n) ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .background(if (kind == k) Surface2 else Color.Transparent)
                                    .clickable { kind = if (kind == k) Kind.ALL else k }.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(k.label, color = if (kind == k) TextPrimary else TextSecondary, fontSize = 12.5.sp, fontWeight = if (kind == k) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                if (k != Kind.ALL) Text("$n", color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    SectionTitle("Folders")
                    Spacer(Modifier.height(6.dp))
                    // Everything takes what's dropped on it out of any folder (7.4.0).
                    Text(
                        "Everything", color = if (folder.isBlank()) TextPrimary else TextSecondary, fontSize = 12.5.sp,
                        modifier = Modifier.fillMaxWidth()
                            .dropTarget("folder:", { d -> acceptsInto(d, "") }, { d -> dropInto(d, "") })
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDropHover("folder:")) Accent.copy(alpha = 0.18f) else if (folder.isBlank()) Surface2 else Color.Transparent)
                            .clickable { folder = "" }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    // A tree: each folder under the one it's in, drag onto another to put it inside.
                    folders.forEach { f ->
                        val count = notes.count { !it.archived && it.folder == f } + liveFiles.count { it.folder == f }
                        val depth = f.count { it == '/' }
                        Row(
                            Modifier.fillMaxWidth()
                                .dropTarget("folder:$f", { d -> acceptsInto(d, f) }, { d -> dropInto(d, f) })
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDropHover("folder:$f")) Accent.copy(alpha = 0.18f) else if (folder == f) Surface2 else Color.Transparent)
                                .dragSource(Dragged("folder", f, com.quadrant.core.data.Folders.name(f)))
                                .clickable { folder = f }.padding(start = 8.dp + 12.dp * depth, end = 2.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                com.quadrant.core.data.Folders.name(f), color = if (folder == f) TextPrimary else TextSecondary, fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f), maxLines = 1,
                            )
                            Text(
                                listOfNotNull(
                                    notes.count { !it.archived && it.folder == f }.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
                                    liveFiles.count { it.folder == f }.takeIf { it > 0 }?.let { "$it file${if (it == 1) "" else "s"}" },
                                ).joinToString(" · ").ifBlank { "Empty" },
                                color = TextMuted, fontSize = 10.5.sp,
                            )
                            MenuButton(
                                "⋯",
                                items = listOf(
                                    "Rename" to { renamingFolder = f },
                                    "Delete folder" to {
                                        state.ask(
                                            ConfirmSpec("Delete “${com.quadrant.core.data.Folders.name(f)}”?", "What's inside moves up a level; nothing is deleted.", "Delete folder", danger = true) {
                                                state.run { state.content.renameFolder(f, com.quadrant.core.data.Folders.parent(f)) }
                                                if (folder == f) folder = ""
                                            },
                                        )
                                    },
                                ),
                            )
                        }
                    }
                    if (shelf == Shelf.TRASH) {
                        val total = trashed.size + trashedTasks.size + trashedEvents.size
                        Spacer(Modifier.height(14.dp))
                        Text("$total in the trash", color = TextMuted, fontSize = 11.sp)
                        if (total > 0) {
                            Spacer(Modifier.height(6.dp))
                            Chip("Empty the trash") {
                                state.ask(ConfirmSpec("Empty the trash?", "$total thing${if (total == 1) "" else "s"} will go for good.", "Empty") {
                                    state.run {
                                        state.content.notesNow()
                                        state.content.emptyTrash()
                                    }
                                    state.say("Trash emptied")
                                })
                            }
                        }
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                // One page (7.3.1): the search and the files slide away as the notes scroll.
                CollapsingTop(
                    modifier = Modifier.weight(1f),
                    top = {
                        Column {
                        Field(query, { query = it }, placeholder = "Search these notes", modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        if (shelf == Shelf.TRASH && (trashedTasks.isNotEmpty() || trashedEvents.isNotEmpty())) {
                            Card(Modifier.fillMaxWidth(), padding = 12) {
                                Column {
                                    SectionTitle("Deleted tasks and events")
                                    Spacer(Modifier.height(6.dp))
                                    trashedTasks.forEach { t -> TrashRow(state, t.text.ifBlank { "Untitled" }, "Task", { state.content.restoreTask(t.id) }, { state.content.deleteTaskForever(t.id) }) }
                                    trashedEvents.forEach { e -> TrashRow(state, e.title, "Event · " + Dates.prettyIso(e.date), { state.content.restoreEvent(e.id) }, { state.content.deleteEventForever(e.id) }) }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        // Files that live in the folder rather than inside a note.
                        if (hereFiles.isNotEmpty() && (shelf == Shelf.TRASH || kind == Kind.ALL || kind.forFiles)) {
                            // One row per kind: PDFs, pictures, then anything else (7.0.0).
                            val groups = if (shelf == Shelf.TRASH) listOf("Files in the trash" to hereFiles)
                                else listOf(Kind.PDFS, Kind.PICTURES, Kind.FILES).map { k -> k.label to hereFiles.filter { Kind.of(it) == k } }.filter { it.second.isNotEmpty() }
                            groups.forEach { (label, files) ->
                                Text("$label · ${files.size}", color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    files.forEach { f -> FileCard(state, f, folders, inTrash = shelf == Shelf.TRASH) }
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        }
                    },
                ) {
                Column(Modifier.fillMaxSize().enterOn(listOf(shelf, folder, kind, view))) {
                // Nothing in Notes at all: one big way to start, gone once there is a note (7.0.0).
                val first = shelf == Shelf.LIVE && folder.isBlank() && kind == Kind.ALL && query.isBlank() && notes.isEmpty() && liveFiles.isEmpty()
                if (first) {
                    Card(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Box(
                                Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(Accent)
                                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                    .clickable { state.edit(Note(title = "", body = "", color = settings.notesDefaultColor)) },
                                contentAlignment = Alignment.Center,
                            ) { androidx.compose.material3.Icon(QIcons.Add, contentDescription = "Write your first note", tint = OnAccent, modifier = Modifier.size(38.dp)) }
                            Spacer(Modifier.height(16.dp))
                            Text("Write your first note", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("Or add a file, or listen and write it up.", color = TextMuted, fontSize = 12.5.sp)
                        }
                    }
                } else if (shown.isEmpty() && hereFiles.isEmpty()) {
                    Card(Modifier.fillMaxSize()) { Empty(if (query.isBlank()) "Nothing here yet." else "Nothing matches “$query”.") }
                } else if (shown.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                } else if (view == NotesView.BOXES || view == NotesView.STACKED) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (view == NotesView.BOXES) 230.dp else 300.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(shown, key = { _, n -> n.id }) { i, n -> Glide {
                            Stagger(i) { NoteCard(state, n, shelf == Shelf.TRASH, tall = view == NotesView.BOXES, carry = shelf != Shelf.TRASH) }
                        } }
                    }
                } else {
                    // Drag a note into the order you want it, the same as on the phone; the
                    // arrangement is written once the pointer comes up.
                    var order by remember(shown) { mutableStateOf(shown) }
                    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                    val reorder = rememberReorderState(
                        listState = listState,
                        onMove = { from, to ->
                            order = order.toMutableList().apply { add(to, removeAt(from)) }
                        },
                        onSettled = { state.run { state.content.reorderNotes(order.map { it.id }) } },
                    )
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(order, key = { _, n -> n.id }) { i, n ->
                            Box(
                                Modifier
                                    .then(if (reorder.isHeld(n.id)) Modifier else Modifier.animateItem())
                                    .reorderVisuals(reorder, n.id)
                                    .reorderable(reorder, n.id, enabled = shelf != Shelf.TRASH, carry = Dragged("note", n.id, n.title)),
                            ) {
                                Stagger(i) {
                                    NoteCard(
                                        state, n, shelf == Shelf.TRASH,
                                        tall = false,
                                        dense = view == NotesView.COMPACT,
                                        detailed = view == NotesView.DETAILED,
                                    )
                                }
                            }
                        }
                    }
                }
                            }
                }
            }
        }
    }

    DragGhost(dd, paneOrigin)
    }
    }

    // Making a folder, naming one again, and naming a file: three small asks, one shape.
    newFolder?.let { draft ->
        NameOverlay(if (folder.isBlank()) "New folder" else "New folder in ${com.quadrant.core.data.Folders.name(folder)}", draft, "Folder name", onDismiss = { newFolder = null }) { name ->
            newFolder = null
            if (name.isNotBlank()) {
                // Made inside the folder that's open (7.4.0).
                val path = listOf(folder, com.quadrant.core.data.Folders.clean(name)).filter { it.isNotBlank() }.joinToString("/")
                state.run { state.content.addFolder(path) }
                folder = path
            }
        }
    }
    renamingFolder?.let { from ->
        val own = com.quadrant.core.data.Folders.name(from)
        NameOverlay("Rename “$own”", own, "Folder name", onDismiss = { renamingFolder = null }) { name ->
            renamingFolder = null
            val to = if (name.isBlank()) com.quadrant.core.data.Folders.parent(from)
                else listOf(com.quadrant.core.data.Folders.parent(from), com.quadrant.core.data.Folders.clean(name)).filter { it.isNotBlank() }.joinToString("/")
            state.run { state.content.renameFolder(from, to) }
            if (folder == from) folder = to
        }
    }
    state.renamingFile?.let { file ->
        NameOverlay("Name this file", file.label, "Name", onDismiss = { state.renamingFile = null }) { name ->
            state.renamingFile = null
            if (name.isNotBlank()) state.run { state.content.renameFile(file.id, name) }
        }
    }

}

@Composable
private fun NoteCard(
    state: AppState,
    note: Note,
    inTrash: Boolean,
    tall: Boolean,
    dense: Boolean = false,
    /** Detailed shows more of the note and what is inside it, as on the phone. */
    detailed: Boolean = false,
    /** Can be dragged onto a folder (7.4.0); off in the list, where a drag reorders. */
    carry: Boolean = false,
) {
    androidx.compose.foundation.ContextMenuArea(
        items = { noteActions(state, note, inTrash).map { (label, act) -> androidx.compose.foundation.ContextMenuItem(label, act) } },
    ) { Box(Modifier.dragSource(Dragged("note", note.id, note.title), enabled = carry)) { NoteCardBody(state, note, inTrash, tall, dense, detailed) } }
}

@Composable
private fun NoteCardBody(state: AppState, note: Note, inTrash: Boolean, tall: Boolean, dense: Boolean, detailed: Boolean) {
    val tint = TaskColor.fromKey(note.color)
    val (source, hovered) = rememberHover()
    val base = if (tint == TaskColor.NONE) Surface1 else tint.color().copy(alpha = if (IsDarkTheme) 0.22f else 0.30f)
    val fill = hoverTint(hovered.value, base, if (tint == TaskColor.NONE) Surface2 else tint.color().copy(alpha = if (IsDarkTheme) 0.32f else 0.42f))
    val edge = androidx.compose.animation.animateColorAsState(
        if (hovered.value && Motion.decorative) BorderAccent else BorderColor, motionTween(170),
    ).value
    Box(
        Modifier.fillMaxWidth().tourArrival(note.id, cornerDp = 12f).then(if (tall) Modifier.height(150.dp) else Modifier)
            .liftOnHover(lift = 1.022f, press = 0.99f, source = source)
            .clip(RoundedCornerShape(12.dp))
            .background(fill)
            .border(1.dp, edge, RoundedCornerShape(12.dp))
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null) { if (!inTrash) state.edit(note) }
            .padding(12.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (note.pinned) { Text("📌", fontSize = 10.sp); Spacer(Modifier.width(5.dp)) }
                if (note.isLocked) { Text("\uD83D\uDD12", fontSize = 10.sp); Spacer(Modifier.width(5.dp)) }
                Text(
                    com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f),
                )
                NoteMenu(state, note, inTrash)
            }
            if (!dense) {
                Spacer(Modifier.height(5.dp))
                val lines = if (tall) 6 else if (detailed) 4 else 2
                Text(
                    if (note.isLocked) "Locked. Open it to read." else com.quadrant.core.data.NoteLock.shownBody(note).preview().lineSequence().filter { it.isNotBlank() }.take(lines).joinToString("\n")
                        .replace("[ ] ", "○ ").replace("[x] ", "● "),
                    color = TextSecondary, fontSize = 11.5.sp, maxLines = lines,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (detailed) {
                    val words = note.body.split(Regex("\\s+")).count { it.isNotBlank() }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "$words ${if (words == 1) "word" else "words"}" +
                            (if (note.attachments.isNotEmpty()) " · ${note.attachments.count { it.isImage }} picture${if (note.attachments.count { a -> a.isImage } == 1) "" else "s"}" else ""),
                        color = TextMuted, fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Dates.relative(note.updatedAt), color = TextMuted, fontSize = 10.sp)
                if (note.folder.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text("· ${note.folder}", color = TextMuted, fontSize = 10.sp)
                }
                if (note.attachments.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text("· ${note.attachments.size} file${if (note.attachments.size == 1) "" else "s"}", color = TextMuted, fontSize = 10.sp)
                }
                if (note.hasChecklist) {
                    Spacer(Modifier.width(6.dp))
                    val done = Regex("""^\[x\] """, RegexOption.MULTILINE).findAll(note.body).count()
                    val all = Note.CHECK_LINE.findAll(note.body).count()
                    Text("· $done/$all", color = TextMuted, fontSize = 10.sp)
                }
            }
        }
    }
}

/** What can be done to a note — one list, for the ⋯ button and for a right-click alike. */
private fun noteActions(state: AppState, note: Note, inTrash: Boolean): List<Pair<String, () -> Unit>> =
    if (inTrash) listOf(
        "Put it back" to { state.run { state.content.restoreNote(note.id) }; state.say("Note restored") },
        "Delete for good" to {
            state.ask(ConfirmSpec("Delete for good?", com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { "Untitled" }) {
                state.run { state.content.deleteNoteForever(note.id) }
                Attachments.deleteAll(note.id)
                state.say("Gone")
            })
        },
    ) else if (note.isLocked) listOf(
        // A locked note's words are sealed: only what doesn't need them.
        "Open" to { state.edit(note) },
        (if (note.pinned) "Unpin" else "Pin to the top") to { state.run { state.content.togglePinned(note.id) }; Unit },
        (if (note.archived) "Take out of the archive" else "Archive") to {
            state.run { state.content.toggleArchived(note.id) }
            state.say(if (note.archived) "Out of the archive" else "Archived")
        },
        "Delete" to {
            state.ask(ConfirmSpec("Delete this note?", "It goes to the trash, still locked; you can put it back.") {
                state.run { state.content.trashNote(note.id) }
                state.say("Note moved to the trash")
            })
        },
    ) else listOf(
        ASK_QUADO to { NoteOut.sendToQuado(state, note) },
        "Open" to { state.edit(note) },
        (if (note.pinned) "Unpin" else "Pin to the top") to { state.run { state.content.togglePinned(note.id) }; Unit },
        "Convert to checklist / plain text" to { state.run { state.content.updateNote(note.copy(body = NoteOut.toggleChecklist(note.body))) }; Unit },
        "Add to calendar" to { NoteOut.addToCalendar(state, note) },
        "Copy text" to { NoteOut.copy(state, note) },
        "Save as text" to { NoteOut.saveText(state, note) },
        "Save as PDF" to { NoteOut.savePdf(state, note) },
        "Print" to { Printing.printNote(state, note) },
        "Ask Quado about it" to { NoteOut.sendToQuado(state, note) },
        "Save as template" to { state.run { state.content.noteAsTemplate(note); state.say("Saved as a template") } ; Unit },
        (if (note.archived) "Take out of the archive" else "Archive") to {
            state.run { state.content.toggleArchived(note.id) }
            state.say(if (note.archived) "Out of the archive" else "Archived")
        },
        "Delete" to {
            state.ask(ConfirmSpec("Delete this note?", "It goes to the trash; you can put it back.") {
                state.run { state.content.trashNote(note.id) }
                state.say("Note moved to the trash")
            })
        },
    )

@Composable
private fun NoteMenu(state: AppState, note: Note, inTrash: Boolean) {
    MenuButton("⋯", items = noteActions(state, note, inTrash))
}

/**
 * The note editor. Typing saves on a short delay when autosave is on, so a note is never
 * lost to a closed window; the text itself is held here, never bound straight to storage —
 * that would put the cursor back to the start on every keystroke.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditor(state: AppState, original: Note, settings: Settings) {
    var title by remember(original.id) { mutableStateOf(original.title) }
    var body by remember(original.id) { mutableStateOf(original.body) }
    var note by remember(original.id) { mutableStateOf(original) }
    var reading by remember(original.id) { mutableStateOf(settings.notesOpenPreview && original.body.isNotBlank()) }
    val isNew = remember(original.id) { original.title.isBlank() && original.body.isBlank() }
    val live by state.content.notes.collectAsState(emptyList())
    val stored = live.firstOrNull { it.id == original.id }
    // What the stored note says, with a locked note's words put back while it is open.
    val shownStored = stored?.let { com.quadrant.core.data.NoteLock.Open.shown(it) }

    fun save(closing: Boolean = false) {
        val next = note.copy(title = title, body = body)
        state.run {
            if (stored == null) {
                if (next.title.isNotBlank() || next.body.isNotBlank() || next.attachments.isNotEmpty()) {
                    if (!state.content.addNote(next)) state.roomSpent()
                }
            } else if (title != shownStored?.title || body != shownStored.body || note.attachments != stored.attachments && stored.attachments.isEmpty()) {
                // Only what was edited, onto the newest stored copy: opening a note to read it
                // must not write it back over a change that arrived by sync meanwhile.
                // (A locked note's words are sealed again on the way in; see NoteLock.guard.)
                state.content.updateNote(stored.copy(title = title, body = body, attachments = stored.attachments.ifEmpty { next.attachments }))
            }
            // A locked note seals its files and forgets its key once the last write has landed.
            if (closing && original.isLocked) NoteLocks.close(original.id) else if (original.isLocked) NoteLocks.commit(original.id)
        }
        if (closing) state.editingNote = null
    }

    // Autosave: quiet for a moment, then written. The same setting the phone has.
    if (settings.notesAutosave) {
        LaunchedEffect(title, body) {
            if (title.isBlank() && body.isBlank()) return@LaunchedEffect
            delay(800)
            save()
        }
    }
    // An attachment added from the strip is written straight to storage; pick it up here.
    LaunchedEffect(stored?.attachments?.size) {
        stored?.let { note = note.copy(attachments = it.attachments) }
    }

    Overlay({ save(closing = true) }, width = 640) {
        Column(Modifier.fillMaxWidth()) {
            OverlayHeader(if (isNew) "New note" else "Note", { save(closing = true) }) {
                // The phone's ⋮ menu: everything a note can do beyond being written.
                val current = note.copy(title = title, body = body)
                // A locked note's words stay sealed, even from Quado.
                if (current.isLocked) Text("\uD83D\uDD12 Locked", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                else AskQuadoButton { save(closing = true); NoteOut.sendToQuado(state, current) }
                Spacer(Modifier.width(6.dp))
                Chip(if (reading) "Edit" else "Read", selected = reading) { reading = !reading }
                Spacer(Modifier.width(6.dp))
                MenuButton("⋯", items = listOf(
                    "Convert to checklist / plain text" to { body = NoteOut.toggleChecklist(body) },
                    "Add to calendar" to { save(closing = false); NoteOut.addToCalendar(state, current) },
                    "Copy text" to { NoteOut.copy(state, current) },
                    "Save as text" to { NoteOut.saveText(state, current) },
                    "Save as PDF" to { NoteOut.savePdf(state, current) },
                    "Print" to { Printing.printNote(state, current) },
                    *(if (current.isLocked) emptyArray() else arrayOf<Pair<String, () -> Unit>>("Ask Quado about it" to { save(closing = true); NoteOut.sendToQuado(state, current) })),
                    "Save as template" to { state.run { state.content.noteAsTemplate(current); state.say("Saved as a template") }; Unit },
                    if (current.isLocked) "Remove the lock" to {
                        save()
                        state.run {
                            val plain = stored?.let { NoteLocks.removeLock(it) }
                            if (plain != null) { state.content.updateNote(plain); state.editingNote = plain; state.say("The lock is off") }
                        }
                    } else "Lock this note" to {
                        if (!com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.NOTE_LOCK)) state.nudge = com.quadrant.core.data.Feature.NOTE_LOCK
                        else { save(); state.lockingNote = current }
                    },
                    (if (current.archived) "Take out of the archive" else "Archive") to {
                        save(closing = true); state.run { state.content.toggleArchived(current.id) }
                    },
                    "Delete" to {
                        state.ask(ConfirmSpec("Delete this note?", "It goes to the trash; you can put it back.") {
                            state.run { state.content.trashNote(current.id) }; state.editingNote = null; state.say("Note moved to the trash")
                        })
                    },
                ), premium = if (locked(com.quadrant.core.data.Feature.NOTE_LOCK)) setOf("Lock this note") else emptySet())
            }
            Spacer(Modifier.height(10.dp))
            Field(title, { title = it }, placeholder = "Title", fontSize = 16, weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))

            if (reading) {
                // Read mode: checklist lines are tappable, everything else is plain text.
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 360.dp)
                        .clip(RoundedCornerShape(10.dp)).background(Surface2).padding(10.dp),
                ) {
                    Scroller {
                        body.split("\n").forEachIndexed { index, line ->
                            val match = Note.CHECK_LINE.find(line)
                            if (match != null) {
                                val checked = line.startsWith("[x] ", true)
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).clickable {
                                        val lines = body.split("\n").toMutableList()
                                        lines[index] = if (checked) "[ ] " + line.drop(4) else "[x] " + line.drop(4)
                                        body = lines.joinToString("\n")
                                    }.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (checked) "●" else "○", color = if (checked) Accent else TextMuted, fontSize = 13.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(line.drop(4), color = if (checked) TextMuted else TextPrimary, fontFamily = LocalNoteFont.current, fontSize = 13.sp)
                                }
                            } else {
                                // Headings, points and annotations drawn as such.
                                RichBody(line)
                            }
                        }
                    }
                }
            } else {
                // Edit mode: the stored "[ ] " markers are drawn as ○ / ● without touching the text.
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 360.dp)
                        .clip(RoundedCornerShape(10.dp)).background(Surface2)
                        .border(1.dp, BorderColor, RoundedCornerShape(10.dp)).padding(10.dp),
                ) {
                    if (body.isEmpty()) Text("Write it down…", color = TextMuted, fontSize = 13.sp)
                    // Text and caret together, so a tidied marker leaves the caret where the marker was.
                    var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(body)) }
                    val shown = if (field.text == body) field else androidx.compose.ui.text.input.TextFieldValue(body, androidx.compose.ui.text.TextRange(body.length))
                    BasicTextField(
                        value = shown,
                        onValueChange = { next -> val fixed = ChecklistEdit.typing(shown, ChecklistEdit.repair(shown, next)); field = fixed; body = fixed.text },
                        textStyle = TextStyle(fontFamily = LocalNoteFont.current, color = TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(Accent),
                        visualTransformation = ChecklistTransformation(Accent),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            AttachmentStrip(state, note, settings)

            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Checklist item") {
                    body = if (body.isBlank() || body.endsWith("\n")) body + "[ ] " else body + "\n[ ] "
                    reading = false
                }
                ColourMenu(note.color) { note = note.copy(color = it); save() }
                AddMenu(state, note, settings) { added -> note = note.copy(attachments = note.attachments + added); save() }
                FolderMenu(state, note) { note = note.copy(folder = it); save() }
                Chip(if (note.pinned) "Unpin" else "Pin", selected = note.pinned) { note = note.copy(pinned = !note.pinned); save() }
                Chip(if (note.archived) "Unarchive" else "Archive", selected = note.archived) { note = note.copy(archived = !note.archived); save() }
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) {
                    Chip("Delete") {
                        state.ask(ConfirmSpec("Delete this note?", "It goes to the trash; you can put it back.") {
                            state.run { state.content.trashNote(note.id) }
                            state.editingNote = null
                            state.say("Note moved to the trash")
                        })
                    }
                }
                Text(
                    if (settings.notesAutosave) "Saving as you type" else "",
                    color = TextMuted, fontSize = 10.5.sp, modifier = Modifier.padding(start = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                Btn("Done") { save(closing = true) }
            }
        }
    }
}

@Composable
internal fun ColourMenu(selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Chip("Colour", selected = selected.isNotBlank(), tint = TaskColor.fromKey(selected).takeIf { it != TaskColor.NONE }?.color()) { open = true }
        QMenu(open, { open = false }) {
            Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).width(220.dp)) {
                ColorRow(selected) { onPick(it); open = false }
            }
        }
    }
}

@Composable
internal fun FolderMenu(state: AppState, note: Note, onPick: (String) -> Unit) {
    val notes by state.content.notes.collectAsState(emptyList())
    val folders = remember(notes) { notes.mapNotNull { it.folder.ifBlank { null } }.distinct().sorted() }
    var open by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf("") }
    Box {
        Chip(note.folder.ifBlank { "Folder" }, selected = note.folder.isNotBlank()) { open = true }
        QMenu(open, { open = false }) {
            QMenuItem("No folder", onClick = { onPick(""); open = false }, accent = note.folder.isBlank())
            folders.forEach { f -> QMenuItem(f, onClick = { onPick(f); open = false }, accent = f == note.folder) }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).width(200.dp)) {
                Field(making, { making = it }, placeholder = "New folder", onEnter = {
                    if (making.isNotBlank()) { onPick(making.trim()); making = ""; open = false }
                })
            }
        }
    }
}

@Composable
internal fun AddMenu(state: AppState, note: Note, settings: Settings, onAdded: (Attachment) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val mode = ImageMode.fromKey(settings.imageMode)
    Box {
        Chip("Add") { open = true }
        QMenu(open, { open = false }) {
            listOf(
                "Image" to { Attachments.choose("Add an image", listOf("png", "jpg", "jpeg", "gif", "bmp", "webp")) },
                "PDF" to { Attachments.choose("Add a PDF", listOf("pdf")) },
            ).forEach { (label, chooser) ->
                QMenuItem(label, onClick = {
                    open = false
                    chooser().forEach { f -> Attachments.add(note.id, f, mode)?.let(onAdded) }
                })
            }
            // A computer has no camera to hold over a page, so a scan starts from a
            // photograph you already have; the cropping and the PDF are the phone's.
            val gate = rememberGate()
            QMenuItem("Scan a document", premium = locked(com.quadrant.core.data.Feature.SCAN), onClick = scan@{
                open = false
                if (!gate(com.quadrant.core.data.Feature.SCAN)) return@scan
                val files = Attachments.choose("Pick a photograph of the page", listOf("png", "jpg", "jpeg", "webp", "bmp"))
                if (files.isEmpty()) return@scan
                state.scanning = DesktopScan(files, note.id, onAdded)
            })
            QMenuItem("Drawing", onClick = { open = false; state.drawingFor = note })
        }
    }
}

/**
 * Pictures in a note, drawn at the size the note asked for, with a line underneath.
 *
 * The same three sizes and the same captions as the phone: a note of photographs is only
 * worth keeping if you can still tell what you were looking at.
 */
@Composable
internal fun AttachmentStrip(state: AppState, note: Note, settings: Settings) {
    if (note.attachments.isEmpty()) return
    // An ink page's picture is drawn by the page itself, not again as a picture (7.7.8).
    val images = note.attachments.filter { it.isImage && it.name != InkStore.PICTURE }
    val files = note.attachments.filter { !it.isImage }

    fun replace(a: Attachment, next: Attachment) {
        state.run { state.content.updateNote(note.copy(attachments = note.attachments.map { if (it.name == a.name) next else it })) }
    }
    fun remove(a: Attachment) {
        Attachments.delete(note.id, a.name)
        state.run { state.content.updateNote(note.copy(attachments = note.attachments - a)) }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        images.forEach { a ->
            val picture = remember(note.id, a.name) {
                runCatching {
                    javax.imageio.ImageIO.read(Attachments.file(note.id, a.name)).toComposeImageBitmap()
                }.getOrNull()
            }
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth()) {
                    if (picture != null) {
                        androidx.compose.foundation.Image(
                            bitmap = picture,
                            contentDescription = a.caption.ifBlank { a.label.ifBlank { "Picture" } },
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .then(if (a.size <= 1) Modifier.width(180.dp).height(110.dp) else Modifier.fillMaxWidth().height(if (a.size >= 3) 340.dp else 200.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { if (a.isPdf) state.viewingPdf = Attachments.file(note.id, a.name) to a.label.ifBlank { a.name } else Attachments.open(note.id, a.name) },
                        )
                    } else {
                        Text("Missing picture: ${a.name}", color = TextMuted, fontSize = 11.sp)
                    }
                    Row(
                        Modifier.align(Alignment.TopEnd).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (a.size > 1) Chip("‹") { replace(a, a.copy(size = a.size - 1)) }
                        if (a.size < 3) Chip("›") { replace(a, a.copy(size = a.size + 1)) }
                        Chip("✕") { remove(a) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                var caption by remember(note.id, a.name) { mutableStateOf(a.caption) }
                Field(
                    caption, { caption = it },
                    placeholder = "Say what this is",
                    fontSize = 11,
                    modifier = Modifier.fillMaxWidth(),
                    onEnter = { replace(a, a.copy(caption = caption.trim())) },
                )
            }
        }
    }
    if (files.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        files.take(6).forEach { a ->
            Row(
                Modifier.clip(RoundedCornerShape(9.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(9.dp))
                    .clickable { if (a.isPdf) state.viewingPdf = Attachments.file(note.id, a.name) to a.label.ifBlank { a.name } else Attachments.open(note.id, a.name) }.padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (a.isPdf) "📄" else "🖼", fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Text(a.label.ifBlank { a.name }.take(22), color = TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Text(
                    "✕", color = TextMuted, fontSize = 10.sp,
                    modifier = Modifier.clickable {
                        Attachments.delete(note.id, a.name)
                        state.run { state.content.updateNote(note.copy(attachments = note.attachments - a)) }
                    },
                )
            }
        }
        if (files.size > 6) Text("+${files.size - 6}", color = TextMuted, fontSize = 11.sp)
    }
}

/** One deleted task or event: put it back, or let it go. */
@Composable
private fun TrashRow(state: AppState, title: String, detail: String, restore: suspend () -> Unit, forget: suspend () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextSecondary, fontSize = 12.5.sp, maxLines = 1)
            Text(detail, color = TextMuted, fontSize = 10.sp)
        }
        Chip("Put it back") { state.run { restore() } }
        Spacer(Modifier.width(6.dp))
        Chip("Delete") { state.run { forget() } }
    }
}

/**
 * A file kept in a folder on its own: no note wrapped around it.
 *
 * A picture shows itself, anything else wears its kind. Clicking opens it in whatever this
 * computer uses for that sort of file; the ⋯ renames it, files it elsewhere or removes it.
 */
@Composable
private fun FileCard(
    state: AppState,
    file: com.quadrant.core.data.StoredFile,
    folders: List<String>,
    inTrash: Boolean,
) {
    val (source, hovered) = rememberHover()
    val fill = hoverTint(hovered.value, Surface1, Surface2)
    // A PDF with a password wears a lock (7.6.7).
    val pdfLocked by androidx.compose.runtime.produceState(false, file.id, file.updatedAt) {
        value = file.isPdf && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PdfOps.looksLocked(Attachments.file("file-" + file.id, file.name)) }
    }
    val preview = remember(file.id, file.name) {
        if (!file.isImage) null
        else runCatching {
            javax.imageio.ImageIO.read(Attachments.file("file-" + file.id, file.name))?.toComposeImageBitmap()
        }.getOrNull()
    }
    Row(
        Modifier.width(250.dp).dragSource(Dragged("file", file.id, file.label), enabled = !inTrash).clip(RoundedCornerShape(12.dp)).background(fill)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .liftOnHover(lift = 1.01f, press = 0.995f, source = source)
            .clickable(interactionSource = source, indication = null) {
                if (!inTrash) { if (file.isPdf) state.viewingPdf = Attachments.file("file-" + file.id, file.name) to file.label.ifBlank { file.name } else Attachments.openFile(file) }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)).background(Surface3),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                androidx.compose.foundation.Image(
                    bitmap = preview,
                    contentDescription = file.label,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)),
                )
            } else {
                Text(if (file.isPdf) (if (pdfLocked) "🔒" else "📄") else "🗎", fontSize = 15.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(file.label, color = TextPrimary, fontSize = 12.5.sp, maxLines = 1)
            Text(
                (if (file.folder.isNotBlank()) file.folder + " · " else "") + sizeLabel(file.bytes),
                color = TextMuted, fontSize = 10.5.sp,
            )
        }
        if (inTrash) {
            MenuButton(
                "⋯",
                items = listOf(
                    "Put it back" to { state.run { state.content.restoreFile(file.id) }; state.say("File restored") },
                    "Delete for good" to {
                        state.ask(ConfirmSpec("Delete “${file.label}”?", "This cannot be undone.") {
                            Attachments.deleteFile(file)
                            state.run { state.content.forgetFile(file.id) }
                        })
                    },
                ),
            )
        } else {
            MenuButton(
                "⋯",
                items = buildList {
                    add("Open" to { if (file.isPdf) state.viewingPdf = Attachments.file("file-" + file.id, file.name) to file.label.ifBlank { file.name } else Attachments.openFile(file) })
                    // The desktop's Share (7.7.6): a copy saved anywhere, under the name it has here, not the one it came with.
                    add("Save a copy" to {
                        val ext = file.name.substringAfterLast('.', "")
                        val shown = file.label.ifBlank { file.name }.let { if (ext.isBlank() || it.endsWith(".$ext", true)) it else "$it.$ext" }
                        Attachments.chooseSave("Save a copy", shown)?.let { to ->
                            runCatching { Attachments.file("file-" + file.id, file.name).copyTo(to, overwrite = true) }
                                .onSuccess { state.say("Saved ${to.name}") }.onFailure { state.say("That copy couldn't be saved") }
                        }
                    })
                    add("Rename" to { state.renamingFile = file })
                    if (file.isPdf) add((if (pdfLocked) "Remove the password" else "Add a password") to { state.pdfPassword = file to pdfLocked })
                    folders.filter { it != file.folder }.forEach { f ->
                        add("Move to $f" to { state.run { state.content.moveFile(file.id, f) }; state.say("Moved to $f") })
                    }
                    if (file.folder.isNotBlank()) {
                        add("Take out of the folder" to { state.run { state.content.moveFile(file.id, "") } })
                    }
                    add("Delete" to { state.run { state.content.trashFile(file.id) }; state.say("${file.label} moved to the trash") })
                },
            )
        }
    }
}

/** Bytes, the way a person reads them. */
private fun sizeLabel(bytes: Long): String = when {
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1048576.0)
    bytes >= 1L shl 10 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** One field and a button: the shape of every "call this something" in the app. */
@Composable
private fun NameOverlay(
    title: String,
    initial: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    Overlay(onDismiss, width = 380) {
        Column {
            OverlayHeader(title, onDismiss)
            Spacer(Modifier.height(10.dp))
            Field(value, { value = it.take(60) }, placeholder = placeholder, modifier = Modifier.fillMaxWidth(), onEnter = { onDone(value.trim()) })
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Save") { onDone(value.trim()) }
                Chip("Cancel") { onDismiss() }
            }
        }
    }
}
