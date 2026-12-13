package com.quadrant.ui


import com.quadrant.core.time.Dates
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Event
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/** What the person chose to do with a repeating event they asked to delete. */
sealed interface SeriesDelete {
    /** Only the occurrence on [date]. */
    data class One(val date: String) : SeriesDelete
    /** [date] and everything after it. */
    data class From(val date: String) : SeriesDelete
    /** A hand-picked set of occurrence dates. */
    data class Some(val dates: Set<String>) : SeriesDelete
    data object All : SeriesDelete
}

/**
 * Deleting one occurrence of a series is a question, not an action: this one, this and the
 * rest, a few, or all of them. "A few" opens a list of the next occurrences to tick.
 */
@Composable
fun SeriesDeleteDialog(event: Event, occurrenceDate: String, onChoose: (SeriesDelete) -> Unit, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf(occurrenceDate)) }
    val upcoming = remember(event, occurrenceDate) {
        val from = LocalDate.parse(occurrenceDate)
        Dates.occurrencesBetween(listOf(event), from, from.plusMonths(6)).map { it.date }.take(24)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text(if (picking) "Which ones?" else "Delete “${event.title}”?", style = MaterialTheme.typography.titleLarge) },
        text = {
            if (!picking) {
                Column {
                    Text("This event repeats. What should go?", color = TextSecondary, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow("Just this one", Dates.prettyIsoLong(occurrenceDate)) { onChoose(SeriesDelete.One(occurrenceDate)) }
                    ChoiceRow("This and everything after", "The series ends before ${Dates.prettyIso(occurrenceDate)}") { onChoose(SeriesDelete.From(occurrenceDate)) }
                    ChoiceRow("Some of them", "Pick from the next ${upcoming.size}") { picking = true }
                    ChoiceRow("The whole series", "Every occurrence, past and future", danger = true) { onChoose(SeriesDelete.All) }
                }
            } else {
                Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    upcoming.forEach { d ->
                        val on = d in picked
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { picked = if (on) picked - d else picked + d }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                        ) {
                            RoundCheck(checked = on, tint = Danger, onToggle = { picked = if (on) picked - d else picked + d }, size = 20)
                            Spacer(Modifier.width(10.dp))
                            Text(Dates.prettyIsoLong(d), color = TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (picking) TextButton(enabled = picked.isNotEmpty(), onClick = { onChoose(SeriesDelete.Some(picked)) }) {
                Text("Delete ${picked.size}", color = if (picked.isNotEmpty()) Danger else TextMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = { if (picking) picking = false else onDismiss() }) { Text(if (picking) "Back" else "Keep", color = TextSecondary) } },
    )
}

@Composable
private fun ChoiceRow(title: String, sub: String, danger: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Surface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(title, color = if (danger) Danger else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(sub, color = TextMuted, fontSize = 12.sp)
    }
    Spacer(Modifier.height(6.dp))
}

/** A new date (and optionally time) for something that got pushed back. */
data class Delay(val date: LocalDate, val time: LocalTime? = null)

/**
 * "Not now": the usual places to push something to, plus a calendar for anything else.
 * [current] is the date it sits on today (null for undated tasks, which count from today).
 */
@Composable
fun DelayDialog(title: String, current: LocalDate?, hasTime: Boolean, onPick: (Delay) -> Unit, onDismiss: () -> Unit) {
    var calendar by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val base = current?.takeIf { !it.isBefore(today) } ?: today
    val options = remember(base) {
        buildList {
            // Only while three hours from now is still today's evening.
            if ((current == today || current == null) && LocalTime.now().isBefore(LocalTime.of(19, 0))) {
                add("Later today" to Delay(today, LocalTime.now().plusHours(3).withMinute(0)))
            }
            add("Tomorrow" to Delay(today.plusDays(1)))
            add("In 2 days" to Delay(today.plusDays(2)))
            add("This weekend" to Delay(today.nextOrSame(DayOfWeek.SATURDAY).let { if (it == today) it.plusWeeks(1) else it }))
            add("Next week" to Delay(today.next(DayOfWeek.MONDAY)))
            add("In a week" to Delay(base.plusWeeks(1)))
            add("In a month" to Delay(base.plusMonths(1)))
        }
    }
    if (calendar) {
        QDatePickerDialog(initial = base, onDismiss = { calendar = false }, onPick = { onPick(Delay(it)) })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text("Delay “$title”", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                options.forEach { (label, d) ->
                    val sub = when {
                        label == "Later today" -> d.time?.let { Dates.time12(it.toString().take(5)) } ?: ""
                        else -> Dates.prettyIsoLong(d.date.toString())
                    }
                    ChoiceRow(label, sub) { onPick(if (hasTime || label == "Later today") d else d.copy(time = null)) }
                }
                ChoiceRow("Pick a date", "Anything else") { calendar = true }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
