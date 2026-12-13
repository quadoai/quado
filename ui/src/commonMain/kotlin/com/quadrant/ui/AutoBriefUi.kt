package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AutoBrief
import com.quadrant.ui.AlertDialog
import com.quadrant.ui.TextButton
import com.quadrant.core.data.Settings
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import com.quadrant.core.time.*

/**
 * Auto Brief in Settings (7.7.6): the switch, when it comes (a time and the days), the week ahead,
 * and today's brief drawn the way the notification shows it, with Show me now.
 */
@Composable
fun AutoBriefSettings(
    settings: Settings,
    preview: AutoBrief.Brief?,
    onOn: (Boolean, String?) -> Unit,
    onDays: (String) -> Unit,
    onWeek: (Boolean) -> Unit,
    onNow: () -> Unit,
    onMore: (String) -> Unit = {},
) {
    var pickTime by remember { mutableStateOf(false) }
    ToggleRow(
        title = "Auto Brief",
        subtitle = if (settings.morningSummary) "${AutoBrief.whenLine(settings)}. Your day in rows: events at their times, what's late, what's due and today's habits."
        else "Your day in rows at a time you pick: events at their times, what's late, what's due and today's habits.",
        checked = settings.morningSummary,
        onChange = { onOn(it, null) },
    )
    if (!settings.morningSummary) return
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        // When: the time as a chip that opens the clock.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("At", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(44.dp))
            ChoiceChip(label = Dates.timeShort(settings.morningSummaryTime), selected = true, onClick = { pickTime = true })
        }
        Spacer(Modifier.height(10.dp))
        // Which days: the three usual sets, or the person's own.
        val days = AutoBrief.days(settings.autoBriefDays)
        val preset = AutoBrief.Days.fromKey(settings.autoBriefDays)
        var own by remember { mutableStateOf(preset == null) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("On", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(44.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                AutoBrief.Days.entries.forEach { d ->
                    ChoiceChip(label = d.label, selected = !own && preset == d, onClick = { own = false; onDays(d.key) })
                }
                ChoiceChip(label = "Pick days", selected = own, onClick = { own = true })
            }
        }
        if (own) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 44.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val on = d in days
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(if (on) Accent else Surface2)
                            .border(1.dp, if (on) Accent else BorderColor, CircleShape)
                            .clickable {
                                // At least one day stays picked; with none it would simply be off.
                                val next = if (on) days - d else days + d
                                if (next.isNotEmpty()) onDays(AutoBrief.daysKey(next))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(d.letter(), color = if (on) OnAccent else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    ToggleRow(
        title = "The week ahead too",
        subtitle = "On the first brief of the week: how busy it is, what falls due and where there's room.",
        checked = settings.autoBriefWeek,
        onChange = onWeek,
    )
    MoreBriefs(settings, onMore)
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
        Text("Today's brief", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        BriefCard(preview)
        Spacer(Modifier.height(10.dp))
        Text(
            "Show me now", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onNow).padding(4.dp),
        )
    }
    if (pickTime) QTimePickerDialog("Auto Brief at", runCatching { kotlinx.datetime.LocalTime.parse(settings.morningSummaryTime) }.getOrDefault(kotlinx.datetime.LocalTime.of(7, 30)), onDismiss = { pickTime = false }) {
        onOn(true, it.toString().take(5)); pickTime = false
    }
}

/** A brief as rows: the greeting, the counts, then each row with its dot, label and thing. */
@Composable
fun BriefCard(brief: AutoBrief.Brief?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (brief == null) {
            Text("Nothing planned today, so no brief would come.", color = TextMuted, fontSize = 12.5.sp)
            return@Column
        }
        Text(brief.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(brief.headline, color = TextMuted, fontSize = 12.sp)
        if (brief.lines.isNotEmpty()) Spacer(Modifier.height(8.dp))
        brief.lines.forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(briefHue(l.hue)))
                Spacer(Modifier.width(10.dp))
                Text(l.label, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(92.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.text, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (brief.more > 0) Text("and ${brief.more} more", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        if (brief.week.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("This week", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            brief.week.forEach { Text(it, color = TextPrimary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}

/** A row's dot: its box, an event's own colour, the habit orange; greys in the ink themes. */
private fun briefHue(key: String): Color = QuadrantColors[key] ?: when (key) {
    "event" -> QuadrantColors["schedule"] ?: Color(0xFF4BC6D9)
    "habit" -> if (BlackAndWhite.on) BlackAndWhite.grey(Color(0xFFE08A3C)) else Color(0xFFE08A3C)
    com.quadrant.core.data.TODO_LIST -> TodoTint
    else -> com.quadrant.core.data.TaskColor.fromKey(key).takeIf { it != com.quadrant.core.data.TaskColor.NONE }?.color() ?: (QuadrantColors["schedule"] ?: Color(0xFF4BC6D9))
}

/**
 * More briefs (7.18.1, the user: "include recurring briefs that the user can select the day"): beside the first
 * brief, up to [AutoBrief.MAX_MORE] more, each with its own time, days and what it covers (today, tomorrow or the
 * week ahead). Both apps show this under Auto Brief; [onChange] gets the new [AutoBrief.moreKey].
 */
@Composable
fun MoreBriefs(settings: Settings, onChange: (String) -> Unit) {
    val slots = AutoBrief.more(settings)
    // null: closed; -1: a new one; 0 up: editing that one.
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
        Text("More briefs", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Text("An evening look at tomorrow, the week ahead on Sundays, a second check in at lunch.", color = TextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        slots.forEachIndexed { i, slot ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Surface2)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).clickable { editing = i }.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Text(slot.line, color = TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { onChange(AutoBrief.moreKey(slots.filterIndexed { j, _ -> j != i })) },
                    contentAlignment = Alignment.Center,
                ) { androidx.compose.material3.Icon(QIcons.Close, contentDescription = "Remove this brief", tint = TextMuted, modifier = Modifier.size(16.dp)) }
            }
        }
        if (slots.size < AutoBrief.MAX_MORE) {
            Spacer(Modifier.height(4.dp))
            ChoiceChip(label = "Add a brief", selected = false, onClick = { editing = -1 }, accent = Accent,
                leading = { androidx.compose.material3.Icon(QIcons.Add, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp)) })
        }
    }
    editing?.let { i ->
        BriefSlotDialog(
            start = slots.getOrNull(i) ?: AutoBrief.Slot("18:00", "", AutoBrief.Cover.TOMORROW),
            isNew = i < 0,
            onDismiss = { editing = null },
            onSave = { slot -> onChange(AutoBrief.moreKey(if (i < 0) slots + slot else slots.mapIndexed { j, s -> if (j == i) slot else s })); editing = null },
        )
    }
}

@Composable
private fun BriefSlotDialog(start: AutoBrief.Slot, isNew: Boolean, onDismiss: () -> Unit, onSave: (AutoBrief.Slot) -> Unit) {
    var slot by remember { mutableStateOf(start) }
    var pickTime by remember { mutableStateOf(false) }
    var own by remember { mutableStateOf(AutoBrief.Days.fromKey(start.days) == null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add a brief" else "Change this brief", style = androidx.compose.material3.MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text("About", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                SegmentedBar(AutoBrief.Cover.entries.map { Seg(it.label) }, AutoBrief.Cover.entries.indexOf(slot.cover), { slot = slot.copy(cover = AutoBrief.Cover.entries[it]) })
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("At", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(44.dp))
                    ChoiceChip(label = Dates.timeShort(slot.time), selected = true, onClick = { pickTime = true })
                }
                Spacer(Modifier.height(10.dp))
                val preset = AutoBrief.Days.fromKey(slot.days)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AutoBrief.Days.entries.forEach { d -> ChoiceChip(label = d.label, selected = !own && preset == d, onClick = { own = false; slot = slot.copy(days = d.key) }) }
                    ChoiceChip(label = "Pick days", selected = own, onClick = { own = true })
                }
                if (own) {
                    Spacer(Modifier.height(10.dp))
                    val days = AutoBrief.days(slot.days)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            val on = d in days
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(if (on) Accent else Surface2).border(1.dp, if (on) Accent else BorderColor, CircleShape)
                                    .clickable { val next = if (on) days - d else days + d; if (next.isNotEmpty()) slot = slot.copy(days = AutoBrief.daysKey(next)) },
                                contentAlignment = Alignment.Center,
                            ) { Text(d.letter(), color = if (on) OnAccent else TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(slot.line, color = TextMuted, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(slot) }) { Text(if (isNew) "Add" else "Save", color = Accent, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
    if (pickTime) QTimePickerDialog("Brief at", runCatching { kotlinx.datetime.LocalTime.parse(slot.time) }.getOrDefault(kotlinx.datetime.LocalTime.of(18, 0)), onDismiss = { pickTime = false }) {
        slot = slot.copy(time = it.toString().take(5)); pickTime = false
    }
}
