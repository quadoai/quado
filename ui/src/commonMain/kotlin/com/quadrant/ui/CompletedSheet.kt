package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Completed
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Everything you have finished, with the day you finished it and the box it was in.
 *
 * Filters by when (today, this week, this month, all time), by box, and by words; each row
 * puts a task back on the board with one tap. Clearing sends what is shown to the trash, where
 * it can still be recovered — finishing something should never be a way to lose it.
 */
@Composable
fun CompletedSheet(
    visible: Boolean,
    tasks: List<Task>,
    onRestore: (Task) -> Unit,
    onDelete: (Task) -> Unit,
    onClear: (List<Task>) -> Unit,
    onDismiss: () -> Unit,
) {
    var period by remember { mutableStateOf(Completed.Period.WEEK) }
    var quadrant by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    // Each opening starts from every box and no search; the time span is kept.
    androidx.compose.runtime.LaunchedEffect(visible) { if (visible) { quadrant = null; query = "" } }
    val today = LocalDate.now()
    val shown = remember(tasks, period, quadrant, query) { Completed.filter(tasks, period, quadrant, query, today) }
    val total = remember(tasks) { Completed.all(tasks).size }

    BottomSheet(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("FINISHED", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Text("Completed", style = MaterialTheme.typography.titleLarge)
            }
            Text("${shown.size} of $total", color = TextMuted, fontSize = 12.5.sp)
        }
        Spacer(Modifier.height(12.dp))
        QField(value = query, onValueChange = { query = it }, placeholder = "Search what you finished", fontSize = 14, minHeight = 44, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        val periods = Completed.Period.entries
        SegmentedBar(periods.map { Seg(it.label) }, periods.indexOf(period), { period = periods[it] })
        Spacer(Modifier.height(6.dp))
        val boxes = listOf<String?>(null) + Quadrant.entries.map { it.id } + com.quadrant.core.data.TODO_LIST
        SegmentedBar(
            boxes.map { id -> if (id == null) Seg("Every box") else if (id == com.quadrant.core.data.TODO_LIST) Seg("To do list", dot = TodoTint) else Quadrant.fromId(id).let { Seg(it.title, dot = it.color()) } },
            boxes.indexOf(quadrant),
            { quadrant = boxes[it] },
            scroll = true,
        )
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) {
            Text(
                if (total == 0) "Nothing finished yet. Tick a task and it lands here." else "Nothing finished that matches. Try a wider time or another box.",
                color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 18.dp),
            )
        } else {
            // Grouped by the day it was finished, newest first.
            val groups = shown.groupBy { Completed.dayOf(it) }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                groups.forEach { (day, list) ->
                    item(key = "d-$day") { Glide {
                        Text(
                            when {
                                day == null -> "Earlier"
                                day == today -> "Today"
                                day == today.minusDays(1) -> "Yesterday"
                                else -> Dates.prettyIsoLong(day.toString())
                            }.uppercase(),
                            style = MaterialTheme.typography.labelSmall, color = TextMuted,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                        )
                    } }
                    items(list, key = { it.id }) { t -> Glide { CompletedRow(t, onRestore, onDelete) } }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Clear ${if (shown.size == 1) "this one" else "these ${shown.size}"}",
                color = Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { confirmClear = true }.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Clear ${shown.size} finished?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("They go to the trash, where they wait before going for good. Your figures in Performance stay as they are.", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { onClear(shown); confirmClear = false }) { Text("Clear", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep them", color = TextSecondary) } },
        )
    }
}

@Composable
private fun CompletedRow(task: Task, onRestore: (Task) -> Unit, onDelete: (Task) -> Unit) {
    val q = Quadrant.fromId(task.quadrant)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(vertical = 8.dp),
    ) {
        Box(Modifier.size(9.dp).background(taskTint(task.color, task.quadrant), CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(task.text.ifBlank { "Untitled" }, color = TextSecondary, fontSize = 14.5.sp, textDecoration = TextDecoration.LineThrough, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val time = task.completedAt.takeIf { it > 0 }?.let {
                dateTimeOfMillis(it).toLocalTime().toString().take(5)
            }
            Text(
                listOfNotNull(com.quadrant.core.data.boxName(task.quadrant), time?.let { "finished ${Dates.time12(it)}" }, task.dueDate.takeIf { it.isNotBlank() }?.let { "was due ${Dates.prettyIso(it)}" }).joinToString(" · "),
                color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "Restore",
            color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onRestore(task) }.padding(horizontal = 10.dp, vertical = 8.dp),
        )
        IconChip(QIcons.Trash, "Delete", onClick = { onDelete(task) })
    }
}
