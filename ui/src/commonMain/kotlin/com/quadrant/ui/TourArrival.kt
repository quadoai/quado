package com.quadrant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.quadrant.core.data.TourDemo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * How the tour's examples arrive: made in front of you, then marked as examples.
 *
 * Being told "here are four of mine" while four cards quietly exist is easy to miss, so each
 * example is *built* on screen — it drops in from a little above, springs up to full size and
 * comes into focus — and then a ring of the accent pulses round it three times, settling into
 * a faint outline that stays for as long as the example does. The person watches Quado make
 * the thing, and can tell at a glance which things on the screen are Quado's and not theirs.
 *
 * Only ids carrying [TourDemo.PREFIX] are touched, so the person's own work never animates
 * like this. Siblings arrive a beat apart, ordered by id, so four tasks read as four
 * separate acts of making rather than one flash.
 */
fun Modifier.tourArrival(id: String, cornerDp: Float = 14f): Modifier =
    if (!id.startsWith(TourDemo.PREFIX)) this
    else composed {
        val build = remember(id) { Animatable(0f) }
        val ring = remember(id) { Animatable(0f) }
        val decorative = Motion.decorative
        LaunchedEffect(id) {
            if (!decorative) { build.snapTo(1f); ring.snapTo(0.35f); return@LaunchedEffect }
            // A stagger that is the same every time: the order the examples are named in.
            delay((abs(id.hashCode()) % 4) * 170L)
            launch { build.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 260f)) }
            delay(180)
            repeat(3) {
                ring.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                ring.animateTo(0.3f, tween(420, easing = FastOutSlowInEasing))
            }
        }
        // Quado's own colour, the one its tour card wears: this ring means "Quado made this".
        // The theme's accent can be near-black in a light slate theme, which is no highlight.
        val accent = androidx.compose.ui.graphics.Color(0xFF1A93A8)
        this
            .graphicsLayer {
                val b = build.value
                alpha = b.coerceIn(0f, 1f)
                scaleX = 0.72f + 0.28f * b
                scaleY = 0.72f + 0.28f * b
                translationY = (1f - b) * -36f * density
            }
            .drawWithContent {
                drawContent()
                val r = ring.value
                if (r <= 0.01f) return@drawWithContent
                // The ring: a glow a few pixels out, and a crisp line on the edge itself.
                val grow = 4f * density * r
                val corner = cornerDp * density
                drawRoundRect(
                    color = accent.copy(alpha = (0.22f * r).coerceIn(0f, 1f)),
                    topLeft = Offset(-grow, -grow),
                    size = Size(size.width + grow * 2, size.height + grow * 2),
                    cornerRadius = CornerRadius(corner + grow),
                    style = Stroke(width = grow * 1.6f + density),
                )
                drawRoundRect(
                    color = accent.copy(alpha = (0.9f * r).coerceIn(0f, 1f)),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = 1.8f * density),
                )
            }
    }
