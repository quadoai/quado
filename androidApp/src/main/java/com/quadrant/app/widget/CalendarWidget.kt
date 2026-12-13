package com.quadrant.app.widget

import com.quadrant.ui.*

import com.quadrant.core.time.buildAgendaRows
import com.quadrant.core.time.AgendaRow
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.app.data.Repository
import com.quadrant.core.data.Settings
import com.quadrant.core.time.Dates
import com.quadrant.core.data.EventSource
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import com.quadrant.core.time.*

class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()
}

class CalendarWidget : GlanceAppWidget() {

    /** Re-renders per size so the month grid can decide whether event bars fit. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val events = repo.eventsNow()
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        // The app's calendars too: hidden ones stay hidden here, and their colours apply.
        val source = EventSource(events, settings.holidayRegions, repo.calendarsNow(), com.quadrant.app.calendar.PhoneCalendars.events(context, settings.phoneCalendars))
        // Widgets come with a key; without one the widget says so rather than vanishing.
        val locked = !widgetsUnlocked(repo.settingsNow())
        val font = com.quadrant.core.data.AppFont.fromKey(repo.settingsNow().font)
        val last = WidgetFeedback.latest(context, Widgets.CALENDAR)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("The calendar") else CalendarWidgetContent(source, settings, last)
                }
            }
        }
    }
}

@Composable
private fun CalendarWidgetContent(source: EventSource, settings: Settings, last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    val today = Dates.today()
    val view = CalendarView.fromKey(settings.widgetCalendarView)
    val month = YearMonth.from(today).plusMonths(settings.widgetMonthOffset.toLong())
    val selected = Dates.parseIso(settings.widgetSelectedDate) ?: today
    val gridView = view == CalendarView.STACKED || view == CalendarView.COMPACT

    QuadoFrame(padding = 12.dp) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Header — title opens the app; the switcher changes the view; + adds an event.
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiniMark(cell = 6.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight().clickable(openApp(context, 1))) { TextWidth(androidx.glance.LocalSize.current.width - 96.dp) {
                Label(if (gridView) Dates.weekdayFull(today) else view.label, size = 8.5f)
                Text(
                    when {
                        gridView -> Dates.monthYear(month)
                        view == CalendarView.DETAILED -> Dates.monthDay(selected)
                        else -> Dates.monthDay(today)
                    },
                    maxLines = 1,
                    style = TextStyle(color = WidgetColors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
            } }
            Text(
                " + ",
                style = TextStyle(color = WidgetColors.onAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .background(WidgetColors.accent)
                    .cornerRadiusCompat(12)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionStartActivity(quickEventIntent(context, if (gridView || view == CalendarView.DETAILED) selected else today))),
            )
        }

        if (last != null) {
            Spacer(GlanceModifier.height(6.dp))
            FeedbackPill(last)
        }
        Spacer(GlanceModifier.height(6.dp))

        // View switcher + month stepping.
        // Glance containers take at most 10 children, so the chips and the nav are grouped.
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CalendarView.entries.forEach { v ->
                    val active = v == view
                    Text(
                        v.short,
                        style = TextStyle(
                            color = if (active) WidgetColors.textPrimary else WidgetColors.textMuted,
                            fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        ),
                        modifier = GlanceModifier
                            .background(if (active) WidgetColors.surface3 else WidgetColors.surface1)
                            .cornerRadiusCompat(999)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .clickable(actionRunCallback<SetCalendarViewAction>(actionParametersOf(ViewKey to v.key))),
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            if (gridView || view == CalendarView.DETAILED) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (settings.widgetMonthOffset != 0 || settings.widgetSelectedDate.isNotBlank()) {
                        NavChip("Today", actionRunCallback<StepMonthAction>(actionParametersOf(StepKey to 0)))
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    NavChip("‹", actionRunCallback<StepMonthAction>(actionParametersOf(StepKey to -1)))
                    Spacer(GlanceModifier.width(4.dp))
                    NavChip("›", actionRunCallback<StepMonthAction>(actionParametersOf(StepKey to 1)))
                }
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        when (view) {
            CalendarView.AGENDA -> AgendaList(source)
            CalendarView.STACKED -> MonthGrid(source, month, selected, stacked = true)
            CalendarView.COMPACT -> MonthGrid(source, month, selected, stacked = false)
            CalendarView.DETAILED -> DayTimeline(source, selected, settings.widgetMonthOffset)
        }
    }
    }
}

@Composable
private fun NavChip(label: String, action: androidx.glance.action.Action) {
    Text(
        label,
        style = TextStyle(color = WidgetColors.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
        modifier = GlanceModifier
            .background(WidgetColors.surface2)
            .cornerRadiusCompat(999)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clickable(action),
    )
}

// ---- Agenda ----

/** Flattened agenda so the whole multi-day list can live in one lazy column. */
private sealed interface WidgetRow {
    data class DayHeader(val date: LocalDate, val isToday: Boolean) : WidgetRow
    data class EventLine(val event: Event, val isPast: Boolean) : WidgetRow
    data object NowLine : WidgetRow
    data class EmptyDay(val date: LocalDate) : WidgetRow
}

@Composable
private fun AgendaList(source: EventSource) {
    val today = Dates.today()
    val nowHHMM = Dates.nowHHMM()
    val days = Dates.upcomingDays(21)

    val rows = buildList {
        days.forEach { date ->
            val isToday = date == today
            val dayEvents = source.on(date)
            add(WidgetRow.DayHeader(date, isToday))
            if (dayEvents.isEmpty() && !isToday) {
                add(WidgetRow.EmptyDay(date))
            } else {
                buildAgendaRows(dayEvents, isToday, nowHHMM).forEach { row ->
                    when (row) {
                        is AgendaRow.NowRow -> add(WidgetRow.NowLine)
                        is AgendaRow.EventRow -> add(WidgetRow.EventLine(row.event, row.isPast))
                    }
                }
            }
        }
    }

    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(rows.size) { index ->
            when (val row = rows[index]) {
                is WidgetRow.DayHeader -> DayHeaderLine(row.date, row.isToday)
                is WidgetRow.EmptyDay -> EmptyDayLine(row.date)
                is WidgetRow.NowLine -> NowLine(nowHHMM)
                is WidgetRow.EventLine -> EventCard(row.event, row.isPast)
            }
        }
    }
}

@Composable
private fun DayHeaderLine(date: LocalDate, isToday: Boolean) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp).clickable(actionStartActivity(quickEventIntent(context, date))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${Dates.weekdayShort(date)}  ${date.dayOfMonth}",
            style = TextStyle(
                color = if (isToday) WidgetColors.accent else WidgetColors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        if (isToday) {
            Spacer(GlanceModifier.width(6.dp))
            Text(
                "TODAY",
                style = TextStyle(color = WidgetColors.onAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.background(WidgetColors.accent).cornerRadiusCompat(999).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun EmptyDayLine(date: LocalDate) {
    val context = LocalContext.current
    Text(
        "No events",
        style = TextStyle(color = WidgetColors.textMuted, fontSize = 10.sp),
        modifier = GlanceModifier.padding(start = 2.dp, bottom = 2.dp).clickable(actionStartActivity(quickEventIntent(context, date))),
    )
}

@Composable
private fun NowLine(nowHHMM: String) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = GlanceModifier.size(6.dp).background(WidgetColors.accent).cornerRadiusCompat(999)) {}
        Box(modifier = GlanceModifier.defaultWeight().height(1.dp).background(WidgetColors.accent)) {}
        Text(
            "  Now · ${Dates.time12(nowHHMM)}",
            style = TextStyle(color = WidgetColors.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold),
        )
    }
}

@Composable
private fun EventCard(event: Event, isPast: Boolean) {
    val context = LocalContext.current
    val tint = if (isPast) WidgetColors.textMuted else WidgetColors.eventTint(event.color)
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 3.dp)
            .background(WidgetColors.surface1)
            .cornerRadiusCompat(12)
            .padding(8.dp)
            .clickable(if (event.isGenerated) openApp(context, 1) else openEvent(context, event.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(3.dp)
                .height(28.dp)
                .background(tint)
                .cornerRadiusCompat(2)
        ) {}
        Spacer(GlanceModifier.width(9.dp))
        Column(modifier = GlanceModifier.defaultWeight()) { TextWidth(LocalSize.current.width - 66.dp) {
            Text(
                event.title,
                maxLines = 1,
                style = TextStyle(
                    color = if (isPast) WidgetColors.textMuted else WidgetColors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                (if (event.allDay) "All day" else "${Dates.time12(event.time)} to ${Dates.time12(event.endTime)}") +
                    if (event.location.isBlank()) "" else "  ·  ${event.location}",
                maxLines = 1,
                style = TextStyle(
                    color = if (isPast) WidgetColors.textMuted else WidgetColors.textSecondary,
                    fontSize = 10.sp,
                ),
            )
        } }
    }
}

// ---- Month grids (Stacked / Compact) ----

@Composable
private fun MonthGrid(source: EventSource, month: YearMonth, selected: LocalDate, stacked: Boolean) {
    val context = LocalContext.current
    val today = Dates.today()
    val grid = Dates.monthGrid(month)
    val byDay = grid.associateWith { source.on(it) }
    // Event bars need roughly 45dp per row; below that Stacked falls back to dots.
    val showBars = stacked && LocalSize.current.height >= 330.dp
    // Drop a trailing all-padding week so the grid doesn't waste a row.
    val rowCount = if (grid.drop(35).all { YearMonth.from(it) != month }) 5 else 6

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Dates.weekDays().forEach { dow ->
                Text(
                    Dates.weekdayLetter(dow),
                    style = TextStyle(color = WidgetColors.textMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
        Spacer(GlanceModifier.height(2.dp))
        Column(modifier = if (stacked) GlanceModifier.fillMaxWidth().defaultWeight() else GlanceModifier.fillMaxWidth()) {
            for (r in 0 until rowCount) {
                Row(modifier = if (stacked) GlanceModifier.fillMaxWidth().defaultWeight() else GlanceModifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val date = grid[r * 7 + c]
                        val inMonth = YearMonth.from(date) == month
                        val events = byDay[date].orEmpty()
                        val isToday = date == today
                        val isSelected = date == selected
                        val cellBg = when {
                            isSelected -> WidgetColors.surface3
                            inMonth -> WidgetColors.surface1
                            else -> WidgetColors.appBg
                        }
                        // Glance has no margins: the outer Box carries the gap, the inner Column the background.
                        Box(modifier = (if (stacked) GlanceModifier.defaultWeight().fillMaxHeight() else GlanceModifier.defaultWeight()).padding(1.dp)) {
                        Column(
                            modifier = (if (stacked) GlanceModifier.fillMaxSize() else GlanceModifier.fillMaxWidth())
                                .background(cellBg)
                                .cornerRadiusCompat(6)
                                .padding(2.dp)
                                .clickable(actionRunCallback<SelectDayAction>(actionParametersOf(DateKey to date.toString()))),
                            horizontalAlignment = if (stacked) Alignment.Start else Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "${date.dayOfMonth}",
                                style = TextStyle(
                                    color = if (isToday) WidgetColors.onAccent else if (inMonth) WidgetColors.textPrimary else WidgetColors.textMuted,
                                    fontSize = if (stacked) 9.sp else 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                ),
                                modifier = GlanceModifier
                                    .background(if (isToday) WidgetColors.accent else ColorProvider(androidx.compose.ui.graphics.Color.Transparent))
                                    .cornerRadiusCompat(999)
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                            if (showBars) {
                                events.take(2).forEach { ev ->
                                    val tint = WidgetColors.eventTintColor(ev.color)
                                    // A bar is a seventh of the widget wide: its words are drawn to fit that.
                                    TextWidth((LocalSize.current.width - 30.dp) / 7 - 8.dp) { Text(
                                        ev.title,
                                        maxLines = 1,
                                        style = TextStyle(color = inkOn(tint), fontSize = 7.sp, fontWeight = FontWeight.Medium),
                                        modifier = GlanceModifier
                                            .fillMaxWidth()
                                            .padding(top = 1.dp)
                                            .background(ColorProvider(if (ev.isGenerated) tint.copy(alpha = 0.55f) else tint))
                                            .cornerRadiusCompat(3)
                                            .padding(horizontal = 2.dp),
                                    ) }
                                }
                                if (events.size > 2) {
                                    Text("+${events.size - 2}", style = TextStyle(color = WidgetColors.textMuted, fontSize = 7.sp, fontWeight = FontWeight.Bold))
                                }
                            } else {
                                Row(modifier = GlanceModifier.padding(top = 1.dp)) {
                                    events.take(3).forEach { ev ->
                                        Box(modifier = GlanceModifier.size(3.dp).background(WidgetColors.eventTint(ev.color)).cornerRadiusCompat(999)) {}
                                        Spacer(GlanceModifier.width(1.dp))
                                    }
                                    if (events.isEmpty()) Box(modifier = GlanceModifier.size(3.dp)) {}
                                }
                            }
                        }
                        }
                    }
                }
            }
        }

        // Selected day underneath: a one-liner for Stacked, a scrolling list for Compact.
        Spacer(GlanceModifier.height(4.dp))
        val dayEvents = byDay[selected] ?: source.on(selected)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${Dates.weekdayShort(selected)} ${Dates.monthDay(selected)}",
                style = TextStyle(color = if (selected == today) WidgetColors.accent else WidgetColors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                "+ add",
                style = TextStyle(color = WidgetColors.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.clickable(actionStartActivity(quickEventIntent(context, selected))),
            )
        }
        if (stacked) {
            Text(
                if (dayEvents.isEmpty()) "Nothing scheduled" else dayEvents.joinToString("  ·  ") { (if (it.allDay) "" else Dates.timeShort(it.time) + " ") + it.title },
                maxLines = 1,
                style = TextStyle(color = WidgetColors.textSecondary, fontSize = 9.5.sp),
                modifier = GlanceModifier.fillMaxWidth().clickable(openApp(context, 1)),
            )
        } else {
            if (dayEvents.isEmpty()) {
                Text("Nothing scheduled", style = TextStyle(color = WidgetColors.textMuted, fontSize = 10.sp), modifier = GlanceModifier.padding(top = 2.dp))
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(dayEvents.size) { i -> EventCard(dayEvents[i], isPast = false) }
                }
            }
        }
    }
}

// ---- Detailed (day timeline) ----

@Composable
private fun DayTimeline(source: EventSource, selected: LocalDate, weekOffset: Int) {
    val context = LocalContext.current
    val today = Dates.today()
    // In Detailed the ‹ › arrows step weeks; the strip shows that week.
    val weekStart = Dates.startOfWeek(today).plusWeeks(weekOffset.toLong())
    val days = (0 until 7).map { weekStart.plusDays(it.toLong()) }
    val nowHHMM = Dates.nowHHMM()
    val events = source.on(selected)
    val timed = events.filter { !it.allDay }
    val allDay = events.filter { it.allDay }

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            days.forEach { d ->
                val isToday = d == today
                val isSelected = d == selected
                Box(modifier = GlanceModifier.defaultWeight().padding(horizontal = 1.dp)) {
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(if (isSelected) WidgetColors.surface3 else WidgetColors.surface1)
                            .cornerRadiusCompat(8)
                            .padding(vertical = 3.dp)
                            .clickable(actionRunCallback<SelectDayAction>(actionParametersOf(DateKey to d.toString()))),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(Dates.weekdayShort(d).take(1), style = TextStyle(color = WidgetColors.textMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                        Text(
                            "${d.dayOfMonth}",
                            style = TextStyle(color = if (isToday) WidgetColors.accent else WidgetColors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        if (allDay.isNotEmpty()) {
            Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                allDay.take(3).forEach { ev ->
                    val tint = WidgetColors.eventTintColor(ev.color)
                    Text(
                        ev.title, maxLines = 1,
                        style = TextStyle(color = inkOn(tint), fontSize = 8.sp, fontWeight = FontWeight.Medium),
                        modifier = GlanceModifier.background(ColorProvider(if (ev.isGenerated) tint.copy(alpha = 0.55f) else tint)).cornerRadiusCompat(4).padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
            }
        }

        // Hour rows from 6:00 to 23:00, each showing the events that start in it.
        val firstHour = if (selected == today) (Dates.minutesOfDay(nowHHMM) / 60 - 1).coerceIn(0, 22) else 6
        val hours = (firstHour..23).toList()
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            items(hours.size) { i ->
                val h = hours[i]
                val inHour = timed.filter { Dates.minutesOfDay(it.time) / 60 == h }
                val isNow = selected == today && Dates.minutesOfDay(nowHHMM) / 60 == h
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp)
                        .background(if (isNow) WidgetColors.surface1 else WidgetColors.appBg)
                        .cornerRadiusCompat(6)
                        .clickable(actionStartActivity(quickEventIntent(context, selected, "%02d:00".format(java.util.Locale.ROOT, h)))),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        Dates.timeShort("%02d:00".format(java.util.Locale.ROOT, h)),
                        style = TextStyle(color = if (isNow) WidgetColors.accent else WidgetColors.textMuted, fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.width(40.dp).padding(top = 4.dp),
                    )
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        if (inHour.isEmpty()) {
                            Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(WidgetColors.surface2).padding(top = 8.dp)) {}
                            Spacer(GlanceModifier.height(14.dp))
                        }
                        inHour.take(4).forEach { ev ->
                            val tint = WidgetColors.eventTintColor(ev.color)
                            Column(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .padding(bottom = 2.dp)
                                    .background(ColorProvider(tint.copy(alpha = 0.22f)))
                                    .cornerRadiusCompat(6)
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .clickable(openEvent(context, ev.id)),
                            ) {
                                Text(ev.title, maxLines = 1, style = TextStyle(color = WidgetColors.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                                Text(
                                    "${Dates.timeShort(ev.time)} to ${Dates.timeShort(ev.endTime)}" + if (ev.location.isBlank()) "" else " · ${ev.location}",
                                    maxLines = 1,
                                    style = TextStyle(color = WidgetColors.textSecondary, fontSize = 8.5.sp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Opens the quick event dialog preset to a date (and optionally a start time). */
fun quickEventIntent(context: Context, date: LocalDate, time: String? = null): Intent =
    Intent(context, QuickAddEventActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .putExtra(QuickAddEventActivity.EXTRA_DATE, date.toString())
        .apply { if (time != null) putExtra(QuickAddEventActivity.EXTRA_TIME, time) }
