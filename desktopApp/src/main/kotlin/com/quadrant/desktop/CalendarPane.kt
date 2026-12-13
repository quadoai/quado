package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.data.Quadrant
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerHoverIcon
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.core.data.EventSource
import com.quadrant.core.data.Settings
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import com.quadrant.core.time.*

/**
 * The calendar. The phone's four views are all here — a desktop simply shows the month and
 * the chosen day side by side instead of one after the other.
 */
@Composable
fun CalendarPane(state: AppState, settings: Settings) {
    val events by state.content.events.collectAsState(emptyList())
    val calendars by state.content.calendars.collectAsState(emptyList())
    var selected by remember { mutableStateOf(LocalDate.now()) }
    var month by remember { mutableStateOf(YearMonth.now()) }

    // Something else (Quado, a task) can ask the calendar to open on a day.
    LaunchedEffect(state.calendarDate) {
        state.calendarDate?.let { iso ->
            Dates.parseIso(iso)?.let { selected = it; month = YearMonth.from(it) }
            state.calendarDate = null
        }
    }

    val view = CalendarView.fromKey(settings.calendarView)
    val linked by LinkedDesk.events.collectAsState()
    val source = remember(events, calendars, settings.holidayRegions, linked) { EventSource(events, settings.holidayRegions, calendars, linked) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        PaneHeader("Calendar", Dates.monthYear(month)) {
            SegmentedBar(CalendarView.entries.map { Seg(it.label) }, CalendarView.entries.indexOf(view), { i -> state.run { state.content.editSettings { it.copy(calendarView = CalendarView.entries[i].key) } } }, Modifier.width(360.dp))
            Chip("Today") { selected = LocalDate.now(); month = YearMonth.now() }
            Btn("New event") {
                state.edit(EventEdit(Event(title = "", date = selected.toString(), time = "09:00"), selected.toString(), isNew = true))
            }
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (view) {
                    CalendarView.AGENDA -> AgendaView(state, source, selected) { selected = it; month = YearMonth.from(it) }
                    CalendarView.DETAILED -> WeekView(state, source, selected) { selected = it; month = YearMonth.from(it) }
                    else -> MonthView(state, source, month, selected, stacked = view == CalendarView.STACKED,
                        // The day beside follows the month (7.6.9): the same date there, today in today's month.
                        onMonth = { m ->
                            month = m
                            if (YearMonth.from(selected) != m) selected = if (m == YearMonth.now()) LocalDate.now() else m.atDay(selected.dayOfMonth.coerceAtMost(m.lengthOfMonth()))
                        }, onPick = { selected = it; month = YearMonth.from(it) })
                }
            }
            Column(Modifier.width(320.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DayPanel(state, source, selected, Modifier.weight(1f))
                CalendarsPanel(state, calendars, settings)
            }
        }
    }
}

// ---- month ----

@Composable
private fun MonthView(
    state: AppState,
    source: EventSource,
    month: YearMonth,
    selected: LocalDate,
    stacked: Boolean,
    onMonth: (YearMonth) -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    Card(Modifier.fillMaxSize(), padding = 12) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Chip("‹") { onMonth(month.minusMonths(1)) }
                Spacer(Modifier.width(6.dp))
                Chip("›") { onMonth(month.plusMonths(1)) }
                Spacer(Modifier.weight(1f))
                Text(Dates.monthYear(month), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Dates.weekDays().forEach { d ->
                    Text(Dates.weekdayLetter(d), color = TextMuted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            val slide = motionDuration(260)
            androidx.compose.animation.AnimatedContent(
                targetState = month,
                transitionSpec = {
                    val forward = targetState > initialState
                    if (slide <= 0) {
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) togetherWith
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap())
                    } else {
                        (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(slide)) { w -> if (forward) w / 6 else -w / 6 } +
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(slide))) togetherWith
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(slide / 2))
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) { shownMonth ->
            val days = Dates.monthGrid(shownMonth)
            Column(Modifier.fillMaxSize()) {
                days.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        week.forEach { date ->
                            val dayEvents = source.on(date)
                            val isSelected = date == selected
                            val inMonth = YearMonth.from(date) == shownMonth
                            val (cellSource, cellHovered) = rememberHover()
                            val cellFill by androidx.compose.animation.animateColorAsState(
                                when {
                                    isSelected -> Surface3
                                    cellHovered.value -> Surface2
                                    else -> Color.Transparent
                                },
                                motionTween(170),
                            )
                            Column(
                                Modifier.weight(1f).fillMaxHeight().padding(1.5.dp)
                                    .liftOnHover(lift = 1.03f, press = 0.99f, source = cellSource)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(cellFill)
                                    .border(1.dp, if (date == today) Accent else Color.Transparent, RoundedCornerShape(9.dp))
                                    .clickable(interactionSource = cellSource, indication = null) { onPick(date) }
                                    .padding(4.dp),
                            ) {
                                Text(
                                    "${date.dayOfMonth}",
                                    color = when {
                                        !inMonth -> TextMuted.copy(alpha = 0.5f)
                                        date == today -> Accent
                                        else -> TextSecondary
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = if (date == today) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (stacked) {
                                    dayEvents.take(3).forEach { ev ->
                                        Text(
                                            ev.title, color = eventTint(ev.color), fontSize = 9.5.sp, maxLines = 1,
                                            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                                        )
                                    }
                                    if (dayEvents.size > 3) Text("+${dayEvents.size - 3}", color = TextMuted, fontSize = 9.sp)
                                } else if (dayEvents.isNotEmpty()) {
                                    Spacer(Modifier.height(2.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        dayEvents.take(4).forEach { ev ->
                                            Box(Modifier.size(4.dp).clip(CircleShape).background(eventTint(ev.color)))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

// ---- week ----

@Composable
private fun WeekView(state: AppState, source: EventSource, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val start = remember(selected) { Dates.startOfWeek(selected) }
    val days = (0 until 7).map { start.plusDays(it.toLong()) }
    val today = LocalDate.now()
    Card(Modifier.fillMaxSize(), padding = 12) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Chip("‹") { onPick(selected.minusWeeks(1)) }
                Spacer(Modifier.width(6.dp))
                Chip("›") { onPick(selected.plusWeeks(1)) }
                Spacer(Modifier.weight(1f))
                Text("${Dates.monthDay(start)} to ${Dates.monthDay(start.plusDays(6))}", color = TextPrimary, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(34.dp))
                days.forEach { d ->
                    Column(Modifier.weight(1f).clickable { onPick(d) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Dates.weekdayShort(d), color = TextMuted, fontSize = 10.sp)
                        Text(
                            "${d.dayOfMonth}",
                            color = if (d == today) Accent else if (d == selected) TextPrimary else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (d == today || d == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TaskTray(state)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth()) {
                    (6..22).forEach { hour ->
                        Row(Modifier.fillMaxWidth().height(42.dp)) {
                            Text(
                                "%02d:00".format(hour), color = TextMuted, fontSize = 9.5.sp,
                                modifier = Modifier.width(34.dp).padding(top = 2.dp),
                            )
                            days.forEach { d ->
                                val hourEvents = source.on(d).filter {
                                    !it.allDay && Dates.minutesOfDay(it.time) / 60 == hour
                                }
                                val zone = "$d|$hour"
                                val over = state.blocking != null && state.blockHover == zone
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().padding(1.dp)
                                        .onGloballyPositioned { state.blockZones[zone] = it.boundsInWindow() }
                                        .background(if (over) Accent.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(5.dp))
                                        .border(if (over) 1.5.dp else 0.5.dp, if (over) Accent else BorderColor, RoundedCornerShape(5.dp)),
                                ) {
                                    hourEvents.forEach { ev ->
                                        val tint = eventTint(ev.color)
                                        EventMenuArea(state, ev, ev.date) {
                                        Text(
                                            "${Dates.timeShort(ev.time)} ${ev.title}",
                                            color = contrastOn(tint), fontSize = 9.sp, maxLines = 2,
                                            modifier = Modifier.fillMaxWidth().padding(1.dp).tourArrival(ev.id, cornerDp = 4f).clip(RoundedCornerShape(4.dp))
                                                .background(tint).clickable { state.open(EventEdit(ev, ev.date)) }.padding(horizontal = 3.dp, vertical = 1.dp),
                                        )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- agenda ----

@Composable
private fun AgendaView(state: AppState, source: EventSource, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val days = remember(selected) { (0 until 45).map { selected.plusDays(it.toLong()) } }
    // A fresh list for each picked day, so it opens at that day rather than where the old one was scrolled (7.6.9).
    val list = remember(selected) { androidx.compose.foundation.lazy.LazyListState() }
    Card(Modifier.fillMaxSize(), padding = 12) {
        LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(days, key = { it.toString() }) { day ->
                val dayEvents = source.on(day)
                if (dayEvents.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Dates.prettyIsoLong(day.toString()),
                            color = if (day == LocalDate.now()) Accent else TextSecondary,
                            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onPick(day) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f).height(1.dp).background(BorderColor))
                    }
                    dayEvents.forEachIndexed { i, ev -> Stagger(i) { EventRow(state, ev, day) } }
                }
            }
        }
    }
}

// ---- the day, and the calendars ----

@Composable
private fun DayPanel(state: AppState, source: EventSource, date: LocalDate, modifier: Modifier) {
    val dayEvents = source.on(date)
    val tasks by state.content.tasks.collectAsState(emptyList())
    val dayTasks = tasks.filter { it.dueDate == date.toString() }
    Card(modifier, padding = 12) {
        Column(Modifier.fillMaxSize()) {
            Text(Dates.prettyIsoLong(date.toString()), color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text("${dayEvents.size} event${if (dayEvents.size == 1) "" else "s"} · ${dayTasks.size} due", color = TextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(dayEvents, key = { _, e -> e.id + e.date }) { i, e -> Glide { Stagger(i) { EventRow(state, e, date) } } }
                if (dayTasks.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(10.dp))
                        SectionTitle("Due")
                        Spacer(Modifier.height(4.dp))
                    }
                    itemsIndexed(dayTasks, key = { _, t -> t.id }) { i, t -> Glide { Stagger(i) { TaskRow(state, t, showQuadrant = true) } } }
                }
                if (dayEvents.isEmpty() && dayTasks.isEmpty()) item { Empty("Nothing on this day") }
            }
            Spacer(Modifier.height(8.dp))
            var draft by remember(date) { mutableStateOf("") }
            Field(
                draft, { draft = it }, placeholder = "Quick event, like “Gym 7am”", modifier = Modifier.fillMaxWidth(),
                onEnter = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) {
                        draft = ""
                        // The same reader Quado uses, so "Gym 7am" means here what it means there.
                        state.run {
                            val made = com.quadrant.core.assist.Quado.quick(text, date, "event", state.content.calendarsNow())
                            if (made != null) state.say(state.content.perform(made.suggestion)) else state.say("I couldn't read that one.")
                        }
                    }
                },
            )
        }
    }
}

/** Right click on an event: Ask Quado, open it, or delete it. Holidays have no menu. */
@Composable
private fun EventMenuArea(state: AppState, event: Event, onDate: String, content: @Composable () -> Unit) {
    if (com.quadrant.core.data.LinkedCalendars.isLinked(event)) {
        androidx.compose.foundation.ContextMenuArea(items = { linkedItems(state, event).map { (t, f) -> androidx.compose.foundation.ContextMenuItem(t, f) } }, content = content)
        return
    }
    if (event.isGenerated) { content(); return }
    androidx.compose.foundation.ContextMenuArea(
        items = {
            listOf(
                androidx.compose.foundation.ContextMenuItem(ASK_QUADO) { state.askQuado(com.quadrant.core.assist.Focus.token(event)) },
                androidx.compose.foundation.ContextMenuItem("Open") { state.open(EventEdit(event, onDate)) },
                androidx.compose.foundation.ContextMenuItem("Delete") { state.deleteEvent(EventEdit(event, onDate)) },
            )
        },
        content = content,
    )
}

@Composable
private fun EventRow(state: AppState, event: Event, onDate: LocalDate) = EventMenuArea(state, event, onDate.toString()) { EventRowBody(state, event, onDate) }

@Composable
private fun EventRowBody(state: AppState, event: Event, onDate: LocalDate) {
    val tint = eventTint(event.color)
    val (source, hovered) = rememberHover()
    val fill = hoverTint(hovered.value, Color.Transparent, Surface2)
    val barWidth by androidx.compose.animation.core.animateFloatAsState(if (hovered.value && Motion.decorative) 5f else 3f, motionTween(170))
    Row(
        Modifier.fillMaxWidth().tourArrival(event.id, cornerDp = 9f).clip(RoundedCornerShape(9.dp))
            .background(fill)
            .liftOnHover(lift = 1.008f, press = 0.996f, source = source)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(enabled = !event.isGenerated || com.quadrant.core.data.LinkedCalendars.isLinked(event), interactionSource = source, indication = null) {
                if (com.quadrant.core.data.LinkedCalendars.isLinked(event)) takeNotes(state, event) else state.open(EventEdit(event, onDate.toString()))
            }
            .padding(vertical = 5.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(barWidth.dp).height(26.dp).clip(RoundedCornerShape(2.dp)).background(tint))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(event.title, color = TextPrimary, fontSize = 12.5.sp, maxLines = 1)
            val bits = buildList {
                add(if (event.allDay) "All day" else "${Dates.timeShort(event.time)} to ${Dates.timeShort(event.endTime)}")
                addAll(com.quadrant.core.data.LinkedCalendars.subtitle(event))
                if (event.repeat != "none") add(Dates.repeatSummary(event))
                if (event.linkedTaskId.isNotBlank()) add("in the matrix")
            }
            Text(bits.joinToString(" · "), color = TextMuted, fontSize = 10.sp, maxLines = 1)
        }
        if (com.quadrant.core.data.LinkedCalendars.isLinked(event)) MenuButton("⋯", items = linkedItems(state, event))
        if (!event.isGenerated) {
            MenuButton(
                "⋯",
                items = listOf(
                    "Edit" to { state.edit(EventEdit(event, onDate.toString())) },
                    "Put off to tomorrow" to {
                        state.run { state.content.delayEvent(event, onDate.toString(), onDate.plusDays(1).toString()) }
                        state.say("Moved to tomorrow")
                    },
                    "Put off a week" to {
                        state.run { state.content.delayEvent(event, onDate.toString(), onDate.plusWeeks(1).toString()) }
                        state.say("Moved on a week")
                    },
                    "Delete" to { state.deleteEvent(EventEdit(event, onDate.toString())) },
                ),
            )
        }
    }
}

@Composable
private fun CalendarsPanel(state: AppState, calendars: List<UserCalendar>, settings: Settings) {
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Card(Modifier.fillMaxWidth(), padding = 12) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Calendars")
                Spacer(Modifier.weight(1f))
                Chip(if (adding) "Cancel" else "New") { adding = !adding }
            }
            Spacer(Modifier.height(8.dp))
            if (adding) {
                Field(
                    name, { name = it }, placeholder = "Name it, like Work or Gym", modifier = Modifier.fillMaxWidth(),
                    onEnter = {
                        if (name.isNotBlank()) {
                            state.run { state.content.addCalendar(UserCalendar(name = name.trim(), color = TaskColor.entries.drop(1).random().key)) }
                            name = ""; adding = false
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Accent))
                Spacer(Modifier.width(8.dp))
                Text("Default", color = TextSecondary, fontSize = 12.sp)
            }
            calendars.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { state.run { state.content.toggleCalendarVisible(c.id) } }
                        .padding(vertical = 3.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = TaskColor.fromKey(c.color).let { if (it == TaskColor.NONE) Accent else it.color() }
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (c.visible) tint else Color.Transparent).border(1.dp, tint, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(c.name, color = if (c.visible) TextSecondary else TextMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    MenuButton(
                        "⋯",
                        items = listOf(
                            (if (c.visible) "Hide" else "Show") to { state.run { state.content.toggleCalendarVisible(c.id) }; Unit },
                            "Delete" to {
                                state.ask(ConfirmSpec("Delete “${c.name}”?", "Its events stay, on the default calendar.") {
                                    state.run { state.content.deleteCalendar(c.id) }
                                })
                            },
                        ),
                    )
                }
            }
            if (settings.holidayRegions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Holidays: ${settings.holidayRegions.size} region${if (settings.holidayRegions.size == 1) "" else "s"}", color = TextMuted, fontSize = 10.5.sp)
            }
        }
    }
}

/**
 * Time blocking: open tasks with no time, in a strip above the week. Drag one onto an hour and
 * it gets that day and time, with a linked event that keeps step with it.
 */
@Composable
private fun TaskTray(state: AppState) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val open = tasks.filter { !it.done && it.dueTime.isBlank() }
    if (open.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Drag onto an hour:", color = TextMuted, fontSize = 10.5.sp, modifier = Modifier.padding(end = 8.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            open.take(30).forEach { t ->
                var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                Text(
                    t.text, color = TextPrimary, fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier
                        .onGloballyPositioned { origin = it.positionInWindow() }
                        .pointerInput(t.id) {
                            detectDragGestures(
                                onDragStart = { o -> state.blocking = t; state.blockAt = origin + o },
                                onDrag = { change, delta -> change.consume(); state.blockAt += delta },
                                onDragEnd = { state.dropBlock() },
                                onDragCancel = { state.blocking = null },
                            )
                        }
                        .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                        .clip(RoundedCornerShape(8.dp))
                        .background(taskTint(t.color, t.quadrant).copy(alpha = 0.18f))
                        .border(1.dp, taskTint(t.color, t.quadrant).copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** A connected calendar's event: notes for it, and its call when it has one (7.19.0). */
private fun linkedItems(state: AppState, event: Event): List<Pair<String, () -> Unit>> = listOfNotNull(
    "Take notes" to { takeNotes(state, event) },
    com.quadrant.core.data.LinkedCalendars.meetingLink(event)?.let { link -> "Join the call" to { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(link)) }; Unit } },
)
