package com.quadrant.ui


import androidx.compose.runtime.snapshotFlow
import com.quadrant.core.data.EventSource
import com.quadrant.core.time.buildAgendaRows
import com.quadrant.core.time.AgendaRow
import com.quadrant.core.time.Dates
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.togetherWith
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.data.Repeat
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

/** Actions the calendar can trigger; kept in one place so all four views share them. */
class CalendarActions(
    val onImport: () -> Unit,
    /** Export the chosen calendars; ids are [UserCalendar.id], with "" for Personal. */
    val onExport: (Set<String>) -> Unit,
    /** Create a new calendar from the Calendar tab. */
    val onNewCalendar: () -> Unit,
    /** Add an event, optionally preset to a date and HH:mm. */
    val onAdd: (LocalDate?, String?) -> Unit,
    val onOpen: (Event) -> Unit,
    /** Returns true when the event was removed straight away; false means "asked first", keep the row. */
    val onDelete: (Event) -> Boolean,
    val onViewChange: (CalendarView) -> Unit,
    /** Show one day's events in a sheet (Stacked view taps). */
    val onOpenDay: (LocalDate) -> Unit,
    /** A task dropped onto the week grid: give it this day and time ("HH:mm"). */
    val onBlock: (com.quadrant.core.data.Task, LocalDate, String) -> Unit = { _, _, _ -> },
)

/** A task being carried from the tray to an hour in the week, and where each day column sits. */
class BlockDrag {
    var task by mutableStateOf<com.quadrant.core.data.Task?>(null)
    var at by mutableStateOf(Offset.Zero)
    /** Each day column's full rectangle: all 24 hours, not just the part scrolled into view. */
    val columns = mutableMapOf<LocalDate, androidx.compose.ui.geometry.Rect>()
    /** The days of the week on screen; columns left over from other weeks are ignored. */
    var shownDays: Set<LocalDate> = emptySet()

    /** The day and the time (to the quarter hour) under [at], if it's over the grid. */
    fun target(): Pair<LocalDate, String>? {
        val (day, r) = columns.entries.firstOrNull { it.key in shownDays && it.value.contains(at) }?.toPair() ?: return null
        val minutes = (((at.y - r.top) / r.height) * 24 * 60).toInt().coerceIn(0, 24 * 60 - 15)
        val q = minutes / 15 * 15
        return day to "${(q / 60).pad2()}:${(q % 60).pad2()}"
    }
}

private val MONTHS_TOTAL = Dates.YEAR_SPAN * 2 * 12 + 1
private val MONTH_ORIGIN = Dates.YEAR_SPAN * 12
private val WEEKS_TOTAL = Dates.YEAR_SPAN * 2 * 53
private val WEEK_ORIGIN = Dates.YEAR_SPAN * 53

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(
    source: EventSource,
    view: CalendarView,
    nowHHMM: String,
    calendars: List<UserCalendar>,
    actions: CalendarActions,
    /** A date another tab asked us to show; cleared through [onJumped] once done. */
    jumpTo: LocalDate? = null,
    onJumped: () -> Unit = {},
    /** Open tasks, for the week view's tray: drag one onto an hour to block time for it. */
    tasks: List<com.quadrant.core.data.Task> = emptyList(),
) {
    val blockDrag = remember { BlockDrag() }
    var trayOpen by remember { mutableStateOf(false) }
    val today = Dates.today()
    var selected by remember { mutableStateOf(today) }
    var viewMenu by remember { mutableStateOf(false) }
    var jump by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Month and week pagers are centred on today; each view reads the one it needs.
    val monthPager = rememberPagerState(initialPage = MONTH_ORIGIN) { MONTHS_TOTAL }
    val weekPager = rememberPagerState(initialPage = WEEK_ORIGIN) { WEEKS_TOTAL }
    val agendaState = rememberLazyListState(initialFirstVisibleItemIndex = agendaIndex(today))
    val originMonth = remember { YearMonth.from(today) }
    val originWeek = remember { Dates.startOfWeek(today) }

    fun monthAt(page: Int): YearMonth = originMonth.plusMonths((page - MONTH_ORIGIN).toLong())
    fun weekAt(page: Int): LocalDate = originWeek.plusWeeks((page - WEEK_ORIGIN).toLong())
    fun monthPageOf(date: LocalDate): Int = (MONTH_ORIGIN + monthsBetween(originMonth, YearMonth.from(date))).toInt().coerceIn(0, MONTHS_TOTAL - 1)
    fun weekPageOf(date: LocalDate): Int = (WEEK_ORIGIN + (daysBetween(originWeek, Dates.startOfWeek(date)) / 7)).toInt().coerceIn(0, WEEKS_TOTAL - 1)

    // What the header should call "the current month". Derived so scrolling the agenda
    // only recomposes the header when the month actually changes, not every frame.
    val headerMonth by remember(view) {
        derivedStateOf {
            when (view) {
                CalendarView.AGENDA -> YearMonth.from(agendaDate(agendaState.firstVisibleItemIndex))
                CalendarView.DETAILED -> YearMonth.from(weekAt(weekPager.currentPage).plusDays(3))
                else -> monthAt(monthPager.currentPage)
            }
        }
    }
    // Measured against today as it is now, not as it was when the app opened, so the button is
    // right after midnight too (7.6.10).
    val showToday by remember(view, today) {
        derivedStateOf {
            when (view) {
                CalendarView.AGENDA -> agendaState.firstVisibleItemIndex != agendaIndex(today)
                CalendarView.DETAILED -> weekPager.currentPage != weekPageOf(today)
                else -> monthPager.currentPage != monthPageOf(today)
            }
        }
    }

    // Arrow steps glide the pager the same way a swipe does, at the user's motion setting.
    val pageSpec = motionTween<Float>(360)

    fun goTo(date: LocalDate) {
        selected = date
        scope.launch {
            when (view) {
                CalendarView.AGENDA -> agendaState.animateScrollToItem(agendaIndex(date))
                CalendarView.DETAILED -> weekPager.animateScrollToPage(weekPageOf(date), animationSpec = pageSpec)
                else -> monthPager.animateScrollToPage(monthPageOf(date), animationSpec = pageSpec)
            }
        }
    }

    LaunchedEffect(jumpTo) { jumpTo?.let { goTo(it); onJumped() } }

    // The picked day follows what is on screen (7.6.9): the agenda's top day, the same weekday in a
    // week swiped to, the same date in a month swiped to (today in today's month), so + adds to the
    // day you are looking at, not one left behind.
    LaunchedEffect(view) {
        // A view switched to opens on the picked day, not wherever it was last left (7.6.10):
        // otherwise its own page would pull the picked day back to it.
        when (view) {
            CalendarView.AGENDA -> if (agendaDate(agendaState.firstVisibleItemIndex) != selected) agendaState.scrollToItem(agendaIndex(selected))
            CalendarView.DETAILED -> if (weekPager.currentPage != weekPageOf(selected)) weekPager.scrollToPage(weekPageOf(selected))
            else -> if (monthPager.currentPage != monthPageOf(selected)) monthPager.scrollToPage(monthPageOf(selected))
        }
        when (view) {
            CalendarView.AGENDA -> snapshotFlow { agendaState.firstVisibleItemIndex }.collect { selected = agendaDate(it) }
            CalendarView.DETAILED -> snapshotFlow { weekPager.settledPage }.collect { p ->
                val start = weekAt(p)
                if (selected < start || selected > start.plusDays(6)) {
                    selected = if (!today.isBefore(start) && !today.isAfter(start.plusDays(6))) today else start.plusDays((selected.dayOfWeek.value - start.dayOfWeek.value + 7L) % 7)
                }
            }
            else -> snapshotFlow { monthPager.settledPage }.collect { p ->
                val m = monthAt(p)
                if (YearMonth.from(selected) != m) selected = if (m == YearMonth.from(today)) today else m.atDay(selected.dayOfMonth.coerceAtMost(m.lengthOfMonth()))
            }
        }
    }

    fun step(delta: Int) {
        when (view) {
            CalendarView.AGENDA -> goTo(YearMonth.from(agendaDate(agendaState.firstVisibleItemIndex)).plusMonths(delta.toLong()).atDay(1))
            CalendarView.DETAILED -> scope.launch { weekPager.animateScrollToPage(weekPager.currentPage + delta, animationSpec = pageSpec) }
            else -> scope.launch { monthPager.animateScrollToPage(monthPager.currentPage + delta, animationSpec = pageSpec) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PageHeader(title = Dates.monthYear(headerMonth), eyebrow = "Calendar · ${view.label}", collapseTitle = viewMenu) {
            Box(modifier = Modifier.tutorialAnchor("calendar.view")) {
                ViewSelector(
                    expanded = viewMenu,
                    onExpandedChange = { viewMenu = it },
                    icon = QIcons.Agenda,
                    options = CalendarView.entries.map { it.label },
                    selected = view.ordinal,
                    onSelect = { actions.onViewChange(CalendarView.entries[it]) },
                )
            }
            // While the picker is unrolled the rest of the header steps aside for it.
            if (!viewMenu) {
                IconChip(QIcons.SwapVert, "Import or export a calendar", modifier = Modifier.tutorialAnchor("calendar.transfer"), onClick = { transfer = true })
                IconChip(description = "Add a calendar", onClick = actions.onNewCalendar) { CalendarPlusIcon() }
                IconChip(QIcons.Add, "Add event", filled = true, modifier = Modifier.tutorialAnchor("calendar.add"), onClick = { actions.onAdd(selected, null) })
            }
        }

        // Navigation — arrows step a month/week, "Select a date" opens a picker (±50 years), Today snaps back.
        // The row keeps one height whether or not Today and Tasks are showing (7.7.6): a chip is taller
        // than the arrows, so the calendar under it used to shift each time Today came or went.
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavArrow(QIcons.ChevronLeft, "Previous") { step(-1) }
            NavArrow(QIcons.ChevronRight, "Next") { step(1) }
            Spacer(Modifier.width(4.dp))
            Text(
                "Select a date",
                color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { jump = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.weight(1f))
            if (view == CalendarView.DETAILED) {
                ChoiceChip(label = "Tasks", selected = trayOpen, onClick = { trayOpen = !trayOpen }, leading = { Icon(QIcons.Matrix, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp)) })
                Spacer(Modifier.width(6.dp))
            }
            if (showToday) {
                ChoiceChip(label = "Today", selected = false, onClick = { goTo(today) })
            }
        }

        // Changing view slides the new one in from the right rather than cutting to it.
        // The specs are built out here: transitionSpec runs outside composable scope.
        val slideInSpec = motionTween<androidx.compose.ui.unit.IntOffset>(300)
        val slideOutSpec = motionTween<androidx.compose.ui.unit.IntOffset>(240)
        val fadeInSpec = motionTween<Float>(220)
        val fadeOutSpec = motionTween<Float>(160)
        androidx.compose.animation.AnimatedContent(
            targetState = view,
            // Must claim the remaining height explicitly: AnimatedContent wraps its content,
            // and the views below size themselves with fillMaxSize against whatever they get.
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (androidx.compose.animation.slideInHorizontally(slideInSpec) { dir * it / 3 } +
                    androidx.compose.animation.fadeIn(fadeInSpec)) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(slideOutSpec) { -dir * it / 3 } +
                        androidx.compose.animation.fadeOut(fadeOutSpec))
            },
            label = "calendarView",
        ) { v ->
            when (v) {
                CalendarView.AGENDA -> AgendaView(source, nowHHMM, agendaState, actions, onSelectDay = { goTo(it) })
                CalendarView.STACKED -> MonthPagerView(monthPager, ::monthAt, source, selected, stacked = true, nowHHMM, actions, onSelect = { selected = it })
                CalendarView.COMPACT -> MonthPagerView(monthPager, ::monthAt, source, selected, stacked = false, nowHHMM, actions, onSelect = { selected = it })
                CalendarView.DETAILED -> Column(Modifier.fillMaxSize()) {
                    WeekView(weekPager, ::weekAt, source, selected, nowHHMM, actions, onSelect = { selected = it }, blockDrag = blockDrag, modifier = Modifier.weight(1f))
                    androidx.compose.animation.AnimatedVisibility(visible = trayOpen) {
                        TaskTray(tasks.filter { !it.done && it.dueTime.isBlank() }, blockDrag, onDrop = { t ->
                            blockDrag.target()?.let { (d, time) -> actions.onBlock(t, d, time) }
                        })
                    }
                }
            }
        }
    }
    // The task being carried, under the finger.
    blockDrag.task?.let { t ->
        val target = blockDrag.target()
        Box(Modifier.fillMaxSize()) {
            Text(
                t.text + (target?.let { (d, time) -> "  →  ${Dates.weekdayShort(d).take(3)} ${Dates.timeShort(time)}" } ?: ""),
                color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(blockDrag.at.x.toInt() - 60, blockDrag.at.y.toInt() - 90) }
                    .clip(RoundedCornerShape(10.dp)).background(Accent).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }

    if (jump) {
        QDatePickerDialog(initial = selected, onDismiss = { jump = false }, onPick = { goTo(it) })
    }

    if (transfer) {
        TransferDialog(
            noun = "calendars",
            importBlurb = "Read events in from an .ics file",
            exportBlurb = "Save calendars out to an .ics file",
            choices = listOf(TransferChoice("", "Personal", Accent)) +
                calendars.map { c -> TransferChoice(c.id, c.name, TaskColor.fromKey(c.color).takeIf { it != TaskColor.NONE }?.color()) },
            onDismiss = { transfer = false },
            onImport = actions.onImport,
            onExport = actions.onExport,
        )
    }
}

@Composable
private fun NavArrow(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = TextSecondary, modifier = Modifier.size(22.dp)) }
}

// ============================================================================
// Agenda — the original day-grouped list, now spanning ±50 years.
// ============================================================================

private val AGENDA_START: LocalDate = LocalDate.now().minusYears(Dates.YEAR_SPAN.toLong()).withDayOfMonth(1)
private val AGENDA_TOTAL: Int = daysBetween(AGENDA_START, LocalDate.now().plusYears(Dates.YEAR_SPAN.toLong())).toInt()

private fun agendaDate(index: Int): LocalDate = AGENDA_START.plusDays(index.toLong())
private fun agendaIndex(date: LocalDate): Int = daysBetween(AGENDA_START, date).toInt().coerceIn(0, AGENDA_TOTAL - 1)

@Composable
private fun AgendaView(
    source: EventSource,
    nowHHMM: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    actions: CalendarActions,
    onSelectDay: (LocalDate) -> Unit,
) {
    val today = Dates.today()
    val firstVisible by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    // The strip runs the agenda's whole range and keeps up with it (7.6.9, the user's video: past the
    // 31st the dates stopped following the agenda). Day i of the strip is day i of the agenda, the
    // day at the top of the agenda is the one picked, and the strip slides to keep it in view, with
    // the mark under it. Tapping a day still jumps the agenda there.
    val stripState = rememberLazyListState(initialFirstVisibleItemIndex = (firstVisible - 2).coerceAtLeast(0))
    LaunchedEffect(firstVisible) {
        // Two days behind it stay in view, so the strip reads as where you are in the week.
        if (stripState.firstVisibleItemIndex != (firstVisible - 2).coerceAtLeast(0)) stripState.animateScrollToItem((firstVisible - 2).coerceAtLeast(0))
    }

    // Own the column: this used to rely on the caller's Column scope, which broke the moment
    // the view switcher wrapped it in AnimatedContent (a Box) and the two lists overlapped.
    Column(modifier = Modifier.fillMaxSize()) {

    LazyRow(
        state = stripState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 4.dp),
    ) {
        items(AGENDA_TOTAL, key = { it }) { i ->
            val date = agendaDate(i)
            DayChip(
                date = date,
                isToday = date == today,
                selected = i == firstVisible,
                eventCount = source.countOn(date),
                onClick = { onSelectDay(date) },
            )
        }
    }
    // Under the picked day while it is on screen, read from the row's own layout each frame.
    val markAt by remember {
        derivedStateOf {
            val info = stripState.layoutInfo
            info.visibleItemsInfo.firstOrNull { it.index == firstVisible }?.let { (it.offset - info.viewportStartOffset) + it.size / 2f }
        }
    }
    StretchMark(markAt, Modifier.padding(top = 5.dp, bottom = 4.dp), choice = firstVisible)

    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
    ) {
        items(AGENDA_TOTAL, key = { it }) { index ->
            val date = agendaDate(index)
            if (date.dayOfMonth == 1) MonthDivider(YearMonth.from(date))
            DayGroup(
                date = date,
                events = source.on(date),
                nowHHMM = nowHHMM,
                isToday = date == today,
                actions = actions,
            )
        }
    }
    }
}

@Composable
private fun MonthDivider(ym: YearMonth) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)) {
        Text(Dates.monthYear(ym).uppercase(), color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(BorderColor))
    }
}

@Composable
private fun DayChip(date: LocalDate, isToday: Boolean, selected: Boolean, eventCount: Int, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Accent else Surface2, label = "dayBg")
    val fg = if (selected) OnAccent else TextPrimary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, if (isToday && !selected) Accent.copy(alpha = 0.6f) else if (selected) Color.Transparent else BorderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        // The 1st says which month the strip has run into (7.6.9), in place of its weekday.
        val first = date.dayOfMonth == 1
        Text(
            if (first) date.month.shortName() else Dates.weekdayShort(date).take(3),
            color = if (selected) OnAccent.copy(alpha = 0.7f) else if (first) Accent else TextMuted, fontSize = 10.sp, fontWeight = if (first) FontWeight.SemiBold else FontWeight.Medium,
        )
        Spacer(Modifier.height(2.dp))
        Text("${date.dayOfMonth}", color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(minOf(eventCount, 3)) {
                Box(Modifier.size(4.dp).background(if (selected) OnAccent.copy(alpha = 0.7f) else Accent, CircleShape))
            }
            if (eventCount == 0) Box(Modifier.size(4.dp))
        }
    }
}

@Composable
private fun DayGroup(
    date: LocalDate,
    events: List<Event>,
    nowHHMM: String,
    isToday: Boolean,
    actions: CalendarActions,
    compact: Boolean = false,
) {
    val rows = buildAgendaRows(events, isToday, nowHHMM)

    Row(modifier = Modifier.fillMaxWidth().padding(bottom = if (compact) 10.dp else 18.dp)) {
        if (!compact) {
            // Day marker — tap to add on this day.
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { actions.onAdd(date, null) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(Dates.weekdayShort(date), color = TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(if (isToday) Accent else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${date.dayOfMonth}", color = if (isToday) OnAccent else TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (events.isEmpty()) {
                Text(
                    if (isToday) "Nothing scheduled today" else "No events",
                    color = TextMuted, fontSize = 13.sp,
                    modifier = Modifier
                        .padding(top = if (compact) 4.dp else 20.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.onAdd(date, null) }
                        .padding(vertical = 2.dp),
                )
            }
            rows.forEach { row ->
                when (row) {
                    is AgendaRow.NowRow -> NowDivider(nowHHMM)
                    // Keyed, so a row's swipe state stays with its own event when the day changes.
                    is AgendaRow.EventRow -> androidx.compose.runtime.key(row.event.id, row.event.date, row.event.time) {
                        EventItem(row.event, row.isPast, actions, swipeToDelete = !compact)
                    }
                }
            }
        }
    }
}

@Composable
private fun NowDivider(nowHHMM: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(8.dp).background(Accent, CircleShape))
        Box(Modifier.weight(1f).height(1.5.dp).background(Brush.horizontalGradient(listOf(Accent, Accent.copy(alpha = 0.15f)))))
        Text(
            "Now · ${Dates.time12(nowHHMM)}",
            color = Accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/**
 * Proton-style event card: colour bar, title, time range and location.
 *
 * [swipeToDelete] picks the gesture. The agenda swipes left to delete, but the compact
 * views stack the day's list directly under the month grid, where the swipe background
 * showed through and tinted the card sitting on it — so those long press to delete.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun EventItem(event: Event, isPast: Boolean, actions: CalendarActions, swipeToDelete: Boolean = true) {
    val shape = RoundedCornerShape(14.dp)
    if (!swipeToDelete) {
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        EventMenuBox(event, actions) { openMenu ->
            EventCard(
                event = event,
                isPast = isPast,
                shape = shape,
                modifier = Modifier.combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { actions.onOpen(event) },
                    onLongClick = if (event.isGenerated) null else ({
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        openMenu()
                    }),
                ),
            )
        }
        return
    }

    val current by androidx.compose.runtime.rememberUpdatedState(event)
    val state = rememberSwipeToDismissBoxState(
        positionalThreshold = { it * 0.45f },
        confirmValueChange = { v ->
            v == SwipeToDismissBoxValue.EndToStart && !current.isGenerated && actions.onDelete(current)
        },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = !event.isGenerated,
        modifier = Modifier.clip(shape),
        backgroundContent = {
            // Only while a swipe is under way (7.6.10): a past event's faded card showed it through.
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Box(
                modifier = Modifier.fillMaxSize().background(Danger.copy(alpha = 0.22f), shape).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(QIcons.Trash, contentDescription = "Delete", tint = Danger, modifier = Modifier.size(18.dp))
            }
        },
    ) {
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        EventMenuBox(event, actions) { openMenu ->
            EventCard(
                event = event,
                isPast = isPast,
                shape = shape,
                modifier = Modifier.combinedClickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                    onClick = { actions.onOpen(event) },
                    onLongClick = if (event.isGenerated) null else ({
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        openMenu()
                    }),
                ),
            )
        }
    }
}

/**
 * Long press on an event: Ask Quado, open it, or delete it. Holidays and other generated days
 * have no menu. The box hands its size straight down, so a block in the week grid keeps its height.
 */
@Composable
private fun EventMenuBox(event: Event, actions: CalendarActions, modifier: Modifier = Modifier, content: @Composable (openMenu: () -> Unit) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier, propagateMinConstraints = true) {
        content { if (!event.isGenerated) menu = true }
        if (!event.isGenerated) ItemMenu(menu, { menu = false }, com.quadrant.core.assist.Focus.token(event)) {
            MenuRow(QIcons.Edit, "Open") { menu = false; actions.onOpen(event) }
            MenuRow(QIcons.Trash, "Delete", danger = true) { menu = false; actions.onDelete(event) }
        }
    }
}

/** The card itself. The caller supplies the gesture modifier so swipe and long press share one look. */
@Composable
private fun EventCard(event: Event, isPast: Boolean, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    val tint = eventTint(event.color)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tourArrival(event.id)
            // The card stays solid and only what's on it fades, so nothing behind it shows through.
            .background(Surface1, shape)
            .alpha(if (isPast) 0.45f else 1f)
            .border(1.dp, BorderColor, shape)
            .then(modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(38.dp)
                .background(if (isPast) TextMuted else tint, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    event.title,
                    color = if (isPast) TextSecondary else TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (Repeat.fromKey(event.repeat) != Repeat.NONE) {
                    Spacer(Modifier.width(6.dp))
                    Icon(QIcons.Repeat, contentDescription = "Repeats", tint = TextMuted, modifier = Modifier.size(13.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            val range = if (event.allDay) "All day" else "${Dates.time12(event.time)} to ${Dates.time12(event.endTime)}"
            Text(
                (listOf(range) + com.quadrant.core.data.LinkedCalendars.subtitle(event)).joinToString("  ·  "),
                color = TextSecondary,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    if (event.linkedTaskId.isNotBlank()) {
        Spacer(Modifier.width(8.dp))
        Pill("Task", color = tint, background = tint.copy(alpha = 0.14f))
    }
    }
}

// ============================================================================
// Month grids — Stacked (event bars in cells) and Compact (dots + day list).
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonthPagerView(
    pager: androidx.compose.foundation.pager.PagerState,
    monthAt: (Int) -> YearMonth,
    source: EventSource,
    selected: LocalDate,
    stacked: Boolean,
    nowHHMM: String,
    actions: CalendarActions,
    onSelect: (LocalDate) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        WeekdayHeader()
        HorizontalPager(
            state = pager,
            modifier = if (stacked) Modifier.weight(1f) else Modifier,
            beyondViewportPageCount = 1,
            flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                state = pager,
                snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.92f, stiffness = 260f),
            ),
        ) { page ->
            val ym = monthAt(page)
            val grid = remember(ym) { Dates.monthGrid(ym) }
            // One range query for the whole grid instead of 42 per-day lookups.
            val counts = remember(ym, source) { source.between(grid.first(), grid.last()).groupBy { Dates.parseIso(it.date) ?: grid.first() } }
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                for (r in 0 until 6) {
                    Row(modifier = if (stacked) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val date = grid[r * 7 + c]
                            val inMonth = YearMonth.from(date) == ym
                            if (stacked) {
                                StackedCell(
                                    date = date, inMonth = inMonth, events = counts[date].orEmpty(),
                                    selected = date == selected,
                                    onClick = { onSelect(date); actions.onOpenDay(date) },
                                    onLongClick = { actions.onAdd(date, null) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            } else {
                                CompactCell(
                                    date = date, inMonth = inMonth, events = counts[date].orEmpty(),
                                    selected = date == selected,
                                    onClick = { onSelect(date) },
                                    onLongClick = { actions.onAdd(date, null) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!stacked) {
            // iOS "compact": the selected day's list lives under the grid.
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(1.dp).background(BorderColor))
            val dayEvents = source.on(selected)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp)) {
                Text(
                    "${Dates.weekdayFull(selected)}, ${Dates.monthDay(selected)}",
                    color = if (selected == Dates.today()) Accent else TextPrimary,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                Text("+ Add", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.onAdd(selected, null) }.padding(6.dp))
            }
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
                DayGroup(selected, dayEvents, nowHHMM, selected == Dates.today(), actions, compact = true)
            }
        }
    }

}

/** One day's agenda as a sheet — rendered at the app root so it sits above the nav bar. */
@Composable
fun DaySheet(date: LocalDate?, source: EventSource, nowHHMM: String, actions: CalendarActions, onDismiss: () -> Unit) {
    // Keep the last date so the closing animation still has content.
    var shown by remember { mutableStateOf(date) }
    if (date != null) shown = date
    val d = shown
    BottomSheet(visible = date != null, onDismiss = onDismiss) {
        if (d != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(Dates.weekdayFull(d).uppercase(), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(Dates.monthDay(d) + if (d.year != Dates.today().year) ", ${d.year}" else "", style = MaterialTheme.typography.titleLarge)
                }
                IconChip(QIcons.Add, "Add event", filled = true, onClick = { onDismiss(); actions.onAdd(d, null) })
            }
            Spacer(Modifier.height(14.dp))
            DayGroup(
                d, source.on(d), nowHHMM, d == Dates.today(),
                CalendarActions(
                    actions.onImport, actions.onExport, actions.onNewCalendar,
                    onAdd = { dd, t -> onDismiss(); actions.onAdd(dd, t) },
                    onOpen = { onDismiss(); actions.onOpen(it) },
                    onDelete = actions.onDelete,
                    onViewChange = actions.onViewChange,
                    onOpenDay = actions.onOpenDay,
                ),
                compact = true,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WeekdayHeader() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Dates.weekDays().forEach { dow ->
            Text(
                Dates.weekdayShort(LocalDate.now().with(dow)).take(3).uppercase(),
                color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StackedCell(
    date: LocalDate, inMonth: Boolean, events: List<Event>, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val isToday = date == Dates.today()
    Column(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Surface3 else if (inMonth) Surface1 else Color.Transparent)
            .border(1.dp, if (isToday) Accent.copy(alpha = 0.7f) else if (inMonth) BorderColor else Color.Transparent, RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .alpha(if (inMonth) 1f else 0.4f),
    ) {
        Box(
            modifier = Modifier.size(18.dp).background(if (isToday) Accent else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("${date.dayOfMonth}", color = if (isToday) OnAccent else TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(2.dp))
        val visible = events.take(3)
        visible.forEach { ev ->
            val tint = eventTint(ev.color)
            Text(
                ev.title,
                color = contrastOn(tint),
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 1.5.dp)
                    .tourArrival(ev.id, cornerDp = 3f)
                    .background(if (ev.isGenerated) tint.copy(alpha = 0.55f) else tint, RoundedCornerShape(3.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }
        if (events.size > 3) {
            Text("+${events.size - 3}", color = TextMuted, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 2.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactCell(
    date: LocalDate, inMonth: Boolean, events: List<Event>, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val isToday = date == Dates.today()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .height(46.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (inMonth) 1f else 0.35f),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(if (isToday) Accent else if (selected) Surface4 else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("${date.dayOfMonth}", color = if (isToday) OnAccent else TextPrimary, fontSize = 14.sp, fontWeight = if (isToday || selected) FontWeight.SemiBold else FontWeight.Normal)
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            events.take(3).forEach { ev ->
                Box(Modifier.size(4.dp).background(eventTint(ev.color), CircleShape))
            }
            if (events.isEmpty()) Box(Modifier.size(4.dp))
        }
    }
}

// ============================================================================
// Detailed — Proton-style week time grid.
// ============================================================================

private val HOUR_HEIGHT = 56.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekView(
    pager: androidx.compose.foundation.pager.PagerState,
    weekAt: (Int) -> LocalDate,
    source: EventSource,
    selected: LocalDate,
    nowHHMM: String,
    actions: CalendarActions,
    onSelect: (LocalDate) -> Unit,
    blockDrag: BlockDrag? = null,
    modifier: Modifier = Modifier,
) {
    val today = Dates.today()
    // Open scrolled to a little before the current hour.
    val scroll = rememberScrollState(initial = with(LocalDensity.current) { (HOUR_HEIGHT * (Dates.minutesOfDay(nowHHMM) / 60f - 1.5f).coerceAtLeast(0f)).roundToPx() })

    HorizontalPager(
        state = pager,
        modifier = modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        userScrollEnabled = blockDrag?.task == null,
        flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
            state = pager,
            snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.92f, stiffness = 260f),
        ),
    ) { page ->
        val start = weekAt(page)
        val days = remember(start) { (0 until 7).map { start.plusDays(it.toLong()) } }
        val byDay = remember(start, source) {
            val all = source.between(days.first(), days.last()).groupBy { Dates.parseIso(it.date) ?: start }
            days.associateWith { all[it].orEmpty() }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Day headers
            Row(modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                Spacer(Modifier.width(44.dp))
                days.forEach { d ->
                    val isToday = d == today
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(d) }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(Dates.weekdayShort(d).take(3).uppercase(), color = if (isToday) Accent else TextMuted, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier.size(26.dp).background(if (isToday) Accent else if (d == selected) Surface4 else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${d.dayOfMonth}", color = if (isToday) OnAccent else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            // All day strip
            val allDay = days.map { d -> byDay[d].orEmpty().filter { it.allDay } }
            if (allDay.any { it.isNotEmpty() }) {
                Row(modifier = Modifier.fillMaxWidth().padding(end = 8.dp, top = 2.dp, bottom = 4.dp)) {
                    Text("all day", color = TextMuted, fontSize = 8.5.sp, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                    days.forEachIndexed { i, _ ->
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 1.dp)) {
                            allDay[i].take(2).forEach { ev ->
                                val tint = eventTint(ev.color)
                                EventMenuBox(ev, actions) { openMenu ->
                                    Text(
                                        ev.title, color = contrastOn(tint), fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 1.dp)
                                            .background(tint.copy(alpha = if (ev.isGenerated) 0.55f else 1f), RoundedCornerShape(3.dp))
                                            .combinedClickable(onClick = { actions.onOpen(ev) }, onLongClick = openMenu)
                                            .padding(horizontal = 3.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))

            // Time grid
            Row(modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 8.dp)) {
                Column(modifier = Modifier.width(44.dp).height(HOUR_HEIGHT * 24)) {
                    for (h in 0 until 24) {
                        Box(modifier = Modifier.height(HOUR_HEIGHT).fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                            Text(if (h == 0) "" else Dates.timeShort("${h.pad2()}:00"), color = TextMuted, fontSize = 9.sp, modifier = Modifier.padding(end = 6.dp).offset(y = (-6).dp))
                        }
                    }
                }
                if (blockDrag != null && page == pager.currentPage) androidx.compose.runtime.SideEffect { blockDrag.shownDays = days.toSet() }
                days.forEach { d ->
                    DayColumn(
                        date = d,
                        events = byDay[d].orEmpty().filter { !it.allDay },
                        isToday = d == today,
                        nowHHMM = nowHHMM,
                        actions = actions,
                        modifier = Modifier.weight(1f).then(
                            if (blockDrag != null && page == pager.currentPage) Modifier.onGloballyPositioned {
                                // positionInRoot and size, not boundsInRoot: the bounds are clipped to the
                                // visible part of the scrolling grid, which squashed 24 hours into it.
                                blockDrag.columns[d] = androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
                            } else Modifier,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Tasks without a time, in a strip under the week. Press and hold one, then drag it onto an
 * hour: it gets that day and time, and a linked event that keeps step with it.
 */
@Composable
private fun TaskTray(tasks: List<com.quadrant.core.data.Task>, drag: BlockDrag, onDrop: (com.quadrant.core.data.Task) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Surface1).padding(top = 8.dp, bottom = 10.dp)) {
        Text(
            if (tasks.isEmpty()) "Every open task already has a time." else "Hold a task and drag it onto an hour",
            color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tasks.size, key = { tasks[it].id }) { i -> Glide {
                val t = tasks[i]
                var origin by remember { mutableStateOf(Offset.Zero) }
                Text(
                    t.text, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 200.dp)
                        .onGloballyPositioned { origin = it.positionInRoot() }
                        .pointerInput(t.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { o -> drag.task = t; drag.at = origin + o },
                                onDrag = { change, delta -> change.consume(); drag.at += delta },
                                onDragEnd = { onDrop(t); drag.task = null },
                                onDragCancel = { drag.task = null },
                            )
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(taskTint(t.color, t.quadrant).copy(alpha = 0.16f))
                        .border(1.dp, taskTint(t.color, t.quadrant).copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            } }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun DayColumn(date: LocalDate, events: List<Event>, isToday: Boolean, nowHHMM: String, actions: CalendarActions, modifier: Modifier) {
    val hourPx = with(LocalDensity.current) { HOUR_HEIGHT.roundToPx() }
    Box(
        modifier = modifier
            .height(HOUR_HEIGHT * 24)
            .background(if (isToday) Accent.copy(alpha = 0.04f) else Color.Transparent)
            .border(0.5.dp, BorderColor),
    ) {
        // Hour lines drawn in one pass; a tap resolves to the hour under the finger.
        val lineColor = BorderColor.copy(alpha = 0.6f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val step = size.height / 24f
                    for (h in 1 until 24) {
                        val y = step * h
                        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                }
                .pointerInput(date) {
                    detectTapGestures { pos ->
                        val h = (pos.y / (size.height / 24f)).toInt().coerceIn(0, 23)
                        actions.onAdd(date, "${h.pad2()}:00")
                    }
                },
        )
        // Event blocks positioned by start time and duration.
        Layout(
            content = {
                events.forEach { ev ->
                    val tint = eventTint(ev.color)
                    EventMenuBox(ev, actions) { openMenu ->
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 1.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(tint.copy(alpha = 0.22f))
                            .border(1.dp, tint.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                            .combinedClickable(onClick = { actions.onOpen(ev) }, onLongClick = openMenu)
                            .padding(horizontal = 3.dp, vertical = 2.dp),
                    ) {
                        Text(ev.title, color = TextPrimary, fontSize = 9.sp, lineHeight = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (ev.durationMin >= 45) {
                            Text(Dates.timeShort(ev.time), color = TextSecondary, fontSize = 8.sp, lineHeight = 9.sp, maxLines = 1)
                        }
                    }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val placed = measurables.mapIndexed { i, m ->
                val ev = events[i]
                val top = (Dates.minutesOfDay(ev.time) / 60f * hourPx).toInt()
                val height = (ev.durationMin.coerceAtLeast(20) / 60f * hourPx).toInt().coerceAtMost(constraints.maxHeight - top)
                m.measure(androidx.compose.ui.unit.Constraints.fixed(constraints.maxWidth, height.coerceAtLeast(1))) to top
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placed.forEach { (p, top) -> p.place(0, top) }
            }
        }
        // Live "now" line.
        if (isToday) {
            val y = HOUR_HEIGHT * (Dates.minutesOfDay(nowHHMM) / 60f)
            Row(modifier = Modifier.fillMaxWidth().offset(y = y - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(Danger, CircleShape))
                Box(Modifier.weight(1f).height(1.5.dp).background(Danger))
            }
        }
    }
}
