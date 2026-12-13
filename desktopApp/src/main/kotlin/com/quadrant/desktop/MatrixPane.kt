package com.quadrant.desktop

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.quadrant.ui.*

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * The matrix, with the room a desktop has: all four quadrants at once, each its own column
 * of tasks with a quick-add line at the bottom. The phone's list mode is here too, for
 * people who prefer one ordered list.
 */
@Composable
fun MatrixPane(state: AppState, settings: Settings) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val listMode = settings.matrixMode == "list"
    val open = tasks.filter { !it.done }
    val today = LocalDate.now().toString()

    // Calmer header (2026-11-28, the user: "kind of cluttered"): the greeting lives on Home, and Focus
    // and Habits on the sidebar, so the matrix keeps its name, its count, the view and New task.
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        PaneHeader(
            "Matrix",
            "${animatedCount(open.size)} open · ${animatedCount(open.count { it.dueDate.isNotBlank() && it.dueDate <= today })} due",
        ) {
            SegmentedBar(listOf(Seg("Matrix"), Seg("List")), if (listMode) 1 else 0, { i -> state.run { state.content.editSettings { it.copy(matrixMode = if (i == 1) "list" else "matrix") } } }, Modifier.width(180.dp))
            // Ticked tasks leave the board for this list: when and where, filters, restore, clear.
            val doneCount = tasks.count { it.done }
            Chip(if (doneCount > 0) "Completed · $doneCount" else "Completed") { state.completedOpen = true }
            Btn(if (listMode) "New to do" else "New task") { state.edit(Task(text = "", quadrant = if (listMode) com.quadrant.core.data.TODO_LIST else Quadrant.DO.id)) }
        }

        if (listMode) {
            Card(Modifier.fillMaxSize().enterOn(listMode)) {
                Column(Modifier.fillMaxSize()) {
                    // The to do list keeps its own to dos; nothing here is in a box until placed.
                    var draft by remember { mutableStateOf("") }
                    Field(draft, { draft = it }, placeholder = "Add a to do and press Enter", modifier = Modifier.fillMaxWidth(), onEnter = {
                        if (draft.isNotBlank()) {
                            val text = draft.trim(); draft = ""
                            val read = (com.quadrant.core.assist.Quado.quick(text, LocalDate.now(), "task")?.suggestion as? com.quadrant.core.assist.Suggestion.NewTask)?.task
                            state.sound(Sound.ADD)
                            state.run { state.content.addTask(read?.copy(quadrant = com.quadrant.core.data.TODO_LIST) ?: Task(text = text, quadrant = com.quadrant.core.data.TODO_LIST)) }
                        }
                    })
                    Spacer(Modifier.height(8.dp))
                    val shown = tasks.filter { it.quadrant == com.quadrant.core.data.TODO_LIST && (!it.done || it.id in state.leaving) }.sortedWith(
                        compareBy({ it.dueDate.ifBlank { "9999" } }, { it.dueTime.ifBlank { "99:99" } }),
                    )
                    if (shown.isEmpty()) Empty("Nothing to do yet. Your to do list stays out of the matrix: add things above, and place any of them in a box with ⋯ when you're ready.")
                    else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        itemsIndexed(shown, key = { _, t -> t.id }) { i, t -> Glide {
                            Leave(state, t) { Stagger(i) { TaskRow(state, t, showQuadrant = false) } }
                        } }
                    }
                }
            }
        } else {
            // Tasks in no box yet wait above the boxes, as on the phone (7.5.0).
            val unsorted = tasks.filter { it.quadrant == com.quadrant.core.data.TODO_LIST && !it.done }
            // Kind accounting (7.21.0): one quiet question a day about what's still open, as on the phone.
            val day = LocalDate.now()
            if (com.quadrant.core.data.Gentle.asksToday(settings, tasks, day)) com.quadrant.ui.CarryCard(com.quadrant.core.data.Gentle.carried(tasks, day)) { bring ->
                val moving = if (bring) com.quadrant.core.data.Gentle.carried(tasks, day) else emptyList()
                state.run {
                    state.content.editSettings { it.copy(carryAskedOn = day.toString()) }
                    moving.forEach { state.content.delayTask(it.id, day.toString()) }
                }
            }
            if (unsorted.isNotEmpty()) ToSortTray(state, unsorted)
            Column(Modifier.fillMaxSize().enterOn(listMode), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuadrantColumn(state, Quadrant.DO, tasks, 0, Modifier.weight(1f).fillMaxHeight())
                    QuadrantColumn(state, Quadrant.SCHEDULE, tasks, 1, Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuadrantColumn(state, Quadrant.DELEGATE, tasks, 2, Modifier.weight(1f).fillMaxHeight())
                    QuadrantColumn(state, Quadrant.ELIMINATE, tasks, 3, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun QuadrantColumn(state: AppState, quadrant: Quadrant, all: List<Task>, order: Int, modifier: Modifier) {
    val mine = all.filter { it.quadrant == quadrant.id }
    // Finished tasks live in the Completed list; a just-ticked one stays in its place while it folds.
    val shown = mine.filter { !it.done || it.id in state.leaving }
        .sortedWith(compareBy({ it.dueDate.ifBlank { "9999" } }, { it.dueTime.ifBlank { "99:99" } }))
    var draft by remember { mutableStateOf("") }

    // No pulsing for late tasks (7.21.0, kind accounting): what's still open is asked about once a day instead.
    // Carrying a task over this box lights it in its own colour.
    val isTarget = state.hoverZone == quadrant.id && state.carrying?.quadrant != quadrant.id
    val glow by androidx.compose.animation.core.animateFloatAsState(if (isTarget) 1f else 0f, motionTween(160))
    val tintColor = quadrant.color()
    DisposableEffect(quadrant.id) { onDispose { state.dropZones.remove(quadrant.id) } }
    Card(
        modifier.appearIn(order)
            .onGloballyPositioned { state.dropZones[quadrant.id] = it.boundsInWindow() }
            .graphicsLayer { val k = 1f + 0.012f * glow; scaleX = k; scaleY = k }
            // Drawn after the panel so its glass can't paint over it.
            .drawWithContent {
                drawContent()
                if (glow > 0.01f) {
                    val w = 2.dp.toPx()
                    drawRoundRect(
                        color = tintColor.copy(alpha = glow),
                        topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
                    )
                    drawRoundRect(
                        color = tintColor.copy(alpha = 0.07f * glow),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()),
                    )
                }
            },
        padding = 0, tint = quadrant.color(),
    ) {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The box's dot (it no longer beats for late tasks, 7.21.0).
                Box(
                    Modifier
                        .size(8.dp).clip(CircleShape).background(quadrant.color()),
                )
                Spacer(Modifier.width(9.dp))
                // The phone's box header (7.0.0): the name, what it means under it, the count in a pill.
                Column(Modifier.weight(1f)) {
                    Text(quadrant.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(quadrant.sub, color = TextMuted, fontSize = 11.5.sp, maxLines = 1)
                }
                val left = mine.count { !it.done }
                Text(
                    "${animatedCount(left)}",
                    color = if (left == 0) TextMuted else quadrant.color(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(quadrant.color().copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f)) {
                if (shown.isEmpty()) Empty(if (mine.any { it.done }) "All done here" else "Nothing here")
                else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(shown, key = { _, t -> t.id }) { i, t -> Glide { Leave(state, t) { Stagger(i) { TaskRow(state, t) } } } }
                }
            }
            Spacer(Modifier.height(6.dp))
            // A quiet "Add a task" line until clicked (2026-11-28, decluttered): four open boxes read as clutter.
            var adding by remember { mutableStateOf(false) }
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            if (!adding && draft.isEmpty()) Text(
                "+  Add a task", color = TextMuted, fontSize = 12.5.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { adding = true }.padding(horizontal = 10.dp, vertical = 7.dp),
            ) else {
            androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Field(
                draft, { draft = it }, placeholder = "Add a task", modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    .onFocusChanged { if (!it.isFocused && draft.isBlank()) adding = false },
                onEnter = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) {
                        draft = ""
                        state.sound(Sound.ADD)
                        state.run {
                            // Read the way Quado reads it, in the box it was typed into.
                            val read = (com.quadrant.core.assist.Quado.quick(text, LocalDate.now(), "task")?.suggestion as? com.quadrant.core.assist.Suggestion.NewTask)?.task
                            if (!state.content.addTask(read?.copy(quadrant = quadrant.id) ?: Task(text = text, quadrant = quadrant.id))) state.roomSpent()
                        }
                        state.say("Added to ${quadrant.title}")
                    }
                },
            )
            }
        }
        }
    }
}

/**
 * One task. Everything it can do is on the row: tick it, open it, or take the menu for the
 * things a phone would need a swipe for.
 */
@Composable
fun TaskRow(state: AppState, task: Task, showQuadrant: Boolean = false) {
    androidx.compose.foundation.ContextMenuArea(
        items = { taskActions(state, task).map { (label, act) -> androidx.compose.foundation.ContextMenuItem(label, act) } },
    ) { TaskRowBody(state, task, showQuadrant) }
}

@Composable
private fun TaskRowBody(state: AppState, task: Task, showQuadrant: Boolean) {
    // In the matrix a row can be picked up and carried to another box. Elsewhere the ⋯ menu
    // and the right-click menu do the same job.
    val draggable = !showQuadrant
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val carried = state.carrying?.id == task.id
    val today = LocalDate.now().toString()
    val overdue = !task.done && task.dueDate.isNotBlank() && task.dueDate < today
    val tint = taskTint(task.color, task.quadrant)
    val (source, hovered) = rememberHover()
    val rowFill = hoverTint(hovered.value, Color.Transparent, Surface2)
    // Ticking something should feel like ticking something.
    val tickPop by androidx.compose.animation.core.animateFloatAsState(
        if (task.done) 1f else 0.9f,
        androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium),
    )
    Row(
        Modifier.fillMaxWidth().tourArrival(task.id, cornerDp = 9f)
            .onGloballyPositioned { origin = it.positionInWindow() }
            .graphicsLayer { alpha = if (carried) 0.35f else 1f }
            .then(
                if (!draggable) Modifier
                else Modifier.pointerInput(task.id) {
                    detectDragGestures(
                        onDragStart = { at -> state.carrying = task; state.carryAt = origin + at },
                        onDrag = { change, amount -> change.consume(); state.carryAt += amount },
                        onDragEnd = { state.drop() },
                        onDragCancel = { state.carrying = null },
                    )
                },
            )
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            // The newer card (7.4.0), as on the phone: the box's colour down the left edge.
            .clip(RoundedCornerShape(12.dp))
            .background(rowFill)
            .border(1.dp, if (task.done) Color.Transparent else BorderColor, RoundedCornerShape(12.dp))
            .drawBehind { if (!task.done) drawRect(tint, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .liftOnHover(lift = 1.008f, press = 0.996f, source = source)
            .clickable(interactionSource = source, indication = null) { state.open(task) }
            .padding(vertical = 8.dp, horizontal = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 2.dp).graphicsLayer { scaleX = tickPop; scaleY = tickPop }
                .size(15.dp).clip(CircleShape)
                .background(if (task.done) tint else Color.Transparent)
                .border(1.5.dp, if (task.done) tint else BorderAccent, CircleShape)
                .clickable {
                    state.sound(if (task.done) Sound.TAP else Sound.DONE)
                    state.toggle(task)
                    // A mis-click shouldn't need hunting down in the Completed list.
                    if (!task.done) state.say("Done", undo = { state.run { state.content.toggleTask(task.id) } })
                },
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                task.done,
                enter = androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.4f)) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
            ) {
                Text("✓", color = contrastOn(tint), fontSize = 9.sp)
            }
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.text.ifBlank { "Untitled" },
                color = if (task.done) TextMuted else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 2,
            )
            // Each fact its own small pill, wrapping rather than running on (7.4.0).
            if (!task.done) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                if (showQuadrant) MetaPill(QIcons.Matrix, com.quadrant.core.data.boxName(task.quadrant), tint)
                if (task.dueDate.isNotBlank()) MetaPill(QIcons.Event, (if (overdue) com.quadrant.core.data.Gentle.since(task.dueDate, LocalDate.now()) else Dates.prettyIso(task.dueDate)) + if (task.allDayNow) " · All day" else if (task.dueTime.isNotBlank()) " · ${Dates.timeShort(task.dueTime)}" else "", tint, strong = true)
                if (task.deadline.isNotBlank() && task.deadline != task.dueDate) MetaPill(QIcons.Flame, Dates.prettyIso(task.deadline), TextSecondary)
                if (task.durationMin > 0) MetaPill(QIcons.Timer, Dates.durationLabel(task.durationMin), TextSecondary)
                task.stepsLine?.let { MetaPill(QIcons.Steps, it, TextSecondary) }
                if (task.location.isNotBlank()) MetaPill(QIcons.Place, task.location, TextSecondary)
                if (task.linkedEventId.isNotBlank()) MetaPill(QIcons.Calendar, null, TextMuted)
                if (task.description.isNotBlank()) MetaPill(QIcons.Notes, null, TextMuted)
            }
        }
        if (task.color.isNotBlank()) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
            Spacer(Modifier.width(6.dp))
        }
        TaskMenu(state, task)
    }
}

/** What can be done to a task — one list, for the ⋯ button and for a right-click alike. */
private fun taskActions(state: AppState, task: Task): List<Pair<String, () -> Unit>> {
    val tomorrow = LocalDate.now().plusDays(1).toString()
    val nextWeek = LocalDate.now().plusWeeks(1).toString()
    return buildList {
        add(ASK_QUADO to { state.askQuado(com.quadrant.core.assist.Focus.token(task)) })
        add("Edit" to { state.edit(task) })
        add((if (task.done) "Mark as not done" else "Mark as done") to { state.toggle(task) })
        Quadrant.entries.filter { it.id != task.quadrant }.forEach { q ->
            add((if (task.quadrant == com.quadrant.core.data.TODO_LIST) "Place in ${q.title}" else "Move to ${q.title}") to {
                state.run { state.content.moveTask(task.id, q.id) }; state.say("Moved to ${q.title}")
            })
        }
        if (task.quadrant != com.quadrant.core.data.TODO_LIST) {
            add("Move to the to do list" to { state.run { state.content.moveTask(task.id, com.quadrant.core.data.TODO_LIST) }; state.say("Moved to the to do list") })
        }
        add("Put off to tomorrow" to { state.run { state.content.delayTask(task.id, tomorrow) }; state.say("Moved to tomorrow") })
        add("Put off a week" to { state.run { state.content.delayTask(task.id, nextWeek) }; state.say("Moved on a week") })
        add("Delete" to {
            state.ask(ConfirmSpec("Delete this task?", task.text.ifBlank { "Untitled" }) {
                state.run { state.content.trashTask(task.id) }
                state.say("Task moved to the trash")
            })
        })
    }
}

@Composable
private fun TaskMenu(state: AppState, task: Task) {
    MenuButton("⋯", items = taskActions(state, task), shownByTour = state.tourHold == task.id)
}

/** A finished task's row: shown while it lingers, then folded away into the Completed list. */
@Composable
private fun Leave(state: AppState, task: Task, content: @Composable () -> Unit) {
    if (!task.done) { content(); return }
    androidx.compose.animation.AnimatedVisibility(
        visible = state.leaving[task.id] == true,
        enter = androidx.compose.animation.EnterTransition.None,
        exit = androidx.compose.animation.shrinkVertically(motionTween(320)) + androidx.compose.animation.fadeOut(motionTween(220)),
    ) { content() }
}

/** One fact about a task, as a small pill (7.4.0, as on the phone). */
@Composable
private fun MetaPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, tint: Color, strong: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(if (strong) tint.copy(alpha = 0.15f) else Surface3)
            .padding(horizontal = if (label == null) 5.dp else 6.dp, vertical = 2.dp),
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(11.dp))
        if (label != null) {
            Spacer(Modifier.width(4.dp))
            Text(label, color = if (strong) tint else TextSecondary, fontSize = 10.5.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
        }
    }
}

/**
 * The to do list's open tasks above the matrix (7.5.0): Quado leaves a task out of the boxes
 * unless the words say how urgent it is. A click on a box's colour places it; the name opens it.
 */
@Composable
private fun ToSortTray(state: AppState, tasks: List<Task>) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp), padding = 0) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    EmblemHeader(QIcons.ListBullets, "To sort", Accent) {
                        Text("${tasks.size}", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(if (open) "Fold away" else "Show them", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!open) {
                Text(
                    tasks.take(4).joinToString(", ") { it.text } + if (tasks.size > 4) " and ${tasks.size - 4} more" else "",
                    color = TextSecondary, fontSize = 12.5.sp, maxLines = 1,
                    modifier = Modifier.padding(start = 38.dp, end = 14.dp, bottom = 10.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(start = 10.dp, end = 10.dp, bottom = 8.dp)) {
                    items(tasks, key = { it.id }) { t -> Glide {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                t.text, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { state.edit(t) }.padding(horizontal = 6.dp, vertical = 6.dp),
                            )
                            Quadrant.entries.forEach { q ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                                        state.run { state.content.moveTask(t.id, q.id) }; state.say("Placed in ${q.title}")
                                    },
                                ) { Box(Modifier.size(13.dp).clip(RoundedCornerShape(4.dp)).background(q.color())) }
                            }
                        }
                    } }
                }
            }
        }
    }
}
