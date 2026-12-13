package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.LinkedCalendars
import com.quadrant.core.time.Dates

/**
 * Connected calendars (7.19.0), on both apps' Calendars settings: the phone's own calendars (Android
 * only, [phone] is null elsewhere) and private calendar links. Their events show read only and Up next
 * reminds before each one with Take notes.
 */
@Composable
fun LinkedCalendarsCard(
    links: List<LinkedCalendars.Link>,
    phone: Boolean?,
    onPhone: (Boolean) -> Unit,
    /** Adds a link; calls back with null when it worked, or the reason it didn't. */
    onAdd: (String, (String?) -> Unit) -> Unit,
    onRemove: (String) -> Unit,
    titled: Boolean = true,
) {
    var adding by remember { mutableStateOf(false) }
    // Free connects one calendar link (the phone's own calendars are on every plan); more is Plus.
    val gate = rememberGate()
    Column {
        if (titled) SectionLabel("Connected calendars")
        SectionCard(padding = 0) {
            if (phone != null) {
                ToggleRow("Calendars on this phone", "Google, Outlook, Samsung and the rest, read on this phone", phone, onPhone)
                Divider()
            }
            links.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(if (l.error.isBlank()) Accent else Danger, CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.name.ifBlank { "Calendar" }, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(
                            l.error.ifBlank { if (l.fetched > 0) Dates.relative(l.fetched).replaceFirst("Edited", "Updated") else "Not updated yet" },
                            color = if (l.error.isBlank()) TextMuted else Danger, fontSize = 12.sp, maxLines = 2,
                        )
                    }
                    IconChip(QIcons.Trash, "Remove calendar") { onRemove(l.url) }
                }
                Divider()
            }
            Row(Modifier.fillMaxWidth().clickable { if (links.isEmpty() || gate(com.quadrant.core.data.Feature.CALENDARS)) adding = true }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.Add, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(12.dp))
                Text("Add a calendar link", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Quado shows these beside your own events and taps you five minutes before each meeting, with Take notes. They're read from this device straight to your calendar, never through us.",
            color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    if (adding) AddLinkDialog(onDismiss = { adding = false }, onAdd = onAdd)
}

@Composable
private fun AddLinkDialog(onDismiss: () -> Unit, onAdd: (String, (String?) -> Unit) -> Unit) {
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Surface1,
        title = { Text("Add a calendar link", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QField(url, { url = it.trim(); problem = null }, "https:// or webcal://", fontSize = 15, minHeight = 50, modifier = Modifier.fillMaxWidth(), autoFocus = true)
                problem?.let { Text(it, color = Danger, fontSize = 12.5.sp) }
                Text(
                    "Google: Calendar settings, your calendar, Secret address in iCal format.\n" +
                        "Outlook: Settings, Calendar, Shared calendars, Publish a calendar, ICS link.\n" +
                        "iCloud: the calendar's share button, Public Calendar, copy the link.",
                    color = TextMuted, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                onAdd(url) { err -> busy = false; if (err == null) onDismiss() else problem = err }
            }, enabled = !busy && url.length > 10) { Text(if (busy) "Checking" else "Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
