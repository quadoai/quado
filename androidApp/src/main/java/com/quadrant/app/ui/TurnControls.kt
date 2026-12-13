package com.quadrant.app.ui

import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** An angle the way people say it: whole degrees plain, halves with their .5. */
fun degreesWords(d: Float): String {
    val r = (d * 2).roundToInt() / 2f
    val s = if (r % 1f == 0f) r.toInt().toString() else String.format(java.util.Locale.US, "%.1f", r)
    return "$s°"
}

/**
 * A ruler to straighten by: drag it sideways and the angle under the centre line is the one
 * chosen, in half degrees, from [range]. Zero pulls the ruler to it and taps the phone as it
 * lands; a double tap goes back to zero.
 */
@Composable
fun AngleRuler(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = -45f..45f, fadeTo: androidx.compose.ui.graphics.Color = AppBg) {
    val haptic = LocalHapticFeedback.current
    val latest by rememberUpdatedState(value)
    val tick = TextMuted
    val strong = TextSecondary
    val accent = Accent
    val fade = fadeTo
    var raw by remember { mutableStateOf(value) }
    LaunchedEffect(value) { if (abs(raw - value) > 0.6f) raw = value }
    Canvas(
        modifier.fillMaxWidth().height(54.dp).clipToBounds()
            .pointerInput(range) {
                val spacing = 9.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { raw = latest },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        raw = (raw - dx / spacing).coerceIn(range.start, range.endInclusive)
                        // Snap to half degrees, and let zero hold on to the ruler a little.
                        val next = if (abs(raw) < 0.75f) 0f else (raw * 2).roundToInt() / 2f
                        if (next != latest) {
                            if (next == 0f || next % 5f == 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(next)
                        }
                    },
                )
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { raw = 0f; onChange(0f) }) },
    ) {
        val spacing = 9.dp.toPx()
        val mid = size.width / 2
        val base = size.height - 4.dp.toPx()
        var d = range.start.toInt()
        while (d <= range.endInclusive.toInt()) {
            val x = mid + (d - value) * spacing
            if (x in -spacing..size.width + spacing) {
                val major = d % 5 == 0
                val len = if (d == 0) 26.dp.toPx() else if (major) 18.dp.toPx() else 10.dp.toPx()
                drawLine(if (major) strong else tick, Offset(x, base), Offset(x, base - len), strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx(), cap = StrokeCap.Round)
            }
            d++
        }
        // The centre line: what's under it is the angle.
        drawLine(accent, Offset(mid, 2.dp.toPx()), Offset(mid, size.height), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        // Fade the ends into the panel.
        val edge = size.width * 0.18f
        drawRect(Brush.horizontalGradient(listOf(fade, fade.copy(alpha = 0f)), startX = 0f, endX = edge), size = size.copy(width = edge))
        drawRect(Brush.horizontalGradient(listOf(fade.copy(alpha = 0f), fade), startX = size.width - edge, endX = size.width), topLeft = Offset(size.width - edge, 0f), size = size.copy(width = edge))
    }
}

/**
 * Turning something: a quarter turn either way, and a ruler for the fine angle in between.
 * Shows the whole angle above the ruler; Reset puts both back.
 */
@Composable
fun TurnPanel(
    quarters: Int,
    tilt: Float,
    onQuarters: (Int) -> Unit,
    onTilt: (Float) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
    fine: Boolean = true,
) {
    val total = ((quarters * 90 + tilt) % 360f + 540f) % 360f - 180f
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconChip(QIcons.Rotate, "Turn left 90 degrees", modifier = Modifier.graphicsLayer { scaleX = -1f }, onClick = { onQuarters(quarters - 1) })
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(degreesWords(total), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(if (fine) "Drag the ruler to straighten" else "A quarter turn each way", color = TextMuted, fontSize = 11.sp)
            }
            IconChip(QIcons.Rotate, "Turn right 90 degrees", onClick = { onQuarters(quarters + 1) })
        }
        if (fine) AngleRuler(tilt, onTilt, Modifier.padding(top = 4.dp), fadeTo = Surface1)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QButton("Reset", primary = false, onClick = { onQuarters(0); onTilt(0f) }, modifier = Modifier.weight(1f))
            QButton("Cancel", primary = false, onClick = onCancel, modifier = Modifier.weight(1f))
            QButton("Apply", onClick = onApply, modifier = Modifier.weight(1.3f))
        }
    }
}

