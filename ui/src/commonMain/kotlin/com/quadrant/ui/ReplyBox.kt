package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Quado's answers as boxes (out of the phone's AssistantScreen.kt, Phase B): the chat draws them,
// and so does onboarding's Meet Quado demo.

/** The emblem for each kind of answer, and its colour: the same family as the Today card's sun. */
fun emblemIcon(e: com.quadrant.core.assist.ReplyCard.Emblem): androidx.compose.ui.graphics.vector.ImageVector = when (e) {
    com.quadrant.core.assist.ReplyCard.Emblem.TODAY -> QIcons.Sun
    com.quadrant.core.assist.ReplyCard.Emblem.DAY -> QIcons.Clock
    com.quadrant.core.assist.ReplyCard.Emblem.WEEK -> QIcons.Review
    com.quadrant.core.assist.ReplyCard.Emblem.CALENDAR -> QIcons.Event
    com.quadrant.core.assist.ReplyCard.Emblem.TASKS -> QIcons.Matrix
    com.quadrant.core.assist.ReplyCard.Emblem.STEPS -> QIcons.Steps
    com.quadrant.core.assist.ReplyCard.Emblem.NOTES -> QIcons.Note
    com.quadrant.core.assist.ReplyCard.Emblem.SETTINGS -> QIcons.Settings
    com.quadrant.core.assist.ReplyCard.Emblem.PLACE -> QIcons.ChevronRight
    com.quadrant.core.assist.ReplyCard.Emblem.HABITS -> QIcons.Flame
    com.quadrant.core.assist.ReplyCard.Emblem.TEMPLATE -> QIcons.Template
    com.quadrant.core.assist.ReplyCard.Emblem.EMAIL -> QIcons.ListBullets
    com.quadrant.core.assist.ReplyCard.Emblem.GUIDE -> QIcons.Help
    com.quadrant.core.assist.ReplyCard.Emblem.ASKS -> QIcons.Quado
    com.quadrant.core.assist.ReplyCard.Emblem.MISS -> QIcons.Close
    com.quadrant.core.assist.ReplyCard.Emblem.QUADO -> QIcons.Quado
}

@Composable
fun emblemTint(e: com.quadrant.core.assist.ReplyCard.Emblem): Color = when (e) {
    com.quadrant.core.assist.ReplyCard.Emblem.CALENDAR -> EventKindTint
    com.quadrant.core.assist.ReplyCard.Emblem.DAY, com.quadrant.core.assist.ReplyCard.Emblem.WEEK -> com.quadrant.core.data.Quadrant.SCHEDULE.color()
    com.quadrant.core.assist.ReplyCard.Emblem.TASKS, com.quadrant.core.assist.ReplyCard.Emblem.STEPS, com.quadrant.core.assist.ReplyCard.Emblem.HABITS -> com.quadrant.core.data.Quadrant.DO.color()
    com.quadrant.core.assist.ReplyCard.Emblem.NOTES, com.quadrant.core.assist.ReplyCard.Emblem.TEMPLATE -> NoteKindTint
    com.quadrant.core.assist.ReplyCard.Emblem.EMAIL -> com.quadrant.core.data.Quadrant.DELEGATE.color()
    com.quadrant.core.assist.ReplyCard.Emblem.MISS -> TextMuted
    else -> Accent
}

/**
 * One of Quado's answers as a box (7.3.1, the user: "make all responses from Quado be in that box
 * format"). The gist leads; headings and short bullets follow; when Quado needs an answer, the
 * choices are rows inside the box, each one tap.
 */
@Composable
fun ReplyBox(card: com.quadrant.core.assist.ReplyCard.Card, options: List<String> = emptyList(), enabled: Boolean = true, fresh: Boolean = false, everything: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList(), heads: Map<Int, String> = emptyMap(), onPick: (String) -> Unit = {}) {
    // The newest answer arrives point by point, as the tour's cards do (7.6.0); older ones, scrolled
    // back into view, are simply there.
    if (fresh) ArrivalScope(card) { ReplyBoxBody(card, options, enabled, everything, heads, onPick) } else ReplyBoxBody(card, options, enabled, everything, heads, onPick)
}

@Composable
private fun ReplyBoxBody(card: com.quadrant.core.assist.ReplyCard.Card, options: List<String>, enabled: Boolean, everything: List<com.quadrant.core.assist.Mentions.Candidate>, heads: Map<Int, String>, onPick: (String) -> Unit) {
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
                        Text(
                            h.uppercase(), color = TextMuted, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.arrive().padding(start = 4.dp, top = if (oi == 0) 0.dp else 8.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.10f))
                            .border(1.dp, tint.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                            .clickable(enabled = enabled) { onPick(o) }.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(o, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(QIcons.ChevronRight, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
