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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AutoBrief
import com.quadrant.core.data.Settings
import kotlinx.datetime.DayOfWeek
import com.quadrant.core.time.*

/**
 * Auto Brief in Settings (7.7.6), the desktop's clothes for the phone's panel: the switch, the time,
 * the days, the week ahead, today's brief as rows, and Show me now. It comes while Quado is open on
 * this computer (note 75).
 */
@Composable
fun AutoBriefSettings(settings: Settings, preview: AutoBrief.Brief?, set: ((Settings) -> Settings) -> Unit, onNow: () -> Unit) {
    Toggle(
        "Auto Brief",
        (if (settings.morningSummary) AutoBrief.whenLine(settings) + ". " else "") +
            "Your day in rows: events at their times, what's late, what's due and today's habits. While Quado is open on this computer.",
        settings.morningSummary,
    ) { v -> set { it.copy(morningSummary = v) } }
    if (!settings.morningSummary) return
    Column(Modifier.padding(start = 4.dp, top = 6.dp)) {
        Text("At", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        val times = listOf("06:00", "06:30", "07:00", "07:30", "08:00", "08:30", "09:00", "10:00")
        val shownTimes = if (settings.morningSummaryTime in times) times else (times + settings.morningSummaryTime).sorted()
        SegmentedBar(shownTimes.map { Seg(com.quadrant.core.time.Dates.timeShort(it)) }, shownTimes.indexOf(settings.morningSummaryTime), { i -> set { it.copy(morningSummaryTime = shownTimes[i]) } }, scroll = true)
        Spacer(Modifier.height(12.dp))
        Text("On", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        val preset = AutoBrief.Days.fromKey(settings.autoBriefDays)
        var own by remember { mutableStateOf(preset == null) }
        val choices = AutoBrief.Days.entries.map { it.label } + "Pick days"
        SegmentedBar(choices.map { Seg(it) }, if (own) choices.size - 1 else AutoBrief.Days.entries.indexOf(preset), { i ->
            if (i == choices.size - 1) own = true else { own = false; set { s -> s.copy(autoBriefDays = AutoBrief.Days.entries[i].key) } }
        }, scroll = false)
        if (own) {
            Spacer(Modifier.height(10.dp))
            val days = AutoBrief.days(settings.autoBriefDays)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val on = d in days
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(if (on) Accent else Surface2)
                            .border(1.dp, if (on) Accent else BorderColor, CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                val next = if (on) days - d else days + d
                                if (next.isNotEmpty()) set { s -> s.copy(autoBriefDays = AutoBrief.daysKey(next)) }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(d.letter(), color = if (on) OnAccent else TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    Toggle("The week ahead too", "On the first brief of the week: how busy it is, what falls due and where there's room.", settings.autoBriefWeek) { v -> set { it.copy(autoBriefWeek = v) } }
    Spacer(Modifier.height(8.dp))
    com.quadrant.ui.MoreBriefs(settings) { k -> set { it.copy(moreBriefs = k) } }
    Text("Today's brief", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(6.dp))
    BriefCard(preview)
    Spacer(Modifier.height(8.dp))
    Btn("Show me now", primary = false, onClick = onNow)
}


