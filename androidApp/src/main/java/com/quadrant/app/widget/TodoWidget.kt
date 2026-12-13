package com.quadrant.app.widget

import com.quadrant.ui.*

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionParametersOf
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
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.app.data.Repository
import com.quadrant.core.data.Task
import com.quadrant.core.data.inMatrix
import com.quadrant.core.time.Dates
import com.quadrant.ui.TodoBucket
import com.quadrant.ui.todoBucket

class TodoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoWidget()
}

/** The to do list on the home screen (the tasks kept out of the matrix), soonest first, with a ring to tick. */
class TodoWidget : GlanceAppWidget() {
    // The real size, so the text drawn in the app's face knows how wide it may be.
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val tasks = repo.tasksNow().filter { !it.done && !it.inMatrix }
            .sortedWith(compareBy({ todoBucket(it).ordinal }, { it.dueDate.ifBlank { "9999" } }, { it.dueTime.ifBlank { "99:99" } }))
        val palette = WidgetPalette.from(context, repo.settingsNow())
        // Widgets come with a key; without one the widget says so rather than vanishing.
        val locked = !widgetsUnlocked(repo.settingsNow())
        val font = com.quadrant.core.data.AppFont.fromKey(repo.settingsNow().font)
        val last = WidgetFeedback.latest(context, Widgets.TODO)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("The list") else TodoContent(tasks, last)
                }
            }
        }
    }
}

@Composable
private fun TodoContent(tasks: List<Task>, last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    val dueToday = tasks.count { todoBucket(it) == TodoBucket.TODAY || todoBucket(it) == TodoBucket.OVERDUE }
    val rowText = androidx.glance.LocalSize.current.width - 66.dp
    QuadoFrame(padding = 12.dp) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiniMark(cell = 6.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight().clickable(openApp(context, 0))) { TextWidth(androidx.glance.LocalSize.current.width - 96.dp) {
                Label("To do", size = 8.5f)
                Text(
                    if (dueToday == 0) "Nothing due today" else "$dueToday due today",
                    style = TextStyle(color = WidgetColors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            } }
            Text(
                " + ",
                style = TextStyle(color = WidgetColors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.background(WidgetColors.accent).cornerRadiusCompat(999).padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionStartActivity(quickAddIntent(context, com.quadrant.core.data.TODO_LIST, null))),
            )
        }
        if (last != null) {
            Spacer(GlanceModifier.size(6.dp))
            FeedbackPill(last)
        }
        Spacer(GlanceModifier.size(8.dp))
        if (tasks.isEmpty()) {
            Text("All clear.", style = TextStyle(color = WidgetColors.textMuted, fontSize = 11.sp))
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(tasks, itemId = { it.id.hashCode().toLong() }) { task -> TextWidth(rowText) {
                    val tint = WidgetColors.taskTint(task.color, task.quadrant)
                    val bucket = todoBucket(task)
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).background(WidgetColors.surface2).cornerRadiusCompat(8),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = GlanceModifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
                                .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(TaskIdKey to task.id, DoneKey to !task.done))),
                            contentAlignment = Alignment.Center,
                        ) { Box(modifier = GlanceModifier.size(12.dp).background(tint).cornerRadiusCompat(999)) {} }
                        Column(modifier = GlanceModifier.defaultWeight().padding(vertical = 4.dp).clickable(actionStartActivity(quickAddIntent(context, null, task.id)))) {
                            Text(task.text, maxLines = 1, style = TextStyle(color = WidgetColors.textPrimary, fontSize = 11.sp))
                            if (task.dueDate.isNotBlank()) {
                                Text(
                                    (if (bucket == TodoBucket.TODAY) "Today" else if (bucket == TodoBucket.TOMORROW) "Tomorrow" else Dates.parseIso(task.dueDate)?.let { Dates.monthDay(it) } ?: task.dueDate) +
                                        (if (task.dueTime.isNotBlank()) " · " + Dates.timeShort(task.dueTime) else ""),
                                    maxLines = 1,
                                    style = TextStyle(color = if (bucket == TodoBucket.OVERDUE) WidgetColors.danger else WidgetColors.textMuted, fontSize = 9.sp),
                                )
                            }
                        }
                        Spacer(GlanceModifier.width(6.dp))
                    }
                } }
            }
        }
    }
    }
}
