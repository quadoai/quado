package com.quadrant.ui

import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import com.quadrant.core.ics.IcsMerge

/**
 * A calendar file opened from an email (7.1.0, the user: open an .ics from the dentist's email
 * straight into Quado, and say what an imported invitation keeps, as Proton Calendar does, in
 * Quado's own words; with a way to stop being asked).
 *
 * Shows what the file will do (each event with its day, time and place; what moves; what's
 * cancelled), then, for an invitation, what Quado keeps and what stays in the email.
 * "Don't ask again" turns [com.quadrant.core.data.Settings.icsNotice] off; it's back on in
 * Settings → Calendar.
 */
@Composable
fun IcsImportDialog(
    plan: IcsMerge.Plan,
    invitation: Boolean,
    onAdd: (dontAskAgain: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var dontAsk by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(IcsMerge.title(plan), style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                plan.added.take(6).forEach { EventLine(it, null) }
                plan.updated.take(6).forEach { (before, after) -> EventLine(after, IcsMerge.change(before, after)) }
                plan.removed.take(6).forEach { EventLine(it, "Cancelled by the sender") }
                val more = plan.count - minOf(plan.added.size, 6) - minOf(plan.updated.size, 6) - minOf(plan.removed.size, 6)
                if (more > 0) Text("And $more more", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                if (invitation) {
                    Spacer(Modifier.height(6.dp))
                    Text(IcsMerge.KEEPS, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(IcsMerge.MOVES, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dontAsk = !dontAsk }
                        .padding(vertical = 4.dp),
                ) {
                    RoundCheck(checked = dontAsk, tint = Accent, onToggle = { dontAsk = !dontAsk }, size = 20)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(IcsMerge.DONT_ASK, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text(IcsMerge.DONT_ASK_LINE, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(dontAsk) }) {
                Text(IcsMerge.confirm(plan), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}

@Composable
private fun EventLine(e: Event, note: String?) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(QIcons.Event, contentDescription = null, tint = Accent, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(e.title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            Text(IcsMerge.whenOf(e), color = TextSecondary, fontSize = 12.5.sp)
            if (e.location.isNotBlank()) Text(e.location, color = TextMuted, fontSize = 12.sp, maxLines = 2)
            if (note != null) Text(note, color = TextMuted, fontSize = 12.sp)
        }
    }
}
