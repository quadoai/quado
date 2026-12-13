package com.quadrant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * A new chat starts with a wave of light (7.6.6, the user: "copy the animation of my phone plugging
 * in to charge, with that wave going from the bottom of my screen up"). Like the phone's charging
 * light, a glow wakes at the bottom edge, a soft grainy wash rolls up the whole screen with a gently
 * moving crest, and it fades away from the bottom up behind it. Ours is in the app's own ink (light
 * on dark, dark on light), carries a breath of the mark's four colours at its crest, and is shorter.
 * [trigger] plays it each time it goes up; nothing is drawn between waves or with motion off.
 */
@Composable
fun ChargeWave(trigger: Int, modifier: Modifier = Modifier) {
    val t = remember { Animatable(1f) }
    val moving = Motion.decorative
    LaunchedEffect(trigger) {
        if (trigger == 0 || !moving) return@LaunchedEffect
        t.snapTo(0f)
        t.animateTo(1f, tween(1150, easing = LinearEasing))
    }
    // Grain: fixed specks, lit only where the wash is.
    val grain = remember { List(520) { Offset(kotlin.random.Random.nextDouble().toFloat(), kotlin.random.Random.nextDouble().toFloat()) to (0.4f + kotlin.random.Random.nextDouble().toFloat() * 0.6f) } }
    if (t.value >= 1f) return
    val ink = TextPrimary
    val hues = LogoColors
    Canvas(modifier) {
        val p = t.value
        val h = size.height; val w = size.width
        fun out(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).pow(3)
        fun inn(x: Float) = x.coerceIn(0f, 1f).pow(2)
        // The crest rises from just below the screen to just above it; the wash fades up behind.
        val crest = h * (1.06f - 1.28f * out(p / 0.62f))
        val tail = h * (1.12f - 1.36f * inn((p - 0.30f) / 0.70f))
        val strength = 1f - inn((p - 0.55f) / 0.45f)
        // The first glow at the bottom edge, as the charger goes in.
        val wake = (1f - p / 0.22f).coerceIn(0f, 1f)
        if (wake > 0f) drawRect(
            Brush.radialGradient(listOf(ink.copy(alpha = 0.22f * wake), Color.Transparent), center = Offset(w / 2f, h + h * 0.04f), radius = w * 0.75f),
        )
        if (tail <= crest || strength <= 0f) return@Canvas
        val swell = 14f * density
        val path = Path().apply {
            moveTo(0f, tail)
            var x = 0f
            while (x <= w) {
                val y = crest + sin((x / w) * 2f * PI.toFloat() * 1.3f + p * 7f) * swell + sin((x / w) * PI.toFloat() * 5f - p * 4f) * swell * 0.35f
                lineTo(x, y); x += w / 24f
            }
            lineTo(w, tail); close()
        }
        val top = crest - swell * 1.4f
        val span = (tail - top).coerceAtLeast(1f)
        drawPath(
            path,
            Brush.verticalGradient(
                0f to Color.Transparent,
                (swell * 2.2f / span).coerceIn(0.01f, 0.4f) to ink.copy(alpha = 0.20f * strength),
                0.55f to ink.copy(alpha = 0.10f * strength),
                1f to Color.Transparent,
                startY = top, endY = tail,
            ),
        )
        // A breath of the mark's colours along the crest: the wave's own shape, faded above and below.
        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, w, h), androidx.compose.ui.graphics.Paint())
        drawPath(path, Brush.horizontalGradient(hues.map { it.copy(alpha = 0.22f * strength) }))
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, 0.35f to Color.Black, 1f to Color.Transparent,
                startY = crest - swell * 1.6f, endY = crest + swell * 5f,
            ),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
        drawContext.canvas.restore()
        grain.forEach { (o, a) ->
            val y = o.y * h
            if (y in crest..tail) drawCircle(ink.copy(alpha = 0.10f * a * strength), radius = 0.9f * density, center = Offset(o.x * w, y))
        }
    }
}
