package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.QuadoTips
import kotlinx.coroutines.delay

/** The icon for what lands, by its kind ([QuadoTips.Result]). */
private fun kindIcon(kind: String): ImageVector = when (kind) {
    "event" -> QIcons.Event
    "task" -> QIcons.Matrix
    "note" -> QIcons.Note
    "settings" -> QIcons.Settings
    "habit" -> QIcons.Flame
    "listen" -> QIcons.Wave
    "steps" -> QIcons.Steps
    "plan" -> QIcons.Clock
    else -> QIcons.Check
}

/**
 * Quado at work, as a loop (as on the phone): a request types itself out, Quado thinks, answers in
 * its box, and the results drop in. Onboarding plays its scenes, Quado's pane its showcase, a tip
 * its own (7.6.3, [QuadoTips]). Still and finished when motion is off. [header] names the box.
 */
@Composable
fun QuadoDemo(modifier: Modifier = Modifier, scenes: List<QuadoTips.Scene> = QuadoTips.onboarding(true), header: String? = null, height: androidx.compose.ui.unit.Dp = 290.dp) {
    val moving = Motion.essential
    var index by remember(scenes) { mutableIntStateOf(0) }
    var typed by remember(scenes) { mutableIntStateOf(if (moving) 0 else scenes[0].ask.length) }
    var phase by remember(scenes) { mutableIntStateOf(if (moving) 0 else 3) } // 0 typing, 1 sent, 2 thinking, 3 answered
    val scene = scenes[index.coerceIn(0, scenes.lastIndex)]
    LaunchedEffect(moving, scenes) {
        if (!moving) return@LaunchedEffect
        while (true) {
            val s = scenes[index]
            phase = 0; typed = 0
            delay(350)
            while (typed < s.ask.length) { typed++; delay(26) }
            delay(250); phase = 1
            delay(250); phase = 2
            delay(650); phase = 3
            delay(2900)
            index = (index + 1) % scenes.size
        }
    }
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(12.dp)) {
        header?.let { EmblemHeader(QIcons.Quado, it, Accent); Spacer(Modifier.height(10.dp)) }
        Box(Modifier.fillMaxWidth().height(height)) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AnimatedVisibility(phase >= 1, enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { it / 2 }, exit = fadeOut(tween(120))) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Text(
                            scene.ask, color = TextPrimary, fontSize = 12.sp,
                            modifier = Modifier.padding(start = 60.dp).clip(RoundedCornerShape(12.dp, 12.dp, 4.dp, 12.dp)).background(Surface3).padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                if (phase == 2) ThinkingDots()
                AnimatedVisibility(phase >= 3, enter = fadeIn(tween(250)), exit = fadeOut(tween(120))) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        ReplyBox(com.quadrant.core.assist.ReplyCard.shape(scene.reply, scene.emblem))
                        scene.results.forEachIndexed { i, r ->
                            var shown by remember(index, i) { mutableStateOf(!moving) }
                            LaunchedEffect(index, i, phase) { if (phase >= 3) { delay(150L + i * 180L); shown = true } }
                            AnimatedVisibility(shown, enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 }) {
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Surface2)
                                        .border(1.dp, BorderColor, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(22.dp).background(Accent.copy(alpha = 0.15f), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                        Icon(kindIcon(r.kind), contentDescription = null, tint = Accent, modifier = Modifier.size(13.dp))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(r.title, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text(r.detail, color = TextMuted, fontSize = 10.sp, maxLines = 1)
                                    }
                                    Text("✓", color = Accent, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(999.dp))
                .padding(start = 12.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showing = if (phase == 0) scene.ask.take(typed) else ""
            Text(showing.ifEmpty { "Ask Quado…" }, color = if (showing.isEmpty()) TextMuted else TextPrimary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
            val hot = phase == 0 && typed > 0
            Box(Modifier.size(24.dp).clip(CircleShape).background(if (hot) Accent else Surface3), contentAlignment = Alignment.Center) {
                Icon(QIcons.ArrowUp, contentDescription = null, tint = if (hot) contrastOn(Accent) else TextMuted, modifier = Modifier.size(13.dp))
            }
        }
        if (scenes.size > 1) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                scenes.indices.forEach { i -> Box(Modifier.size(if (i == index) 14.dp else 5.dp, 5.dp).clip(CircleShape).background(if (i == index) Accent else Surface4)) }
            }
        }
    }
}

@Composable
private fun ThinkingDots() {
    val t = rememberInfiniteTransition()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(start = 21.dp, top = 2.dp)) {
        (0 until 3).forEach { i ->
            val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(450, delayMillis = i * 140), RepeatMode.Reverse))
            Box(Modifier.size(6.dp).alpha(a).clip(CircleShape).background(TextSecondary))
        }
    }
}
