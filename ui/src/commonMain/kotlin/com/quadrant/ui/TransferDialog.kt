package com.quadrant.ui

import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One exportable collection — a user calendar, or the built in "Personal" bucket. */
data class TransferChoice(val id: String, val label: String, val color: Color? = null)

/**
 * The single import/export button's dialog. Asks which direction first; when exporting
 * and there is more than one thing to export, follows up with a multi-select so the user
 * can send out several calendars at once.
 *
 * [choices] empty means there is nothing to pick — export fires straight away.
 */
@Composable
fun TransferDialog(
    noun: String,
    importBlurb: String,
    exportBlurb: String,
    choices: List<TransferChoice>,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onExport: (Set<String>) -> Unit,
    /** More ways in and out below the two main ones: an icon, a title, a line, and what it does. */
    extras: List<TransferExtra> = emptyList(),
) {
    var picking by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(choices.map { it.id }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text(if (picking) "Export which?" else "Transfer $noun", style = MaterialTheme.typography.titleLarge) },
        text = {
            if (!picking) {
                Column {
                    TransferOption(
                        icon = { Icon(QIcons.Upload, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp)) },
                        title = "Import",
                        blurb = importBlurb,
                        onClick = { onImport(); onDismiss() },
                    )
                    Spacer(Modifier.height(10.dp))
                    TransferOption(
                        icon = { Icon(QIcons.Download, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp)) },
                        title = "Export",
                        blurb = exportBlurb,
                        onClick = {
                            if (choices.size > 1) picking = true else { onExport(choices.map { it.id }.toSet()); onDismiss() }
                        },
                    )
                    extras.forEach { x ->
                        Spacer(Modifier.height(10.dp))
                        TransferOption(
                            icon = { Icon(x.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp)) },
                            title = x.title,
                            blurb = x.blurb,
                            onClick = { x.onClick(); onDismiss() },
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text("Pick as many as you like.", color = TextMuted, fontSize = 12.5.sp)
                    Spacer(Modifier.height(10.dp))
                    choices.forEach { c ->
                        val on = c.id in selected
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selected = if (on) selected - c.id else selected + c.id }
                                .padding(vertical = 9.dp, horizontal = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(eased(if (on) Accent else Color.Transparent))
                                    .border(1.5.dp, eased(if (on) Accent else BorderAccent), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) Icon(QIcons.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(14.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            if (c.color != null) {
                                Box(Modifier.size(8.dp).background(c.color, CircleShape))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(c.label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (picking) {
                TextButton(enabled = selected.isNotEmpty(), onClick = { onExport(selected); onDismiss() }) {
                    Text(
                        "Export ${selected.size}",
                        color = if (selected.isNotEmpty()) Accent else TextMuted,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (picking) picking = false else onDismiss() }) {
                Text(if (picking) "Back" else "Cancel", color = TextSecondary)
            }
        },
    )
}

@Composable
private fun TransferOption(icon: @Composable () -> Unit, title: String, blurb: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(blurb, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 16.sp)
        }
    }
}

/** One more way in or out of a [TransferDialog]. */
class TransferExtra(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val blurb: String, val onClick: () -> Unit)

/**
 * One button's question (7.3.0, the user: "turn the export and import buttons across the entire
 * app into one button that then prompts you"): which way, each with a line on what it does.
 */
@Composable
fun ChoiceDialog(title: String, options: List<TransferExtra>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { x ->
                    TransferOption(
                        icon = { Icon(x.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp)) },
                        title = x.title, blurb = x.blurb,
                        onClick = { onDismiss(); x.onClick() },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
