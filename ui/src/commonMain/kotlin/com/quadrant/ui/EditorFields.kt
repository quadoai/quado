package com.quadrant.ui


import com.quadrant.core.time.Dates
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Reminder

/**
 * Duration presets offered as chips. Deliberately short — "Custom" reaches everything else,
 * which keeps the editors from turning into a wall of options.
 */
val DurationOptions = listOf(15, 30, 60, 120)

/** The units the custom-minutes dialog offers, largest divisor first when seeding. */
private enum class MinuteUnit(val label: String, val minutes: Int) {
    MINUTES("Minutes", 1),
    HOURS("Hours", 60),
    DAYS("Days", 1440),
}

/**
 * Numeric entry for a minute count, expressed in whichever unit suits the value.
 * Shared by durations and reminder offsets so both feel the same.
 */
@Composable
fun CustomMinutesDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    // Seed in the largest unit that divides the current value evenly, so "2 hours"
    // comes back as 2 Hours rather than 120 Minutes.
    val seedUnit = remember(initial) {
        when {
            initial > 0 && initial % MinuteUnit.DAYS.minutes == 0 -> MinuteUnit.DAYS
            initial > 0 && initial % MinuteUnit.HOURS.minutes == 0 -> MinuteUnit.HOURS
            else -> MinuteUnit.MINUTES
        }
    }
    var unit by remember(initial) { mutableStateOf(seedUnit) }
    var amount by remember(initial) { mutableStateOf(if (initial > 0) (initial / seedUnit.minutes).toString() else "") }

    val minutes = (amount.toIntOrNull() ?: 0) * unit.minutes
    val valid = minutes in 1..(60 * 24 * 30)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                QField(
                    value = amount,
                    onValueChange = { new -> amount = new.filter { it.isDigit() }.take(4) },
                    placeholder = "How many?",
                    fontSize = 16,
                    minHeight = 50,
                    imeAction = ImeAction.Done,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.fillMaxWidth(),
                    autoFocus = true,
                )
                Spacer(Modifier.height(12.dp))
                SegmentedBar(MinuteUnit.entries.map { Seg(it.label) }, MinuteUnit.entries.indexOf(unit), { unit = MinuteUnit.entries[it] })
                Spacer(Modifier.height(12.dp))
                Text(
                    if (valid) "= ${Reminder.offsetLabel(minutes)}" else "Enter a number.",
                    color = if (valid) TextSecondary else TextMuted,
                    fontSize = 12.5.sp,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onPick(minutes); onDismiss() }) {
                Text("Set", color = if (valid) Accent else TextMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}


/** Reminder chips: the presets, the current offset when it isn't one of them, then "Custom". */
@Composable
fun ReminderChips(
    value: Int,
    onChange: (Int) -> Unit,
) {
    // The usual reminder (7.6.7, the user: "only have the option to pick no reminder, at time, and
    // custom"): one bar, a custom one showing its own length.
    var custom by remember { mutableStateOf(false) }
    val isCustom = value != Reminder.NONE && value != 0

    SegmentedBar(
        listOf(Seg("No reminder"), Seg("At time"), Seg(if (isCustom) Reminder.label(value) else "Custom", QIcons.Bell)),
        when { value == Reminder.NONE -> 0; value == 0 -> 1; else -> 2 },
        { i -> when (i) { 0 -> onChange(Reminder.NONE); 1 -> onChange(0); else -> custom = true } },
    )

    if (custom) {
        CustomMinutesDialog(
            title = "Remind me before",
            initial = if (isCustom) value else 0,
            onDismiss = { custom = false },
            onPick = onChange,
        )
    }
}
