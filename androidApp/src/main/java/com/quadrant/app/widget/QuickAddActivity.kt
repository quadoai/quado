package com.quadrant.app.widget

import com.quadrant.ui.*

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Quadrant
import com.quadrant.app.data.Repository
import com.quadrant.core.data.ThemeMode
import com.quadrant.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Opened from the matrix widget. Shows the full task editor over the home screen —
 * new task (optionally preset to a quadrant) or editing an existing one — writes,
 * then closes straight back; the widget refreshes itself.
 */
class QuickAddActivity : ComponentActivity() {

    companion object {
        const val EXTRA_QUADRANT = "quadrant"
        const val EXTRA_TASK_ID = "taskId"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        // "todo" is the to do list, which is no box at all; anything else names a box.
        val box = intent.getStringExtra(EXTRA_QUADRANT) ?: Quadrant.DO.id
        val quadrant = Quadrant.fromId(box)
        val taskId = intent.getStringExtra(EXTRA_TASK_ID)
        val io = CoroutineScope(Dispatchers.IO)

        setContent {
            OverlayTheme(repo) { settings ->
                val tasks by repo.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
                val existing = taskId?.let { id -> tasks.firstOrNull { it.id == id } }
                Box(Modifier.fillMaxSize()) {
                    TaskSheet(
                        visible = true,
                        existing = existing,
                        defaultQuadrant = if (box == com.quadrant.core.data.TODO_LIST) box else quadrant.id,
                        defaultReminder = settings.defaultReminderMin,
                        onDismiss = { finish() },
                        onSave = { t, link -> saveOrRefuse(
                            this@QuickAddActivity, repo, isNew = existing == null,
                            feedback = setOf(Widgets.MATRIX, Widgets.TODO) to (if (existing == null) "Added \u201c${t.text.take(40)}\u201d" else "Saved \u201c${t.text.take(40)}\u201d"),
                        ) { repo.saveTaskWithCalendar(t, link) } },
                        onDelete = { t -> io.launch { repo.deleteTask(t.id) }; finish() },
                    )
                }
            }
        }
    }
}

/** Themed, translucent host used by the widget dialogs. Waits for settings so the theme is right. */
@androidx.compose.runtime.Composable
fun OverlayTheme(repo: Repository, content: @androidx.compose.runtime.Composable (com.quadrant.core.data.Settings) -> Unit) {
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = settings ?: return
    QuadrantTheme(
        mode = ThemeMode.fromKey(s.themeMode),
        palette = AppPalette.fromKey(s.palette),
        uiScale = s.uiScale,
        animations = com.quadrant.core.data.AnimationLevel.fromKey(s.animations),
    ) {
        com.quadrant.app.ProvidePhonePlatform { content(s) }
    }
}
