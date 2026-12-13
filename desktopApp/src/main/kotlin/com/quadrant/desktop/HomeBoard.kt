package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Settings
import com.quadrant.core.data.TODO_LIST
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/** A page's head, the way note apps draw it: an icon in a soft tile, then the name, large. */
@Composable
fun PageHead(icon: ImageVector, title: String, sub: String = "", tint: Color? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).background((tint ?: TextPrimary).copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint ?: TextPrimary, modifier = Modifier.size(25.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 27.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = TextMuted, fontSize = 13.sp)
        }
        trailing()
    }
}

/** A tab under a page's head: Board, List, By date. */
@Composable
fun ViewTab(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (selected) Ws.picked else if (hovered.value) Ws.hover else Color.Transparent)
            .hoverable(source).clickable(interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) TextPrimary else TextSecondary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (selected) TextPrimary else TextSecondary, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
    }
}

/** The accent button with a word: New. */
@Composable
fun NewButton(label: String = "New", onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(Accent).clickable(onClick = onClick)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Text(label, color = OnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

private fun greeting(): String = when (LocalTime.now().hour) { in 4..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/**
 * Home: hello, a box to ask Quado or jot something down, the notes you were just in, today, and
 * how the board stands. The first page a tab opens on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePage(state: AppState, settings: Settings) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    val today = LocalDate.now()
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(horizontal = 48.dp)) {
            val first = settings.userName.trim().substringBefore(' ')
            PageHead(QIcons.Home, greeting() + if (first.isNotBlank()) ", $first" else "", today.format("EEEE d MMMM"))

            // Ask Quado, or jot it down: Enter hands it to Quado's page.
            var ask by remember { mutableStateOf("") }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2).border(1.dp, Ws.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuadoMarkSmall(18.dp)
                Spacer(Modifier.width(10.dp))
                Field(ask, { ask = it }, placeholder = "Ask Quado, or say what you need to remember", plain = true, fontSize = 15, modifier = Modifier.weight(1f), onEnter = {
                    val t = ask.trim(); if (t.isNotEmpty()) { ask = ""; state.ws.open(Page(PageKind.QUADO)); state.quadoPending = t }
                })
                Text("Enter", color = TextMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            // What to start, by what it is for (7.7.8): planning, writing, studying.
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionGroup("Plan", Modifier.weight(1f)) {
                    QuickAction(QIcons.ListBullets, "Schedule it") { state.openSchedule("", false) }
                    QuickAction(QIcons.Board, "Task board") { state.ws.open(Page(PageKind.BOARD)) }
                    QuickAction(QIcons.Review, "Plan tomorrow") { state.tomorrowOpen = true }
                }
                ActionGroup("Write", Modifier.weight(1f)) {
                    QuickAction(QIcons.Event, "Today's note") { openDaily(state, today) }
                    QuickAction(QIcons.Note, "New note") { state.edit(Note(title = "", body = "")) }
                    QuickAction(QIcons.Pen, "New ink page") { newInkPage(state) }
                }
                ActionGroup("Study", Modifier.weight(1f)) {
                    QuickAction(QIcons.Mic, "Lecture notes") { state.listenOpen = true }
                }
            }

            // The notes you were just in.
            val recent = remember(notes) { notes.filter { !it.inTrash && !it.archived }.sortedByDescending { it.updatedAt }.take(8) }
            if (recent.isNotEmpty()) {
                SubHead("Jump back in")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    recent.forEach { n -> NoteCard(state, n) }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                // Today: what's on and what's due.
                Column(Modifier.weight(1f)) {
                    SubHead("Today")
                    val on = remember(events, today) { Dates.occurrencesBetween(events.filter { !it.inTrash }, today, today).sortedBy { if (it.allDay) "" else it.time } }
                    val due = tasks.filter { !it.done && it.dueDate.isNotBlank() && it.dueDate <= today.toString() }.sortedBy { it.dueDate + it.dueTime }
                    if (on.isEmpty() && due.isEmpty()) Text("Nothing planned. A clear day.", color = TextMuted, fontSize = 13.sp)
                    on.forEach { e ->
                        HomeRow(eventTint(e.color), e.title, if (e.allDay) "All day" else Dates.timeShort(e.time)) { state.open(EventEdit(e, e.date)) }
                    }
                    due.take(8).forEach { t ->
                        HomeRow(taskTint(t.color, t.quadrant), t.text, if (t.dueDate < today.toString()) com.quadrant.core.data.Gentle.since(t.dueDate, today) else if (t.dueTime.isNotBlank()) "Due " + Dates.timeShort(t.dueTime) else "Due") { state.open(t) }
                    }
                }
                // The board at a glance.
                Column(Modifier.weight(1f)) {
                    SubHead("Your board")
                    val open = tasks.filter { !it.done }
                    (listOf(TODO_LIST to "To sort") + Quadrant.entries.map { it.id to it.title }).forEach { (id, name) ->
                        val n = open.count { it.quadrant == id }
                        HomeRow(if (id == TODO_LIST) TodoTint else Quadrant.fromId(id).color(), name, "$n open") { state.ws.open(Page(PageKind.BOARD)) }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun ActionGroup(name: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, Ws.line, RoundedCornerShape(12.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, color = TextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        content()
    }
}

@Composable
private fun SubHead(text: String) {
    Text(text, color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 26.dp, bottom = 10.dp))
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (hovered.value) Ws.hover else Color.Transparent)
            .hoverable(source).clickable(interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 8.dp, vertical = if (LocalTouch.current) 11.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun HomeRow(dot: Color, title: String, trail: String, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (hovered.value) Ws.hover else Color.Transparent)
            .hoverable(source).clickable(interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 8.dp, vertical = if (LocalTouch.current) 11.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.5.dp)).background(dot))
        Spacer(Modifier.width(10.dp))
        Text(title.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(trail, color = TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun NoteCard(state: AppState, n: Note) {
    val (source, hovered) = rememberHover()
    Column(
        Modifier.width(196.dp).height(124.dp).clip(RoundedCornerShape(12.dp)).background(if (hovered.value) Surface2 else Ws.page)
            .border(1.dp, Ws.line, RoundedCornerShape(12.dp))
            .hoverable(source).clickable(interactionSource = source, indication = null) {
                state.edit(n)
            }
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(14.dp),
    ) {
        Icon(if (n.attachments.any { it.name.startsWith(InkStore.PREFIX) }) QIcons.Ink else QIcons.Note, null, tint = TextMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(8.dp))
        Text(com.quadrant.core.data.NoteLock.shownTitle(n).ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Text(Dates.relative(n.updatedAt), color = TextMuted, fontSize = 11.sp)
    }
}

/** How the task board is looked at. */
private enum class BoardView(val label: String) { BOARD("Board"), LIST("List"), DATES("By date") }

/**
 * Tasks as a board (the user's screenshot): a column per box, the to do list first and what was
 * finished this week last, each card dragged from one column to another. List and By date are
 * the same tasks as a table and by when they're due.
 */
@Composable
fun BoardPage(state: AppState, settings: Settings) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    var view by remember { mutableStateOf(BoardView.BOARD) }
    var query by remember { mutableStateOf("") }
    val shown = remember(tasks, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) tasks else tasks.filter { it.text.lowercase().contains(q) || it.description.lowercase().contains(q) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        PageHead(QIcons.Board, "Tasks", "${tasks.count { !it.done }} open · ${tasks.count { it.done && it.completedAt > nowMillis() - 7 * 86_400_000L }} done this week")
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ViewTab("Board", QIcons.Board, view == BoardView.BOARD) { view = BoardView.BOARD }
            ViewTab("Matrix", QIcons.Matrix, false) { state.ws.open(Page(PageKind.MATRIX)) }
            ViewTab("List", QIcons.ListBullets, view == BoardView.LIST) { view = BoardView.LIST }
            ViewTab("By date", QIcons.Calendar, view == BoardView.DATES) { view = BoardView.DATES }
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(220.dp).clip(RoundedCornerShape(8.dp)).background(Surface2).padding(horizontal = 10.dp)) {
                Field(query, { query = it }, placeholder = "Find a task", plain = true)
            }
            Spacer(Modifier.width(10.dp))
            NewButton { state.edit(Task(text = "", quadrant = TODO_LIST)) }
        }
        when (view) {
            BoardView.BOARD -> Board(state, shown)
            BoardView.LIST -> TaskTable(state, shown.filter { !it.done })
            BoardView.DATES -> ByDate(state, shown.filter { !it.done })
        }
    }
}

/**
 * The board (2026-11-29, the user: "the layout here is genuinely not good ... a hybrid mix"): Linear
 * and Notion fill the window with their columns; Trello sizes a column to its cards. So the columns
 * share the width (between 240 and 380 dp, scrolling sideways only when they can't fit), each one's
 * tint ends with its last card instead of running to the floor, the header carries the count and a
 * +, and Done folds away to its header until asked for. The whole height stays a drop target.
 */
@Composable
private fun Board(state: AppState, tasks: List<Task>) {
    val weekAgo = nowMillis() - 7 * 86_400_000L
    val columns = listOf(TODO_LIST to "To sort") + Quadrant.entries.map { it.id to it.title } + listOf("done" to "Done")
    var doneOpen by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        val gap = 12.dp
        val fits = (maxWidth - gap * (columns.size - 1)) / columns.size
        val colW = fits.coerceIn(240.dp, 380.dp)
        val scroll = rememberScrollState()
        Row(Modifier.fillMaxSize().then(if (fits < 240.dp) Modifier.horizontalScroll(scroll) else Modifier), horizontalArrangement = Arrangement.spacedBy(gap)) {
            columns.forEach { (id, name) ->
                val hue = when (id) { TODO_LIST -> TodoTint; "done" -> TextMuted; else -> Quadrant.fromId(id).color() }
                val inIt = if (id == "done") tasks.filter { it.done && it.completedAt > weekAgo }.sortedByDescending { it.completedAt }
                else tasks.filter { !it.done && it.quadrant == id }
                val target = state.hoverZone == id && id != "done"
                var adding by remember(id) { mutableStateOf(false) }
                Box(
                    Modifier.width(colW).fillMaxHeight()
                        .then(if (id == "done") Modifier else Modifier.onGloballyPositioned { state.dropZones[id] = it.boundsInWindow() }),
                ) {
                    if (id != "done") DisposableEffect(id) { onDispose { state.dropZones.remove(id) } }
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight).clip(RoundedCornerShape(10.dp))
                            .background(hue.copy(alpha = if (target) 0.14f else 0.045f))
                            .border(1.dp, if (target) hue else Ws.line.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().height(30.dp).padding(start = 4.dp, bottom = 2.dp)
                                .then(if (id == "done") Modifier.clip(RoundedCornerShape(6.dp)).clickable { doneOpen = !doneOpen } else Modifier),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(hue))
                            Spacer(Modifier.width(8.dp))
                            Text(name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            Text("${inIt.size}", color = TextMuted, fontSize = 12.sp)
                            Spacer(Modifier.weight(1f))
                            if (id == "done") Icon(if (doneOpen) QIcons.ExpandLess else QIcons.ExpandMore, if (doneOpen) "Fold" else "Show", tint = TextMuted, modifier = Modifier.size(16.dp))
                            else IconBtn(QIcons.Add, "New task in $name") { adding = true }
                        }
                        if (id != "done" || doneOpen) Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            inIt.forEach { t -> BoardCard(state, t, id != "done") }
                            if (id != "done") NewInColumn(state, id, hue, adding) { adding = it }
                            if (id == "done" && inIt.isEmpty()) Text("Nothing finished this week yet", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCard(state: AppState, t: Task, draggable: Boolean) {
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val (source, hovered) = rememberHover()
    val carried = state.carrying?.id == t.id
    Column(
        Modifier.fillMaxWidth().onGloballyPositioned { origin = it.positionInWindow() }
            .then(if (!draggable) Modifier else Modifier.pointerInput(t.id) {
                detectDragGestures(
                    onDragStart = { at -> state.carrying = t; state.carryAt = origin + at },
                    onDrag = { change, amount -> change.consume(); state.carryAt += amount },
                    onDragEnd = { state.drop() },
                    onDragCancel = { state.carrying = null },
                )
            })
            .clip(RoundedCornerShape(9.dp)).background(if (hovered.value) Surface1 else Ws.page)
            .border(1.dp, Ws.line, RoundedCornerShape(9.dp))
            .hoverable(source).clickable(interactionSource = source, indication = null) { state.open(t) }
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .padding(horizontal = 12.dp, vertical = if (LocalTouch.current) 14.dp else 10.dp)
            .then(if (carried) Modifier.background(Color.Transparent) else Modifier),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.padding(top = 1.dp).size(16.dp).clip(CircleShape).border(1.5.dp, if (t.done) Accent else TextMuted.copy(alpha = 0.6f), CircleShape)
                    .background(if (t.done) Accent else Color.Transparent).clickable { state.toggle(t) },
                contentAlignment = Alignment.Center,
            ) { if (t.done) Icon(QIcons.Check, null, tint = OnAccent, modifier = Modifier.size(11.dp)) }
            Spacer(Modifier.width(9.dp))
            Text(
                t.text.ifBlank { "Untitled" }, color = if (t.done) TextMuted else TextPrimary, fontSize = 13.5.sp,
                textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, modifier = Modifier.weight(1f),
            )
        }
        val chips = buildList {
            if (t.dueDate.isNotBlank()) add(Dates.prettyIso(t.dueDate) + if (t.dueTime.isNotBlank()) " · " + Dates.timeShort(t.dueTime) else "")
            if (t.deadline.isNotBlank() && t.deadline != t.dueDate) add("By " + Dates.prettyIso(t.deadline))
            if (t.subtasks.isNotEmpty()) add("${t.subtasks.count { it.done }} of ${t.subtasks.size} steps")
            if (t.location.isNotBlank()) add(t.location)
        }
        if (chips.isNotEmpty()) Row(Modifier.padding(start = 25.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            chips.take(3).forEach { c ->
                Text(c, color = TextSecondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Surface2).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun NewInColumn(state: AppState, box: String, hue: Color, adding: Boolean, setAdding: (Boolean) -> Unit) {
    var draft by remember { mutableStateOf("") }
    if (adding) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Ws.page).border(1.dp, hue.copy(alpha = 0.5f), RoundedCornerShape(9.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Field(draft, { draft = it }, placeholder = "What needs doing? Enter adds it", plain = true, modifier = Modifier.fillMaxWidth(), onEnter = {
                val text = draft.trim()
                if (text.isEmpty()) setAdding(false) else {
                    draft = ""
                    state.sound(Sound.ADD)
                    state.run {
                        val read = (com.quadrant.core.assist.Quado.quick(text, LocalDate.now(), "task")?.suggestion as? com.quadrant.core.assist.Suggestion.NewTask)?.task
                        if (!state.content.addTask(read?.copy(quadrant = box) ?: Task(text = text, quadrant = box))) state.roomSpent()
                    }
                }
            })
        }
    } else {
        val (source, hovered) = rememberHover()
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (hovered.value) hue.copy(alpha = 0.1f) else Color.Transparent)
                .hoverable(source).clickable(interactionSource = source, indication = null) { setAdding(true) }
                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(QIcons.Add, null, tint = TextMuted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add a task", color = TextMuted, fontSize = 12.5.sp)
        }
    }
}

@Composable
private fun TaskTable(state: AppState, tasks: List<Task>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            listOf("Task" to 3f, "Box" to 1.3f, "Due" to 1.2f, "Deadline" to 1.2f, "Steps" to 0.8f).forEach { (h, w) ->
                Text(h, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(w))
            }
        }
        Divider()
        tasks.sortedWith(compareBy({ it.dueDate.ifBlank { "9999" } }, { it.text.lowercase() })).forEach { t ->
            val (source, hovered) = rememberHover()
            Row(
                Modifier.fillMaxWidth().background(if (hovered.value) Ws.hover else Color.Transparent).hoverable(source)
                    .clickable(interactionSource = source, indication = null) { state.open(t) }.padding(horizontal = 10.dp, vertical = if (LocalTouch.current) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(3f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(taskTint(t.color, t.quadrant)))
                    Spacer(Modifier.width(9.dp))
                    Text(t.text.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(com.quadrant.core.data.boxName(t.quadrant), color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(1.3f))
                Text(if (t.dueDate.isBlank()) "" else Dates.prettyIso(t.dueDate), color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(1.2f))
                Text(if (t.deadline.isBlank()) "" else Dates.prettyIso(t.deadline), color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(1.2f))
                Text(if (t.subtasks.isEmpty()) "" else "${t.subtasks.count { it.done }}/${t.subtasks.size}", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(0.8f))
            }
        }
        if (tasks.isEmpty()) Empty("Nothing open. Add a task with New.")
    }
}

@Composable
private fun ByDate(state: AppState, tasks: List<Task>) {
    val today = LocalDate.now()
    val groups = listOf<Pair<String, (Task) -> Boolean>>(
        "From before" to { t -> t.dueDate.isNotBlank() && t.dueDate < today.toString() },
        "Today" to { t -> t.dueDate == today.toString() },
        "Tomorrow" to { t -> t.dueDate == today.plusDays(1).toString() },
        "This week" to { t -> t.dueDate > today.plusDays(1).toString() && t.dueDate <= today.plusDays(7).toString() },
        "Later" to { t -> t.dueDate > today.plusDays(7).toString() },
        "No date" to { t -> t.dueDate.isBlank() },
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        groups.forEach { (name, test) ->
            val inIt = tasks.filter(test).sortedBy { it.dueDate + it.dueTime }
            if (inIt.isNotEmpty()) {
                Text("$name  ${inIt.size}", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                inIt.forEach { t -> HomeRow(taskTint(t.color, t.quadrant), t.text, (if (t.dueDate.isBlank()) com.quadrant.core.data.boxName(t.quadrant) else Dates.prettyIso(t.dueDate)) + if (t.dueTime.isNotBlank()) " · " + Dates.timeShort(t.dueTime) else "") { state.open(t) } }
            }
        }
    }
}
