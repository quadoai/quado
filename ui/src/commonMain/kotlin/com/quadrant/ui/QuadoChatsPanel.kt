package com.quadrant.ui

import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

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

/** The new chat button at the top left of Quado's page (7.6.6). */
@Composable
fun NewChatButton(modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.size(36.dp).clip(CircleShape).background(Surface2).border(1.dp, BorderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(QIcons.NewChat, contentDescription = "New chat", tint = if (enabled) TextSecondary else TextMuted, modifier = Modifier.size(18.dp)) }
}

/**
 * Every chat with Quado, in a panel that slides in from the left (7.6.6, the user: past asks as "a
 * side panel that opens and takes you to each chat individually", searchable, new chat at hand,
 * inspired by the ChatGPT app's drawer but not a copy). Ours: no dark tint over the page (the user
 * asked for none anywhere); each chat wears the mark of what Quado did in it (calendar, tasks,
 * notes…) in that kind's colour; the open chat is outlined like a picked choice; a line under the
 * name says what Quado last said; and New chat is a bar in Quado's colours, not a plain row.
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
    BackHandler(enabled = open, onBack = onClose)
    var query by remember { mutableStateOf("") }
    LaunchedEffect(open) { if (!open) query = "" }
    Box(Modifier.fillMaxSize()) {
        // Catches a tap beside the panel; nothing dims the page.
        if (open) Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose))
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 420f)) { -it } + fadeIn(motionTween(160)),
            exit = slideOutHorizontally(motionTween(220)) { -it } + fadeOut(motionTween(180)),
        ) {
            BoxWithConstraints {
                val width = (maxWidth * 0.86f).coerceAtMost(340.dp)
                Column(
                    Modifier.width(width).fillMaxHeight().padding(vertical = 8.dp)
                        .shadow(18.dp, RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                        .clip(RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)).background(Surface1)
                        .border(1.dp, BorderColor, RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    ArrivalScope(open) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                            QuadoMark(spread = 0f, size = 20.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Chats", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(Surface2).clickable(onClick = onClose),
                                contentAlignment = Alignment.Center,
                            ) { Icon(QIcons.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp)) }
                        }
                        Spacer(Modifier.height(12.dp))
                        QField(
                            query, { query = it }, "Search chats", modifier = Modifier.fillMaxWidth().arrive(),
                            leading = { Icon(QIcons.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp)) },
                        )
                        Spacer(Modifier.height(10.dp))
                        // New chat, in Quado's own colours.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp))
                                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(LogoColors.map { it.copy(alpha = 0.16f) }))
                                .border(1.dp, Accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                .clickable(onClick = onNew).padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Icon(QIcons.NewChat, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("New chat", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(QIcons.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        val found = remember(chats, query) { QuadoChats.search(chats, query) }
                        val groups = remember(found) { QuadoChats.groups(found) }
                        if (groups.isEmpty()) {
                            Text(
                                if (query.isBlank()) "No chats yet. What you ask Quado is kept here, on this phone." else "No chat mentions “${query.trim()}”.",
                                color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 16.dp, start = 4.dp).arrive(),
                            )
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            groups.forEach { (label, list) ->
                                item(key = "h:$label") {
                                    Text(
                                        label.uppercase(), color = TextMuted, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp),
                                    )
                                }
                                items(list, key = { it.id }) { c -> ChatRow(c, c.id == current, { onOpen(c) }, { onDelete(c) }) }
                            }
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
    var renaming by remember { mutableStateOf(false) }
    if (renaming) {
        var name by remember { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename chat") },
            text = { QField(name, { name = it }, "Chat name", modifier = Modifier.fillMaxWidth(), autoFocus = true, onSubmit = { if (name.isNotBlank()) com.quadrant.core.assist.QuadoChatStore.rename(chat.id, name.trim()); renaming = false }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { com.quadrant.core.assist.QuadoChatStore.rename(chat.id, name); renaming = false }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    Box(Modifier.padding(vertical = 2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .drawnOutline(here, RoundedCornerShape(14.dp), tint, 1.5.dp)
                .background(if (here) tint.copy(alpha = 0.10f) else Color.Transparent)
                .clickable(onClick = onOpen).padding(start = 8.dp, top = 9.dp, bottom = 9.dp, end = 2.dp),
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(emblemIcon(emblem), contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(chat.title, color = TextPrimary, fontSize = 14.sp, fontWeight = if (here) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = chat.lastLine
                if (line.isNotBlank()) Text(line, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(whenShort(chat.updatedAt), color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
            Icon(
                QIcons.More, contentDescription = "Chat options", tint = TextMuted,
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable { menu = true }.padding(7.dp),
            )
        }
        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
            QMenuItem("Rename", onClick = { menu = false; renaming = true }, icon = QIcons.Edit)
            QMenuItem("Delete chat", onClick = { menu = false; onDelete() }, icon = QIcons.Trash, danger = true)
        }
    }
}

private fun whenShort(at: Long): String {
    val t = dateTimeOfMillis(at)
    return if (t.toLocalDate() == LocalDate.now()) com.quadrant.core.time.Dates.timeShort(t.toLocalTime().toString().take(5))
    else com.quadrant.core.time.Dates.prettyIso(t.toLocalDate().toString())
}

/** What an answer in a reopened chat did, as it was: its kind's mark, its name and line, and a tick if it went in. */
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
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.details.isNotBlank()) Text(item.details, color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.done) Icon(QIcons.Check, contentDescription = "Done", tint = Accent, modifier = Modifier.size(16.dp))
    }
}
