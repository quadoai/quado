package com.quadrant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private val LISTENING_WORDS = listOf("Thinking", "Spelling it right", "Writing it down", "Getting ready")

/**
 * Quado meeting the person on the first onboarding step, in place of a plain "Hi". The thinking
 * mark from the chat waits, spins up while a name is typed, thinks for a moment once typing
 * stops, then types its hello out, the way it answers in the Meet Quado demo. The border runs
 * the logo's four colours round while it thinks. With motion off it simply shows the hello.
 */
@Composable
fun QuadoGreeting(name: String, modifier: Modifier = Modifier, textSize: Float = 15f) {
    val moving = Motion.essential
    val first = name.trim()
    val hello = "Hi $first, nice to meet you. Let's set Quado up your way."
    // 0 waiting, 1 listening, 2 thinking, 3 typing the hello, 4 said.
    var phase by remember { mutableIntStateOf(if (moving || first.isBlank()) 0 else 4) }
    var typed by remember { mutableIntStateOf(if (phase == 4) hello.length else 0) }
    var word by remember { mutableIntStateOf(0) }
    LaunchedEffect(first, moving) {
        if (first.isBlank()) { phase = 0; typed = 0; return@LaunchedEffect }
        if (!moving) { phase = 4; typed = hello.length; return@LaunchedEffect }
        phase = 1
        delay(650)
        phase = 2
        repeat(3) { delay(330); word++ }
        phase = 3; typed = 0
        while (typed < hello.length) { typed++; delay(24) }
        phase = 4
    }
    val urgency by animateFloatAsState(
        when (phase) { 1 -> 0.4f; 2 -> 1f; else -> 0f }, tween(if (phase == 2) 700 else 500), label = "greetUrgency",
    )
    val glow by animateFloatAsState(
        when (phase) { 0 -> 0f; 1, 2 -> 1f; else -> 0.45f }, tween(400), label = "greetGlow",
    )
    // The colours travel round the border, faster while it thinks.
    var spin by remember { mutableFloatStateOf(0f) }
    val shown = LocalPageShown.current
    LaunchedEffect(moving, shown) {
        if (!moving || !shown) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) spin = (spin + ((now - last) / 1e9f).coerceAtMost(0.1f) * (60f + 300f * urgency)) % 360f
            last = now
        }
    }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val shape = RoundedCornerShape(18.dp)
    val a = (spin.toDouble() * kotlin.math.PI / 180.0)
    val cx = box.width / 2f
    val cy = box.height / 2f
    val reach = maxOf(box.width, box.height) / 2f
    val edge = Brush.linearGradient(
        (LogoColors + LogoColors.first()).map { it.copy(alpha = glow) },
        start = Offset(cx + reach * cos(a).toFloat(), cy + reach * sin(a).toFloat()),
        end = Offset(cx - reach * cos(a).toFloat(), cy - reach * sin(a).toFloat()),
    )
    // A faint wash of the same colours behind the words while Quado thinks.
    val wash = Brush.linearGradient(
        (LogoColors + LogoColors.first()).map { it.copy(alpha = 0.10f * glow) },
        start = Offset(cx - reach * cos(a).toFloat(), cy - reach * sin(a).toFloat()),
        end = Offset(cx + reach * cos(a).toFloat(), cy + reach * sin(a).toFloat()),
    )
    Box(
        modifier.fillMaxWidth().onSizeChanged { box = it }.clip(shape).background(Surface1).background(wash)
            .border(1.dp, BorderColor, shape).border((1f + glow).dp, edge, shape)
            // Room for two lines, so the card keeps its height as the hello wraps.
            .heightIn(min = ((textSize + 5f) * 2f + 28f).dp).padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val lineKey = if (phase >= 3) -1 else phase * 100 + if (phase == 2) word else 0
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // With room to spare (the slide gives it the rest of the page) Quado takes the middle,
            // large; squeezed by the keyboard it is a row.
            val hero = maxHeight != androidx.compose.ui.unit.Dp.Infinity && maxHeight > 170.dp
            if (hero) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QuadoOrbit(urgency = urgency, size = 76.dp)
                    Spacer(Modifier.height(22.dp))
                    GreetingLine(lineKey, hello, typed, phase, textSize + 3f, Modifier.fillMaxWidth().padding(horizontal = 8.dp), center = true)
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                QuadoOrbit(urgency = urgency, size = 32.dp)
                Spacer(Modifier.width(14.dp))
                GreetingLine(lineKey, hello, typed, phase, textSize, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GreetingLine(key: Int, hello: String, typed: Int, phase: Int, textSize: Float, modifier: Modifier, center: Boolean = false) {
    val align = if (center) androidx.compose.ui.text.style.TextAlign.Center else null
    AnimatedContent(
        targetState = key,
        transitionSpec = {
            (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(220))) togetherWith
                (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)))
        },
        label = "greetLine",
        modifier = modifier,
        contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
    ) { k ->
        when {
            k == -1 -> Text(
                hello.take(typed) + if (phase == 3) "▍" else "",
                color = TextPrimary, fontSize = textSize.sp, lineHeight = (textSize + 5).sp, fontWeight = FontWeight.Medium, textAlign = align,
            )
            k == 0 -> Text("Waiting to meet you…", color = TextMuted, fontSize = (textSize - 1).sp, textAlign = align)
            k == 100 -> Text("Listening…", color = TextSecondary, fontSize = (textSize - 1).sp, fontWeight = FontWeight.Medium, textAlign = align)
            else -> Text("${LISTENING_WORDS[(k - 200) % LISTENING_WORDS.size]}…", color = TextSecondary, fontSize = (textSize - 1).sp, fontWeight = FontWeight.Medium, textAlign = align)
        }
    }
}
