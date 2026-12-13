package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Carrying a note, a file or a folder onto a folder (7.4.0, the user: "drag and drop folders
 * between each other and … files and notes into folders"). Press and hold, then move: the thing
 * lifts into a small card under the finger, a folder it's over lights up, and letting go there
 * files it. Held and let go without moving, the thing's menu opens as before.
 */
data class Dragged(val kind: String, val id: String, val label: String)

class DragDrop {
    var item by mutableStateOf<Dragged?>(null)
    var at by mutableStateOf(Offset.Zero)
    var hover by mutableStateOf<String?>(null)
    /** Carried by a reorder drag, which lifts the row itself: no ghost card then. */
    var quiet by mutableStateOf(false)
    val targets = mutableStateMapOf<String, Target>()

    class Target(val bounds: Rect, val accepts: (Dragged) -> Boolean, val onDrop: (Dragged) -> Unit)

    fun begin(d: Dragged, rootAt: Offset, quiet: Boolean = false) { item = d; at = rootAt; this.quiet = quiet; hover = hit() }
    fun move(rootAt: Offset) { at = rootAt; hover = hit() }
    fun end() {
        val d = item
        val t = hover?.let { targets[it] }
        item = null; hover = null
        if (d != null && t != null && t.accepts(d)) t.onDrop(d)
    }
    fun cancel() { item = null; hover = null }
    private fun hit(): String? {
        val d = item ?: return null
        return targets.entries.firstOrNull { (_, t) -> t.bounds.contains(at) && t.accepts(d) }?.key
    }
}

val LocalDragDrop = staticCompositionLocalOf<DragDrop?> { null }

/** Makes something a folder that things can be dropped on; true while one is held over it. */
fun Modifier.dropTarget(key: String, accepts: (Dragged) -> Boolean, onDrop: (Dragged) -> Unit): Modifier = composed {
    val dd = LocalDragDrop.current ?: return@composed this
    val accept by rememberUpdatedState(accepts)
    val drop by rememberUpdatedState(onDrop)
    DisposableEffect(key) { onDispose { dd.targets.remove(key) } }
    val lit = dd.hover == key
    this
        .onGloballyPositioned { dd.targets[key] = DragDrop.Target(it.boundsInRoot(), { d -> accept(d) }, { d -> drop(d) }) }
        .then(if (lit) Modifier.border(2.dp, Accent, RoundedCornerShape(16.dp)) else Modifier)
}

/** True while something droppable is held over the target [key]. */
@Composable
fun isDropHover(key: String): Boolean = LocalDragDrop.current?.hover == key

/**
 * Makes something carryable: hold, then move. Let go over a folder and it's dropped there; hold
 * and let go without moving and [onHoldOnly] runs (the thing's menu).
 */
fun Modifier.dragSource(item: Dragged, enabled: Boolean = true, onHoldOnly: () -> Unit = {}): Modifier = composed {
    val dd = LocalDragDrop.current
    if (dd == null || !enabled) return@composed this
    val haptics = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHoldOnly)
    val what by rememberUpdatedState(item)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(item.id) {
            var moved = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = { p ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    moved = 0f
                    coords?.let { dd.begin(what, it.localToRoot(p)) }
                },
                onDrag = { change, amount ->
                    change.consume()
                    moved += amount.getDistance()
                    coords?.let { dd.move(it.localToRoot(change.position)) }
                },
                onDragEnd = { if (moved < 14f) { dd.cancel(); hold() } else dd.end() },
                onDragCancel = { dd.cancel() },
            )
        }
}

/** The card that follows the finger while something is carried. [origin] is where its host sits in the root. */
@Composable
fun DragGhost(dd: DragDrop, origin: Offset) {
    val d = dd.item ?: return
    if (dd.quiet) return
    val density = LocalDensity.current
    val x = (dd.at.x - origin.x - with(density) { 24.dp.toPx() }).toInt()
    val y = (dd.at.y - origin.y - with(density) { 46.dp.toPx() }).toInt()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.offset { IntOffset(x, y) }.widthIn(max = 220.dp).shadow(12.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Icon(
            when (d.kind) { "folder" -> QIcons.Folder; "file" -> QIcons.Attach; else -> QIcons.Note },
            contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(d.label.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
