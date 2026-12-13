package com.quadrant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Once per process: a warm return to the app never replays the opening. */
private var opened = false

/**
 * The cold start opening (2026-12-01, the launch set), drawn over the app once it's set up:
 * the gem's four cells pop in one after another, like the Dubsar mark writing itself, then the
 * gem shrinks up and away while the cover lifts off the app. Under a second in all; only with
 * Full motion; never during onboarding (the caller passes [enabled]).
 */
@Composable
fun ColdOpen(
    enabled: Boolean,
    /**
     * The phone's system splash colour: the phone has already shown the whole gem on it, so
     * the opening starts from that exact picture (no pop) and lifts it off the app. Null on a
     * computer, where there's no system splash and the cells pop in.
     */
    splash: androidx.compose.ui.graphics.Color? = null,
    markSize: androidx.compose.ui.unit.Dp = if (splash != null) SPLASH_MARK else 96.dp,
) {
    val full = Motion.decorative
    val essential = Motion.essential
    // Minimal still gets the hand off, as a plain fade with nothing moving; Off cuts straight in.
    var showing by remember { mutableStateOf(enabled && !opened && (full || splash != null) && essential) }
    if (!showing) { opened = opened || enabled; return }
    val cells = remember { List(4) { Animatable(if (splash != null) 1f else 0f) } }
    val leave = remember { Animatable(0f) }
    val pop = motionSpring<Float>(Feel.SpatialFast)
    val glide = if (full) motionSpring<Float>(Feel.SpatialSlow) else motionTween<Float>(240)
    val colors = MarkColors
    LaunchedEffect(Unit) {
        opened = true
        // Do first, Schedule, Delegate, Eliminate: the order the eye reads the matrix.
        if (splash == null && full) {
            cells.forEachIndexed { i, a -> launch { delay(i * 55L); a.animateTo(1f, pop) } }
            delay(4 * 55L + 160L)
        } else delay(260L)  // the app's first data lands while the gem holds
        leave.animateTo(1f, glide)
        showing = false
    }
    val l = leave.value.coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = (1f - l * 1.25f).coerceIn(0f, 1f) },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - l * 1.6f).coerceIn(0f, 1f) }.background(splash ?: AppBg))
        Canvas(
            Modifier.size(markSize).graphicsLayer {
                if (full) {
                    val s = 1f - 0.55f * l
                    scaleX = s; scaleY = s
                    translationY = -l * 220f
                }
            },
        ) {
            if (splash != null) drawCircle(SPLASH_DISC.copy(alpha = (1f - l * 2f).coerceIn(0f, 1f)), radius = size.width * 0.85f)
            drawMark(colors, size.width, 0f, scales = cells.map { it.value.coerceAtLeast(0f) })
        }
    }
}


/**
 * The still picture the phone shows while its settings load: the same colour and gem as the
 * system splash, so the system splash, this, and [ColdOpen] read as one continuous moment
 * instead of splash, blank page, app.
 */
@Composable
fun SplashHold(splash: androidx.compose.ui.graphics.Color, markSize: androidx.compose.ui.unit.Dp = SPLASH_MARK) {
    val colors = MarkColors
    Box(Modifier.fillMaxSize().background(splash), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(markSize * 1.7f)) {
            drawCircle(SPLASH_DISC)
            val m = size.width / 1.7f
            translate((size.width - m) / 2f, (size.height - m) / 2f) { drawMark(colors, m, 0f) }
        }
    }
}

/** The system splash's gem and the disc Android draws behind a launcher icon, measured off a recording. */
private val SPLASH_MARK = 96.dp
private val SPLASH_DISC = androidx.compose.ui.graphics.Color(0xFF183532)
