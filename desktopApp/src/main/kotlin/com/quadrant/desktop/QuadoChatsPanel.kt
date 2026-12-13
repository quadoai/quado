package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.QuadoChats
import com.quadrant.core.assist.ReplyCard
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import com.quadrant.core.time.*

/** A round icon button at the top left of Quado's pane: New chat, Chats (7.6.6). */
@Composable
fun RoundIconButton(icon: ImageVector, label: String, enabled: Boolean = true, premium: Boolean = false, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(if (hovered.value) Surface3 else Surface2).border(1.dp, BorderColor, CircleShape)
            .then(if (premium) Modifier.premiumGlow(CircleShape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (enabled) TextSecondary else TextMuted, modifier = Modifier.size(16.dp)) }
}

/**
 * Every chat with Quado, sliding in from the pane's left edge (7.6.6, as on the phone): search,
 * New chat in Quado's colours, chats grouped by day with the mark of what Quado did in each, the
 * open one outlined. No dark tint; a click beside it or Esc closes it.
 */
@Composable
fun ChatsPanel(
    open: Boolean,
    chats: List<QuadoChats.Chat>,
    current: String,
    onClose: () -> Unit,
    onNew: () -> Unit,
    onOpen: (QuadoChats.Chat) -> Unit,
    onDelete: (QuadoChats.Chat) -> Unit,
) {
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = open
    if (!shown.currentState && !shown.targetState) return
    var query by remember { mutableStateOf("") }
    LaunchedEffect(open) { if (!open) query = "" }
    // Heard after the field in focus has had its say, so Escape in a rename only ends the rename.
    Box(Modifier.fillMaxSize().onKeyEvent { e -> if (open && e.key == Key.Escape) { if (e.type == KeyEventType.KeyDown) onClose(); true } else false }) {
        if (open) Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose))
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 420f)) { -it } + fadeIn(motionTween(160)),
            exit = slideOutHorizontally(motionTween(220)) { -it } + fadeOut(motionTween(180)),
        ) {
            Column(
                Modifier.width(330.dp).fillMaxHeight().padding(vertical = 8.dp)
                    .shadow(18.dp, RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                    .clip(RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp)).background(Surface1)
                    .border(1.dp, BorderColor, RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(14.dp),
            ) {
                ArrivalScope(open) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                        QuadoMark(spread = 0f, size = 18.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Chats", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        RoundIconButton(QIcons.Close, "Close", onClick = onClose)
                    }
                    Spacer(Modifier.height(12.dp))
                    Field(query, { query = it }, modifier = Modifier.fillMaxWidth().arrive(), placeholder = "Search chats")
                    Spacer(Modifier.height(10.dp))
                    val (src, hov) = rememberHover()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp))
                            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(LogoColors.map { it.copy(alpha = if (hov.value) 0.22f else 0.16f) }))
                            .border(1.dp, Accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = src, indication = null, onClick = onNew)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(QIcons.NewChat, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("New chat", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Icon(QIcons.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    val found = remember(chats, query) { QuadoChats.search(chats, query) }
                    val groups = remember(found) { QuadoChats.groups(found) }
                    if (groups.isEmpty()) Text(
                        if (query.isBlank()) "No chats yet. What you ask Quado is kept here, on this computer." else "No chat mentions “${query.trim()}”.",
                        color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 14.dp, start = 4.dp).arrive(),
                    )
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        groups.forEach { (label, list) ->
                            item(key = "h:$label") {
                                Text(label.uppercase(), color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 5.dp))
                            }
                            items(list, key = { it.id }) { c -> ChatRow(c, c.id == current, { onOpen(c) }, { onDelete(c) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatRow(chat: QuadoChats.Chat, here: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val emblem = chat.look?.let { l -> runCatching { ReplyCard.Emblem.valueOf(l) }.getOrNull() } ?: ReplyCard.Emblem.QUADO
    val tint = emblemTint(emblem)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    val (src, hov) = rememberHover()
    // Renamed where it stands (7.6.9): Enter keeps the name, an empty one is ignored. The cursor is
    // in it at once, and Escape leaves the old name (7.6.10).
    renaming?.let { name ->
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Field(
            name, { renaming = it },
            Modifier.fillMaxWidth().padding(vertical = 4.dp).focusRequester(focus)
                .onPreviewKeyEvent { e -> if (e.key == Key.Escape) { if (e.type == KeyEventType.KeyDown) renaming = null; true } else false },
            placeholder = "Chat name",
            onEnter = { com.quadrant.core.assist.QuadoChatStore.rename(chat.id, name); renaming = null },
        )
        return
    }
    Box(Modifier.padding(vertical = 2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .drawnOutline(here, RoundedCornerShape(12.dp), tint, 1.5.dp)
                .background(if (here) tint.copy(alpha = 0.10f) else if (hov.value) Surface2 else Color.Transparent)
                .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = src, indication = null, onClick = onOpen)
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(emblemIcon(emblem), contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(chat.title, color = TextPrimary, fontSize = 13.sp, fontWeight = if (here) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = chat.lastLine
                if (line.isNotBlank()) Text(line, color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(whenShort(chat.updatedAt), color = TextMuted, fontSize = 10.5.sp, modifier = Modifier.padding(start = 6.dp))
            Text("⋯", color = TextMuted, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).pointerHoverIcon(PointerIcon.Hand).clickable { menu = true }.padding(horizontal = 8.dp, vertical = 2.dp))
        }
        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
            QMenuItem("Rename", { menu = false; renaming = chat.title })
            QMenuItem("Delete chat", { menu = false; onDelete() }, danger = true)
        }
    }
}

private fun whenShort(at: Long): String {
    val t = dateTimeOfMillis(at)
    return if (t.toLocalDate() == LocalDate.now()) com.quadrant.core.time.Dates.timeShort(t.toLocalTime().toString().take(5))
    else com.quadrant.core.time.Dates.prettyIso(t.toLocalDate().toString())
}

/** What an answer in a reopened chat did, as it was shown. */
@Composable
fun SavedItemRow(item: QuadoChats.Item) {
    val icon: ImageVector = when (item.kind) {
        "task" -> QIcons.Matrix
        "event" -> QIcons.Event
        "note" -> QIcons.Note
        "settings" -> QIcons.Settings
        "habit" -> QIcons.Flame
        else -> QIcons.Check
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(Accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(13.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.details.isNotBlank()) Text(item.details, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.done) Icon(QIcons.Check, contentDescription = "Done", tint = Accent, modifier = Modifier.size(15.dp))
    }
}
