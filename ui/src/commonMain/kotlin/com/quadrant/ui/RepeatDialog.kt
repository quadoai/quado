package com.quadrant.ui


import com.quadrant.core.time.Dates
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Repeat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** The pieces of a custom rule the dialog edits; the editor folds them back into the Event. */
data class RepeatRule(
    val base: Repeat,
    val every: Int,
    val days: List<Int>,
    val until: LocalDate?,
    val count: Int,
)

/**
 * "Repeats every N day/week/month/year", the weekdays for a weekly rule, and how the series
 * ends. Same shape as the calendar apps people already know, drawn in the app's own style.
 */
@Composable
fun CustomRepeatDialog(
    initial: RepeatRule,
    startDate: LocalDate,
    onDone: (RepeatRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var every by remember { mutableStateOf(initial.every.coerceAtLeast(1).toString()) }
    var base by remember { mutableStateOf(if (initial.base == Repeat.NONE || initial.base == Repeat.WEEKDAYS) Repeat.WEEKLY else initial.base) }
    var days by remember { mutableStateOf(initial.days.ifEmpty { listOf(startDate.dayOfWeek.value) }.toSet()) }
    var endMode by remember { mutableStateOf(when { initial.count > 0 -> 2; initial.until != null -> 1; else -> 0 }) }
    var until by remember { mutableStateOf(initial.until ?: startDate.plusMonths(3)) }
    var count by remember { mutableStateOf(initial.count.takeIf { it > 0 }?.toString() ?: "10") }
    var pickUntil by remember { mutableStateOf(false) }

    val everyN = every.toIntOrNull()?.coerceIn(1, 99) ?: 1
    val countN = count.toIntOrNull()?.coerceIn(1, 999) ?: 1

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Custom repeat", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                SectionLabel("Repeats every")
                Spacer(Modifier.height(6.dp))
                QField(
                    value = every,
                    onValueChange = { v -> every = v.filter { it.isDigit() }.take(2) },
                    placeholder = "1",
                    fontSize = 16,
                    minHeight = 46,
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                    modifier = Modifier.width(88.dp),
                )
                Spacer(Modifier.height(8.dp))
                val units = listOf(Repeat.DAILY to "day", Repeat.WEEKLY to "week", Repeat.MONTHLY to "month", Repeat.YEARLY to "year")
                SegmentedBar(units.map { (_, l) -> Seg(if (everyN == 1) l else "${l}s") }, units.indexOfFirst { it.first == base }, { base = units[it].first })

                if (base == Repeat.WEEKLY) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel("On")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        // Monday-first, matching the calendar grid.
                        DayOfWeek.entries.forEach { dow ->
                            val on = dow.value in days
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .drawnOutline(on, CircleShape, width = 1.6.dp)
                                    .clip(CircleShape)
                                    .background(eased(if (on) Accent.copy(alpha = 0.18f) else Surface2))
                                    .border(1.dp, BorderColor, CircleShape)
                                    .clickable {
                                        // Keep at least one day selected.
                                        days = if (on && days.size > 1) days - dow.value else days + dow.value
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    dow.letter(),
                                    color = if (on) TextPrimary else TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel("Ends")
                Spacer(Modifier.height(4.dp))
                EndOption(selected = endMode == 0, label = "Never", onClick = { endMode = 0 })
                EndOption(
                    selected = endMode == 1,
                    label = "On " + Dates.prettyIsoLong(Dates.iso(until)),
                    onClick = { endMode = 1; pickUntil = true },
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { endMode = 2 }.padding(vertical = 6.dp)) {
                    RadioDot(endMode == 2)
                    Spacer(Modifier.width(12.dp))
                    Text("After", color = TextPrimary, fontSize = 14.5.sp)
                    Spacer(Modifier.width(10.dp))
                    QField(
                        value = count,
                        onValueChange = { v -> count = v.filter { it.isDigit() }.take(3); endMode = 2 },
                        placeholder = "10",
                        fontSize = 14,
                        minHeight = 40,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        modifier = Modifier.width(64.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("times", color = TextPrimary, fontSize = 14.5.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDone(
                    RepeatRule(
                        base = base,
                        every = everyN,
                        days = if (base == Repeat.WEEKLY) days.sorted() else emptyList(),
                        until = if (endMode == 1) until else null,
                        count = if (endMode == 2) countN else 0,
                    )
                )
                onDismiss()
            }) { Text("Done", color = Accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )

    if (pickUntil) QDatePickerDialog(initial = until, onDismiss = { pickUntil = false }, onPick = { until = it; endMode = 1 })
}

@Composable
private fun EndOption(selected: Boolean, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
    ) {
        RadioDot(selected)
        Spacer(Modifier.width(12.dp))
        Text(label, color = TextPrimary, fontSize = 14.5.sp)
    }
}
