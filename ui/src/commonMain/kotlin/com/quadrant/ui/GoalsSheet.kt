package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Goal
import com.quadrant.core.data.Goals
import com.quadrant.core.data.Horizon
import com.quadrant.core.data.Task
import com.quadrant.core.time.*
import kotlinx.datetime.LocalDate

/**
 * Goals (7.21.0): the year, the quarter, the month and the week, each goal with how far along its
 * tasks are and the bigger goal it serves. Tasks link to a goal from the task sheet. The panel is the
 * same on the phone (in [GoalsSheet]) and the computer (in its own overlay).
 */
@Composable
fun GoalsPanel(goals: List<Goal>, tasks: List<Task>, onSave: (Goal) -> Unit, onTrash: (Goal) -> Unit) {
    val today = LocalDate.now()
    val now = Goals.current(goals, today)
    var draft by remember { mutableStateOf("") }
    var horizon by remember { mutableStateOf(Horizon.QUARTER) }
    var parent by remember { mutableStateOf<Goal?>(null) }
    var parentMenu by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Goal?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (now.isEmpty()) Text(
            "No goals yet. Start with one for this quarter, then link the tasks that move it from each task's sheet. Or tell Quado “my goal this quarter is to ship my portfolio”.",
            color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp,
        )
        Horizon.entries.forEach { h ->
            val these = now.filter { it.horizonOf == h }
            if (these.isEmpty()) return@forEach
            Text(h.label, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            these.forEach { g ->
                val serves = now.firstOrNull { it.id == g.parentId }?.title
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2)
                        .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).border(1.5.dp, Accent, CircleShape)
                            .clickable { onSave(g.copy(done = true)) }
                            .semantics { role = Role.Checkbox; stateDescription = "Not done" },
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            Goals.progress(g, goals, tasks) + (serves?.let { " · serves “$it”" } ?: ""),
                            color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconChip(QIcons.Close, "Remove goal") { asking = g }
                }
            }
        }

        // ---- a new goal ----
        Text("New goal", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        QField(value = draft, onValueChange = { draft = it }, placeholder = "Ship my portfolio", fontSize = 14, minHeight = 46, modifier = Modifier.fillMaxWidth())
        SegmentedBar(Horizon.entries.map { Seg(it.label.removePrefix("This ").replaceFirstChar { c -> c.uppercase() }) }, horizon.ordinal, { horizon = Horizon.entries[it]; parent = null })
        val bigger = now.filter { it.horizonOf.ordinal < horizon.ordinal }
        if (bigger.isNotEmpty()) Box {
            Text(
                parent?.let { "Serves “${it.title}”" } ?: "Serves a bigger goal? Pick one",
                color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { parentMenu = true }.padding(vertical = 6.dp),
            )
            QMenu(expanded = parentMenu, onDismissRequest = { parentMenu = false }) {
                QMenuItem("None", onClick = { parent = null; parentMenu = false })
                bigger.forEach { b -> QMenuItem(b.title, onClick = { parent = b; parentMenu = false }, sub = b.horizonOf.label) }
            }
        }
        QButton("Add goal", onClick = {
            val t = draft.trim()
            if (t.isNotEmpty()) {
                onSave(Goal(title = t, horizon = horizon.key, period = horizon.periodOf(today), parentId = parent?.id.orEmpty()))
                draft = ""; parent = null
            }
        }, modifier = Modifier.fillMaxWidth())
    }
    asking?.let { g ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Remove “${g.title}”?") },
            text = { Text("Its tasks stay where they are; they just stop pointing at it.") },
            confirmButton = { TextButton(onClick = { asking = null; onTrash(g) }) { Text("Remove", color = Danger) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Keep") } },
        )
    }
}

/** The phone's Goals: [GoalsPanel] in a sheet, opened from the matrix. */
@Composable
fun GoalsSheet(visible: Boolean, goals: List<Goal>, tasks: List<Task>, onSave: (Goal) -> Unit, onTrash: (Goal) -> Unit, onDismiss: () -> Unit) {
    BottomSheet(visible = visible, onDismiss = onDismiss) {
        Text("GOALS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text("Where it's all going", style = MaterialTheme.typography.titleLarge)
        Text("The year down to the week. Link tasks to a goal from their sheet.", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            GoalsPanel(goals, tasks, onSave, onTrash)
        }
    }
}

/** The task sheet's goal row: which running goal this task serves. */
@Composable
fun GoalPicker(goalId: String, goals: List<Goal>, onPick: (String) -> Unit) {
    val now = Goals.current(goals)
    if (now.isEmpty() && goalId.isBlank()) return
    var open by remember { mutableStateOf(false) }
    val picked = goals.firstOrNull { it.id == goalId }
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = true }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(QIcons.Star, null, tint = if (picked != null) Accent else TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(picked?.let { "Serves “${it.title}”" } ?: "Serves a goal?", color = if (picked != null) TextPrimary else TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        QMenu(expanded = open, onDismissRequest = { open = false }) {
            QMenuItem("No goal", onClick = { onPick(""); open = false })
            now.forEach { g -> QMenuItem(g.title, onClick = { onPick(g.id); open = false }, sub = g.horizonOf.label) }
        }
    }
}
