package com.quadrant.ui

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
import kotlinx.coroutines.delay

/** The icon for what lands, by its kind ([com.quadrant.core.assist.QuadoTips.Result]). */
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
 * Quado at work, as a short loop: a request types itself out, Quado thinks for a moment, answers,
 * and the results drop in. The Meet Quado slide plays [scenes] from onboarding; Quado's page plays
 * its showcase, and a tip its own (7.6.3, [com.quadrant.core.assist.QuadoTips]). With motion
 * turned off it shows the first scene, finished, and stays still. [header] names the box.
 */
@Composable
fun QuadoDemo(
    modifier: Modifier = Modifier,
    scenes: List<com.quadrant.core.assist.QuadoTips.Scene> = com.quadrant.core.assist.QuadoTips.onboarding(false),
    header: String? = null,
) {
    val moving = Motion.essential
    var index by remember(scenes) { mutableIntStateOf(0) }
    var typed by remember(scenes) { mutableIntStateOf(if (moving) 0 else scenes[0].ask.length) }
    var phase by remember(scenes) { mutableIntStateOf(if (moving) 0 else 3) } // 0 typing, 1 sent, 2 thinking, 3 answered
    val scene = scenes[index.coerceIn(0, scenes.lastIndex)]
    // Plays only while its page is the one on screen (7.6.10); a page beside it stays composed.
    val shown = LocalPageShown.current
    LaunchedEffect(moving, shown, scenes) {
        if (!moving || !shown) return@LaunchedEffect
        while (true) {
            val s = scenes[index]
            phase = 0; typed = 0
            delay(350)
            while (typed < s.ask.length) { typed++; delay(28) }
            delay(250); phase = 1
            delay(250); phase = 2
            delay(700); phase = 3
            delay(2900)
            index = (index + 1) % scenes.size
        }
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).padding(12.dp),
    ) {
        header?.let { EmblemHeader(QIcons.Quado, it, Accent); Spacer(Modifier.height(10.dp)) }
        // Takes whatever height the slide gives it; 206 is the least a scene needs.
        Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 206.dp)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                // What was asked, once it's sent.
                AnimatedVisibility(visible = phase >= 1, enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { it / 2 }, exit = fadeOut(tween(120))) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Text(
                            scene.ask, color = TextPrimary, fontSize = 12.5.sp, lineHeight = 16.sp,
                            modifier = Modifier.padding(start = 40.dp).clip(RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)).background(Surface3).padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                }
                if (phase == 2) ThinkingDots()
                AnimatedVisibility(visible = phase >= 3, enter = fadeIn(tween(250)), exit = fadeOut(tween(120))) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // In its box, as every answer is in the app (7.3.1).
                        ReplyBox(com.quadrant.core.assist.ReplyCard.shape(scene.reply, scene.emblem))
                        scene.results.forEachIndexed { i, r ->
                            val icon = kindIcon(r.kind); val title = r.title; val detail = r.detail
                            var shown by remember(index, i) { mutableStateOf(!moving) }
                            LaunchedEffect(index, i, phase) { if (phase >= 3) { delay(150L + i * 180L); shown = true } }
                            AnimatedVisibility(visible = shown, enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 }) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Surface2)
                                        .border(1.dp, BorderColor, RoundedCornerShape(11.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
                                ) {
                                    Box(Modifier.size(24.dp).background(Accent.copy(alpha = 0.15f), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                                        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text(detail, color = TextMuted, fontSize = 10.5.sp, maxLines = 1)
                                    }
                                    Text("✓", color = Accent, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // The composer, with the request typing itself out.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(Surface2)
                .border(1.dp, BorderColor, RoundedCornerShape(999.dp)).padding(start = 12.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
        ) {
            val showing = if (phase == 0) scene.ask.take(typed) else ""
            Text(
                showing.ifEmpty { "Ask Quado…" }, color = if (showing.isEmpty()) TextMuted else TextPrimary, fontSize = 12.5.sp, maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(if (phase == 0 && typed > 0) Accent else Surface3),
                contentAlignment = Alignment.Center,
            ) { Icon(QIcons.ArrowUp, contentDescription = null, tint = if (phase == 0 && typed > 0) OnAccent else TextMuted, modifier = Modifier.size(14.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        if (scenes.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
            scenes.indices.forEach { i ->
                Box(Modifier.size(if (i == index) 14.dp else 5.dp, 5.dp).clip(CircleShape).background(if (i == index) Accent else Surface4))
            }
        }
    }
}

@Composable
private fun ThinkingDots() {
    val t = rememberInfiniteTransition(label = "demoThinking")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(start = 21.dp, top = 2.dp)) {
        (0 until 3).forEach { i ->
            val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(450, delayMillis = i * 140), RepeatMode.Reverse), label = "dot$i")
            Box(Modifier.size(6.dp).alpha(a).clip(CircleShape).background(TextSecondary))
        }
    }
}
