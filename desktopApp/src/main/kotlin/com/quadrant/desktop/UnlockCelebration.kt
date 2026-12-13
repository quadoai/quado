package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Unlocked
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Plus or Ultra coming on (7.3.0), as on the phone: the mark's cells fly in and snap together, a
 * burst of little cells in the four colours, the glowing ring, then what the plan opens up.
 */
@Composable
fun UnlockCelebration(plan: Plan?, onDone: () -> Unit) {
    var shown by remember { mutableStateOf(plan) }
    if (plan != null) shown = plan
    val fade by animateFloatAsState(if (plan != null) 1f else 0f, tween(if (plan != null) 260 else 220))
    val p = shown ?: return
    if (plan == null && fade == 0f) return
    val moving = Motion.decorative

    val gather = remember(p) { Animatable(if (moving) 1f else 0f) }
    val burst = remember(p) { Animatable(0f) }
    var lines by remember(p) { mutableStateOf(0) }
    LaunchedEffect(p) {
        Sfx.play(Sound.DONE)
        if (moving) gather.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
        kotlinx.coroutines.coroutineScope {
            if (moving) launch { burst.animateTo(1f, tween(1700, easing = LinearEasing)) }
            repeat(p.highlights.size) { kotlinx.coroutines.delay(if (moving) 140 else 0); lines++ }
        }
    }
    val colors = Quadrant.entries.map { it.color() }
    val bits = remember(p) {
        val r = Random(p.ordinal * 31 + 7)
        List(64) {
            val a = r.nextFloat() * 6.2832f
            floatArrayOf(cos(a), sin(a), 0.45f + r.nextFloat() * 0.75f, 5f + r.nextFloat() * 7f, r.nextInt(4).toFloat(), r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 540f)
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(AppBg.copy(alpha = 0.94f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        if (moving) Canvas(Modifier.fillMaxSize()) {
            val t = burst.value
            if (t <= 0f || t >= 1f) return@Canvas
            val c = Offset(size.width / 2f, size.height * 0.34f)
            val reach = size.minDimension * 0.55f
            bits.forEach { b ->
                val d = reach * b[2] * (1f - (1f - t) * (1f - t))
                val at = Offset(c.x + b[0] * d, c.y + b[1] * d + size.height * 0.2f * t * t)
                val px = b[3] * density
                rotate(b[5] + b[6] * t, at) {
                    drawRoundRect(colors[b[4].toInt()].copy(alpha = (1f - t).coerceIn(0f, 1f)), topLeft = Offset(at.x - px / 2f, at.y - px / 2f), size = Size(px, px), cornerRadius = CornerRadius(px * 0.35f))
                }
            }
        }
        Column(Modifier.width(460.dp).padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val pop by animateFloatAsState(if (gather.value < 0.05f) 1f else 0.86f, spring(dampingRatio = 0.4f))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                Box(Modifier.size(130.dp).graphicsLayer { scaleX = pop; scaleY = pop; alpha = 1f - gather.value }.clip(CircleShape).premiumGlow(CircleShape, 2.dp))
                QuadoMark(spread = gather.value, size = 88.dp, modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop; rotationZ = gather.value * 90f })
            }
            Spacer(Modifier.height(22.dp))
            Text(Unlocked.title(p), color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(Unlocked.line(p), color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                p.highlights.forEachIndexed { i, h ->
                    val inn by animateFloatAsState(if (i < lines) 1f else 0f, tween(motionDuration(320), easing = FastOutSlowInEasing))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = inn; translationY = (1f - inn) * 16f }
                            .clip(RoundedCornerShape(12.dp)).background(Surface1).padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(colors[i % 4]))
                        Spacer(Modifier.width(12.dp))
                        Text(h, color = TextPrimary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Btn(Unlocked.GO, modifier = Modifier.fillMaxWidth()) { onDone() }
        }
    }
}
