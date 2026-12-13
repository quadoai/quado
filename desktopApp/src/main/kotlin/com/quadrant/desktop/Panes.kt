package com.quadrant.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Settings

/**
 * Tabs side by side, one above the other, or in quarters (7.7.8). Each pane shows one tab with a
 * slim header; a click in a pane makes it the one in front (the tab bar and the sidebar then act on
 * it); the lines between panes drag. A section of the Classic app (the matrix, Quado, Settings…)
 * shows in one pane at a time, because it keeps one state for the whole app.
 */
@Composable
fun SplitHost(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit) {
    val ws = state.ws
    BoxWithConstraints(Modifier.fillMaxSize().background(Ws.sidebar).padding(4.dp)) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val vertical = @Composable { Divider(true) { d -> ws.splitX = (ws.splitX + d / w).coerceIn(0.2f, 0.8f) } }
        val horizontal = @Composable { Divider(false) { d -> ws.splitY = (ws.splitY + d / h).coerceIn(0.2f, 0.8f) } }
        when (ws.split) {
            Split.SIDE -> Row(Modifier.fillMaxSize()) {
                Cell(state, settings, model, onStartModel, 0, Modifier.weight(ws.splitX)); vertical(); Cell(state, settings, model, onStartModel, 1, Modifier.weight(1f - ws.splitX))
            }
            Split.STACK -> Column(Modifier.fillMaxSize()) {
                Cell(state, settings, model, onStartModel, 0, Modifier.weight(ws.splitY)); horizontal(); Cell(state, settings, model, onStartModel, 1, Modifier.weight(1f - ws.splitY))
            }
            Split.THREE -> Row(Modifier.fillMaxSize()) {
                Cell(state, settings, model, onStartModel, 0, Modifier.weight(ws.splitX)); vertical()
                Column(Modifier.weight(1f - ws.splitX)) {
                    Cell(state, settings, model, onStartModel, 1, Modifier.weight(ws.splitY)); horizontal(); Cell(state, settings, model, onStartModel, 2, Modifier.weight(1f - ws.splitY))
                }
            }
            Split.QUAD -> Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(ws.splitY)) { Cell(state, settings, model, onStartModel, 0, Modifier.weight(ws.splitX)); vertical(); Cell(state, settings, model, onStartModel, 1, Modifier.weight(1f - ws.splitX)) }
                horizontal()
                Row(Modifier.weight(1f - ws.splitY)) { Cell(state, settings, model, onStartModel, 2, Modifier.weight(ws.splitX)); vertical(); Cell(state, settings, model, onStartModel, 3, Modifier.weight(1f - ws.splitX)) }
            }
            Split.ONE -> PageView(state, settings, model, onStartModel, ws.page, focused = true)
        }
    }
}

@Composable
private fun Divider(vertical: Boolean, onDrag: (Float) -> Unit) {
    Box(
        Modifier.then(if (vertical) Modifier.width(6.dp).fillMaxHeight() else Modifier.height(6.dp).fillMaxWidth())
            .pointerHoverIcon(PointerIcon(java.awt.Cursor(if (vertical) java.awt.Cursor.E_RESIZE_CURSOR else java.awt.Cursor.N_RESIZE_CURSOR)))
            .pointerInput(vertical) { detectDragGestures { change, amount -> change.consume(); onDrag(if (vertical) amount.x else amount.y) } },
    )
}

@Composable
private fun Cell(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit, i: Int, modifier: Modifier) {
    val ws = state.ws
    val tab = ws.tabOf(ws.paneKeys.getOrNull(i)) ?: return
    val notes by state.content.notes.collectAsState(emptyList())
    val focused = ws.focusPane == i
    // A Classic section shows in one pane at a time: it keeps one state for the whole app.
    val shownBefore = tab.page.kind.pane != null && (0 until i).any { j -> ws.tabOf(ws.paneKeys.getOrNull(j))?.page?.kind == tab.page.kind }
    Column(
        modifier.fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(10.dp)).background(Ws.page)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) Accent.copy(alpha = 0.7f) else Ws.line, RoundedCornerShape(10.dp))
            .pointerInput(i) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Press && ws.focusPane != i) ws.focus(i)
                    }
                }
            },
    ) {
        // The pane's own header: what it shows, and its buttons.
        Row(Modifier.fillMaxWidth().height(30.dp).padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(pageIcon(tab.page), null, tint = if (focused) Accent else TextMuted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(7.dp))
            Text(pageTitle(tab.page, notes, ws.drafts), color = if (focused) TextPrimary else TextSecondary, fontSize = 12.sp, fontWeight = if (focused) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconBtn(QIcons.ChevronLeft, "Back", size = 22.dp, enabled = tab.canBack) { ws.focus(i); tab.at -= 1 }
            IconBtn(QIcons.ArrowUp, "Only this pane", size = 22.dp) { ws.focus(i); val k = ws.paneKeys.getOrNull(i); ws.useSplit(Split.ONE); ws.tabs.indexOfFirst { it.key == k }.takeIf { it >= 0 }?.let { ws.active = it } }
            IconBtn(QIcons.Close, "Close this pane (the tab stays open)", size = 22.dp) { ws.closePane(i) }
        }
        Box(Modifier.fillMaxSize()) {
            if (shownBefore) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("${tab.page.kind.title} is already open in another pane.", color = TextMuted, fontSize = 13.sp)
            } else PageView(state, settings, model, onStartModel, tab.page, focused)
        }
    }
}

/** The layouts to pick from, each drawn small, the way Windows offers snap layouts. */
@Composable
fun SplitMenu(state: AppState) {
    var open by remember { mutableStateOf(false) }
    // A named button, as Konsole's "Split View" (2026-11-29, the user didn't find the old bare icon):
    // the layout in use drawn small, the word, and the shortcuts in the menu.
    Box {
        val (source, hovered) = rememberHover()
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).background(if (hovered.value || open) Ws.hover else Color.Transparent)
                .hoverable(source).clickable(interactionSource = source, indication = null) { open = true }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SplitDrawing(state.ws.split, small = true)
            Spacer(Modifier.width(6.dp))
            Text("Split view", color = TextSecondary, fontSize = 12.5.sp)
            Icon(QIcons.ExpandMore, null, tint = TextMuted, modifier = Modifier.size(14.dp))
        }
        QMenu(open, { open = false }) {
            Split.entries.forEach { s ->
                QMenuItem(s.label + "   " + s.keys, accent = state.ws.split == s, onClick = { open = false; state.ws.useSplit(s) }, trailing = { SplitDrawing(s) })
            }
        }
    }
}

@Composable
private fun SplitDrawing(s: Split, small: Boolean = false) {
    val ink = TextSecondary
    Canvas(if (small) Modifier.size(width = 18.dp, height = 12.dp) else Modifier.size(width = 30.dp, height = 20.dp)) {
        val g = 2.dp.toPx(); val r = CornerRadius(2.dp.toPx())
        fun cell(x: Float, y: Float, cw: Float, ch: Float) = drawRoundRect(ink.copy(alpha = 0.55f), Offset(x, y), Size(cw, ch), r)
        val W = size.width; val H = size.height
        when (s) {
            Split.ONE -> cell(0f, 0f, W, H)
            Split.SIDE -> { cell(0f, 0f, W / 2 - g / 2, H); cell(W / 2 + g / 2, 0f, W / 2 - g / 2, H) }
            Split.STACK -> { cell(0f, 0f, W, H / 2 - g / 2); cell(0f, H / 2 + g / 2, W, H / 2 - g / 2) }
            Split.THREE -> { cell(0f, 0f, W / 2 - g / 2, H); cell(W / 2 + g / 2, 0f, W / 2 - g / 2, H / 2 - g / 2); cell(W / 2 + g / 2, H / 2 + g / 2, W / 2 - g / 2, H / 2 - g / 2) }
            Split.QUAD -> { cell(0f, 0f, W / 2 - g / 2, H / 2 - g / 2); cell(W / 2 + g / 2, 0f, W / 2 - g / 2, H / 2 - g / 2); cell(0f, H / 2 + g / 2, W / 2 - g / 2, H / 2 - g / 2); cell(W / 2 + g / 2, H / 2 + g / 2, W / 2 - g / 2, H / 2 - g / 2) }
        }
    }
}
