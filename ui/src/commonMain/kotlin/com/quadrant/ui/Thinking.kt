package com.quadrant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * What Quado says while it thinks. Cycles roughly every second and a half, so a long answer
 * reads as a train of thought rather than a stuck spinner.
 */
private val THINKING_WORDS = listOf(
    "Thinking", "Pondering", "Conceptualising", "Kerfuffling", "Mulling", "Ruminating", "Deliberating",
    "Cogitating", "Noodling", "Percolating", "Untangling", "Sifting", "Weighing it up", "Chewing it over",
    "Joining the dots", "Reading between the lines", "Consulting the calendar", "Squinting at Tuesday",
    "Doing the sums", "Rummaging", "Tidying the edges", "Lining things up", "Making sense of it",
    "Turning it over", "Sleeping on it (briefly)", "Herding the details", "Puzzling", "Marshalling",
)

/**
 * Quado at work (7.6.1, the user's recording: "add this animation for Quado's thinking and any
 * action it makes"). Four dots in the mark's colours turn about the centre, gather into a tight
 * cluster as they swell and darken, then spread apart again, small and light, about every 2.4
 * seconds. [urgency] (0..1) quickens the turn and the breath as a long wait winds on, so it reads
 * as "nearly there" without a percentage. Still (gathered) when animation is off.
 */
@Composable
fun QuadoOrbit(urgency: Float, size: Dp = 22.dp) {
    val level = LocalAnimationLevel.current
    var angle by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0.5f) }
    val still = level == com.quadrant.core.data.AnimationLevel.NONE
    // The loop runs once; the speed is read fresh each frame, so the wind-up is real.
    val speed = androidx.compose.runtime.rememberUpdatedState(urgency)
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) {
                val u = speed.value
                val dt = ((now - last) / 1_000_000_000.0).toFloat().coerceAtMost(0.1f)
                // About two thirds of a turn a second at rest, quicker as it winds up.
                angle = (angle + dt * (240f + 260f * u)) % 360f
                // One gather and spread every 2.4 s at rest, 1.4 s at the end.
                phase = (phase + dt / (2.4f - 1.0f * u)) % 1f
            }
            last = now
        }
    }
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        // 0 = spread out, 1 = gathered: eased so it lingers at each end, as the recording does.
        val g = if (still) 1f else (0.5f - 0.5f * cos(2.0 * PI * phase).toFloat())
        val ring = r * (0.74f - 0.56f * g)
        val dot = r * (0.12f + 0.12f * g)
        val alpha = 0.55f + 0.45f * g
        LogoColors.forEachIndexed { i, colour ->
            val a = ((angle + i * 90f).toDouble() * kotlin.math.PI / 180.0)
            drawCircle(colour.copy(alpha = alpha), dot, Offset(r + ring * cos(a).toFloat(), r + ring * sin(a).toFloat()))
        }
    }
}

/** The orbit plus the cycling word, shown in place of an answer while Quado works. */
@Composable
fun ThinkingRow(startedAt: Long, modifier: Modifier = Modifier) {
    // One order per run, so the words never repeat back to back.
    val words = remember(startedAt) { THINKING_WORDS.shuffled() }
    var elapsed by remember(startedAt) { mutableFloatStateOf(0f) }
    var word by remember(startedAt) { mutableIntStateOf(0) }
    LaunchedEffect(startedAt) {
        var next = 1.6f
        while (true) withFrameNanos { now ->
            elapsed = (now - startedAt) / 1_000_000_000f
            if (elapsed > next) { word++; next += 1.5f }
        }
    }
    // Typical answers land around twelve seconds; wind up towards that and hold near the top.
    val urgency = min(1f, max(0f, elapsed / 12f)).let { it * it * (3 - 2 * it) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier, horizontalArrangement = Arrangement.Start) {
        QuadoOrbit(urgency = urgency, size = 22.dp)
        Spacer(Modifier.width(12.dp))
        AnimatedContent(
            targetState = words[word % words.size],
            transitionSpec = wordSpec,
            label = "thinkingWord",
        ) { w -> Text("$w…", color = TextSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium) }
    }
}

private val wordSpec: androidx.compose.animation.AnimatedContentTransitionScope<String>.() -> androidx.compose.animation.ContentTransform = {
    (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(220))) togetherWith
        (slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(180)))
}
