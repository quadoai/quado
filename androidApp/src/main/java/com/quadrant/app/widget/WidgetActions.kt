package com.quadrant.app.widget

import com.quadrant.ui.*

import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius as glanceCornerRadius
import androidx.glance.appwidget.updateAll
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.quadrant.app.MainActivity
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.app.data.Repository
import com.quadrant.core.data.Settings
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.ThemeMode
import com.quadrant.ui.Palette
import com.quadrant.ui.paletteFor

enum class Widgets { MATRIX, CALENDAR, NOTES, ASSISTANT, TODO, TODAY, CAPTURE, SCAN; companion object { val ALL = entries.toSet() } }

/** Refreshes the given widgets in parallel. Called after repository writes. */
suspend fun refreshWidgets(context: Context, which: Set<Widgets> = Widgets.ALL) = coroutineScope {
    // Only widgets that are actually placed get rendered; every save used to pay for all five.
    val manager = androidx.glance.appwidget.GlanceAppWidgetManager(context)
    // The Today timeline shows tasks and events both, so it follows any of their widgets.
    val all = if (which.any { it == Widgets.MATRIX || it == Widgets.TODO || it == Widgets.CALENDAR }) which + Widgets.TODAY else which
    all.map { w ->
        async {
            runCatching {
                val widget = when (w) {
                    Widgets.MATRIX -> MatrixWidget()
                    Widgets.CALENDAR -> CalendarWidget()
                    Widgets.NOTES -> NotesWidget()
                    Widgets.ASSISTANT -> AssistantWidget()
                    Widgets.TODO -> TodoWidget()
                    Widgets.TODAY -> TodayWidget()
                    Widgets.CAPTURE -> CaptureWidget()
                    Widgets.SCAN -> ScanWidget()
                }
                if (manager.getGlanceIds(widget.javaClass).isNotEmpty()) widget.updateAll(context)
            }
        }
    }.forEach { it.await() }
}

// ---- Theme ----

/** Widget colours, resolved from the user's theme + accent so widgets match the app exactly. */
class WidgetPalette(
    val appBg: ColorProvider,
    val surface1: ColorProvider,
    val surface2: ColorProvider,
    val surface3: ColorProvider,
    val textPrimary: ColorProvider,
    val textSecondary: ColorProvider,
    val textMuted: ColorProvider,
    val accent: ColorProvider,
    val onAccent: ColorProvider,
    val danger: ColorProvider,
    val accentColor: Color,
) {
    fun quadrant(id: String): ColorProvider = ColorProvider(
        if (id == com.quadrant.core.data.TODO_LIST) com.quadrant.ui.TodoTint else com.quadrant.ui.QuadrantColors[id] ?: Color(0xFF7B8089),
    )

    /**
     * The app's matrix panels are the quadrant colour washed over the surface; the widget
     * cells use the same wash so both read as one design. Glance has no border modifier, so
     * the tint carries the colour coding on its own.
     */
    fun quadrantWash(id: String): ColorProvider =
        ColorProvider((com.quadrant.ui.QuadrantColors[id] ?: Color(0xFF7B8089)).copy(alpha = 0.16f))

    fun taskTint(colorKey: String, quadrantId: String): ColorProvider {
        val c = TaskColor.fromKey(colorKey)
        return if (c == TaskColor.NONE) quadrant(quadrantId) else ColorProvider(Color(c.argb))
    }

    fun eventTint(colorKey: String): ColorProvider {
        val c = TaskColor.fromKey(colorKey)
        return if (c == TaskColor.NONE) accent else ColorProvider(Color(c.argb))
    }

    fun eventTintColor(colorKey: String): Color {
        val c = TaskColor.fromKey(colorKey)
        return if (c == TaskColor.NONE) accentColor else Color(c.argb)
    }

    companion object {
        fun from(context: Context, settings: Settings): WidgetPalette {
            val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val mode = ThemeMode.fromKey(settings.themeMode)
            val resolved = paletteFor(mode, AppPalette.fromKey(settings.palette), systemDark)
            // Widgets draw the boxes' colours outside the app's theme, so set black and white here too.
            com.quadrant.ui.BlackAndWhite.follow(mode, resolved.isDark)
            return from(resolved)
        }

        fun from(p: Palette): WidgetPalette {
            return WidgetPalette(
                appBg = ColorProvider(p.bg),
                surface1 = ColorProvider(p.surface1),
                surface2 = ColorProvider(p.surface2),
                surface3 = ColorProvider(p.surface3),
                textPrimary = ColorProvider(p.textPrimary),
                textSecondary = ColorProvider(p.textSecondary),
                textMuted = ColorProvider(p.textMuted),
                accent = ColorProvider(p.accent),
                onAccent = ColorProvider(p.onAccent),
                danger = ColorProvider(p.danger),
                accentColor = p.accent,
            )
        }
    }
}

val LocalWidgetPalette = staticCompositionLocalOf { WidgetPalette.from(paletteFor(ThemeMode.DARK, AppPalette.EVERGREEN, true)) }

/** The current widget palette — every widget composable reads colours from here. */
val WidgetColors: WidgetPalette @Composable get() = LocalWidgetPalette.current

/** Rounded corners need API 31; below that the square background is used. */
fun GlanceModifier.cornerRadiusCompat(radius: Int = 6): GlanceModifier =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        this.glanceCornerRadius(radius.dp)
    } else this

/** Ink that stays readable on a tinted chip. */
fun inkOn(c: Color): ColorProvider = ColorProvider(com.quadrant.ui.contrastOn(c))

// ---- Deep links into the app ----

fun openApp(context: Context, tab: Int = 0): Action =
    actionStartActivity(mainIntent(context).putExtra(MainActivity.EXTRA_TAB, tab))

fun openTask(context: Context, id: String): Action =
    actionStartActivity(mainIntent(context).putExtra(MainActivity.EXTRA_TASK, id))

fun openEvent(context: Context, id: String): Action =
    actionStartActivity(mainIntent(context).putExtra(MainActivity.EXTRA_EVENT, id))

fun openNote(context: Context, id: String): Action =
    actionStartActivity(mainIntent(context).putExtra(MainActivity.EXTRA_NOTE, id))

private fun mainIntent(context: Context) = Intent(context, MainActivity::class.java)
    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

// ---- Callbacks ----

val TaskIdKey = ActionParameters.Key<String>("taskId")
val ViewKey = ActionParameters.Key<String>("view")
val StepKey = ActionParameters.Key<Int>("step")
val DateKey = ActionParameters.Key<String>("date")
/** The state the tap means (the opposite of what the widget showed), so a second tap on a stale widget can't untick. */
val DoneKey = ActionParameters.Key<Boolean>("done")

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        Repository(context).toggleTask(id, parameters[DoneKey])
    }
}

class DeleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        Repository(context).deleteTask(id)
    }
}

class SetCalendarViewAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val view = CalendarView.fromKey(parameters[ViewKey])
        Repository(context).setWidgetCalendarView(view)
    }
}

/** Steps the widget's month (grid views) or week (detailed) by [StepKey]; 0 resets to today. */
class StepMonthAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = Repository(context)
        val step = parameters[StepKey] ?: 0
        if (step == 0) {
            repo.setWidgetMonthOffset(0)
            repo.setWidgetSelectedDate("")
        } else {
            repo.stepWidgetMonth(step)
        }
    }
}

class SelectDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val date = parameters[DateKey] ?: return
        Repository(context).setWidgetSelectedDate(date)
    }
}

/**
 * Saves from a widget's quick dialog and closes it. When Free's allowance is spent, says so
 * (the dialog is gone by then, so a toast) instead of quietly dropping what was typed.
 */
internal fun saveOrRefuse(
    activity: android.app.Activity, repo: com.quadrant.app.data.Repository, isNew: Boolean,
    /** Which widget asked, and the line it shows once the save has landed. */
    feedback: Pair<Set<Widgets>, String>? = null,
    write: suspend () -> Unit,
) {
    val app = activity.applicationContext
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        val quota = if (isNew) repo.quotaNow() else null
        if (quota?.full == true) {
            feedback?.let { (ws, _) -> ws.forEach { WidgetFeedback.post(app, it, "Not saved: no room left this week", ok = false) }; refreshWidgets(app, ws) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(app, quota.refusal, android.widget.Toast.LENGTH_LONG).show()
            }
        } else {
            // Said before the write, so the refresh the write triggers already carries it.
            feedback?.let { (ws, line) -> ws.forEach { WidgetFeedback.post(app, it, line) } }
            write()
            feedback?.let { (_, line) ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(app, line, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    activity.finish()
}
