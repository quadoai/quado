package com.quadrant.ui


import androidx.compose.animation.core.VectorConverter
import com.quadrant.core.data.inMatrix

import com.quadrant.core.time.Dates
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.data.Gentle
import com.quadrant.core.time.*

/**
 * Shared state for dragging a task between quadrants. Panels register their bounds,
 * the held row publishes the pointer position, and the screen draws the floating card.
 */
@Stable
private class QuadrantDrag {
    var task by mutableStateOf<Task?>(null)
    /** Pointer position in root coordinates. */
    var pointer by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    /** Size of the row that was picked up, so the floating copy matches it. */
    var size by mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
    val bounds = mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()

    /** Quadrant id under the pointer, or null. */
    val over: String? get() = bounds.entries.firstOrNull { it.value.contains(pointer) }?.key

    /**
     * Where a throw is headed (2026-12-01): the pointer carried forward by its speed, so a quick
     * flick toward a box lands there even if the finger lifted short of it. A slow drop keeps [over].
     */
    fun aimed(v: androidx.compose.ui.unit.Velocity): String? {
        val speed = kotlin.math.hypot(v.x, v.y)
        if (speed < 900f) return over
        val ahead = pointer + androidx.compose.ui.geometry.Offset(v.x, v.y) * 0.16f
        return bounds.entries.firstOrNull { it.value.contains(ahead) }?.key
            ?: bounds.entries.minByOrNull { (it.value.center - ahead).getDistance() }?.key
    }

    fun clear() { task = null; size = androidx.compose.ui.unit.IntSize.Zero }
}

@Composable
fun MatrixScreen(
    tasks: List<Task>,
    onQuickAdd: (String, String) -> Unit,
    onToggle: (String) -> Unit,
    onNew: () -> Unit,
    onEdit: (Task) -> Unit,
    /** Returns true when the task was removed straight away (so the row may slide off). */
    onDeleteRequest: (Task) -> Boolean,
    /** Opens the list of everything finished — filters, dates, restore. */
    onShowDone: () -> Unit,
    onFocus: () -> Unit,
    /** Long-press-drag a task into another quadrant. */
    onMoveQuadrant: (Task, String) -> Unit,
    focusRunning: Boolean,
    greeting: String? = null,
    /** "matrix" or "list". */
    mode: String = "matrix",
    onMode: (String) -> Unit = {},
    onOpenDay: (kotlinx.datetime.LocalDate) -> Unit = {},
    onDelay: (Task) -> Unit = {},
    /** Habits due today and how many are ticked, for the header chip; null hides it. */
    habitsToday: Pair<Int, Int>? = null,
    onHabits: () -> Unit = {},
    /** Offers waiting in Found for you (2026-11-29); 0 hides the line. */
    found: Int = 0,
    onFound: () -> Unit = {},
    /** Open tasks from before today, offered once a day to carry over ([Gentle], 7.21.0); empty hides the card. */
    carry: List<Task> = emptyList(),
    /** true brings them all to today, false leaves them be until tomorrow's ask. */
    onCarry: (Boolean) -> Unit = {},
) {
    val doneCount = tasks.count { it.done }
    val listMode = mode == "list"
    // Finished tasks leave the board for the Completed list; a just-ticked one lingers a beat
    // where it was, so the tick is seen, then folds away.
    val leavingScope = rememberCoroutineScope()
    val leaving = remember { Leaving(leavingScope) }
    val toggle: (String) -> Unit = { id ->
        if (tasks.firstOrNull { it.id == id }?.done == false) leaving.start(id) else leaving.cancel(id)
        onToggle(id)
    }
    val onBoard = tasks.filter { !it.done || it.id in leaving }
    val drag = remember { QuadrantDrag() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // A throw carries momentum, so it may overshoot a touch (Feel.SpatialFast); Minimal lands without bounce.
    val landing = motionSpring<androidx.compose.ui.geometry.Offset>(Feel.SpatialFast)

    Column(modifier = Modifier.fillMaxSize()) {
        PageHeader(title = greeting ?: "Quado", eyebrow = if (listMode) "To do" else "Eisenhower matrix") {
            // Flip between the four boxes and a plain list of the same tasks.
            IconChip(if (listMode) QIcons.Matrix else QIcons.ListBullets, if (listMode) "Show the matrix" else "Show as a list", modifier = Modifier.tutorialAnchor("matrix.mode"), onClick = { onMode(if (listMode) "matrix" else "list") })
            // Habits: a flame, with today's progress on it.
            Box {
                IconChip(QIcons.Flame, "Habits and goals", onClick = onHabits)
                habitsToday?.let { (done, of) ->
                    if (of > 0) Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp)
                            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                            .background(if (done >= of) Accent else Surface4, RoundedCornerShape(999.dp)).padding(horizontal = 4.dp),
                    ) { Text("$done/$of", color = if (done >= of) OnAccent else TextPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                }
            }
            IconChip(QIcons.Timer, "Focus timer", filled = focusRunning, onClick = onFocus)
            // Top right: everything finished, with when and where — ticked tasks leave the
            // board for this list. The badge counts what is in it.
            Box {
                IconChip(QIcons.Check, "Completed tasks", modifier = Modifier.tutorialAnchor("matrix.done"), onClick = onShowDone)
                if (doneCount > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp)
                            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                            .background(Accent, RoundedCornerShape(999.dp)).padding(horizontal = 4.dp),
                    ) { Text(if (doneCount > 99) "99+" else "$doneCount", color = OnAccent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (listMode) {
            Box(modifier = Modifier.fillMaxSize().enterOn(listMode)) {
                // The to do list keeps its own: tasks in the matrix's boxes stay in the matrix.
                TodoList(
                    tasks = onBoard.filter { !it.inMatrix }, onToggle = toggle, onEdit = onEdit, onOpenDay = onOpenDay, onDelay = onDelay, leaving = leaving,
                    onQuickAdd = { text -> onQuickAdd(text, com.quadrant.core.data.TODO_LIST) },
                    onPlace = { t, q -> onMoveQuadrant(t, q) },
                )
                CenterAddButton(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 16.dp), onClick = onNew)
            }
            return@Column
        }

        // What Quado found in notifications, waiting for a yes (2026-11-29).
        if (found > 0) Row(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(Accent.copy(alpha = 0.12f)).clickable(onClick = onFound).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(QIcons.Inbox, null, tint = Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(if (found == 1) "Quado found 1 thing to add" else "Quado found $found things to add", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("See", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
        // Kind accounting (7.21.0): no red count, one quiet question a day about what's still open.
        if (carry.isNotEmpty()) CarryCard(carry, onCarry)
        // Tasks in no box yet wait above the boxes for the person to place them (7.5.0).
        val unsorted = onBoard.filter { !it.inMatrix && !it.done }
        if (unsorted.isNotEmpty()) ToSortTray(unsorted, onPlace = onMoveQuadrant, onEdit = onEdit, onOpenList = { onMode("list") })
        Box(modifier = Modifier.fillMaxSize().enterOn(listMode).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).tutorialAnchor("matrix.grid")) {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in 0 until 2) {
                    Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (col in 0 until 2) {
                            val q = Quadrant.entries[row * 2 + col]
                            QuadrantPanel(
                                quadrant = q,
                                tasks = onBoard.filter { it.quadrant == q.id },
                                leaving = leaving,
                                allDone = tasks.any { it.quadrant == q.id && it.done },
                                innerSideIsEnd = col == 0,
                                innerSideIsTop = row == 1,
                                onQuickAdd = { text -> onQuickAdd(text, q.id) },
                                onToggle = toggle,
                                onEdit = onEdit,
                                onDeleteRequest = onDeleteRequest,
                                drag = drag,
                                onDropped = { task, v ->
                                    val target = drag.aimed(v)
                                    if (target != null && target != task.quadrant) {
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        // The card keeps the finger's speed and settles into its box, then the row takes over there.
                                        val to = drag.bounds[target]?.center
                                        leavingScope.launch {
                                            if (to != null && landing !is androidx.compose.animation.core.SnapSpec<*>) {
                                                val a = androidx.compose.animation.core.Animatable(drag.pointer, androidx.compose.ui.geometry.Offset.VectorConverter)
                                                a.animateTo(to, landing, initialVelocity = androidx.compose.ui.geometry.Offset(v.x, v.y)) { drag.pointer = value }
                                            }
                                            onMoveQuadrant(task, target)
                                            drag.clear()
                                        }
                                    } else drag.clear()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onGloballyPositioned { drag.bounds[q.id] = it.boundsInRoot() },
                            )
                        }
                    }
                }
            }

            // The main way in: one button at the meeting point of all four quadrants.
            CenterAddButton(modifier = Modifier.align(Alignment.Center).tutorialAnchor("matrix.fab"), onClick = onNew)

            // The card being carried between quadrants, drawn over the panels.
            val carried = drag.task
            if (carried != null) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            // Centre the copy on the finger.
                            translationX = drag.pointer.x - drag.size.width / 2f
                            translationY = drag.pointer.y - drag.size.height / 2f
                            scaleX = 1.05f
                            scaleY = 1.05f
                            shadowElevation = 18f
                            alpha = 0.96f
                        }
                        .width(with(density) { drag.size.width.toDp() })
                ) {
                    val tint = taskTint(carried.color, drag.over ?: carried.quadrant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Surface2)
                            .border(1.5.dp, tint, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Box(Modifier.size(8.dp).background(tint, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            carried.text,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterAddButton(modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "fab")
    // Dark ring separates the button from the panels so it reads as sitting in the seam.
    Box(
        modifier = modifier
            .size(60.dp)
            .background(AppBg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .scale(scale)
                .shadow(14.dp, CircleShape, ambientColor = Accent.copy(alpha = 0.5f), spotColor = Accent.copy(alpha = 0.5f))
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.85f), Accent)))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(QIcons.Add, contentDescription = "Add task", tint = OnAccent, modifier = Modifier.size(28.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuadrantPanel(
    quadrant: Quadrant,
    /** What is on the board here: open tasks, plus any just ticked and on their way out. */
    tasks: List<Task>,
    leaving: Leaving,
    /** Whether this box has finished tasks (now in Completed) — "all done" beats "nothing here". */
    allDone: Boolean,
    /** Which corner of this panel touches the centre button — that row keeps clear of it. */
    innerSideIsEnd: Boolean,
    innerSideIsTop: Boolean,
    onQuickAdd: (String) -> Unit,
    onToggle: (String) -> Unit,
    onEdit: (Task) -> Unit,
    onDeleteRequest: (Task) -> Boolean,
    drag: QuadrantDrag,
    onDropped: (Task, androidx.compose.ui.unit.Velocity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearance = 26.dp
    val headerClear = if (innerSideIsTop) PaddingValues(start = if (innerSideIsEnd) 0.dp else clearance, end = if (innerSideIsEnd) clearance else 0.dp) else PaddingValues(0.dp)
    val fieldClear = if (!innerSideIsTop) PaddingValues(start = if (innerSideIsEnd) 0.dp else clearance, end = if (innerSideIsEnd) clearance else 0.dp) else PaddingValues(0.dp)
    var draft by rememberSaveable(quadrant.id) { mutableStateOf("") }
    val tint = quadrant.color()
    val open = tasks.filter { !it.done }
    val shape = RoundedCornerShape(24.dp)

    // Light the panel up while a dragged task hovers over it, so the drop target is obvious.
    val hovered = drag.task != null && drag.over == quadrant.id && drag.task?.quadrant != quadrant.id
    // Modern pass (7.9.0): a quiet hairline at rest; the box's colour only when something is dragged over it.
    val panelBorder by animateColorAsState(if (hovered) tint else BorderColor, label = "panelBorder")
    val panelGlow by animateFloatAsState(if (hovered) 0.20f else 0.07f, label = "panelGlow")

    // A narrow box (a small phone, a large text size) keeps the box's name whole: the count moves
    // under it and the explanation goes, rather than "Dele…" beside a pill (7.0.0).
    val density = androidx.compose.ui.platform.LocalDensity.current
    var narrow by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .onSizeChanged { narrow = with(density) { it.width.toDp() } < 172.dp }
            .clip(shape)
            .background(Surface1)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = panelGlow), Color.Transparent)))
            .border(if (hovered) 2.dp else 1.dp, panelBorder, shape)
            .padding(10.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(headerClear)) {
            Box(Modifier.size(8.dp).background(tint, CircleShape))
            Spacer(Modifier.width(7.dp))
            Column(modifier = Modifier.weight(1f)) {
                // The count sits beside the name only, so the explanation under it has the whole width
                // (7.18.3: beside the pill, "Urgent, not important" was cut off in the boxes by the add button).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(quadrant.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (!narrow) Pill("${open.size}", color = if (open.isEmpty()) TextMuted else tint, background = tint.copy(alpha = 0.14f))
                }
                if (narrow) Text("${open.size} open", color = if (open.isEmpty()) TextMuted else tint, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                else Text(quadrant.sub, color = TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tasks.isEmpty()) {
                item {
                    Text(
                        if (allDone) "All done here" else "Nothing here yet",
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                    )
                }
            }
            // In their own places: a ticked task folds away where it was, it doesn't jump first.
            items(tasks, key = { it.id }) { task ->
                if (task.done) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = leaving.showing(task.id),
                        enter = androidx.compose.animation.EnterTransition.None,
                        exit = androidx.compose.animation.shrinkVertically(motionTween(320)) + androidx.compose.animation.fadeOut(motionTween(220)),
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                    ) {
                        SwipeableTaskRow(task, onToggle, onEdit, onDeleteRequest, drag, onDropped, Modifier.tourArrival(task.id))
                    }
                } else {
                    SwipeableTaskRow(task, onToggle, onEdit, onDeleteRequest, drag, onDropped, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).tourArrival(task.id))
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Quick add — Enter on the keyboard adds straight into this quadrant.
        QField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = if (narrow) "Add" else "Quick add",
            minHeight = 38,
            fontSize = 13,
            modifier = Modifier.fillMaxWidth().padding(fieldClear).tutorialAnchor("matrix.quickadd.${quadrant.id}"),
            onSubmit = {
                if (draft.isNotBlank()) { onQuickAdd(draft.trim()); draft = "" }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTaskRow(
    task: Task,
    onToggle: (String) -> Unit,
    onEdit: (Task) -> Unit,
    onDeleteRequest: (Task) -> Boolean,
    drag: QuadrantDrag,
    onDropped: (Task, androidx.compose.ui.unit.Velocity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Where this row sits in root coordinates, so the floating copy starts under the finger.
    var rowTopLeft by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rowSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val held = drag.task?.id == task.id

    // Held without moving, the row opens its menu (Ask Quado first) instead of being carried.
    var menu by remember { mutableStateOf(false) }
    // A hold ends with the finger lifting, which the row's tap would also read as "open it".
    var holding by remember { mutableStateOf(false) }
    var heldUntil by remember { mutableStateOf(0L) }
    val tapEdit: (Task) -> Unit = { t -> if (!holding && uptimeMillis() > heldUntil) onEdit(t) }
    val dragModifier = Modifier.pointerInput(task.id) {
        var travelled = 0f
        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
        detectDragGesturesAfterLongPress(
            onDragStart = { local ->
                holding = true
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                travelled = 0f
                drag.size = rowSize
                drag.pointer = rowTopLeft + local
                drag.task = task
            },
            onDrag = { change, amount ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                travelled += amount.getDistance()
                drag.pointer += amount
            },
            onDragEnd = {
                holding = false; heldUntil = uptimeMillis() + 400
                val v = tracker.calculateVelocity(); tracker.resetTracking()
                if (travelled < 14f) { drag.clear(); menu = true } else onDropped(task, v)
            },
            // The row's own tap takes the lift, so a hold that never moved ends here rather than in onDragEnd.
            onDragCancel = { holding = false; heldUntil = uptimeMillis() + 400; drag.clear(); if (travelled < 14f) menu = true },
        )
    }

    // The swipe state outlives edits to the task (rows are keyed by id): read the latest copy.
    val current by androidx.compose.runtime.rememberUpdatedState(task)
    val state = rememberSwipeToDismissBoxState(
        positionalThreshold = { distance -> distance * 0.45f },
        confirmValueChange = { value ->
            // A pick-up in progress owns the pointer; never let it resolve as a swipe.
            if (drag.task != null) return@rememberSwipeToDismissBoxState false
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> { editNext(); onEdit(current); false }  // swipe right → edit
                SwipeToDismissBoxValue.EndToStart -> onDeleteRequest(current)   // swipe left → delete
                SwipeToDismissBoxValue.Settled -> true
            }
        },
    )
    val shape = RoundedCornerShape(12.dp)

    // While any task is being carried, swiping is off for every row — otherwise the
    // horizontal drag underneath can steal the pointer mid-carry.
    val swipeEnabled = drag.task == null
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = swipeEnabled,
        enableDismissFromEndToStart = swipeEnabled,
        modifier = modifier
            .onGloballyPositioned {
                rowTopLeft = it.positionInRoot()
                rowSize = it.size
            }
            // The original fades while its copy is being carried.
            .alpha(if (held) 0.25f else 1f)
            .then(dragModifier)
            .clip(shape),
        backgroundContent = {
            val toDelete = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val bg by animateColorAsState(
                when (state.dismissDirection) {
                    SwipeToDismissBoxValue.EndToStart -> Danger.copy(alpha = 0.22f)
                    SwipeToDismissBoxValue.StartToEnd -> Accent.copy(alpha = 0.16f)
                    else -> Color.Transparent
                }, label = "swipeBg",
            )
            Box(
                modifier = Modifier.fillMaxSize().background(bg, shape).padding(horizontal = 12.dp),
                contentAlignment = if (toDelete) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                // Only while a swipe is under way: a done task's faded card mustn't show it (7.6.10).
                if (state.dismissDirection != SwipeToDismissBoxValue.Settled) Icon(
                    if (toDelete) QIcons.Trash else QIcons.Edit,
                    contentDescription = if (toDelete) "Delete" else "Edit",
                    tint = if (toDelete) Danger else Accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    ) {
        // The tour holding this one down (7.2.0): its menu open, its rows still.
        val demo = TourHold.taskId == task.id
        Box(if (demo) Modifier.tutorialAnchor("matrix.hold") else Modifier) {
            TaskRow(task, onToggle, tapEdit)
            ItemMenu(menu || demo, { menu = false }, com.quadrant.core.assist.Focus.token(task), inert = demo) {
                MenuRow(QIcons.Edit, "Edit") { if (!demo) { menu = false; editNext(); onEdit(current) } }
                MenuRow(QIcons.Check, if (task.done) "Mark not done" else "Mark done") { if (!demo) { menu = false; onToggle(task.id) } }
                MenuRow(QIcons.Trash, "Delete", danger = true) { if (!demo) { menu = false; onDeleteRequest(current) } }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
/** "2 from before today are still open": bring them to today, or leave them until tomorrow's ask. */
@Composable
fun CarryCard(carry: List<Task>, onCarry: (Boolean) -> Unit) {
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            if (carry.size == 1) "“${carry.first().text.trim()}” is still open from before today." else "${carry.size} from before today are still open.",
            color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text("Carry them over? Nothing is lost either way.".let { if (carry.size == 1) "Carry it over? Nothing is lost either way." else it }, color = TextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Bring to today", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onCarry(true) }.padding(vertical = 4.dp))
            Text("Not today", color = TextSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable { onCarry(false) }.padding(vertical = 4.dp))
        }
    }
}

@Composable
private fun TaskRow(task: Task, onToggle: (String) -> Unit, onEdit: (Task) -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val tint = taskTint(task.color, task.quadrant)
    val due = if (task.dueDate.isBlank()) null else Dates.daysUntil(task.dueDate)
    val overdue = due != null && due < 0 && !task.done
    val shape = RoundedCornerShape(14.dp)

    // A card in the newer style (7.4.0, the user: "more stacked and organized"): the box's colour
    // down the left edge, the tick and the name on top, and below them, lined up under the name,
    // each fact as its own small pill that wraps onto the next line rather than squeezing.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (task.done) Surface1.copy(alpha = 0.6f) else Surface1)
            .border(1.dp, if (task.done) Color.Transparent else BorderColor, shape)
            .drawBehind { if (!task.done) drawRect(tint, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onEdit(task) }
            .padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.padding(top = 1.dp)) {
                RoundCheck(
                    checked = task.done,
                    tint = tint,
                    onToggle = {
                        // A small tick you can feel when something gets finished.
                        if (!task.done) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onToggle(task.id)
                    },
                    size = 20,
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                task.text,
                color = if (task.done) TextMuted else TextPrimary,
                fontSize = 13.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val hasMeta = !task.done && (due != null || task.durationMin > 0 || task.subtasks.isNotEmpty() || task.location.isNotBlank() ||
            (task.deadline.isNotBlank() && task.deadline != task.dueDate) || task.description.isNotBlank() || task.linkedEventId.isNotBlank() ||
            (task.reminderMin != com.quadrant.core.data.Reminder.NONE && task.dueDate.isNotBlank()))
        if (hasMeta) {
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(start = 29.dp),
            ) {
                if (due != null) {
                    val day = when {
                        due < 0 -> Gentle.since(task.dueDate, kotlinx.datetime.LocalDate.now())
                        due == 0L -> "Today"
                        due == 1L -> "Tomorrow"
                        else -> Dates.prettyIso(task.dueDate)
                    }
                    MetaPill(QIcons.Event, if (task.allDayNow) "$day · All day" else if (task.dueTime.isBlank()) day else "$day · ${Dates.timeShort(task.dueTime)}", tint, strong = true)
                }
                // The hard deadline: shown when it says something the day doesn't already.
                if (task.deadline.isNotBlank() && task.deadline != task.dueDate) {
                    val left = Dates.parseIso(task.deadline)?.let { daysBetween(kotlinx.datetime.LocalDate.now(), it) }
                    val close = left != null && left <= 1
                    MetaPill(
                        QIcons.Flame,
                        when { left == null -> task.deadline; left < 0 -> "Past"; left == 0L -> "Today"; left == 1L -> "Tomorrow"; else -> Dates.prettyIso(task.deadline) },
                        if (close) Danger else TextSecondary, strong = close,
                    )
                }
                if (task.durationMin > 0) MetaPill(QIcons.Timer, Dates.durationLabel(task.durationMin), TextSecondary)
                task.stepsLine?.let { line ->
                    val frac = task.subtasks.count { it.done }.toFloat() / task.subtasks.size
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Surface3).padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            progress = { frac }, modifier = Modifier.size(10.dp), strokeWidth = 1.6.dp, color = tint, trackColor = Surface4,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(line, color = TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (task.location.isNotBlank()) MetaPill(QIcons.Place, task.location, TextSecondary)
                if (task.reminderMin != com.quadrant.core.data.Reminder.NONE && task.dueDate.isNotBlank()) MetaPill(QIcons.Bell, null, TextMuted)
                if (task.linkedEventId.isNotBlank()) MetaPill(QIcons.Calendar, null, TextMuted)
                if (task.description.isNotBlank()) MetaPill(QIcons.Notes, null, TextMuted)
            }
        }
    }
}

/** One fact about a task, as a small pill: an icon and a few words (or the icon alone). */
@Composable
private fun MetaPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, tint: Color, strong: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (strong) tint.copy(alpha = 0.15f) else Surface3)
            .padding(horizontal = if (label == null) 5.dp else 6.dp, vertical = 3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(11.dp))
        if (label != null) {
            Spacer(Modifier.width(4.dp))
            Text(label, color = if (strong) tint else TextSecondary, fontSize = 10.5.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Tasks on their way off the board. A tick keeps the task where it was for a beat (so the tick
 * is seen), then [showing] turns false and the row folds away; once folded it is forgotten, and
 * from then on the task lives only in the Completed list.
 */
@Stable
class Leaving(private val scope: kotlinx.coroutines.CoroutineScope) {
    private val ids = mutableStateMapOf<String, Boolean>()
    private val jobs = HashMap<String, kotlinx.coroutines.Job>()

    operator fun contains(id: String): Boolean = id in ids
    fun showing(id: String): Boolean = ids[id] == true

    fun start(id: String) {
        jobs.remove(id)?.cancel()
        ids[id] = true
        jobs[id] = scope.launch {
            kotlinx.coroutines.delay(650)
            ids[id] = false
            kotlinx.coroutines.delay(400)
            ids.remove(id); jobs.remove(id)
        }
    }

    fun cancel(id: String) { jobs.remove(id)?.cancel(); ids.remove(id) }
}

/**
 * The to do list's open tasks, above the matrix (7.5.0, the user: "tasks shouldn't
 * automatically be put into the schedule quadrant"). Quado leaves a task out of the boxes
 * unless the words say how urgent it is, so it waits here: a tap on a box's dot places it,
 * a tap on its name opens it, and the list view shows them all.
 */
@Composable
private fun ToSortTray(tasks: List<Task>, onPlace: (Task, String) -> Unit, onEdit: (Task) -> Unit, onOpenList: () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .clip(shape).background(Surface1).border(1.dp, BorderColor, shape)
            .animateContentSize(motionTween(220)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(start = 12.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        ) {
            Box(Modifier.weight(1f)) {
                EmblemHeader(QIcons.ListBullets, "To sort", Accent) {
                    Text("${tasks.size}", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(if (open) QIcons.ExpandLess else QIcons.ExpandMore, contentDescription = if (open) "Fold away" else "Show them", tint = TextMuted, modifier = Modifier.size(18.dp))
        }
        if (!open) {
            Text(
                tasks.take(3).joinToString(", ") { it.text } + if (tasks.size > 3) " and ${tasks.size - 3} more" else "",
                color = TextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 36.dp, end = 12.dp, bottom = 10.dp).offset(y = (-4).dp),
            )
        } else {
            Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 8.dp, bottom = 6.dp)) {
                tasks.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(
                            t.text, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onEdit(t) }.padding(vertical = 6.dp, horizontal = 4.dp),
                        )
                        // One dot per box, in the boxes' order and colours.
                        Quadrant.entries.forEach { q ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(30.dp).clip(CircleShape).clickable { onPlace(t, q.id) }.semantics { contentDescription = "Place in ${q.title}" },
                            ) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(q.color())) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)) {
                    Text("Tap a colour to place it", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    Text(
                        "Open the list", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpenList).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
