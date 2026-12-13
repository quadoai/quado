package com.quadrant.app.widget

import com.quadrant.ui.*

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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.app.data.Repository
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

/**
 * Today as a timeline (7.2.0, the extra large widget): what's on and what's given a time, in
 * order, with a line for now; all day things and what's due with no time sit on top. Tapping a
 * row opens it; the + is Quick capture.
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact

    /** One row: when, what, its colour, and what tapping it opens. */
    data class Row(val time: String, val title: String, val sub: String, val kind: String, val id: String, val color: String, val quadrant: String, val past: Boolean, val now: Boolean = false)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        val locked = !widgetsUnlocked(settings)
        val font = com.quadrant.core.data.AppFont.fromKey(settings.font)
        val rows = rowsFor(LocalDate.now(), LocalTime.now(), repo.tasksNow(), repo.eventsNow())
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("Today") else TodayContent(rows)
                }
            }
        }
    }

    companion object {
        fun rowsFor(today: LocalDate, now: LocalTime, tasks: List<com.quadrant.core.data.Task>, events: List<com.quadrant.core.data.Event>): List<Row> {
            val iso = today.toString()
            val nowHm = "%02d:%02d".format(java.util.Locale.ROOT, now.hour, now.minute)
            val evs = Dates.eventsOn(events.filter { !it.inTrash }, today)
            val open = tasks.filter { !it.done && !it.inTrash && it.dueDate == iso && it.linkedEventId.isBlank() }
            val top = evs.filter { it.allDay }.map { Row("All day", it.title, it.location, "event", it.id, it.color, "", past = false) } +
                open.filter { it.dueTime.isBlank() }.map { Row("Today", it.text, com.quadrant.core.data.boxName(it.quadrant), "task", it.id, it.color, it.quadrant, past = false) }
            val timed = (evs.filter { !it.allDay }.map { e ->
                val end = runCatching { LocalTime.parse(e.time).plusMinutes(e.durationMin.toLong()) }.getOrNull()
                Triple(e.time, Row(Dates.timeShort(e.time), e.title, listOfNotNull(end?.let { "until " + Dates.timeShort(it.toString().take(5)) }, e.location.takeIf { it.isNotBlank() }).joinToString(" · "), "event", e.id, e.color, "", past = (end?.toString()?.take(5) ?: e.time) < nowHm), 0)
            } + open.filter { it.dueTime.isNotBlank() }.map { t ->
                Triple(t.dueTime, Row(Dates.timeShort(t.dueTime), t.text, com.quadrant.core.data.boxName(t.quadrant), "task", t.id, t.color, t.quadrant, past = t.dueTime < nowHm), 1)
            }).sortedWith(compareBy({ it.first }, { it.third })).map { it.second }
            // The line for now sits before the first thing still to come.
            val cut = timed.indexOfFirst { !it.past }.let { if (it < 0) timed.size else it }
            val nowRow = Row(Dates.timeShort(nowHm), "Now", "", "now", "", "", "", past = false, now = true)
            return top + timed.take(cut) + (if (timed.isNotEmpty()) listOf(nowRow) else emptyList()) + timed.drop(cut)
        }
    }
}

@Composable
private fun TodayContent(rows: List<TodayWidget.Row>) {
    val context = LocalContext.current
    val width = androidx.glance.LocalSize.current.width
    QuadoFrame(padding = 12.dp) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MiniMark(cell = 6.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight().clickable(openApp(context, 1))) { TextWidth(width - 96.dp) {
                    Label("Today", size = 8.5f)
                    Text(
                        Dates.prettyIsoLong(LocalDate.now().toString()),
                        style = TextStyle(color = WidgetColors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                } }
                Text(
                    " + ",
                    style = TextStyle(color = WidgetColors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.background(WidgetColors.accent).cornerRadiusCompat(999).padding(horizontal = 6.dp, vertical = 2.dp)
                        .clickable(actionStartActivity(Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))),
                )
            }
            Spacer(GlanceModifier.size(10.dp))
            if (rows.isEmpty()) {
                Text("Nothing on today, and nothing due. A clear day.", style = TextStyle(color = WidgetColors.textMuted, fontSize = 11.sp))
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(rows, itemId = { (it.kind + it.id + it.time).hashCode().toLong() }) { r -> TextWidth(width - 104.dp) {
                        if (r.now) {
                            Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.time, style = TextStyle(color = WidgetColors.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.width(46.dp))
                                Box(modifier = GlanceModifier.size(7.dp).background(WidgetColors.accent).cornerRadiusCompat(999)) {}
                                Box(modifier = GlanceModifier.defaultWeight().height(2.dp).background(WidgetColors.accent)) {}
                            }
                        } else {
                            val tint = if (r.kind == "task") WidgetColors.taskTint(r.color, r.quadrant) else WidgetColors.eventTint(r.color)
                            val open = if (r.kind == "task") openTask(context, r.id) else openEvent(context, r.id)
                            Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.time, maxLines = 1, style = TextStyle(color = if (r.past) WidgetColors.textMuted else WidgetColors.textSecondary, fontSize = 9.5.sp), modifier = GlanceModifier.width(46.dp))
                                Row(modifier = GlanceModifier.defaultWeight().background(WidgetColors.surface2).cornerRadiusCompat(8), verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = GlanceModifier.width(3.dp).height(30.dp).background(tint)) {}
                                    Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text(r.title, maxLines = 1, style = TextStyle(color = if (r.past) WidgetColors.textMuted else WidgetColors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                                        if (r.sub.isNotBlank()) Text(r.sub, maxLines = 1, style = TextStyle(color = WidgetColors.textMuted, fontSize = 9.sp))
                                    }
                                }
                            }
                        }
                    } }
                }
            }
        }
    }
}
