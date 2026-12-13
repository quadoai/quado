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
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.core.data.Quadrant
import com.quadrant.app.data.Repository
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import com.quadrant.core.time.*

class MatrixWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MatrixWidget()
}

class MatrixWidget : GlanceAppWidget() {
    // The real size, so the text drawn in the app's face knows how wide it may be.
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact


    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val tasks = repo.tasksNow().filter { !it.done && it.quadrant != com.quadrant.core.data.TODO_LIST } // the to do list is not in the matrix
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        val focusRunning = settings.focusEndAt > nowMillis()
        // Widgets come with a key; without one the widget says so rather than vanishing.
        val locked = !widgetsUnlocked(repo.settingsNow())
        val font = com.quadrant.core.data.AppFont.fromKey(repo.settingsNow().font)
        val last = WidgetFeedback.latest(context, Widgets.MATRIX)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("The matrix") else MatrixWidgetContent(tasks, focusRunning, last)
                }
            }
        }
    }
}

@Composable
private fun MatrixWidgetContent(tasks: List<Task>, focusRunning: Boolean, last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    val cell = (LocalSize.current.width - 34.dp) / 2
    QuadoFrame(padding = 11.dp) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Header: the mark, the name, how many are open. Tapping it opens the app.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(modifier = GlanceModifier.defaultWeight().clickable(openApp(context, 0)), verticalAlignment = Alignment.CenterVertically) {
                MiniMark(cell = 6.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Label(if (focusRunning) "Focus running" else "Eisenhower matrix", color = if (focusRunning) WidgetColors.accent else WidgetColors.textMuted, size = 8.5f)
                    Text("Matrix", style = TextStyle(color = WidgetColors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                }
            }
            Text(
                "${tasks.size} open",
                style = TextStyle(color = WidgetColors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier
                    .background(WidgetColors.surface2)
                    .cornerRadiusCompat(999)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        if (last != null) {
            Spacer(GlanceModifier.height(6.dp))
            FeedbackPill(last)
        }

        Spacer(GlanceModifier.height(8.dp))

        // 2x2 grid of urgency-coloured quadrants, with the add button sitting in the seam
        // where all four meet, exactly as the app draws it.
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
            Column(modifier = GlanceModifier.fillMaxSize()) {
                for (row in 0 until 2) {
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (col in 0 until 2) {
                            val q = Quadrant.entries[row * 2 + col]
                            TextWidth(cell) { QuadrantCell(
                                quadrant = q,
                                tasks = tasks.filter { it.quadrant == q.id },
                                modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(3.dp),
                                cellWidth = cell,
                            ) }
                        }
                    }
                }
            }
            // Dark ring separates the button from the panels so it reads as sitting in the seam.
            Box(
                modifier = GlanceModifier.size(40.dp).background(WidgetColors.appBg).cornerRadiusCompat(999),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(32.dp)
                        .background(WidgetColors.accent)
                        .cornerRadiusCompat(999)
                        .clickable(actionStartActivity(quickAddIntent(context, null, null))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", style = TextStyle(color = WidgetColors.onAccent, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}
}

@Composable
private fun QuadrantCell(quadrant: Quadrant, tasks: List<Task>, modifier: GlanceModifier, cellWidth: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    Column(modifier = modifier) {
        // Two stacked backgrounds: the surface, then the quadrant wash — same as the app's panels.
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetColors.surface1)
                .cornerRadiusCompat(14)
        ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetColors.quadrantWash(quadrant.id))
                .cornerRadiusCompat(14)
                .padding(8.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Colour chip carries the urgency coding.
                Box(
                    modifier = GlanceModifier
                        .size(7.dp)
                        .background(WidgetColors.quadrant(quadrant.id))
                        .cornerRadiusCompat(999)
                ) {}
                Spacer(GlanceModifier.width(6.dp))
                // A small widget's boxes are narrow: the box's own + and its subtitle give way to the name.
                val narrow = cellWidth < 130.dp
                Column(modifier = GlanceModifier.defaultWeight()) { TextWidth(cellWidth - if (narrow) 36.dp else 66.dp) {
                    Text(
                        quadrant.title,
                        maxLines = 1,
                        style = TextStyle(color = WidgetColors.textPrimary, fontSize = if (narrow) 10.sp else 11.sp, fontWeight = FontWeight.Bold),
                    )
    if (!narrow) {
                    Text(
                        quadrant.sub,
                        maxLines = 1,
                        style = TextStyle(color = WidgetColors.textMuted, fontSize = 8.sp),
                    )
                    }
                } }
                Text(
                    "${tasks.size}",
                    style = TextStyle(color = WidgetColors.quadrant(quadrant.id), fontSize = 10.sp, fontWeight = FontWeight.Bold),
                )
                if (!narrow) {
                Spacer(GlanceModifier.width(4.dp))
                // Add straight into this box.
                Text(
                    "+",
                    style = TextStyle(color = WidgetColors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier
                        .background(WidgetColors.surface3)
                        .cornerRadiusCompat(999)
                        .padding(horizontal = 6.dp)
                        .clickable(actionStartActivity(quickAddIntent(context, quadrant.id, null))),
                )
                }
            }

            Spacer(GlanceModifier.height(5.dp))

            if (tasks.isEmpty()) {
                Text("Clear", style = TextStyle(color = WidgetColors.textMuted, fontSize = 10.sp))
            } else {
                // Scrolls inside the cell when there are more tasks than fit.
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(tasks, itemId = { it.id.hashCode().toLong() }) { task ->
                        TextWidth(cellWidth - if (cellWidth < 130.dp) 40.dp else 62.dp) { TaskLine(task, removable = cellWidth >= 130.dp) }
                    }
                }
            }
        }
        }
    }
}

/** One task: ring completes it, text opens the editor, × removes it. */
@Composable
private fun TaskLine(task: Task, removable: Boolean) {
    val context = LocalContext.current
    val tint = WidgetColors.taskTint(task.color, task.quadrant)
    val due = task.dueDate.takeIf { it.isNotBlank() }?.let { Dates.daysUntil(it) }
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(WidgetColors.surface2)
            .cornerRadiusCompat(8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .padding(start = 6.dp, top = 5.dp, bottom = 5.dp, end = 4.dp)
                .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(TaskIdKey to task.id, DoneKey to !task.done))),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = GlanceModifier.size(11.dp).background(tint).cornerRadiusCompat(999)) {}
        }
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .padding(vertical = 4.dp)
                .clickable(actionStartActivity(quickAddIntent(context, null, task.id))),
        ) {
            Text(
                task.text,
                maxLines = 1,
                style = TextStyle(color = WidgetColors.textPrimary, fontSize = 11.sp),
            )
            if (due != null) {
                val label = when {
                    due < 0 -> com.quadrant.core.data.Gentle.since(task.dueDate, kotlinx.datetime.LocalDate.now())
                    due == 0L -> "Today"
                    due == 1L -> "Tomorrow"
                    else -> Dates.prettyIso(task.dueDate)
                } + if (task.dueTime.isBlank()) "" else " · ${Dates.timeShort(task.dueTime)}"
                Text(
                    label,
                    maxLines = 1,
                    style = TextStyle(color = WidgetColors.textMuted, fontSize = 8.5.sp),
                )
            }
        }
        if (removable) Text(
            "×",
            style = TextStyle(color = WidgetColors.textMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier
                .padding(horizontal = 7.dp, vertical = 2.dp)
                .clickable(actionRunCallback<DeleteTaskAction>(actionParametersOf(TaskIdKey to task.id))),
        )
    }
}

/** Opens the quick-add dialog, optionally preset to a quadrant or editing an existing task. */
fun quickAddIntent(context: Context, quadrant: String?, taskId: String?): Intent =
    Intent(context, QuickAddActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .apply {
            if (quadrant != null) putExtra(QuickAddActivity.EXTRA_QUADRANT, quadrant)
            if (taskId != null) putExtra(QuickAddActivity.EXTRA_TASK_ID, taskId)
        }
