package com.quadrant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.ThemeMode
import kotlinx.coroutines.launch

/**
 * The theme picker (7.5.5, the user: "find a unique way of selecting your desired preferences
 * … that isn't quite a button … and has an animation play on the interaction"). Each theme is
 * a little screen of the app drawn in that theme, so the choice is seen rather than read. A tap
 * presses the screen in; the picked one lifts, a sheen crosses it, an outline draws itself round
 * it and a tick pops in its corner. A marker under the row stretches from the old screen to the
 * new one, its front running ahead of its back. The new theme then simply applies (7.5.7: the
 * circle that spread it from the finger is gone, the user asked for it to go). The name and a line
 * about it roll in underneath.
 */
@Composable
fun ThemePicker(selected: ThemeMode, palette: AppPalette, onSelect: (ThemeMode) -> Unit, modifier: Modifier = Modifier) {
    val sfx = com.quadrant.ui.LocalSfx.current
    val moving = Motion.essential
    val modes = ThemeMode.entries
    val gap = 9.dp
    Column(modifier) {
        // Room above for the picked screen to lift into, outline and all.
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            modes.forEach { m ->
                ThemeScreen(
                    mode = m,
                    picked = m == selected,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onPick = {
                        if (m == selected) return@ThemeScreen
                        sfx(com.quadrant.ui.Sound.TAP)
                        onSelect(m)
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        StretchMarker(index = modes.indexOf(selected), count = modes.size, gap = gap)
        Spacer(Modifier.height(10.dp))
        val enter = if (moving) slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(320)) else EnterTransition.None
        val exit = if (moving) slideOutVertically(tween(220)) { -it / 3 } + fadeOut(tween(180)) else ExitTransition.None
        AnimatedContent(targetState = selected, transitionSpec = { enter togetherWith exit }, label = "themeName") { m ->
            Column(Modifier.fillMaxWidth()) {
                Text(m.label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(m.blurb, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
}

/** One theme as a small screen of the app. */
@Composable
private fun ThemeScreen(mode: ThemeMode, picked: Boolean, palette: AppPalette, onPick: () -> Unit, modifier: Modifier) {
    val moving = Motion.essential
    val decorative = Motion.decorative
    val scope = rememberCoroutineScope()
    val lift = remember { Animatable(if (picked) 1f else 0f) }
    val press = remember { Animatable(1f) }
    val ring = remember { Animatable(if (picked) 1f else 0f) }
    // 1 means the sheen has passed (or never started).
    val sheen = remember { Animatable(1f) }
    LaunchedEffect(picked) {
        if (!moving) { lift.snapTo(if (picked) 1f else 0f); ring.snapTo(if (picked) 1f else 0f); return@LaunchedEffect }
        launch { lift.animateTo(if (picked) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 340f)) }
        if (!picked) { ring.animateTo(0f, tween(180)); return@LaunchedEffect }
        if (ring.value >= 1f) return@LaunchedEffect
        launch { ring.snapTo(0f); ring.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
        if (decorative) { sheen.snapTo(0f); sheen.animateTo(1f, tween(760, easing = LinearOutSlowInEasing)) }
    }
    // The tap handler outlives compositions, so it reads the newest pick (and with it the newest
    // `selected`); a stale one couldn't go back to the theme the page opened on.
    val pick by rememberUpdatedState(onPick)
    val accentNow = Accent
    val inkOnAccent = OnAccent
    val edge = BorderAccent
    val look = remember(mode, palette) { ScreenLook.of(mode, palette) }
    Canvas(
        modifier
            .aspectRatio(0.64f)
            .graphicsLayer {
                val l = lift.value
                val s = press.value * (1f + 0.07f * l)
                scaleX = s; scaleY = s
                translationY = -5.dp.toPx() * l
            }
            .semantics {
                role = Role.RadioButton
                selected = picked
                contentDescription = "${mode.label} theme"
                onClick { pick(); true }
            }
            // A hand over each tile on a computer; nothing changes on a phone (7.19.0, the desktop's own copy is gone).
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .pointerInput(mode) {
                detectTapGestures(
                    onPress = {
                        scope.launch { press.animateTo(0.9f, spring(stiffness = 1400f)) }
                        tryAwaitRelease()
                        scope.launch { press.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 520f)) }
                    },
                    onTap = { pick() },
                )
            },
    ) {
        val r = 12.dp.toPx()
        val frame = RoundRect(Rect(Offset.Zero, size), CornerRadius(r))
        val clip = Path().apply { addRoundRect(frame) }
        clipPath(clip) {
            when (look) {
                is ScreenLook.One -> miniApp(look.p, look.dots)
                is ScreenLook.Split -> {
                    miniApp(look.a, look.dots)
                    // The other half across the diagonal: these follow the device.
                    val half = Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                    clipPath(half) { miniApp(look.b, look.dots) }
                }
            }
            val s = sheen.value
            if (s < 1f) {
                val x = -size.width * 0.6f + size.width * 2.2f * s
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.42f * (1f - s * 0.6f)), 1f to Color.Transparent,
                        start = Offset(x - size.width * 0.35f, 0f), end = Offset(x + size.width * 0.35f, size.height * 0.45f),
                    ),
                )
            }
        }
        drawRoundRect(edge.copy(alpha = 0.7f), cornerRadius = CornerRadius(r), style = Stroke(1.dp.toPx()))
        val g = ring.value
        if (g > 0.001f) {
            // The outline draws itself round the screen, just outside it.
            val out = 3.dp.toPx()
            val around = Path().apply { addRoundRect(RoundRect(Rect(-out, -out, size.width + out, size.height + out), CornerRadius(r + out))) }
            val measure = PathMeasure().apply { setPath(around, false) }
            val drawn = Path()
            measure.getSegment(0f, measure.length * g, drawn, true)
            drawPath(drawn, accentNow, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
            // And a tick pops into the corner as it closes.
            val t = ((g - 0.55f) / 0.45f).coerceIn(0f, 1f)
            if (t > 0f) {
                val pop = if (t < 0.7f) t / 0.7f * 1.18f else 1.18f - (t - 0.7f) / 0.3f * 0.18f
                val rad = 8.dp.toPx() * pop
                val c = Offset(size.width - 9.dp.toPx(), 9.dp.toPx())
                drawCircle(accentNow, rad, c)
                val u = rad / 8f
                val tick = Path().apply { moveTo(c.x - 3.4f * u, c.y + 0.2f * u); lineTo(c.x - 0.9f * u, c.y + 2.6f * u); lineTo(c.x + 3.6f * u, c.y - 2.4f * u) }
                drawPath(tick, inkOnAccent, style = Stroke(1.7f * u, cap = StrokeCap.Round))
            }
        }
    }
}

/** What a theme's screen is painted with: one palette, or two either side of a diagonal. */
private sealed class ScreenLook {
    abstract val dots: List<Color>
    class One(val p: Palette, override val dots: List<Color>) : ScreenLook()
    class Split(val a: Palette, val b: Palette, override val dots: List<Color>) : ScreenLook()

    companion object {
        private val hues = listOf(QuadrantHues["do"]!!, QuadrantHues["schedule"]!!, QuadrantHues["delegate"]!!)
        private val greys = listOf(Color(0xFF8A8A8A), Color(0xFF5E5E5E), Color(0xFFB0B0B0))
        private val silvers = listOf(Color(0xFFE4E8EE), Color(0xFFB8BFC9), Color(0xFF8D95A1))
        fun of(mode: ThemeMode, palette: AppPalette): ScreenLook = when (mode) {
            ThemeMode.SYSTEM -> Split(paletteFor(ThemeMode.LIGHT, palette, false), paletteFor(ThemeMode.DARK, palette, true), hues)
            ThemeMode.MONO -> One(monoPalette(true), greys)
            ThemeMode.SILVER -> One(silverPalette(), silvers)
            else -> One(paletteFor(mode, palette, true), hues)
        }
    }
}

/** The app in miniature: a heading, three task cards and the bar along the bottom. */
private fun DrawScope.miniApp(p: Palette, dots: List<Color>) {
    drawRect(p.bg)
    val u = size.width / 20f
    fun bar(x: Float, y: Float, w: Float, h: Float, c: Color) = drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(h * u / 2f))
    bar(2.6f, 3f, 9f, 1.5f, p.textPrimary)
    bar(2.6f, 5.4f, 5.5f, 1f, p.textMuted)
    dots.forEachIndexed { i, dot ->
        val top = 8.4f + i * 5.9f
        drawRoundRect(p.surface1, Offset(2f * u, top * u), Size(16f * u, 4.9f * u), CornerRadius(1.4f * u))
        drawRoundRect(p.border, Offset(2f * u, top * u), Size(16f * u, 4.9f * u), CornerRadius(1.4f * u), style = Stroke(0.25f * u))
        drawCircle(dot, 1.05f * u, Offset(4.4f * u, (top + 2.45f) * u))
        bar(6.6f, top + 1.4f, 8.5f, 1f, p.textPrimary.copy(alpha = 0.85f))
        bar(6.6f, top + 3f, 5f, 0.8f, p.textMuted)
    }
    val navTop = size.height / u - 4.6f
    drawRoundRect(p.surface2, Offset(2f * u, navTop * u), Size(16f * u, 3.2f * u), CornerRadius(1.6f * u))
    listOf(6f, 10f, 14f).forEachIndexed { i, x ->
        drawCircle(if (i == 1) p.accent else p.textMuted, 0.75f * u, Offset(x * u, (navTop + 1.6f) * u))
    }
}

/**
 * The marker under the row. Its two ends move on their own springs, the front quick and the back
 * slow, so going from one theme to another it stretches across the gap and then gathers itself.
 */
@Composable
private fun StretchMarker(index: Int, count: Int, gap: androidx.compose.ui.unit.Dp) {
    val moving = Motion.essential
    val accent = Accent
    var width by remember { mutableIntStateOf(0) }
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    val half = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { gap.toPx() }
    LaunchedEffect(index, width) {
        if (width == 0) return@LaunchedEffect
        val tile = (width - gapPx * (count - 1)) / count
        val centre = index * (tile + gapPx) + tile / 2f
        val l = centre - half; val r = centre + half
        if (!placed || !moving) { left.snapTo(l); right.snapTo(r); placed = true; return@LaunchedEffect }
        val forward = r > right.value
        val quick = spring<Float>(dampingRatio = 0.78f, stiffness = 620f)
        val slow = spring<Float>(dampingRatio = 0.72f, stiffness = 150f)
        launch { left.animateTo(l, if (forward) slow else quick) }
        launch { right.animateTo(r, if (forward) quick else slow) }
    }
    Canvas(Modifier.fillMaxWidth().height(4.dp).onSizeChanged { width = it.width }) {
        if (!placed) return@Canvas
        val a = minOf(left.value, right.value); val b = maxOf(left.value, right.value)
        drawRoundRect(accent, Offset(a, 0f), Size(b - a, size.height), CornerRadius(size.height / 2f))
    }
}
