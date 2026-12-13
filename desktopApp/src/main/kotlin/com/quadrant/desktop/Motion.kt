package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.ui.composed
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import com.quadrant.core.time.*

/**
 * The app's movement, in one place. A desktop has a pointer, so things can answer it: rows
 * lift a little under the cursor, buttons give when pressed, lists arrive rather than appear,
 * numbers count rather than jump.
 *
 * Everything here goes through the motion setting — at "Minimal" the flourishes stop and the
 * useful movement stays; at "Off" nothing moves at all.
 */

/** True while the pointer is over this element. The source is returned so it can be reused. */
@Composable
fun rememberHover(): Pair<MutableInteractionSource, State<Boolean>> {
    val source = remember { MutableInteractionSource() }
    return source to source.collectIsHoveredAsState()
}

/**
 * A row, card or chip that answers the pointer: it lifts and brightens under the cursor and
 * gives slightly when pressed.
 */
@Composable
fun Modifier.liftOnHover(
    lift: Float = 1.012f,
    press: Float = 0.985f,
    source: MutableInteractionSource = remember { MutableInteractionSource() },
): Modifier {
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val decorative = Motion.decorative
    val target = when {
        !decorative -> 1f
        pressed -> press
        hovered -> lift
        else -> 1f
    }
    val scale by animateFloatAsState(target, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
    return this.hoverable(source).scale(scale)
}

/** The tint a surface takes under the pointer. */
@Composable
fun hoverTint(hovered: Boolean, base: Color, over: Color): Color {
    val decorative = Motion.decorative
    return animateColorAsState(if (hovered && decorative) over else base, motionTween(160)).value
}

/**
 * List entrances, staggered by position: each row slides up into place a beat after the one
 * above it. Capped so a long list never takes half a second to finish arriving.
 */
@Composable
fun Stagger(index: Int, content: @Composable () -> Unit) {
    if (!Motion.decorative) { content(); return }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(12) * 26).toLong())
        shown = true
    }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 3 },
    ) { content() }
}

/** The same, sideways — for chips and anything that reads left to right. */
@Composable
fun StaggerSide(index: Int, content: @Composable () -> Unit) {
    if (!Motion.decorative) { content(); return }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(10) * 22).toLong())
        shown = true
    }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 4 },
    ) { content() }
}


/** A number that counts to its new value instead of jumping to it. */
@Composable
fun animatedCount(value: Int): Int {
    if (!Motion.decorative) return value
    val f by animateFloatAsState(value.toFloat(), tween(420, easing = FastOutSlowInEasing))
    return f.toInt()
}

/**
 * A slow breath, for anything idle that should look alive rather than frozen. It hands back the
 * moving value itself: read it inside a graphicsLayer, so only the drawing follows it and the
 * screen around it isn't composed again on every frame (7.6.10).
 */
@Composable
fun breathe(from: Float = 0.97f, to: Float = 1.03f, millis: Int = 3200): State<Float> {
    if (!Motion.decorative) return remember { mutableStateOf(1f) }
    val transition = rememberInfiniteTransition()
    return transition.animateFloat(
        initialValue = from,
        targetValue = to,
        animationSpec = infiniteRepeatable(tween(millis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )
}

/** A slow drift, for the mark behind the Quado screen; read like [breathe]. */
@Composable
fun drift(range: Float = 6f, millis: Int = 9000): State<Float> {
    if (!Motion.decorative) return remember { mutableStateOf(0f) }
    val transition = rememberInfiniteTransition()
    return transition.animateFloat(
        initialValue = -range,
        targetValue = range,
        animationSpec = infiniteRepeatable(tween(millis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )
}

/** Holds still at 1 when [on] is false, and breathes when it's true. */
@Composable
fun breatheIf(on: Boolean, from: Float, to: Float, millis: Int): State<Float> =
    if (on) breathe(from, to, millis) else remember { mutableStateOf(1f) }

/** A sheen that travels across a surface once, when something has just been done. */
@Composable
fun flash(key: Any?): Float {
    if (!Motion.decorative) return 0f
    val a = remember(key) { Animatable(1f) }
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        a.snapTo(1f)
        a.animateTo(0f, tween(900, easing = LinearEasing))
    }
    return a.value
}

/**
 * The entrance [Stagger] gives, as a modifier instead of a wrapper. A wrapper puts another
 * layout between a child and its parent, which loses `weight` — so anything inside a Row or
 * a Column that shares space uses this rather than [Stagger].
 */
@Composable
fun Modifier.appearIn(index: Int = 0): Modifier {
    if (!Motion.decorative) return this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(12) * 45).toLong())
        shown = true
    }
    val rise by animateFloatAsState(if (shown) 0f else 14f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(260))
    return this.graphicsLayer {
        translationY = rise
        alpha = fade
    }
}

/** Grows in from nothing with a spring — how every panel and dialog arrives. */
@Composable
fun Modifier.popIn(): Modifier {
    if (!Motion.essential) return this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(if (shown) 1f else 0.94f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180))
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

/**
 * A column whose children arrive one after another, each fading in and rising the last few dp
 * into place: an onboarding step's entrance (6.36.0, the user: every slide should have
 * animations). Spacers keep their place but take no turn. Laid out like a plain Column.
 */
@Composable
fun RiseColumn(modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, content: @Composable () -> Unit) {
    val moving = Motion.essential
    val end = 70f * 14 + 460f
    val clock = remember { Animatable(if (moving) 0f else end) }
    LaunchedEffect(moving) {
        if (moving) clock.animateTo(end, tween((end - clock.value).toInt().coerceAtLeast(0), easing = LinearEasing)) else clock.snapTo(end)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val lift = with(density) { 18.dp.toPx() }
    val solid = with(density) { 10.dp.roundToPx() }
    androidx.compose.ui.layout.Layout(content, modifier) { parts, c ->
        val each = androidx.compose.ui.unit.Constraints(maxWidth = c.maxWidth)
        val placed = parts.map { it.measure(each) }
        val width = if (c.hasBoundedWidth) c.maxWidth else placed.maxOfOrNull { it.width } ?: 0
        val height = placed.sumOf { it.height }.coerceIn(c.minHeight, if (c.hasBoundedHeight) c.maxHeight else Int.MAX_VALUE)
        layout(width, height) {
            var y = 0
            var turn = 0
            placed.forEach { p ->
                val mine = if (p.height >= solid) (turn++).coerceAtMost(14) else -1
                if (mine < 0) p.place(0, y)
                else p.placeWithLayer(0, y) {
                    val t = ((clock.value - mine * 70f) / 460f).coerceIn(0f, 1f)
                    val f = FastOutSlowInEasing.transform(t)
                    alpha = f
                    translationY = (1f - f) * lift
                }
                y += p.height
            }
        }
    }
}
