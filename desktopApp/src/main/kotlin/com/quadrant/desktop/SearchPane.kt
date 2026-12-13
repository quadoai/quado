package com.quadrant.desktop

import com.quadrant.ui.*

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Note
import com.quadrant.core.data.SavedFilter
import com.quadrant.core.data.Settings
import com.quadrant.core.time.Dates

/**
 * One search across everything: notes, tasks and events at once. The filters are the phone's
 * Search filters, and a set of them can be kept as a chip to come back to.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchPane(state: AppState, settings: Settings) {
    val notes by state.content.notes.collectAsState(emptyList())
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    var filter by remember { mutableStateOf(SavedFilter(name = "", query = "")) }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val gate = rememberGate()
    val folders = remember(notes) { notes.mapNotNull { it.folder.ifBlank { null } }.distinct().sorted() }
    val tags = remember(notes) {
        Regex("""#(\w+)""").findAll(notes.joinToString(" ") { it.title + " " + it.body }).map { it.groupValues[1] }.distinct().sorted().toList()
    }

    val q = filter.query.trim()
    val matchedNotes = remember(notes, filter) {
        notes.asSequence()
            .filter { q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true) }
            .filter { filter.folder.isBlank() || it.folder == filter.folder }
            .filter { filter.tag.isBlank() || (it.title + it.body).contains("#" + filter.tag, true) }
            .filter { !filter.attachments || it.attachments.isNotEmpty() }
            .filter { !filter.checklists || it.hasChecklist }
            .sortedWith(if (filter.sort == "TITLE") compareBy { it.title.lowercase() } else compareByDescending { it.updatedAt })
            .toList()
    }
    val matchedTasks = remember(tasks, q) { if (q.isBlank()) emptyList() else tasks.filter { it.text.contains(q, true) || it.description.contains(q, true) } }
    val matchedEvents = remember(events, q) { if (q.isBlank()) emptyList() else events.filter { it.title.contains(q, true) || it.notes.contains(q, true) || it.location.contains(q, true) } }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        PaneHeader("Search", "${matchedNotes.size} notes · ${matchedTasks.size} tasks · ${matchedEvents.size} events") {
            Chip("Save this search") {
                if (gate(Feature.RESEARCH)) { naming = true; name = "" }
            }
        }
        Field(filter.query, { filter = filter.copy(query = it) }, placeholder = "Search everything", modifier = Modifier.fillMaxWidth(), fontSize = 14)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("With files", selected = filter.attachments) { filter = filter.copy(attachments = !filter.attachments) }
            Chip("With checklists", selected = filter.checklists) { filter = filter.copy(checklists = !filter.checklists) }
            Chip(if (filter.sort == "TITLE") "By title" else "Newest first") { filter = filter.copy(sort = if (filter.sort == "TITLE") "EDITED" else "TITLE") }
            folders.forEach { f -> Chip(f, selected = filter.folder == f) { filter = filter.copy(folder = if (filter.folder == f) "" else f) } }
            tags.take(12).forEach { t -> Chip("#$t", selected = filter.tag == t) { filter = filter.copy(tag = if (filter.tag == t) "" else t) } }
        }
        if (settings.savedFilters.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SectionTitle("Saved")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                settings.savedFilters.forEachIndexed { i, f ->
                    StaggerSide(i) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Chip(f.name, selected = filter.name == f.name) { filter = f }
                        Text(
                            "✕", color = TextMuted, fontSize = 10.sp,
                            modifier = Modifier.clickable {
                                state.run { state.content.editSettings { s -> s.copy(savedFilters = s.savedFilters.filterNot { it.name == f.name }) } }
                            }.padding(start = 3.dp),
                        )
                    }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxSize(), padding = 12) {
            if (matchedNotes.isEmpty() && matchedTasks.isEmpty() && matchedEvents.isEmpty()) {
                Empty(if (q.isBlank() && filter.folder.isBlank() && filter.tag.isBlank()) "Type to search across your notes, tasks and events." else "Nothing matches.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (matchedTasks.isNotEmpty()) {
                        item { SectionTitle("Tasks"); Spacer(Modifier.height(4.dp)) }
                        itemsIndexed(matchedTasks, key = { _, t -> "t" + t.id }) { i, t -> Glide { Stagger(i) { TaskRow(state, t, showQuadrant = true) } } }
                    }
                    if (matchedEvents.isNotEmpty()) {
                        item { Spacer(Modifier.height(10.dp)); SectionTitle("Events"); Spacer(Modifier.height(4.dp)) }
                        itemsIndexed(matchedEvents, key = { _, e -> "e" + e.id }) { _, ev -> Glide {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                                    .clickable { state.open(EventEdit(ev, ev.date)) }.padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(eventTint(ev.color)))
                                Spacer(Modifier.width(9.dp))
                                Column {
                                    Text(ev.title, color = TextPrimary, fontSize = 12.5.sp)
                                    Text("${Dates.prettyIso(ev.date)} · ${if (ev.allDay) "All day" else Dates.timeShort(ev.time)}", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                        } }
                    }
                    if (matchedNotes.isNotEmpty()) {
                        item { Spacer(Modifier.height(10.dp)); SectionTitle("Notes"); Spacer(Modifier.height(4.dp)) }
                        itemsIndexed(matchedNotes, key = { _, n -> "n" + n.id }) { i, n -> Glide { Stagger(i) { SearchNoteRow(state, n, q) } } }
                    }
                }
            }
        }
    }

    if (naming) {
        Overlay({ naming = false }, width = 380) {
            Column {
                OverlayHeader("Keep this search", { naming = false })
                Spacer(Modifier.height(10.dp))
                Field(name, { name = it }, placeholder = "Call it something", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    Chip("Cancel") { naming = false }
                    Spacer(Modifier.width(8.dp))
                    Btn("Save", enabled = name.isNotBlank()) {
                        val saved = filter.copy(name = name.trim())
                        state.run { state.content.editSettings { s -> s.copy(savedFilters = s.savedFilters.filterNot { it.name == saved.name } + saved) } }
                        filter = saved
                        naming = false
                        state.say("Saved")
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchNoteRow(state: AppState, note: Note, query: String) {
    val line = remember(note, query) {
        if (query.isBlank()) note.body.lineSequence().firstOrNull().orEmpty()
        else note.body.lineSequence().firstOrNull { it.contains(query, true) } ?: note.body.lineSequence().firstOrNull().orEmpty()
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { state.edit(note) }.padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(note.title.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(Dates.relative(note.updatedAt), color = TextMuted, fontSize = 10.sp)
        }
        if (line.isNotBlank()) Text(line.take(120).replace("[ ] ", "○ ").replace("[x] ", "● "), color = TextSecondary, fontSize = 11.sp, maxLines = 1)
    }
}
