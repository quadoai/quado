package com.quadrant.desktop

import com.quadrant.ui.*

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
import androidx.compose.ui.input.pointer.pointerHoverIcon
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
 * Everything finished, with the day it was done and the box it was in — the phone's
 * Completed sheet as a panel. Filters by when, by box and by words; each row can go back
 * on the board, or to the trash.
 */
@Composable
fun CompletedOverlay(state: AppState, onClose: () -> Unit) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    var period by remember { mutableStateOf(Completed.Period.WEEK) }
    var quadrant by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val today = LocalDate.now()
    val shown = Completed.filter(tasks, period, quadrant, query, today)
    val total = Completed.all(tasks).size

    Overlay(onClose, width = 620) {
        Column {
            OverlayHeader("Completed", onClose) {
                Text("${shown.size} of $total", color = TextMuted, fontSize = 11.5.sp, fontFamily = Mono)
            }
            Spacer(Modifier.height(12.dp))
            Field(query, { query = it }, placeholder = "Search what you finished", modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            SegmentedBar(Completed.Period.entries.map { Seg(it.label) }, Completed.Period.entries.indexOf(period), { period = Completed.Period.entries[it] })
            Spacer(Modifier.height(6.dp))
            val boxes = listOf<String?>(null) + Quadrant.entries.map { it.id }
            SegmentedBar(
                boxes.map { id -> if (id == null) Seg("Every box") else Quadrant.fromId(id).let { Seg(it.title, dot = it.color()) } },
                boxes.indexOf(quadrant), { quadrant = boxes[it] },
            )
            Spacer(Modifier.height(12.dp))
            if (shown.isEmpty()) {
                Empty(if (total == 0) "Nothing finished yet. Tick a task and it lands here." else "Nothing finished that matches. Try a wider time or another box.")
            } else {
                val groups = shown.groupBy { Completed.dayOf(it) }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    groups.forEach { (day, list) ->
                        item(key = "d-$day") { Glide {
                            Marker(
                                when {
                                    day == null -> "Earlier"
                                    day == today -> "Today"
                                    day == today.minusDays(1) -> "Yesterday"
                                    else -> Dates.prettyIsoLong(day.toString())
                                },
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            )
                        } }
                        items(list, key = { it.id }) { t -> Glide { DoneRow(state, t) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    Spacer(Modifier.weight(1f))
                    Chip("Clear ${if (shown.size == 1) "this one" else "these ${shown.size}"}") {
                        val ids = shown.map { it.id }.toSet()
                        state.ask(
                            ConfirmSpec(
                                "Clear ${ids.size} finished?",
                                "They go to the trash, where they wait before going for good. Your figures in Performance stay as they are.",
                                "Clear",
                            ) {
                                state.run { ids.forEach { state.content.trashTask(it) } }
                                state.say("Cleared ${ids.size} finished", undo = { state.run { ids.forEach { state.content.restoreTask(it) } } })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DoneRow(state: AppState, task: Task) {
    val q = Quadrant.fromId(task.quadrant)
    val (source, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (hovered.value) Surface2 else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(interactionSource = source, indication = null) {}
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(taskTint(task.color, task.quadrant)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(task.text.ifBlank { "Untitled" }, color = TextSecondary, fontSize = 13.sp, textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val time = task.completedAt.takeIf { it > 0 }?.let {
                dateTimeOfMillis(it).time.toString().take(5)
            }
            Text(
                listOfNotNull(q.title, time?.let { "finished ${Dates.time12(it)}" }, task.dueDate.takeIf { it.isNotBlank() }?.let { "was due ${Dates.prettyIso(it)}" }).joinToString(" · "),
                color = TextMuted, fontSize = 11.sp, maxLines = 1,
            )
        }
        Chip("Restore") {
            state.run { state.content.toggleTask(task.id) }
            state.say("Back in ${q.title}", undo = { state.run { state.content.toggleTask(task.id) } })
        }
        Spacer(Modifier.width(6.dp))
        Chip("Delete") {
            state.run { state.content.trashTask(task.id) }
            state.say("Moved to the trash", undo = { state.run { state.content.restoreTask(task.id) } })
        }
    }
}
