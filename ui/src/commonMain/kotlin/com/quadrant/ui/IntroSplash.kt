package com.quadrant.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opens onboarding. The mark sits assembled in the middle, then its four cells fly apart to
 * the four corners of the screen while "Welcome to Quadrant" takes the space they left.
 * After a beat they glide back together onto the small logo in the first slide's header and
 * stop there — no overshoot, no bounce.
 *
 * Three keyframes per cell: C0 its slot in the big centred mark, C1 its screen corner,
 * C2 its slot in the header logo. `spread` carries C0→C1 and `gather` carries C1→C2.
 */
@Composable
fun IntroSplash(home: Rect?, onDone: () -> Unit) {
    val density = LocalDensity.current
    val appear = remember { Animatable(0f) }
    val spread = remember { Animatable(0f) }
    val gather = remember { Animatable(0f) }
    var phase by remember { mutableStateOf(0) }   // 0 centred · 1 apart · 2 gathering · 3 settling
    var origin by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    // Quado's own things slide in from the screen's edges and settle around the title, like
    // objects on a desk (2026-12-01, after the Relay opening the user liked), then leave as the
    // cells gather. Nothing slides on Minimal: they simply fade in.
    val desk = remember { List(4) { Animatable(0f) } }
    val settle = motionSpring<Float>(Feel.Spatial)
    val full = Motion.decorative
    LaunchedEffect(phase) {
        if (phase == 1) desk.forEachIndexed { i, a -> launch { delay(160L + i * 90L); a.animateTo(1f, settle) } }
    }

    LaunchedEffect(home != null) {
        if (home == null) return@LaunchedEffect
        appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        delay(350)
        phase = 1
        spread.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        delay(1400)
        phase = 2
        // Critically damped on purpose: the cells arrive at the header slot and stay there.
        // The old loose spring threw them past it and bounced them back, which read as a recoil.
        gather.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
        phase = 3
        delay(90)
        onDone()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot(); box = it.size },
    ) {
        val w = box.width.toFloat()
        val h = box.height.toFloat()
        val big = w / 3f
        val bigGap = big * 0.07f
        val bigCell = (big - bigGap) / 2f

        // Scrim holds until the cells are most of the way in, then the form rises under them.
        val lift = ((gather.value - 0.55f) / 0.4f).coerceIn(0f, 1f)
        Box(Modifier.fillMaxSize().background(AppBg.copy(alpha = 1f - lift)))

        if (w > 0f && h > 0f) {
            val centre = Offset(w / 2f, h * 0.42f)
            val inset = with(density) { 44.dp.toPx() }
            val topInset = with(density) { 84.dp.toPx() }   // clear the status bar and the skip links
            val bottomInset = with(density) { 96.dp.toPx() } // clear the page dots and nav bar

            // Header slots, once we know where the small logo lives.
            val smallW = home?.width ?: big
            val smallGap = smallW * 0.07f
            val smallCell = (smallW - smallGap) / 2f
            val homeTL = home?.let { Offset(it.left - origin.x, it.top - origin.y) } ?: (centre - Offset(big / 2f, big / 2f))

            val order = listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1) // (col, row)
            val g = gather.value
            val sp = spread.value

            Canvas(modifier = Modifier.fillMaxSize()) {
                order.forEachIndexed { i, (c, r) ->
                    // C0 — slot in the big centred mark
                    val c0 = Offset(
                        centre.x - big / 2f + c * (bigCell + bigGap) + bigCell / 2f,
                        centre.y - big / 2f + r * (bigCell + bigGap) + bigCell / 2f,
                    )
                    // C1 — its screen corner
                    val c1 = Offset(
                        if (c == 0) inset + bigCell / 2f else w - inset - bigCell / 2f,
                        if (r == 0) topInset + bigCell / 2f else h - bottomInset - bigCell / 2f,
                    )
                    // C2 — its slot in the header logo
                    val c2 = Offset(
                        homeTL.x + c * (smallCell + smallGap) + smallCell / 2f,
                        homeTL.y + r * (smallCell + smallGap) + smallCell / 2f,
                    )
                    val pos = when (phase) {
                        0, 1 -> lerp(c0, c1, sp)
                        else -> lerp(c1, c2, g)
                    }
                    // Shrink late (eased), so the coming together reads as cells, not dots.
                    val gc = g.coerceIn(0f, 1f)
                    val size = when (phase) {
                        0, 1 -> bigCell * appear.value
                        else -> bigCell + (smallCell - bigCell) * (gc * gc)
                    }
                    // Half a turn out, half a turn back: every cell lands the right way up.
                    val dir = if ((c + r) % 2 == 0) 1f else -1f
                    val rot = when (phase) {
                        0, 1 -> 180f * sp * dir
                        else -> 180f * dir + 180f * g * dir
                    }
                    if (size <= 0.5f) return@forEachIndexed
                    rotate(degrees = rot, pivot = pos) {
                        drawLogoCell(LogoColors[i], Offset(pos.x - size / 2f, pos.y - size / 2f), size, size * 0.42f)
                    }
                }
            }

            // They leave toward their own edge as the cells start home, gone by the time the cells land.
            val out = (gather.value / 0.7f).coerceIn(0f, 1f)
            val px = { d: Float -> with(density) { d.dp.toPx() } }
            DeskThing(desk[0].value, out, full, fromLeft = true, x = px(20f), y = h * 0.25f, w = w, tilt = -5f) { TaskThing() }
            DeskThing(desk[1].value, out, full, fromLeft = false, x = w - px(20f + 96f), y = h * 0.22f, w = w, tilt = 6f) { DayThing() }
            DeskThing(desk[2].value, out, full, fromLeft = true, x = px(28f), y = h * 0.55f, w = w, tilt = 4f) { NoteThing() }
            DeskThing(desk[3].value, out, full, fromLeft = false, x = w - px(20f + 176f), y = h * 0.6f, w = w, tilt = -3f) { ReplyThing() }

            // The title takes the centre once the cells have cleared it.
            AnimatedVisibility(
                visible = phase == 1 && sp > 0.55f,
                enter = fadeIn(tween(500)) + slideInVertically(spring(dampingRatio = 0.75f, stiffness = 200f)) { it / 3 },
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = centre.y - with(density) { 18.dp.toPx() } },
            ) {
                Row(modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    listOf("Welcome", "to", "Quado").forEach { word ->
                        Text(word, style = MaterialTheme.typography.displaySmall, fontSize = 30.sp)
                    }
                }
            }
        }
    }
}

private fun lerp(a: Offset, b: Offset, t: Float): Offset = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/** One desk object: [enter] 0 off its edge to 1 settled at ([x], [y]); [out] carries it back off. */
@Composable
private fun DeskThing(enter: Float, out: Float, full: Boolean, fromLeft: Boolean, x: Float, y: Float, w: Float, tilt: Float, content: @Composable () -> Unit) {
    if (enter <= 0.001f) return
    val edge = if (fromLeft) -w * 0.7f else w * 0.7f
    Box(
        Modifier.graphicsLayer {
            translationX = x + if (full) (1f - enter) * edge + out * edge else 0f
            translationY = y
            rotationZ = if (full) tilt * enter.coerceIn(0f, 1.2f) else tilt
            alpha = if (full) (1f - out * out).coerceIn(0f, 1f) else (enter * (1f - out)).coerceIn(0f, 1f)
            shadowElevation = 10f
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            clip = true
        },
    ) { content() }
}

@Composable
private fun TaskThing() {
    Row(
        Modifier.background(Surface1).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(16.dp).background(com.quadrant.core.data.Quadrant.entries.first().color(), androidx.compose.foundation.shape.CircleShape))
        Text("Call mom", fontSize = 14.sp, color = TextPrimary)
    }
}

@Composable
private fun DayThing() {
    androidx.compose.foundation.layout.Column(
        Modifier.size(96.dp, 92.dp).background(Surface1).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("DEC", fontSize = 11.sp, color = Accent, letterSpacing = 1.5.sp)
        Text("14", fontSize = 38.sp, color = TextPrimary)
    }
}

@Composable
private fun NoteThing() {
    androidx.compose.foundation.layout.Column(
        Modifier.size(132.dp, 92.dp).background(Surface1).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text("Ideas", fontSize = 13.sp, color = TextPrimary)
        listOf(1f, 0.8f, 0.6f).forEach { f -> Box(Modifier.fillMaxWidth(f).size(height = 5.dp, width = 1.dp).background(TextMuted.copy(alpha = 0.35f), androidx.compose.foundation.shape.RoundedCornerShape(3.dp))) }
    }
}

@Composable
private fun ReplyThing() {
    Row(
        Modifier.background(Surface1).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuadoMark(spread = 0f, size = 16.dp)
        Text("Added to Do first", fontSize = 13.sp, color = TextSecondary)
    }
}
