package com.quadrant.app.widget

import com.quadrant.ui.*

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.quadrant.app.data.Repository
import com.quadrant.core.time.Dates
import com.quadrant.ui.EventSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** Opened from the calendar widget: the full event editor over the home screen. */
class QuickAddEventActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DATE = "date"
        const val EXTRA_TIME = "time"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        val date = intent.getStringExtra(EXTRA_DATE)?.let { Dates.parseIso(it) } ?: LocalDate.now()
        val time = intent.getStringExtra(EXTRA_TIME)
        val io = CoroutineScope(Dispatchers.IO)

        setContent {
            OverlayTheme(repo) { settings ->
                Box(Modifier.fillMaxSize()) {
                    EventSheet(
                        visible = true,
                        existing = null,
                        initialDate = date,
                        initialTime = time,
                        defaultReminder = settings.defaultReminderMin,
                        onDismiss = { finish() },
                        onSave = { ev, link, q -> saveOrRefuse(
                            this@QuickAddEventActivity, repo, isNew = true,
                            feedback = setOf(Widgets.CALENDAR) to "\u201c${ev.title.take(40)}\u201d is on the calendar",
                        ) { repo.saveEventWithTask(ev, link, q) } },
                    )
                }
            }
        }
    }
}
