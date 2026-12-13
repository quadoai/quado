package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Dragging a row into a new place, the desktop way: the drag starts as soon as the pointer moves
 * with the button down (a finger needs a long press; a mouse can hover). The state and the lifted
 * look are the shared ones (ui Reorder.kt: [rememberReorderState], [reorderVisuals]). [key] is the
 * row's key in the list, so the gesture survives the row moving to a new index mid drag.
 */
fun Modifier.reorderable(state: ReorderState, key: Any, enabled: Boolean = true, carry: Dragged? = null): Modifier = composed {
    // The same drag can drop the row onto a sidebar folder (7.4.0, [DragDrop]).
    val dd = LocalDragDrop.current
    var coords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    if (!enabled) this else onGloballyPositioned { coords = it }.pointerInput(state, key) {
        detectDragGestures(
            onDragStart = { p -> state.start(key); if (carry != null) coords?.let { dd?.begin(carry, it.localToRoot(p), quiet = true) } },
            onDrag = { change, amount -> change.consume(); state.drag(amount.y); if (carry != null) coords?.let { dd?.move(it.localToRoot(change.position)) } },
            onDragEnd = { state.stop(); if (dd?.hover != null) dd.end() else dd?.cancel() },
            onDragCancel = { state.stop(); dd?.cancel() },
        )
    }
}
