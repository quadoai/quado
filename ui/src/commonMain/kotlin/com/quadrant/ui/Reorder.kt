package com.quadrant.ui


import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

/**
 * Long-press-to-pick-up reordering for a [androidx.compose.foundation.lazy.LazyColumn].
 *
 * The list stays the source of truth. The held row is tracked by its key, not its index, and
 * the place it should be drawn is kept apart from the slot it is laid out in: each frame it is
 * drawn at (where the finger put it) minus (where the list placed it), so a swap never makes it
 * jump, however late the list catches up. A move is asked for once the held row's middle passes
 * a neighbour's middle, and no second move is asked for until the first has landed, so it can't
 * flip back and forth. The neighbours slide with `animateItemPlacement`; picking up and letting
 * go are animated too (7.5.2, the user: "the animation is not smooth").
 */
class ReorderState internal constructor(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onSettled: () -> Unit,
) {
    /** Key of the row being held, or null. */
    var heldKey by mutableStateOf<Any?>(null)
        private set

    /** Key of the row gliding back into its slot after being let go, or null. */
    var settlingKey by mutableStateOf<Any?>(null)
        private set

    /** Where the held row's top should be drawn, in the list's own coordinates. */
    private var top by mutableFloatStateOf(0f)
    private var settle by mutableFloatStateOf(0f)
    /** 0 resting, 1 lifted: the scale and shadow ease between them. */
    internal var lift by mutableFloatStateOf(0f)
        private set
    private var asked = -1
    private var askedAt = 0L
    private var settleJob: Job? = null
    private var liftJob: Job? = null

    val isDragging: Boolean get() = heldKey != null

    /** Index of the held row as the list last laid it out, or -1. */
    val draggingIndex: Int get() = heldKey?.let { info(it)?.index } ?: -1

    fun isHeld(key: Any?): Boolean = key != null && (key == heldKey || key == settlingKey)

    private fun info(key: Any): LazyListItemInfo? = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun start(key: Any) {
        val i = info(key) ?: return
        settleJob?.cancel(); settlingKey = null
        heldKey = key
        top = i.offset.toFloat()
        asked = -1
        liftTo(1f)
    }

    fun drag(deltaY: Float) {
        val key = heldKey ?: return
        top += deltaY
        val held = info(key) ?: return
        // The last move hasn't been laid out yet: wait for it (or give up after a moment, in case
        // the list turned it down, such as a pinned note meeting an unpinned one).
        if (asked >= 0 && held.index != asked && nowMillis() - askedAt < 250) return
        asked = -1
        val middle = top + held.size / 2f
        val visible = listState.layoutInfo.visibleItemsInfo
        val next = visible.firstOrNull { it.index == held.index + 1 }
        val prev = visible.firstOrNull { it.index == held.index - 1 }
        val target = when {
            next != null && middle > next.offset + next.size / 2f -> next
            prev != null && middle < prev.offset + prev.size / 2f -> prev
            else -> return
        }
        asked = target.index; askedAt = nowMillis()
        onMove(held.index, target.index)
    }

    fun stop() {
        val key = heldKey ?: return
        val from = info(key)?.let { top - it.offset } ?: 0f
        heldKey = null
        // Glide from under the finger into the slot instead of snapping there.
        settlingKey = key
        settle = from
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(from, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> settle = v }
            if (settlingKey == key) settlingKey = null
        }
        liftTo(0f)
        // Persist once the finger lifts rather than on every swap.
        onSettled()
    }

    private fun liftTo(target: Float) {
        liftJob?.cancel()
        val startAt = lift
        liftJob = scope.launch { animate(startAt, target, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { v, _ -> lift = v } }
    }

    /** How far the row with [key] is drawn from its laid out slot. */
    fun shift(key: Any): Float = when (key) {
        heldKey -> info(key)?.let { top - it.offset } ?: 0f
        settlingKey -> settle
        else -> 0f
    }
}

@Composable
fun rememberReorderState(
    listState: LazyListState,
    onMove: (from: Int, to: Int) -> Unit,
    onSettled: () -> Unit = {},
): ReorderState {
    val move by rememberUpdatedState(onMove)
    val settled by rememberUpdatedState(onSettled)
    val scope = rememberCoroutineScope()
    return remember(listState) { ReorderState(listState, scope, { f, t -> move(f, t) }, { settled() }) }
}

/**
 * Makes one row draggable. Apply to the row's outermost modifier, together with
 * [reorderVisuals] so the held card lifts above its neighbours. [key] is the row's key in the
 * list, so the gesture survives the row moving to a new index mid drag.
 */
fun Modifier.reorderable(
    state: ReorderState,
    key: Any,
    enabled: Boolean = true,
    /**
     * Fired when the long press never turned into a drag. Long press is the only gesture
     * a row has left once it is draggable, so hold-and-release still opens the row's menu.
     */
    onLongPressOnly: (() -> Unit)? = null,
    /** What the row is, so the same drag can drop it onto a folder (7.4.0, [DragDrop]). */
    carry: Dragged? = null,
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val press by rememberUpdatedState(onLongPressOnly)
    val dd = LocalDragDrop.current
    var coords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    if (!enabled) this
    else onGloballyPositioned { coords = it }.pointerInput(state, key) {
        val slop = 12f
        var travelled = 0f
        detectDragGesturesAfterLongPress(
            onDragStart = { p ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                travelled = 0f
                state.start(key)
                if (carry != null) coords?.let { dd?.begin(carry, it.localToRoot(p), quiet = true) }
            },
            onDrag = { change, amount ->
                change.consume()
                travelled += kotlin.math.abs(amount.y) + kotlin.math.abs(amount.x)
                state.drag(amount.y)
                if (carry != null) coords?.let { dd?.move(it.localToRoot(change.position)) }
            },
            onDragEnd = {
                val tapped = travelled < slop
                state.stop()
                // Let go over a folder: it's filed there; anywhere else, the reorder stands.
                if (dd?.hover != null && !tapped) dd.end() else dd?.cancel()
                if (tapped) press?.invoke()
            },
            onDragCancel = { state.stop(); dd?.cancel() },
        )
    }
}

/**
 * Lifts the held row: follows the finger, eases up a touch and draws above the rest. A row with
 * no background of its own gets a plate under it while lifted, or its shadow would show as a
 * dark box through it.
 */
fun Modifier.reorderVisuals(state: ReorderState, key: Any, shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)): Modifier = composed {
    val plate = Surface1
    zIndex(if (state.isHeld(key)) 1f else 0f)
        .graphicsLayer {
            if (!state.isHeld(key)) return@graphicsLayer
            translationY = state.shift(key)
            val l = state.lift
            scaleX = 1f + 0.03f * l
            scaleY = 1f + 0.03f * l
            shadowElevation = 12f * l
            this.shape = shape
        }
        .drawBehind {
            // Solid from pick up to landing: a half see-through plate let the shadow grey it.
            if (state.isHeld(key)) drawOutline(shape.createOutline(size, layoutDirection, this), plate)
        }
}
