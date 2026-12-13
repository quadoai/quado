package com.quadrant.app.widget

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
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
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.padding
import androidx.glance.layout.size as glanceSize
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quadrant.core.assist.Suggestion
import com.quadrant.app.data.Repository
import com.quadrant.app.ui.ProvideQuadoHost
import com.quadrant.ui.BottomSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AssistantWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AssistantWidget()
}

/**
 * Home-screen entry to the assistant. Widgets can't take typed text, so the whole widget is
 * a prompt: tap it (or an example) and the planner opens as a sheet over the home screen.
 */
class AssistantWidget : GlanceAppWidget() {
    // The real size, so the text drawn in the app's face knows how wide it may be.
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        val open = repo.tasksNow().count { !it.done }
        // Widgets come with a key; without one the widget says so rather than vanishing.
        val locked = !widgetsUnlocked(repo.settingsNow())
        val font = com.quadrant.core.data.AppFont.fromKey(repo.settingsNow().font)
        val last = WidgetFeedback.latest(context, Widgets.ASSISTANT)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("Quado") else AssistantWidgetContent(open, settings.userName, last)
                }
            }
        }
    }
}

@Composable
private fun AssistantWidgetContent(openTasks: Int, name: String, last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    // Quado's look: the mark, the question, and a button in the Quado button's own colours.
    QuadoFrame(modifier = GlanceModifier.clickable(actionStartActivity(quickAssistIntent(context, null))), padding = 14.dp) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniMark(cell = 6.dp)
                Spacer(GlanceModifier.width(7.dp))
                Label("Quado", size = 9.5f)
            }
            Spacer(GlanceModifier.height(8.dp))
            Text(
                if (name.isBlank()) "What needs doing?" else "What needs doing, $name?",
                maxLines = 2,
                style = TextStyle(color = WidgetColors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = androidx.glance.text.TextAlign.Center),
            )
            Spacer(GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.background(quadoGradient(), androidx.glance.layout.ContentScale.FillBounds).cornerRadiusCompat(12)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .clickable(actionStartActivity(quickAssistIntent(context, null))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (openTasks == 0) "Ask Quado" else "Ask Quado \u00b7 $openTasks open",
                    style = TextStyle(color = androidx.glance.unit.ColorProvider(androidx.compose.ui.graphics.Color.White), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                )
            }
            if (last != null) {
                Spacer(GlanceModifier.height(10.dp))
                FeedbackPill(last, lines = 2)
            }
        }
    }
}

fun quickAssistIntent(context: Context, prefill: String?): Intent =
    Intent(context, QuickAssistActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .apply { if (prefill != null) putExtra(QuickAssistActivity.EXTRA_TEXT, prefill) }

/** The planner as a sheet over the home screen. A FragmentActivity so the app lock's prompt can show over it. */
class QuickAssistActivity : androidx.fragment.app.FragmentActivity() {
    companion object {
        const val EXTRA_TEXT = "text"
        /** Opened listening: the Quick Settings tile that speaks to Quado. */
        const val EXTRA_LISTEN = "listen"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        val io = CoroutineScope(Dispatchers.IO)
        val prefill = intent.getStringExtra(EXTRA_TEXT)
        val listen = intent.getBooleanExtra(EXTRA_LISTEN, false)

        setContent {
            OverlayTheme(repo) { settings ->
                // The app lock covers this sheet too (Add to Quado reaches it from any app): it shows and changes tasks, events and notes.
                var unlocked by remember { mutableStateOf(!settings.appLock) }
                if (!unlocked) { LaunchedEffect(Unit) { unlock { unlocked = true } }; return@OverlayTheme }
                val calendars by repo.calendars.collectAsStateWithLifecycle(initialValue = emptyList())
                val tasks by repo.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
                val events by repo.events.collectAsStateWithLifecycle(initialValue = emptyList())
                val notesList by repo.notes.collectAsStateWithLifecycle(initialValue = emptyList())
                // What this sheet adds travels on its own (2026-11-29, the live sync test: a task from
                // Add to Quado waited until the app came back in front). Two seconds after a change.
                val stamp = tasks.size.toLong() + events.size + notesList.size +
                    (tasks.maxOfOrNull { it.updatedAt } ?: 0L) + (events.maxOfOrNull { it.updatedAt } ?: 0L) + (notesList.maxOfOrNull { it.updatedAt } ?: 0L)
                var firstStamp by remember { mutableStateOf<Long?>(null) }
                LaunchedEffect(stamp) {
                    if (firstStamp == null) { firstStamp = stamp; return@LaunchedEffect }
                    if (stamp == firstStamp) return@LaunchedEffect
                    kotlinx.coroutines.delay(2_000)
                    val now = repo.settingsNow()
                    if (com.quadrant.core.sync.Cloud.serverReady(now)) com.quadrant.app.data.SyncRunner.run(applicationContext, repo, now)
                }
                Box(Modifier.fillMaxSize()) {
                    // The sheet unpacks the model too, when the app hasn't yet (an update that ships a new
                    // one): its ready light would otherwise wait for the app to be opened (review, 7.6.2).
                    var modelReady by remember { mutableStateOf(com.quadrant.app.assist.LocalModel.isReady(this@QuickAssistActivity)) }
                    LaunchedEffect(Unit) {
                        while (!modelReady) {
                            modelReady = com.quadrant.app.assist.LocalModel.ensureUnpacked(applicationContext)
                            if (!modelReady) kotlinx.coroutines.delay(30_000)
                        }
                    }
                    BottomSheet(visible = true, onDismiss = { io.launch { refreshWidgets(applicationContext, setOf(Widgets.ASSISTANT)) }; finish() }) { ProvideQuadoHost {
                        AssistantPanel(
                            calendars = calendars,
                            defaultReminder = settings.defaultReminderMin,
                            greeting = "",
                            compact = true,
                            initialText = prefill.orEmpty(),
                            listenOnOpen = listen,
                            tasks = tasks,
                            events = events,
                            notes = notesList,
                            ready = modelReady,
                            onAccept = { s ->
                                // The widget says what was done, so the home screen confirms it too.
                                com.quadrant.app.widget.WidgetFeedback.post(applicationContext, Widgets.ASSISTANT, com.quadrant.core.assist.Confirm.of(s))
                                io.launch { repo.perform(s) }
                            },
                            // Undo in the widget's sheet takes it back out, and the widget says so.
                            onUndo = { s ->
                                com.quadrant.app.widget.WidgetFeedback.post(applicationContext, Widgets.ASSISTANT, "Undone: " + com.quadrant.core.assist.Confirm.of(s).replaceFirstChar { it.lowercase() })
                                io.launch { repo.undo(s) }
                            },
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                    } }
                }
            }
        }
    }

    /** The app lock's own prompt; cancelled, the sheet closes. No screen lock to ask with: the app itself handles it. */
    private fun unlock(onSuccess: () -> Unit) {
        val allowed = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (androidx.biometric.BiometricManager.from(this).canAuthenticate(allowed) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
            startActivity(Intent(this, com.quadrant.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return
        }
        androidx.biometric.BiometricPrompt(this, androidx.core.content.ContextCompat.getMainExecutor(this),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) = onSuccess()
                override fun onAuthenticationError(code: Int, msg: CharSequence) = finish()
            },
        ).authenticate(androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Quado").setAllowedAuthenticators(allowed).build())
    }
}
