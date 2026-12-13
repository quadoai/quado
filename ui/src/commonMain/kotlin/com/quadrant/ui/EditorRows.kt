package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.TaskColor

/**
 * The editors are a flat list of these: every field visible at once, each one tap from its
 * picker. Nothing collapses, so there is nothing to discover — you read the form top to
 * bottom and tap the row you want to change.
 */
@Composable
fun EditorRow(
    icon: ImageVector,
    label: String,
    value: String?,
    placeholder: String = "",
    /** Small colour dot drawn before the value — calendars, colours, quadrants. */
    dot: Color? = null,
    onClick: (() -> Unit)? = null,
    /** Replaces the chevron: a switch, a clear button. */
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ) else Modifier
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(84.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (dot != null) {
                Box(Modifier.size(9.dp).background(dot, CircleShape))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                value ?: placeholder,
                color = if (value != null) TextPrimary else TextMuted,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) trailing()
        else if (onClick != null) Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
    }
}

/** Hairline between rows, inset past the icon column. */
@Composable
fun EditorDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 40.dp).height(1.dp).background(BorderColor))
}

/** An × that clears a row's value — tasks use it to drop a date or time. */
@Composable
fun ClearButton(description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(QIcons.Close, contentDescription = description, tint = TextMuted, modifier = Modifier.size(16.dp))
    }
}

/**
 * Single-choice list in a dialog: a radio, the label, and optionally a colour dot on the
 * far side. Used for calendars, colours, quadrants, repeats, reminders and durations, so
 * every "pick one" in the editors looks and behaves the same.
 */
@Composable
fun <T> RadioPickerDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    sublabel: ((T) -> String?)? = null,
    dot: ((T) -> Color?)? = null,
    /** Extra rows under the options — "Custom…", "New calendar…". */
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                options.forEach { opt ->
                    val on = opt == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(opt); onDismiss() }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                    ) {
                        RadioDot(on)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label(opt), color = TextPrimary, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                            sublabel?.invoke(opt)?.let { Text(it, color = TextMuted, fontSize = 12.sp) }
                        }
                        dot?.invoke(opt)?.let { c ->
                            Spacer(Modifier.width(12.dp))
                            Box(Modifier.size(14.dp).background(c, CircleShape))
                        }
                    }
                }
                footer?.invoke(this)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

@Composable
fun RadioDot(on: Boolean) {
    Box(
        modifier = Modifier
            // The selection mark under the chosen one, as under every other choice (7.6.10).
            .chosenMark(on, Accent)
            .size(22.dp)
            .clip(CircleShape)
            .border(2.dp, eased(if (on) Accent else BorderAccent), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(11.dp).background(Accent, CircleShape))
    }
}

/** A tappable footer row for [RadioPickerDialog] — same geometry as an option, no radio. */
@Composable
fun PickerFooterRow(text: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Spacer(Modifier.width(36.dp))
        Text(text, color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * The colour picker: the named palette as a radio list with the swatch on the right.
 * [fallbackLabel] names what "None" means here — "Quadrant colour", "Calendar colour".
 */
@Composable
fun ColorPickerDialog(
    selected: TaskColor,
    fallbackLabel: String,
    fallbackColor: Color,
    onPick: (TaskColor) -> Unit,
    onDismiss: () -> Unit,
) {
    RadioPickerDialog(
        title = "Colour",
        options = TaskColor.entries,
        selected = selected,
        label = { c -> if (c == TaskColor.NONE) fallbackLabel else c.label },
        sublabel = { c -> if (c == TaskColor.NONE) "Default" else null },
        dot = { c -> if (c == TaskColor.NONE) fallbackColor else c.color() },
        onPick = onPick,
        onDismiss = onDismiss,
    )
}
