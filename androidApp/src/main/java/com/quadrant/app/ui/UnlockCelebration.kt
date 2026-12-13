package com.quadrant.app.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.graphics.Color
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
 * The moment Plus or Ultra comes on (7.3.0). The mark's four cells fly in from the corners and
 * snap together, a burst of little cells in the four colours goes out from it and drifts down,
 * the glowing outline rings it, and what the plan opens up arrives a line at a time. One button
 * puts it away. With animation turned down, it simply fades in.
 */
@Composable
fun UnlockCelebration(plan: Plan?, onDone: () -> Unit) {
    var shown by remember { mutableStateOf(plan) }
    if (plan != null) shown = plan
    val fade by animateFloatAsState(if (plan != null) 1f else 0f, tween(if (plan != null) 260 else 220), label = "unlockFade")
    val p = shown ?: return
    if (plan == null && fade == 0f) return
    val moving = Motion.decorative
    androidx.activity.compose.BackHandler(enabled = plan != null) { onDone() }
    val sfx = com.quadrant.ui.LocalSfx.current

    val gather = remember(p) { Animatable(if (moving) 1f else 0f) }
    val burst = remember(p) { Animatable(0f) }
    var lines by remember(p) { mutableStateOf(0) }
    LaunchedEffect(p) {
        sfx(com.quadrant.ui.Sound.DONE)
        if (moving) {
            gather.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
        }
        kotlinx.coroutines.coroutineScope {
            if (moving) launch { burst.animateTo(1f, tween(1700, easing = LinearEasing)) }
            repeat(p.highlights.size) { kotlinx.coroutines.delay(if (moving) 140 else 0); lines++ }
        }
    }
    val colors = Quadrant.entries.map { it.color() }
    // The burst: little cells of the mark, each with its own way out.
    val bits = remember(p) {
        val r = Random(p.ordinal * 31 + 7)
        List(56) {
            val a = r.nextFloat() * 6.2832f
            Bit(cos(a), sin(a), 0.45f + r.nextFloat() * 0.75f, 5f + r.nextFloat() * 7f, r.nextInt(4), r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 540f)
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
            val c = Offset(size.width / 2f, size.height * 0.36f)
            val reach = size.minDimension * 0.62f
            bits.forEach { b ->
                val d = reach * b.speed * (1f - (1f - t) * (1f - t))
                val fall = size.height * 0.22f * t * t
                val at = Offset(c.x + b.dx * d, c.y + b.dy * d + fall)
                val alpha = (1f - t).coerceIn(0f, 1f)
                val px = b.size * density
                rotate(b.turn + b.spin * t, at) {
                    drawRoundRect(
                        colors[b.hue].copy(alpha = alpha), topLeft = Offset(at.x - px / 2f, at.y - px / 2f),
                        size = Size(px, px), cornerRadius = CornerRadius(px * 0.35f),
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.9f))
            val pop by animateFloatAsState(if (gather.value < 0.05f) 1f else 0.86f, spring(dampingRatio = 0.4f), label = "markPop")
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                Box(Modifier.size(132.dp).graphicsLayer { scaleX = pop; scaleY = pop; alpha = 1f - gather.value }.clip(CircleShape).premiumGlow(CircleShape, 2.dp))
                QuadoMark(spread = gather.value, size = 92.dp, modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop; rotationZ = gather.value * 90f })
            }
            Spacer(Modifier.height(26.dp))
            Text(Unlocked.title(p), color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(Unlocked.line(p), color = TextSecondary, fontSize = 14.5.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                p.highlights.forEachIndexed { i, h ->
                    val inn by animateFloatAsState(if (i < lines) 1f else 0f, tween(motionDuration(320), easing = FastOutSlowInEasing), label = "unlockLine")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = inn; translationY = (1f - inn) * 18f }
                            .clip(RoundedCornerShape(14.dp)).background(Surface1).padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(colors[i % 4]))
                        Spacer(Modifier.width(12.dp))
                        Text(h, color = TextPrimary, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            QButton(Unlocked.GO, onClick = onDone, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(18.dp))
        }
    }
}

private class Bit(val dx: Float, val dy: Float, val speed: Float, val size: Float, val hue: Int, val turn: Float, val spin: Float)
