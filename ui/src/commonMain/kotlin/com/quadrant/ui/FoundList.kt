package com.quadrant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.Finder
import com.quadrant.core.time.Dates

/**
 * Found for you (2026-11-29): what Quado read in mail or notifications that holds a day, a time or a
 * thing to do, each offered with Add and Not now. The phone and the computer show the same list.
 */
@Composable
fun FoundList(finds: List<Finder.Find>, onAdd: (Finder.Find) -> Unit, onDismiss: (Finder.Find) -> Unit, empty: String, modifier: Modifier = Modifier) {
    val fresh = finds.filter { it.status == "new" }.sortedByDescending { it.at }
    val past = finds.filter { it.status != "new" }.sortedByDescending { it.at }
    var showPast by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (fresh.isEmpty()) Text(empty, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 8.dp))
        fresh.forEach { f ->
            SectionCard(padding = 14) {
                Text(f.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(whenLine(f), color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    (if (f.source == "mail") "Mail" else f.app) + (if (f.from.isNotBlank()) " · ${f.from}" else "") + (if (f.snippet.isNotBlank()) ": ${f.snippet}" else ""),
                    color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QButton(if (f.kind == "event") "Add to calendar" else "Add the task", onClick = { onAdd(f) })
                    QButton("Not now", onClick = { onDismiss(f) }, primary = false)
                }
            }
        }
        if (past.isNotEmpty()) {
            Text(
                (if (showPast) "Hide" else "Show") + " the ${past.size} already handled",
                color = TextMuted, fontSize = 12.5.sp,
                modifier = Modifier.clickable { showPast = !showPast }.padding(vertical = 6.dp),
            )
            if (showPast) past.forEach { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(f.title, color = TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(if (f.status == "added") "Added" else "Not now", color = TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun whenLine(f: Finder.Find): String {
    val day = Dates.prettyIso(f.date)
    val time = if (f.time.isNotBlank() && f.time != "00:00") " · " + Dates.timeShort(f.time) + (if (f.endTime.isNotBlank()) " to " + Dates.timeShort(f.endTime) else "") else ""
    return if (f.kind == "event") "Event · $day$time" else "Task · due $day$time"
}
