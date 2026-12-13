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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The answer box and its emblems, as on the phone (7.3.1).


// emblemIcon, emblemTint and EmblemHeader come from :ui (7.19.0: the desktop copies were the same code).

/**
 * One of Quado's answers as a box (7.3.1, the user: "make all responses from Quado be in that box
 * format"). The gist leads; headings and short bullets follow; when Quado needs an answer, the
 * choices are rows inside the box, each one tap.
 */
@Composable
fun ReplyBox(card: com.quadrant.core.assist.ReplyCard.Card, options: List<String> = emptyList(), enabled: Boolean = true, everything: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList(), heads: Map<Int, String> = emptyMap(), onPick: (String) -> Unit = {}) {
    val tint = emblemTint(card.emblem)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        EmblemHeader(emblemIcon(card.emblem), card.label, tint)
        if (card.lead.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            ChipText(card.lead, everything, TextPrimary, 14.5.sp, 21.sp, Modifier.arrive())
        }
        card.sections.forEach { sec ->
            Spacer(Modifier.height(if (sec.heading != null) 12.dp else 6.dp))
            sec.heading?.let {
                Text(it, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.arrive())
                Spacer(Modifier.height(4.dp))
            }
            sec.bullets.forEach { b ->
                Row(Modifier.padding(vertical = 2.dp).arrive()) {
                    Box(Modifier.padding(top = 7.dp, end = 10.dp).size(5.dp).clip(CircleShape).background(tint))
                    ChipText(b, everything, TextSecondary, 13.5.sp, 19.sp)
                }
            }
        }
        if (options.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEachIndexed { oi, o ->
                    // A group's heading over its first option (the tips, 7.6.6).
                    heads[oi]?.let { h ->
                        Text(h.uppercase(), color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, modifier = Modifier.arrive().padding(start = 4.dp, top = if (oi == 0) 0.dp else 8.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.10f))
                            .border(1.dp, tint.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable(enabled = enabled) { onPick(o) }.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(o, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(QIcons.ChevronRight, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

