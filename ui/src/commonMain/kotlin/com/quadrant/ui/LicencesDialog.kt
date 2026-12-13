package com.quadrant.ui

import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings → Help & about → Open-source licences: what Quado is built from, and each one's
 * terms in full. One dialog, two levels — the list, then the text of whatever was tapped.
 * The list and the texts come from the system ([PlatformActions.licences]): each app ships its own.
 */
@Composable
fun LicencesDialog(onClose: () -> Unit) {
    val platform = LocalPlatform.current
    var open by remember { mutableStateOf<LicenceEntry?>(null) }
    val entries = remember { platform.licences() }
    AlertDialog(
        onDismissRequest = { if (open != null) open = null else onClose() },
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text(open?.name ?: "Third party licences", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val entry = open
                if (entry == null) {
                    Text(remember { platform.licenceText("NOTICE.txt").orEmpty() }, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(10.dp))
                    entries.forEach { e ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { open = e }.padding(vertical = 9.dp, horizontal = 2.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(e.name, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Text("${e.role} · ${e.licence}", color = TextMuted, fontSize = 11.5.sp)
                            }
                            Text("›", color = TextSecondary, fontSize = 15.sp)
                        }
                    }
                } else {
                    Text("${entry.role} · ${entry.licence}", color = TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    val body = entry.text?.let { remember(it) { platform.licenceText(it) } }
                    Text(
                        body ?: "The full terms are at ${entry.link}.",
                        color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
                        fontFamily = if (body != null) FontFamily.Monospace else null,
                    )
                    if (body != null && entry.link.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Also at ${entry.link}", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (open != null) open = null else onClose() }) {
                Text(if (open != null) "Back" else "Close", color = Accent)
            }
        },
    )
}
