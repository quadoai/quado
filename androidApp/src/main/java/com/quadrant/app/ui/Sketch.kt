package com.quadrant.app.ui

import com.quadrant.ui.*

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One finger-stroke: the points (in dp on the endless page), the colour and how wide the nib was. */
private class Stroke2(val colour: Color, val width: Float) {
    val points = mutableStateListOf<Offset>()
}

private val INKS = listOf(
    Color(0xFF0A2021), Color(0xFFE0603F), Color(0xFF1A93A8), Color(0xFF00696A),
    Color(0xFFD9A441), Color(0xFF9C8CE0), Color(0xFFFFFFFF),
)
private val NIBS = listOf(3f, 6f, 12f, 22f)
private const val MIN_ZOOM = 0.1f
private const val MAX_ZOOM = 4f

/**
 * A full-screen sketch pad on an endless page (2026-11-28, the user: paper styles, "zoom out and
 * endlessly move around"). One finger draws; two fingers move the page and pinch to zoom, as in
 * GoodNotes. Undoes stroke by stroke, and hands back a PNG of what was drawn (on its paper, unless
 * the paper is blank), which the note stores as an ordinary image attachment.
 */
@Composable
fun SketchSheet(visible: Boolean, onDismiss: () -> Unit, onSave: (Bitmap) -> Unit) {
    if (!visible) return
    val strokes = remember { mutableStateListOf<Stroke2>() }
    // Black on a dark canvas would be invisible, so the first ink follows the theme.
    val dark = IsDarkTheme
    var ink by remember(dark) { mutableStateOf(if (dark) INKS.last() else INKS.first()) }
    var nib by remember { mutableStateOf(NIBS[1]) }
    var paper by remember { mutableStateOf(InkPaper.BLANK) }
    var paperMenu by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val d = density.density
    val canvasColour = Surface1
    val rule = if (dark) Color.White.copy(alpha = 0.08f) else Color(0xFF8FA3BF).copy(alpha = 0.28f)
    // The note editor's keyboard would sit over the palette.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(Unit) { focus.clearFocus(); keyboard?.hide() }
    androidx.activity.compose.BackHandler(onBack = onDismiss)

    fun zoomAt(factor: Float, at: Offset) {
        val before = zoom * d
        val point = Offset(at.x / before + pan.x, at.y / before + pan.y)
        zoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val after = zoom * d
        pan = Offset(point.x - at.x / after, point.y - at.y / after)
    }
    fun fit() {
        val pts = strokes.flatMap { it.points }
        if (pts.isEmpty() || canvasSize.width == 0) { zoom = 1f; pan = Offset.Zero; return }
        val minX = pts.minOf { it.x } - 24f; val maxX = pts.maxOf { it.x } + 24f
        val minY = pts.minOf { it.y } - 24f; val maxY = pts.maxOf { it.y } + 24f
        zoom = minOf(canvasSize.width / d / (maxX - minX), canvasSize.height / d / (maxY - minY)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        pan = Offset(minX, minY)
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBg)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                IconChip(QIcons.Close, "Close", onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                Text("Draw", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconChip(QIcons.Undo, "Undo the last stroke", onClick = { strokes.removeLastOrNull() })
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Trash, "Clear", onClick = { strokes.clear() })
                Spacer(Modifier.width(6.dp))
                QButton("Add to note", enabled = strokes.isNotEmpty(), onClick = {
                    render(strokes, paper, canvasColour, rule, density)?.let(onSave)
                    onDismiss()
                })
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(canvasColour)
                    .border(1.dp, BorderColor, RoundedCornerShape(18.dp)),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(ink, nib) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val scale = zoom * d
                                fun toPage(o: Offset) = Offset(o.x / scale + pan.x, o.y / scale + pan.y)
                                val stroke = Stroke2(ink, nib).also { it.points += toPage(down.position) }
                                strokes += stroke
                                var moved = false
                                var twoFingers = false
                                var lastCentroid = Offset.Zero
                                var lastSpan = 0f
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressed = ev.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        // A second finger: this was a move or a pinch, not a stroke.
                                        if (!twoFingers) { strokes.remove(stroke); twoFingers = true; lastCentroid = Offset.Unspecified }
                                        val c = Offset(pressed.map { it.position.x }.average().toFloat(), pressed.map { it.position.y }.average().toFloat())
                                        val span = hypot(pressed[0].position.x - pressed[1].position.x, pressed[0].position.y - pressed[1].position.y)
                                        if (lastCentroid != Offset.Unspecified) {
                                            if (lastSpan > 0f && span > 0f) zoomAt(span / lastSpan, c)
                                            val sc = zoom * d
                                            pan = Offset(pan.x - (c.x - lastCentroid.x) / sc, pan.y - (c.y - lastCentroid.y) / sc)
                                        }
                                        lastCentroid = c; lastSpan = span
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    if (twoFingers) { ev.changes.forEach { it.consume() }; continue }
                                    val ch = pressed.first()
                                    val at = Offset(ch.position.x / (zoom * d) + pan.x, ch.position.y / (zoom * d) + pan.y)
                                    if (at != stroke.points.last()) { stroke.points += at; moved = true }
                                    ch.consume()
                                }
                                // A tap is a dot.
                                if (!twoFingers && !moved) stroke.points += stroke.points.first().let { it.copy(x = it.x + 0.1f) }
                            }
                        },
                ) {
                    val scale = zoom * d
                    drawInkPaper(paper, rule, scale, pan)
                    withTransform({ scale(scale, scale, Offset.Zero); translate(-pan.x, -pan.y) }) {
                        strokes.forEach { s -> drawPath(pathOf(s), s.colour, style = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                    }
                }
                if (strokes.isEmpty()) {
                    Text(
                        "Draw with one finger. Two fingers move and zoom.",
                        color = TextMuted, fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                // Zoom, in the corner where map and canvas apps keep it.
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(12.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(12.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val middle = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                    Text("−", color = TextSecondary, fontSize = 18.sp, modifier = Modifier.clickable { zoomAt(1 / 1.25f, middle) }.padding(horizontal = 12.dp, vertical = 6.dp))
                    Text("${(zoom * 100).roundToInt()}%", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.clickable { zoom = 1f; pan = Offset.Zero }.padding(horizontal = 6.dp, vertical = 8.dp))
                    Text("+", color = TextSecondary, fontSize = 18.sp, modifier = Modifier.clickable { zoomAt(1.25f, middle) }.padding(horizontal = 12.dp, vertical = 6.dp))
                    Text("Fit", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.clickable { fit() }.padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                INKS.forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(if (c == ink) 26.dp else 23.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (c == ink) 2.dp else 1.dp, if (c == ink) Accent else BorderAccent, CircleShape)
                            .clickable { ink = c },
                    )
                }
                Spacer(Modifier.weight(1f))
                NIBS.forEach { w ->
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (w == nib) Surface3 else Color.Transparent)
                            .clickable { nib = w },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size((w / 2.2f + 4).dp).clip(CircleShape).background(TextPrimary)) }
                }
                Box {
                    IconChip(QIcons.Pages, "Paper: ${paper.label}", onClick = { paperMenu = true })
                    androidx.compose.material3.DropdownMenu(expanded = paperMenu, onDismissRequest = { paperMenu = false }) {
                        InkPaper.entries.forEach { p ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(p.label, color = if (p == paper) Accent else TextPrimary, fontWeight = if (p == paper) FontWeight.SemiBold else FontWeight.Normal) },
                                onClick = { paper = p; paperMenu = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pathOf(s: Stroke2): Path = Path().apply {
    val pts = s.points
    if (pts.isEmpty()) return@apply
    moveTo(pts[0].x, pts[0].y)
    // Quadratic midpoints, so a fast finger still draws a smooth line.
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]
        quadraticTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
    }
    pts.lastOrNull()?.let { lineTo(it.x, it.y) }
}

/**
 * The drawing as a bitmap, trimmed to the ink with a small margin, at the screen's density: on its
 * paper when there is one, transparent when the paper is blank (as before).
 */
private fun render(strokes: List<Stroke2>, paper: InkPaper, canvasColour: Color, rule: Color, density: androidx.compose.ui.unit.Density): Bitmap? {
    if (strokes.isEmpty()) return null
    val pad = 12f
    var left = Float.MAX_VALUE; var top = Float.MAX_VALUE; var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
    strokes.forEach { s ->
        val half = s.width / 2f
        s.points.forEach { p ->
            left = minOf(left, p.x - half); top = minOf(top, p.y - half)
            right = maxOf(right, p.x + half); bottom = maxOf(bottom, p.y + half)
        }
    }
    left -= pad; top -= pad; right += pad; bottom += pad
    val d = density.density
    // Big drawings shrink to fit a 4096 pixel side, so the picture stays a picture and not a crash.
    val scale = minOf(d, 4096f / (right - left), 4096f / (bottom - top))
    val w = ((right - left) * scale).toInt().coerceAtLeast(1); val h = ((bottom - top) * scale).toInt().coerceAtLeast(1)
    val img = androidx.compose.ui.graphics.ImageBitmap(w, h)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())) {
        if (paper != InkPaper.BLANK) { drawRect(canvasColour); drawInkPaper(paper, rule, scale, Offset(left, top)) }
        withTransform({ scale(scale, scale, Offset.Zero); translate(-left, -top) }) {
            strokes.forEach { s -> drawPath(pathOf(s), s.colour, style = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
    return img.asAndroidBitmap()
}
