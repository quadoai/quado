package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.Tomorrow
import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Plan tomorrow (7.2.0): the evening ritual. What's left from today is sorted, tomorrow's
 * calendar is shown, and up to three tasks are picked as tomorrow's top three
 * ([com.quadrant.core.assist.Tomorrow]). Nothing changes until "Set tomorrow", which has an Undo.
 */
@Composable
fun PlanTomorrowSheet(
    visible: Boolean,
    tasks: List<Task>,
    events: List<Event>,
    onApply: (sorts: Map<String, Tomorrow.Sort>, picks: List<Task>) -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        val today = remember(visible) { LocalDate.now() }
        val left = remember(visible) { Tomorrow.leftovers(today, tasks) }
        val tomorrowEvents = remember(visible) { Tomorrow.events(today, events) }
        val choices = remember(visible) { Tomorrow.choices(today, tasks) }
        var sorts by remember(visible) { mutableStateOf(left.associate { it.id to Tomorrow.Sort.TOMORROW }) }
        var picks by remember(visible) { mutableStateOf(emptyList<String>()) }

        Row(verticalAlignment = Alignment.CenterVertically) {
            QuadoMark(spread = 0f, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text("PLAN TOMORROW", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Text(today.plusDays(1).dayOfWeek.fullName() + ", " + Dates.prettyIsoLong(today.plusDays(1).toString()), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
            if (left.isNotEmpty()) {
                Heading("Left from today", "${left.size}")
                left.forEach { t ->
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Surface2)
                            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(t.text, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (t.dueDate < today.toString()) Text("From ${Dates.prettyIso(t.dueDate)}", color = TextMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Tomorrow.Sort.entries.forEach { s ->
                                SortChip(s.label, selected = sorts[t.id] == s, danger = s == Tomorrow.Sort.DROP, modifier = Modifier.weight(1f)) { sorts = sorts + (t.id to s) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Heading("Tomorrow's calendar", if (tomorrowEvents.isEmpty()) "" else "${tomorrowEvents.size}")
            if (tomorrowEvents.isEmpty()) Text("Nothing booked yet.", color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(bottom = 10.dp))
            tomorrowEvents.take(8).forEach { e ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(if (e.allDay) "All day" else Dates.time12(e.time), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(78.dp))
                    Text(e.title, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(10.dp))
            Heading("Your top three", "${picks.size} of 3")
            Text("Pick what matters most. They go to Do first, due tomorrow.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            // A leftover marked Done or Drop isn't one to pick.
            val open = choices.filter { c -> sorts[c.id] != Tomorrow.Sort.DONE && sorts[c.id] != Tomorrow.Sort.DROP }
            if (open.isEmpty()) Text("No open tasks to pick from.", color = TextSecondary, fontSize = 13.5.sp)
            open.forEach { t ->
                val on = t.id in picks
                val full = picks.size >= 3 && !on
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !full) { picks = if (on) picks - t.id else picks + t.id }.padding(vertical = 6.dp),
                ) {
                    RoundCheck(on, taskTint(t.color, t.quadrant), onToggle = { if (!full) picks = if (on) picks - t.id else picks + t.id }, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.text, color = if (full) TextMuted else TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(com.quadrant.core.data.boxName(t.quadrant), t.dueDate.takeIf { it.isNotBlank() }?.let { Dates.prettyIso(it) }, t.deadline.takeIf { it.isNotBlank() }?.let { "deadline " + Dates.prettyIso(it) }).joinToString(" · "), color = TextMuted, fontSize = 11.5.sp)
                    }
                    if (on) Text("${picks.indexOf(t.id) + 1}", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QButton("Not now", onClick = onDismiss, primary = false, modifier = Modifier.weight(1f))
            QButton("Set tomorrow", onClick = { onApply(sorts, picks.mapNotNull { id -> choices.firstOrNull { it.id == id } }) }, modifier = Modifier.weight(1.4f))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Heading(text: String, count: String) {
    // The same emblem headers as Quado's answers (7.3.1).
    val (icon, tint) = when {
        text.startsWith("Left") -> QIcons.Matrix to com.quadrant.core.data.Quadrant.DO.color()
        text.startsWith("Tomorrow") -> QIcons.Event to com.quadrant.core.data.Quadrant.SCHEDULE.color()
        else -> QIcons.Flame to Accent
    }
    Box(Modifier.padding(top = 6.dp, bottom = 8.dp)) {
        EmblemHeader(icon, text, tint) { if (count.isNotBlank()) Text(count, color = TextMuted, fontSize = 12.5.sp) }
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, danger: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (danger) Danger else Accent
    Text(
        label, fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) tint else TextSecondary, maxLines = 1,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.drawnOutline(selected, RoundedCornerShape(10.dp), tint, 1.5.dp).clip(RoundedCornerShape(10.dp))
            .background(eased(if (selected) tint.copy(alpha = 0.14f) else Surface3))
            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(vertical = 7.dp),
    )
}
