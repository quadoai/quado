package com.quadrant.ui


import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Quado's mark (the spruce emerald cut gem, 2026-11-25; `tools/make-gem-logo.py` makes `site/mark.svg`
 * and `ic_launcher_foreground.xml` to match): four quarters of one stone, the Do first quarter in coral,
 * in line with the other three (2026-11-26), and a small tangerine spark in the window where they meet.
 * Drawn in code so it can animate: each cell pops in with a spring, staggered, when [animate] is true.
 */
@Composable
fun QuadrantLogo(size: Dp, animate: Boolean = false, modifier: Modifier = Modifier) {
    val scales = remember { List(4) { Animatable(if (animate) 0f else 1f) } }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        scales.forEachIndexed { i, a ->
            launch {
                delay(120L * i)
                a.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }
    val colors = MarkColors
    Canvas(modifier = modifier.size(size)) { drawMark(colors, this.size.width, 0f, scales.map { it.value }) }
}

/** The mark's geometry in a 64 unit box (tools/make-gem-logo.py is the same numbers): the stone's girdle and table. */
private val GIRDLE = listOf(20f to 6f, 44f to 6f, 58f to 20f, 58f to 44f, 44f to 58f, 20f to 58f, 6f to 44f, 6f to 20f)
private val TABLE = listOf(25.5f to 15f, 38.5f to 15f, 49f to 25.5f, 49f to 38.5f, 38.5f to 49f, 25.5f to 49f, 15f to 38.5f, 15f to 25.5f)
private val QUARTERS = listOf(Rect4(0f, 0f, 30.6f, 30.6f), Rect4(33.4f, 0f, 64f, 30.6f), Rect4(0f, 33.4f, 30.6f, 64f), Rect4(33.4f, 33.4f, 64f, 64f))
private data class Rect4(val l: Float, val t: Float, val r: Float, val b: Float)

private fun Color.shade(k: Float): Color = if (k >= 0f) Color(red + (1f - red) * 0.55f * k, green + (1f - green) * 0.55f * k, blue + (1f - blue) * 0.55f * k, alpha)
    else (-k).let { m -> Color(red + (0.024f - red) * 0.55f * m, green + (0.10f - green) * 0.55f * m, blue + (0.11f - blue) * 0.55f * m, alpha) }

/** How lit a facet is by the light from the top left, from the direction of its middle. */
private fun lit(poly: List<Pair<Float, Float>>): Float {
    val cx = poly.sumOf { it.first.toDouble() }.toFloat() / poly.size - 32f; val cy = poly.sumOf { it.second.toDouble() }.toFloat() / poly.size - 32f
    val n = kotlin.math.sqrt(cx * cx + cy * cy).coerceAtLeast(0.001f)
    return (cx / n) * -0.62f + (cy / n) * -0.78f
}

private val FACETS: List<Pair<List<Pair<Float, Float>>, Float>> = (0 until 8).flatMap { i ->
    val a = GIRDLE[i]; val b = GIRDLE[(i + 1) % 8]; val ta = TABLE[i]; val tb = TABLE[(i + 1) % 8]
    val m = (ta.first + tb.first) / 2f to (ta.second + tb.second) / 2f
    listOf(listOf(a, b, m) to 0f, listOf(a, m, ta) to -0.15f, listOf(b, tb, m) to 0.15f)
}

/**
 * Quado's mark (2026-11-24, the user's pick: the spruce emerald with the Do first corner in coral, in
 * line with the other three). Drawn larger than about 72 px it is the detailed cut (sixteen lit facets, a glint); smaller, the
 * simple one (each piece stone and table) so it stays crisp. [spread] 0 is the stone; 1 sends each quarter
 * to its corner of the box (the Quado page and tab), and the spark goes.
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMark(colors: List<Color>, big: Float, spread: Float, scales: List<Float> = List(4) { 1f }, cellScale: Float = 1f, alpha: Float = 1f) {
    val w = size.width; val h = size.height
    val unit = big / 64f * (if (spread > 0f) cellScale.coerceAtLeast(0.2f).let { 1f + (it - 1f) * spread } else 1f)
    val ox = w / 2f - 32f * unit; val oy = h / 2f - 32f * unit
    val detailed = big >= 72f
    val coral = colors[0]; val spruce = colors[1].copy(alpha = 1f)
    val steps = listOf(0f, 0.05f, -0.18f, -0.34f)
    fun path(poly: List<Pair<Float, Float>>, dx: Float, dy: Float) = androidx.compose.ui.graphics.Path().apply {
        poly.forEachIndexed { k, (x, y) -> if (k == 0) moveTo(ox + dx + x * unit, oy + dy + y * unit) else lineTo(ox + dx + x * unit, oy + dy + y * unit) }
        close()
    }
    QUARTERS.forEachIndexed { i, q ->
        val s = scales.getOrElse(i) { 1f }
        if (s <= 0.01f) return@forEachIndexed
        val sx = if (i % 2 == 0) -1f else 1f; val sy = if (i < 2) -1f else 1f
        val lift = 0f // the Do first corner sits in line with the other three (the user, 26 Nov)
        val dx = lift + spread * (w / 2f - 32f * unit) * sx * 0.98f
        val dy = lift + spread * (h / 2f - 32f * unit) * sy * 0.98f
        val base = (if (i == 0) coral else spruce).let { it.copy(alpha = (it.alpha * alpha * s).coerceIn(0f, 1f)) }
        clipRect(ox + dx + q.l * unit, oy + dy + q.t * unit, ox + dx + q.r * unit, oy + dy + q.b * unit) {
            if (detailed) {
                FACETS.forEach { (poly, bias) -> drawPath(path(poly, dx, dy), base.shade((lit(poly) * 0.75f + bias).coerceIn(-1f, 1f))) }
                drawPath(path(TABLE, dx, dy), base.shade(0.18f))
                drawPath(path(TABLE, dx, dy), Color.White.copy(alpha = 0.35f * base.alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.5f * unit))
            } else {
                drawPath(path(GIRDLE, dx, dy), base.shade(steps[i]))
                drawPath(path(TABLE, dx, dy), base.shade(steps[i] + 0.32f))
            }
        }
    }
    fun star(cx: Float, cy: Float, r: Float, c: Color) {
        val k = r * 0.18f
        drawPath(androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - r); quadraticTo(cx + k, cy - k, cx + r, cy); quadraticTo(cx + k, cy + k, cx, cy + r)
            quadraticTo(cx - k, cy + k, cx - r, cy); quadraticTo(cx - k, cy - k, cx, cy - r); close()
        }, c)
    }
    val calm = (1f - spread * 2.5f).coerceIn(0f, 1f) * alpha
    if (calm > 0.01f) {
        star(ox + 32f * unit, oy + 32f * unit, 3.4f * unit, SparkColor.copy(alpha = calm))
        if (detailed) star(ox + 21.5f * unit, oy + 16f * unit, 3f * unit, Color.White.copy(alpha = 0.9f * calm))
    }
}

/** One glossy cell of the mark. Shared by [QuadrantLogo] and the onboarding splash. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLogoCell(color: Color, topLeft: Offset, w: Float, radius: Float) {
    // Body
    drawRoundRect(
        brush = Brush.linearGradient(listOf(color.lighten(0.12f), color.darken(0.08f)), start = topLeft, end = Offset(topLeft.x + w, topLeft.y + w)),
        topLeft = topLeft, size = Size(w, w), cornerRadius = CornerRadius(radius),
    )
    // Bubble gloss
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0f)), startY = topLeft.y, endY = topLeft.y + w * 0.55f),
        topLeft = Offset(topLeft.x + w * 0.12f, topLeft.y + w * 0.08f), size = Size(w * 0.76f, w * 0.45f), cornerRadius = CornerRadius(radius * 0.8f),
    )
}

private fun Color.lighten(f: Float) = Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, alpha)
private fun Color.darken(f: Float) = Color(red * (1f - f), green * (1f - f), blue * (1f - f), alpha)

/**
 * The mark with its four cells pulled apart. [spread] 0 is the ordinary logo; 1 puts each
 * cell in its own corner of the box, which is how Quado wears it: in the tab bar when
 * selected, across the Quado screen as it opens, and on its widget.
 */
@Composable
fun QuadoMark(spread: Float, size: Dp, modifier: Modifier = Modifier, alpha: Float = 1f, cellScale: Float = 1f) {
    // A zero size means "the caller sized me" (fillMaxSize on the Quado page).
    val colors = MarkColors
    Canvas(modifier = if (size > 0.dp) modifier.size(size) else modifier) {
        drawMark(colors, minOf(this.size.width, this.size.height), spread, cellScale = cellScale, alpha = alpha)
    }
}

fun navIcon(tab: com.quadrant.core.data.NavTab): androidx.compose.ui.graphics.vector.ImageVector = when (tab) {
    com.quadrant.core.data.NavTab.MATRIX -> QIcons.Matrix
    com.quadrant.core.data.NavTab.CALENDAR -> QIcons.Calendar
    com.quadrant.core.data.NavTab.NOTES -> QIcons.Note
    com.quadrant.core.data.NavTab.QUADO -> QIcons.Quado
}
