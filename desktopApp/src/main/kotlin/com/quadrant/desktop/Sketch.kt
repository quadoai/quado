package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Note
import java.awt.BasicStroke
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage

/** One drawn stroke: its points, its colour and how wide the nib was. */
private class Stroke2(val colour: Color, val width: Float) {
    val points = mutableStateListOf<Offset>()
}

private val INKS = listOf(
    Color(0xFF0A2021), Color(0xFFE0603F), Color(0xFF1A93A8), Color(0xFF00696A),
    Color(0xFFD9A441), Color(0xFF9C8CE0), Color(0xFFFFFFFF),
)
private val NIBS = listOf(3f, 6f, 12f, 22f)

/**
 * The drawing pad, the phone's one with a mouse or a trackpad instead of a finger. It hands
 * back a transparent PNG trimmed to the ink, which the note keeps as an ordinary image —
 * so a drawing exports, backs up and opens like any other attachment.
 */
@Composable
fun SketchOverlay(state: AppState, note: Note) {
    val strokes = remember { mutableStateListOf<Stroke2>() }
    var ink by remember { mutableStateOf(INKS.first()) }
    var nib by remember { mutableStateOf(NIBS[1]) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxSize().padding(28.dp).clip(RoundedCornerShape(16.dp)).background(Surface1)
                .border(1.dp, BorderAccent, RoundedCornerShape(16.dp)).padding(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Drawing", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(14.dp))
                INKS.forEach { c ->
                    Box(
                        Modifier.padding(horizontal = 3.dp).size(20.dp).clip(CircleShape).background(c)
                            .border(if (c == ink) 2.dp else 1.dp, if (c == ink) TextPrimary else BorderColor, CircleShape)
                            .clickable { ink = c },
                    )
                }
                Spacer(Modifier.width(14.dp))
                NIBS.forEach { w ->
                    Box(
                        Modifier.padding(horizontal = 3.dp).size(24.dp).clip(CircleShape)
                            .background(if (w == nib) Surface3 else Color.Transparent)
                            .clickable { nib = w },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size((w / 1.6f).coerceAtLeast(3f).dp).clip(CircleShape).background(TextSecondary))
                    }
                }
                Spacer(Modifier.weight(1f))
                Chip("Undo", enabled = strokes.isNotEmpty()) { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
                Spacer(Modifier.width(6.dp))
                Chip("Clear", enabled = strokes.isNotEmpty()) { strokes.clear() }
                Spacer(Modifier.width(6.dp))
                Chip("Cancel") { state.drawingFor = null }
                Spacer(Modifier.width(6.dp))
                Btn("Save", enabled = strokes.isNotEmpty()) {
                    val image = render(strokes, canvasSize)
                    if (image != null) {
                        val added = Attachments.saveDrawing(note.id, image)
                        if (added != null) {
                            state.run {
                                val current = state.content.notesNow().firstOrNull { it.id == note.id } ?: note
                                state.content.updateNote(current.copy(attachments = current.attachments + added))
                            }
                            state.say("Drawing saved to the note")
                        }
                    }
                    state.drawingFor = null
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Surface2)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    // Writing the size during drawing would be a write inside layout; this
                    // records it once, when it actually changes.
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(ink, nib) {
                        detectDragGestures(
                            onDragStart = { start -> strokes += Stroke2(ink, nib).also { it.points += start } },
                            onDrag = { change, _ -> strokes.lastOrNull()?.points?.add(change.position) },
                        )
                    }
                    .pointerInput(ink, nib) {
                        detectTapGestures { p -> strokes += Stroke2(ink, nib).also { it.points += p; it.points += p } }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    strokes.forEach { s ->
                        if (s.points.size < 2) return@forEach
                        val path = Path().apply {
                            moveTo(s.points.first().x, s.points.first().y)
                            s.points.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, s.colour, style = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                if (strokes.isEmpty()) {
                    Text("Draw here", color = TextMuted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

/** The strokes as a transparent PNG, cropped to the ink with a small margin. */
private fun render(strokes: List<Stroke2>, size: IntSize): BufferedImage? {
    if (strokes.isEmpty() || size.width <= 0) return null
    val points = strokes.flatMap { it.points }
    if (points.isEmpty()) return null
    val pad = strokes.maxOf { it.width } + 8f
    val minX = (points.minOf { it.x } - pad).coerceAtLeast(0f)
    val minY = (points.minOf { it.y } - pad).coerceAtLeast(0f)
    val maxX = (points.maxOf { it.x } + pad).coerceAtMost(size.width.toFloat())
    val maxY = (points.maxOf { it.y } + pad).coerceAtMost(size.height.toFloat())
    val w = (maxX - minX).toInt().coerceAtLeast(1)
    val h = (maxY - minY).toInt().coerceAtLeast(1)
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    strokes.forEach { s ->
        if (s.points.isEmpty()) return@forEach
        g.color = java.awt.Color(s.colour.red, s.colour.green, s.colour.blue, s.colour.alpha)
        g.stroke = BasicStroke(s.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val path = Path2D.Float()
        path.moveTo(s.points.first().x - minX, s.points.first().y - minY)
        s.points.drop(1).forEach { path.lineTo(it.x - minX, it.y - minY) }
        g.draw(path)
    }
    g.dispose()
    return image
}
