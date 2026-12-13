package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Carrying a note, a file or a folder onto a folder in the sidebar (7.4.0, as on the phone). The
 * state, the drop targets and the card that follows the pointer are the shared ones (ui DragDrop.kt);
 * only the gesture is the desktop's: with a mouse the drag starts as soon as the pointer moves with
 * the button down, and a click is still a click.
 */
fun Modifier.dragSource(item: Dragged, enabled: Boolean = true): Modifier = composed {
    val dd = LocalDragDrop.current
    if (dd == null || !enabled) return@composed this
    val what by rememberUpdatedState(item)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(item.id) {
            var moved = 0f
            detectDragGestures(
                onDragStart = { p -> moved = 0f; coords?.let { dd.begin(what, it.localToRoot(p)) } },
                onDrag = { change, amount ->
                    change.consume()
                    moved += amount.getDistance()
                    coords?.let { dd.move(it.localToRoot(change.position)) }
                },
                onDragEnd = { if (moved < 6f) dd.cancel() else dd.end() },
                onDragCancel = { dd.cancel() },
            )
        }
}
