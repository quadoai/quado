package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A note's words with its light marks drawn: "# " a heading, "## " a section, "### " a
 * sub-section, "- " or "• " a point, "> " an annotation, "[ ] " / "[x] " a checkbox.
 */
@Composable
fun RichNoteBody(body: String, onToggleLine: ((Int) -> Unit)?, tint: androidx.compose.ui.graphics.Color = Accent, onTapText: (() -> Unit)? = null) {
    val font = LocalNoteFont.current
    val tap = Modifier.fillMaxWidth().then(if (onTapText != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTapText) else Modifier)
    body.split("\n").forEachIndexed { i, line ->
        when {
            line.startsWith("# ") -> Text(line.drop(2), color = TextPrimary, fontFamily = font, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, modifier = tap.padding(top = 4.dp, bottom = 2.dp))
            line.startsWith("## ") -> Text(line.drop(3), color = TextPrimary, fontFamily = font, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, modifier = tap.padding(top = 10.dp, bottom = 2.dp))
            line.startsWith("### ") -> Text(line.drop(4), color = TextSecondary, fontFamily = font, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = tap.padding(top = 6.dp))
            line.startsWith("- ") || line.startsWith("• ") -> Row(tap.padding(vertical = 2.dp)) {
                Text("•", color = tint, fontSize = 15.5.sp, modifier = Modifier.padding(end = 8.dp))
                Text(line.drop(2), color = TextPrimary, fontFamily = font, fontSize = 15.5.sp, lineHeight = 22.sp)
            }
            line.startsWith("> ") -> Row(tap.padding(vertical = 3.dp).height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(tint.copy(alpha = 0.6f)))
                Spacer(Modifier.width(10.dp))
                Text(line.drop(2), color = TextSecondary, fontFamily = font, fontSize = 14.sp, lineHeight = 20.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            }
            line.startsWith("[ ] ") || line.startsWith("[x] ") || line.startsWith("[X] ") -> {
                val checked = !line.startsWith("[ ] ")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .then(if (onToggleLine != null) Modifier.clickable { onToggleLine(i) } else Modifier).padding(vertical = 5.dp),
                ) {
                    RoundCheck(checked = checked, tint = tint, onToggle = { onToggleLine?.invoke(i) }, size = 22)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        line.drop(4), color = if (checked) TextMuted else TextPrimary, fontFamily = font, fontSize = 15.5.sp, lineHeight = 22.sp,
                        textDecoration = if (checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    )
                }
            }
            else -> Text(line, color = TextPrimary, fontFamily = font, fontSize = 15.5.sp, lineHeight = 24.sp, modifier = tap)
        }
    }
}
