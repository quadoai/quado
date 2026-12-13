package com.quadrant.ui

import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import com.quadrant.core.time.Dates
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Note
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.Quadrant

private val TAG = Regex("""(?<![\w#])#([\p{L}\p{N}_-]{2,30})""")

/** #tags written anywhere in a note's body. */
fun Note.tags(): List<String> = TAG.findAll(body).map { it.groupValues[1].lowercase() }.distinct().toList()

private enum class Sort(val label: String) { EDITED("Edited"), TITLE("Title"), FOLDER("Folder"), SIZE("Longest") }

/**
 * Search: one box over everything but settings. Tasks, events and files (PDFs and all) that match
 * come first; then notes by title, body, folder and #tags, with filters for folder, tag,
 * attachments and checklists, four sorts, and results grouped by folder so a body of work reads
 * as a body of work. The Files chip lists every file even with nothing typed. The whole page is
 * one list, so it scrolls from anywhere on it (7.18.1).
 */
@Composable
fun ResearchView(
    notes: List<Note>,
    onOpen: (Note) -> Unit,
    /** Everything else search reaches (7.18.1, the user: "search everything else in the app, except settings"). */
    tasks: List<com.quadrant.core.data.Task> = emptyList(),
    events: List<com.quadrant.core.data.Event> = emptyList(),
    files: List<com.quadrant.core.data.StoredFile> = emptyList(),
    onOpenTask: (com.quadrant.core.data.Task) -> Unit = {},
    onOpenEvent: (com.quadrant.core.data.Event) -> Unit = {},
    onOpenFile: (com.quadrant.core.data.StoredFile) -> Unit = {},
    saved: List<com.quadrant.core.data.SavedFilter> = emptyList(),
    onSaveFilter: (com.quadrant.core.data.SavedFilter) -> Unit = {},
    onDeleteFilter: (String) -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Sort.EDITED.name) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyAttached by rememberSaveable { mutableStateOf(false) }
    var onlyChecklists by rememberSaveable { mutableStateOf(false) }
    var showFiles by rememberSaveable { mutableStateOf(false) }

    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val anyFilter = query.isNotBlank() || folder != null || tag != null || onlyAttached || onlyChecklists || sort != Sort.EDITED.name
    fun apply(f: com.quadrant.core.data.SavedFilter) {
        query = f.query; folder = f.folder.ifBlank { null }; tag = f.tag.ifBlank { null }
        onlyAttached = f.attachments; onlyChecklists = f.checklists; sort = f.sort
    }
    val live = remember(notes) { notes.filter { !it.inTrash } }
    val folders = remember(live) { live.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted() }
    val tags = remember(live) { live.flatMap { it.tags() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }

    val results = remember(live, query, sort, folder, tag, onlyAttached, onlyChecklists) {
        val q = query.trim().lowercase()
        live.filter { n ->
            (q.isBlank() || n.title.lowercase().contains(q) || n.body.lowercase().contains(q) || n.folder.lowercase().contains(q) || n.tags().any { it.contains(q.removePrefix("#")) }) &&
                (folder == null || n.folder == folder) &&
                (tag == null || tag in n.tags()) &&
                (!onlyAttached || n.attachments.isNotEmpty()) &&
                (!onlyChecklists || n.hasChecklist)
        }.let { list ->
            when (Sort.valueOf(sort)) {
                Sort.EDITED -> list.sortedByDescending { it.updatedAt }
                Sort.TITLE -> list.sortedBy { it.title.ifBlank { "~" }.lowercase() }
                Sort.FOLDER -> list.sortedWith(compareBy({ it.folder.ifBlank { "~" }.lowercase() }, { -it.updatedAt }))
                Sort.SIZE -> list.sortedByDescending { it.body.length + it.attachments.size * 500 }
            }
        }
    }
    val q = query.trim().lowercase()
    fun hit(vararg fields: String) = fields.any { it.lowercase().contains(q) }
    val taskHits = remember(tasks, q) {
        if (q.isBlank()) emptyList()
        else tasks.filter { it.trashedAt == 0L && hit(it.text, it.description, it.location, *it.subtasks.map { s -> s.text }.toTypedArray()) }
            .sortedWith(compareBy({ it.done }, { it.dueDate.ifBlank { "~" } }))
    }
    val eventHits = remember(events, q) {
        if (q.isBlank()) emptyList()
        else events.filter { it.trashedAt == 0L && !it.isGenerated && hit(it.title, it.location, it.notes) }.sortedByDescending { it.date }
    }
    val fileHits = remember(files, q, showFiles) {
        files.filter { !it.inTrash && (if (q.isBlank()) showFiles else hit(it.label, it.name, it.folder)) }.sortedByDescending { it.updatedAt }
    }
    val grouped = remember(results, sort) {
        if (Sort.valueOf(sort) == Sort.FOLDER) results.groupBy { it.folder.ifBlank { "No folder" } }.toList()
        else listOf("" to results)
    }

    if (naming) NameFilterDialog(
        suggested = listOfNotNull(tag?.let { "#$it" }, folder, query.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { "My filter" },
        onDismiss = { naming = false },
        onSave = { n ->
            onSaveFilter(com.quadrant.core.data.SavedFilter(n, query, folder.orEmpty(), tag.orEmpty(), onlyAttached, onlyChecklists, sort))
            naming = false
        },
    )
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Forget \u201c$n\u201d?", style = androidx.compose.material3.MaterialTheme.typography.titleLarge) },
            confirmButton = { TextButton(onClick = { onDeleteFilter(n); deleting = null }) { Text("Forget", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep", color = TextSecondary) } },
        )
    }
    val chipIcon = Modifier.size(14.dp)
    // One list for the whole page: the box, the filters and the results all scroll together.
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp)) {
        item(key = "box") {
            QField(
                value = query, onValueChange = { query = it }, placeholder = "Search tasks, events, notes, files",
                fontSize = 15, minHeight = 46, imeAction = ImeAction.Search,
                leading = { Icon(QIcons.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "filters") {
            Column {
                // Saved filters: one tap brings a whole set of choices back; hold one to delete it.
                if (saved.isNotEmpty() || anyFilter) {
                    Spacer(Modifier.height(8.dp))
                    ChipRow {
                        saved.forEach { f ->
                            ChoiceChip(label = f.name, selected = false, onClick = { apply(f) }, onLongClick = { deleting = f.name },
                                leading = { Icon(QIcons.Bookmark, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                        }
                        if (anyFilter) ChoiceChip(label = "Save this filter", selected = false, onClick = { naming = true }, accent = Accent)
                    }
                }
                Spacer(Modifier.height(8.dp))
                SegmentedBar(Sort.entries.map { Seg(it.label) }, Sort.entries.indexOfFirst { it.name == sort }, { sort = Sort.entries[it].name })
                Spacer(Modifier.height(6.dp))
                // Filters that combine stay chips: a bar is for one choice.
                ChipRow {
                    if (files.any { !it.inTrash }) ChoiceChip(label = "Files", selected = showFiles, onClick = { showFiles = !showFiles }, leading = { Icon(QIcons.Pdf, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                    ChoiceChip(label = "Attachments", selected = onlyAttached, onClick = { onlyAttached = !onlyAttached }, leading = { Icon(QIcons.Attach, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                    ChoiceChip(label = "Checklists", selected = onlyChecklists, onClick = { onlyChecklists = !onlyChecklists }, leading = { Icon(QIcons.Checklist, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                }
                if (folders.isNotEmpty() || tags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    ChipRow {
                        folders.forEach { f ->
                            ChoiceChip(label = f, selected = folder == f, onClick = { folder = if (folder == f) null else f }, leading = { Icon(QIcons.Folder, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                        }
                        tags.take(20).forEach { t ->
                            ChoiceChip(label = "#$t", selected = tag == t, onClick = { tag = if (tag == t) null else t }, leading = { Icon(QIcons.Tag, contentDescription = null, tint = TextSecondary, modifier = chipIcon) })
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                val found = buildList {
                    if (taskHits.isNotEmpty()) add("${taskHits.size} ${if (taskHits.size == 1) "task" else "tasks"}")
                    if (eventHits.isNotEmpty()) add("${eventHits.size} ${if (eventHits.size == 1) "event" else "events"}")
                    if (fileHits.isNotEmpty()) add("${fileHits.size} ${if (fileHits.size == 1) "file" else "files"}")
                    add("${results.size} of ${live.size} notes")
                }
                Text(
                    found.joinToString(" · ") + (if (tags.isNotEmpty()) " · ${tags.size} tags" else "") + (if (folders.isNotEmpty()) " · ${folders.size} folders" else ""),
                    color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
        if (taskHits.isNotEmpty()) {
            item(key = "h-tasks") { SearchHead(QIcons.Check, "Tasks", taskHits.size) }
            items(taskHits, key = { "t-" + it.id }) { t ->
                val box = Quadrant.entries.firstOrNull { it.id == t.quadrant }
                val sub = listOfNotNull(
                    box?.title ?: "To do list".takeIf { t.quadrant == com.quadrant.core.data.TODO_LIST },
                    t.dueDate.takeIf { it.isNotBlank() }?.let { Dates.prettyIso(it) + (if (t.dueTime.isNotBlank()) " " + Dates.time12(t.dueTime) else "") },
                    t.location.takeIf { it.isNotBlank() },
                    "done".takeIf { t.done },
                ).joinToString(" · ")
                SearchRow(t.text, sub, dot = box?.color(), struck = t.done) { onOpenTask(t) }
            }
        }
        if (eventHits.isNotEmpty()) {
            item(key = "h-events") { SearchHead(QIcons.Calendar, "Events", eventHits.size) }
            items(eventHits, key = { "e-" + it.id }) { e ->
                val sub = listOfNotNull(Dates.prettyIso(e.date) + (if (e.time.isNotBlank()) " " + Dates.time12(e.time) else ""), e.location.takeIf { it.isNotBlank() }).joinToString(" · ")
                SearchRow(e.title.ifBlank { "Untitled" }, sub) { onOpenEvent(e) }
            }
        }
        if (fileHits.isNotEmpty()) {
            item(key = "h-files") { SearchHead(QIcons.Pdf, "Files", fileHits.size) }
            items(fileHits, key = { "f-" + it.id }) { f ->
                val kind = when { f.isPdf -> "PDF"; f.isImage -> "Picture"; else -> f.name.substringAfterLast('.', "File").uppercase() }
                val sub = listOfNotNull(kind, f.folder.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.Folders.name(it) }, Dates.relative(f.updatedAt)).joinToString(" · ")
                SearchRow(f.label.ifBlank { f.name }, sub) { onOpenFile(f) }
            }
        }
        if (results.isNotEmpty() && (taskHits.isNotEmpty() || eventHits.isNotEmpty() || fileHits.isNotEmpty())) {
            item(key = "h-notes") { SearchHead(QIcons.Note, "Notes", results.size) }
        }
        if (results.isEmpty() && taskHits.isEmpty() && eventHits.isEmpty() && fileHits.isEmpty()) {
            item(key = "empty") {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing matches", color = TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("Write #tags in a note's text to sort by them here.", color = TextMuted, fontSize = 13.sp)
                }
            }
        }
        grouped.forEach { (head, list) ->
            if (head.isNotBlank()) item(key = "fh-$head") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp, start = 4.dp)) {
                    Icon(QIcons.Folder, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(head, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${list.size}", color = TextMuted, fontSize = 12.sp)
                }
            }
            items(list, key = { it.id }) { n -> Glide {
                val tint = TaskColor.fromKey(n.color).takeIf { it != TaskColor.NONE }?.color()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface1)
                        .border(1.dp, tint?.copy(alpha = 0.4f) ?: BorderColor, RoundedCornerShape(14.dp))
                        .clickable { onOpen(n) }
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tint != null) { Box(Modifier.size(8.dp).background(tint, CircleShape)); Spacer(Modifier.width(8.dp)) }
                        Text(n.title.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Dates.relative(n.updatedAt), color = TextMuted, fontSize = 11.sp)
                    }
                    val snippet = snippet(n, query)
                    if (snippet.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(snippet, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                    }
                    val meta = buildList {
                        if (n.folder.isNotBlank() && head.isBlank()) add(n.folder)
                        n.tags().take(4).forEach { add("#$it") }
                        if (n.attachments.isNotEmpty()) add("${n.attachments.size} attached")
                        if (n.hasChecklist) add("checklist")
                    }
                    if (meta.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(meta.joinToString(" · "), color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } }
        }
    }
}

@Composable
private fun SearchHead(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp)) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text("$count", color = TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun SearchRow(title: String, sub: String, dot: androidx.compose.ui.graphics.Color? = null, struck: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) { Box(Modifier.size(8.dp).background(dot, CircleShape)); Spacer(Modifier.width(8.dp)) }
            Text(title, color = if (struck) TextMuted else TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
        }
        if (sub.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(sub, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NameFilterDialog(suggested: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(suggested) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text("Save this filter", style = androidx.compose.material3.MaterialTheme.typography.titleLarge) },
        text = { QField(name, { name = it.take(30) }, "Name, e.g. Uni reading", fontSize = 15, minHeight = 46, modifier = Modifier.fillMaxWidth(), autoFocus = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text("Save", color = if (name.isNotBlank()) Accent else TextMuted, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

/** The line around the first match, or the first non-empty line. */
private fun snippet(n: Note, query: String): String {
    val q = query.trim().lowercase()
    val lines = n.body.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
    if (q.isBlank()) return lines.firstOrNull().orEmpty()
    val hit = lines.firstOrNull { it.lowercase().contains(q) } ?: return lines.firstOrNull().orEmpty()
    val i = hit.lowercase().indexOf(q)
    val start = (i - 40).coerceAtLeast(0)
    return (if (start > 0) "…" else "") + hit.substring(start).take(160)
}
