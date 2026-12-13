package com.quadrant.desktop

import com.quadrant.ui.*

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import com.quadrant.core.time.*

/**
 * Dates and times, picked the way a desktop expects: a button that says what is chosen and
 * drops a small month grid or a list of times underneath. Both accept the keyboard too —
 * typing is often faster than aiming, and the field is the same one the grid writes to.
 */

@Composable
fun DateField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "No date",
    clearable: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val date = runCatching { if (value.isBlank()) null else LocalDate.parse(value) }.getOrNull()
    Box(modifier) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                .clickable { open = true }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                date?.let { Dates.prettyIso(it.toString()) } ?: placeholder,
                color = if (date == null) TextMuted else TextPrimary, fontSize = 13.sp,
            )
            if (clearable && date != null) {
                Spacer(Modifier.width(8.dp))
                Text("✕", color = TextMuted, fontSize = 11.sp, modifier = Modifier.clickable { onChange("") })
            }
        }
        QMenu(expanded = open, onDismissRequest = { open = false }) {
            MonthGrid(date ?: LocalDate.now()) { picked -> onChange(picked.toString()); open = false }
        }
    }
}

/** The month grid as a menu of its own, for a bar's "Pick a date" (7.6.5). */
@Composable
fun DateMenu(open: Boolean, value: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    QMenu(expanded = open, onDismissRequest = onDismiss) {
        MonthGrid(runCatching { LocalDate.parse(value) }.getOrNull() ?: LocalDate.now()) { picked -> onPick(picked.toString()); onDismiss() }
    }
}

/** The times on the half hour, and any typed as HH:mm, as a menu of their own (7.6.5). */
@Composable
fun TimeMenu(open: Boolean, value: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    QMenu(expanded = open, onDismissRequest = onDismiss, modifier = Modifier.height(280.dp)) {
        Column(Modifier.padding(horizontal = 8.dp).width(160.dp)) {
            var typed by remember { mutableStateOf(value) }
            Field(typed, { typed = it }, placeholder = "HH:mm", onEnter = {
                if (Regex("""^\d{1,2}:\d{2}$""").matches(typed.trim())) { onPick(typed.trim().padStart(5, '0')); onDismiss() }
            })
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.height(200.dp)) {
                items((0 until 48).toList()) { i ->
                    val t = "%02d:%02d".format(i / 2, if (i % 2 == 0) 0 else 30)
                    Text(
                        Dates.timeShort(t), color = if (t == value) Accent else TextSecondary, fontSize = 12.5.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).clickable { onPick(t); onDismiss() }.padding(vertical = 5.dp, horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

/** A month of days, with the neighbouring months reachable. Used by the picker and the pane. */
@Composable
fun MonthGrid(selected: LocalDate, onPick: (LocalDate) -> Unit) {
    var month by remember(selected) { mutableStateOf(YearMonth.from(selected)) }
    Column(Modifier.padding(10.dp).width(250.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("‹", color = TextSecondary, fontSize = 16.sp, modifier = Modifier.clip(CircleShape).clickable { month = month.minusMonths(1) }.padding(horizontal = 7.dp))
            Text(
                "${month.month.fullName()} ${month.year}",
                color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text("›", color = TextSecondary, fontSize = 16.sp, modifier = Modifier.clip(CircleShape).clickable { month = month.plusMonths(1) }.padding(horizontal = 7.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        val today = LocalDate.now()
        var day = 1 - lead
        repeat(6) {
            if (day <= days) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) {
                        val d = day
                        Box(Modifier.weight(1f).padding(1.dp), contentAlignment = Alignment.Center) {
                            if (d in 1..days) {
                                val date = month.atDay(d)
                                val isSelected = date == selected
                                Box(
                                    Modifier.size(28.dp).clip(CircleShape)
                                        .background(if (isSelected) Accent else Color.Transparent)
                                        .clickable { onPick(date) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$d",
                                        color = when {
                                            isSelected -> OnAccent
                                            date == today -> Accent
                                            else -> TextSecondary
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = if (date == today || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                        day++
                    }
                }
            }
        }
    }
}

/** Times on the half hour, plus anything typed as HH:mm. */
@Composable
fun TimeField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Any time",
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                .clickable { open = true }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (value.isBlank()) placeholder else Dates.timeShort(value), color = if (value.isBlank()) TextMuted else TextPrimary, fontSize = 13.sp)
            if (value.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text("✕", color = TextMuted, fontSize = 11.sp, modifier = Modifier.clickable { onChange("") })
            }
        }
        QMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.height(280.dp)) {
            Column(Modifier.padding(horizontal = 8.dp).width(160.dp)) {
                var typed by remember { mutableStateOf(value) }
                Field(typed, { typed = it }, placeholder = "HH:mm", onEnter = {
                    if (Regex("""^\d{1,2}:\d{2}$""").matches(typed.trim())) { onChange(typed.trim().padStart(5, '0')); open = false }
                })
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.height(200.dp)) {
                    items((0 until 48).toList()) { i ->
                        val t = "%02d:%02d".format(i / 2, if (i % 2 == 0) 0 else 30)
                        Text(
                            Dates.timeShort(t), color = if (t == value) Accent else TextSecondary, fontSize = 12.5.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).clickable { onChange(t); open = false }.padding(vertical = 5.dp, horizontal = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A dropdown over a fixed set of options, labelled by whatever is chosen. */
@Composable
fun <T> Picker(
    value: T,
    options: List<Pair<T, String>>,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == value }?.second ?: options.firstOrNull()?.second.orEmpty()
    Box(modifier) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                .clickable { open = true }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = TextPrimary, fontSize = 13.sp)
            Spacer(Modifier.width(8.dp))
            Text("⌄", color = TextMuted, fontSize = 11.sp)
        }
        QMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, text) -> QMenuItem(text, onClick = { onPick(v); open = false }, accent = v == value) }
        }
    }
}
