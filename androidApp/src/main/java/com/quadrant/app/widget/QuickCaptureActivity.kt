package com.quadrant.app.widget

import com.quadrant.ui.*
import com.quadrant.ui.BottomSheet

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quadrant.app.MainActivity
import com.quadrant.app.data.Repository
import com.quadrant.app.ui.*
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.CaptureList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

/**
 * Quick capture (7.2.0, from the capture anywhere features planners now have): one line, typed
 * or spoken, saved without opening the app. Quado reads it as it does any request ("dentist
 * Friday 3pm" is an event, "note: gate code 4512" a note, anything else a task on the to do
 * list) and shows what it will make before it's saved.
 *
 * Since 7.5.0 it is a list too (the user: "have quick capture be a list of things that was added
 * and the list of quick capture be organized by the user"). Add keeps the sheet open for the next
 * thing, and everything captured stays in a list under the box ([CaptureList]): hold a row to move
 * it, tap a task's box to place it, tap a row to open it in the app, ✕ to take it off the list.
 *
 * Opened from its tile, its widget, the app's long press shortcuts and Notes' tools. It also opens
 * over the lock screen: there it only writes, and the list stays hidden until the phone is
 * unlocked (and while the app lock is on, unless it was opened from inside the app).
 */
class QuickCaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        val listenFirst = intent?.getBooleanExtra(EXTRA_LISTEN, false) == true
        // Exported: only our own process knows the token, so another app can't claim to be the unlocked app.
        val fromApp = intent?.getStringExtra(EXTRA_FROM_APP) == MainActivity.TOKEN
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        val io = CoroutineScope(Dispatchers.IO)

        setContent {
            OverlayTheme(repo) { settings ->
                var text by remember { mutableStateOf("") }
                val preview = remember(text) { if (text.isBlank()) null to null else Quado.preview(text, settings.defaultReminderMin) }
                val made: Suggestion? = remember(preview) {
                    preview.first?.suggestion ?: Quado.quick(text, kotlinx.datetime.LocalDate.now(), "task", defaultReminder = settings.defaultReminderMin)?.suggestion
                }
                var entries by remember { mutableStateOf(Captures.load(this@QuickCaptureActivity)) }
                fun keep(list: List<CaptureList.Entry>) { entries = list; Captures.save(this@QuickCaptureActivity, list) }
                // Things captured in this sitting may always be shown: they were just typed.
                var thisTime by remember { mutableStateOf(emptySet<String>()) }
                val private = keyguard?.isKeyguardLocked == true || (settings.appLock && !fromApp)
                var said by remember { mutableStateOf<String?>(null) }

                val ui = rememberCoroutineScope()
                var saving by remember { mutableStateOf(false) }
                // A whole list (7.7.0): it goes to Schedule it in the app, to be checked over before it's added.
                val many = remember(text) { com.quadrant.core.assist.ScheduleIt.wants(text) }
                fun save() {
                    if (many) {
                        startActivity(
                            Intent(this@QuickCaptureActivity, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .putExtra(MainActivity.EXTRA_SCHEDULE, text)
                                .putExtra(MainActivity.EXTRA_TOKEN, MainActivity.TOKEN),
                        )
                        finish(); return
                    }
                    val s = made ?: return
                    if (saving) return
                    saving = true
                    ui.launch {
                        // Room first: on a refusal the words stay in the box (review, 7.5.1).
                        val room = kotlinx.coroutines.withContext(Dispatchers.IO) { repo.quotaNow() }
                        if (!room.unlimited && room.left < com.quadrant.core.data.Quota.makes(s)) {
                            said = room.refusal; saving = false; return@launch
                        }
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            WidgetFeedback.post(applicationContext, Widgets.CAPTURE, "Added \u201c${s.title.take(40)}\u201d")
                            repo.perform(s)
                        }
                        io.launch { refreshWidgets(applicationContext, setOf(Widgets.CAPTURE)) }
                        CaptureList.entryOf(s)?.let { entry -> keep(CaptureList.add(entries, entry)); thisTime = thisTime + entry.id }
                        com.quadrant.app.Sfx.play(com.quadrant.ui.Sound.ADD)
                        said = "Added \u201c${s.title.take(40)}\u201d"
                        text = ""
                        saving = false
                    }
                }

                // Speaking it: the words land in the box to check before saving.
                val dictation = remember { com.quadrant.app.assist.Dictation(this@QuickCaptureActivity) }
                var listening by remember { mutableStateOf(false) }
                var problem by remember { mutableStateOf<String?>(null) }
                val listener = remember {
                    object : com.quadrant.app.assist.Dictation.Listener {
                        override fun onPartial(text0: String) { text = text0 }
                        override fun onFinal(text0: String) { text = com.quadrant.core.assist.SpokenNumbers.tidy(text0); listening = false }
                        override fun onStopped(message: String?) { listening = false; problem = message }
                    }
                }
                val mic = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
                    if (ok) { listening = true; dictation.start(listener) } else problem = com.quadrant.app.assist.SpeechAccess.refused(this@QuickCaptureActivity)
                }
                fun listen() {
                    problem = null
                    if (listening) { dictation.stop(); listening = false; return }
                    if (!dictation.hasPermission) { mic.launch(android.Manifest.permission.RECORD_AUDIO); return }
                    listening = true
                    dictation.start(listener)
                }
                DisposableEffect(Unit) { onDispose { dictation.stop() } }
                LaunchedEffect(Unit) { if (listenFirst) { kotlinx.coroutines.delay(300); listen() } }

                val tasks by repo.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
                val events by repo.events.collectAsStateWithLifecycle(initialValue = emptyList())
                val notes by repo.notes.collectAsStateWithLifecycle(initialValue = emptyList())
                val shown = remember(entries, tasks, events, notes, private, thisTime) {
                    CaptureList.shown(entries, tasks, events, notes).filter { !private || it.entry.id in thisTime }
                }
                val hidden = if (private) CaptureList.shown(entries, tasks, events, notes).size - shown.size else 0

                Box(Modifier.fillMaxSize()) {
                    BottomSheet(visible = true, onDismiss = { finish() }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Quick capture", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            IconChip(QIcons.Close, "Close", onClick = { finish() })
                        }
                        Text("A task, an event or a note, in your own words.", color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QField(
                                text, { text = it; said = null }, if (listening) "Listening…" else "Call the dentist Friday at 3",
                                fontSize = 16, minHeight = 52, imeAction = ImeAction.Done, onSubmit = { save() }, singleLine = false,
                                autoFocus = !listenFirst, modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(if (listening) Accent else Surface2)
                                    .border(1.dp, if (listening) Color.Transparent else BorderColor, CircleShape).clickable { listen() },
                                contentAlignment = Alignment.Center,
                            ) { Icon(QIcons.Mic, contentDescription = if (listening) "Stop listening" else "Speak it", tint = if (listening) OnAccent else TextSecondary, modifier = Modifier.size(20.dp)) }
                        }
                        problem?.let { Text(it, color = Danger, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp)) }
                        // What it will be, before it's saved; once saved, that it was.
                        if (many) {
                            Spacer(Modifier.height(10.dp))
                            Text("A whole list. ${com.quadrant.core.assist.ScheduleIt.TITLE} opens so you can check it over before it's added.", color = TextSecondary, fontSize = 13.sp, maxLines = 3)
                        } else if (made != null) {
                            Spacer(Modifier.height(10.dp))
                            val kind = when (made) { is Suggestion.NewEvent -> "Event"; is Suggestion.NewNote -> "Note"; else -> "Task" }
                            val where = when (made) {
                                is Suggestion.NewTask -> listOfNotNull(com.quadrant.core.data.boxName(made.task.quadrant), made.task.dueDate.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.prettyIso(it) + if (made.task.dueTime.isBlank()) "" else " at " + com.quadrant.core.time.Dates.time12(made.task.dueTime) }).joinToString(" · ")
                                is Suggestion.NewEvent -> com.quadrant.core.time.Dates.prettyIso(made.event.date) + if (made.event.allDay) ", all day" else " at " + com.quadrant.core.time.Dates.time12(made.event.time)
                                is Suggestion.NewNote -> "Notes"
                                else -> ""
                            }
                            Text("$kind · ${made.title}" + if (where.isNotBlank()) " · $where" else "", color = TextSecondary, fontSize = 13.sp, maxLines = 2)
                        } else said?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it, color = Accent, fontSize = 13.sp, maxLines = 2)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Spacer(Modifier.weight(1f))
                            QButton("Done", onClick = { finish() }, primary = false)
                            QButton(if (many) "Check it over" else "Add", onClick = { save() }, enabled = made != null || many)
                        }

                        // The list: everything captured, in the person's own order.
                        if (shown.isNotEmpty() || hidden > 0) {
                            Spacer(Modifier.height(18.dp))
                            EmblemHeader(QIcons.ListBullets, "Captured", Accent) {
                                if (shown.isNotEmpty()) Text(
                                    "Clear", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                        keep(entries.filterNot { e -> shown.any { it.entry.id == e.id } }); thisTime = emptySet()
                                    }.padding(horizontal = 6.dp, vertical = 3.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            CapturedList(
                                shown = shown,
                                onMove = { from, to ->
                                    // Moves are between shown rows; carry them over to the whole list.
                                    val a = entries.indexOfFirst { it.id == shown[from].entry.id }
                                    val b = entries.indexOfFirst { it.id == shown[to].entry.id }
                                    entries = CaptureList.move(entries, a, b)
                                },
                                onSettled = { keep(entries) },
                                onPlace = { task, box -> io.launch { repo.moveTask(task.id, box); refreshWidgets(applicationContext, setOf(Widgets.MATRIX, Widgets.TODO)) } },
                                onRemove = { id -> keep(CaptureList.remove(entries, id)) },
                                onOpen = { s -> if (!private) { startActivity(openIntent(this@QuickCaptureActivity, s)); finish() } },
                            )
                            if (hidden > 0) Text(
                                "$hidden more in your list. Unlock to see ${if (hidden == 1) "it" else "them"}.",
                                color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                            )
                            else Text("Hold a row to move it. Tap a task's box to place it.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }

    companion object {
        /** Start with the microphone on. */
        const val EXTRA_LISTEN = "listen"
        /** Opened from inside the app, which is already unlocked: the list shows under the app lock. Carries [MainActivity.TOKEN]. */
        const val EXTRA_FROM_APP = "fromApp"

        /** Opens what a row points at, in the app, to read. */
        private fun openIntent(context: Context, s: CaptureList.Shown): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_VIEW, true)
                .apply {
                    when (s.entry.kind) {
                        CaptureList.TASK -> putExtra(MainActivity.EXTRA_TASK, s.entry.id)
                        CaptureList.EVENT -> putExtra(MainActivity.EXTRA_EVENT, s.entry.id)
                        else -> putExtra(MainActivity.EXTRA_NOTE, s.entry.id)
                    }
                }
    }
}

/** The list's order on this phone (a convenience over the store, so it isn't synced or backed up). */
object Captures {
    private const val PREFS = "capture"
    fun load(context: Context): List<CaptureList.Entry> =
        CaptureList.decode(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null))
    fun save(context: Context, list: List<CaptureList.Entry>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", CaptureList.encode(list)).apply()
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CapturedList(
    shown: List<CaptureList.Shown>,
    onMove: (Int, Int) -> Unit,
    onSettled: () -> Unit,
    onPlace: (com.quadrant.core.data.Task, String) -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (CaptureList.Shown) -> Unit,
) {
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState, onMove = onMove, onSettled = onSettled)
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(shown, key = { _, s -> s.entry.id }) { i, s ->
            val sTask = s.task; val sEvent = s.event
            val tint = when {
                sTask != null -> taskTint(sTask.color, sTask.quadrant)
                sEvent != null -> sEvent.color.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.TaskColor.fromKey(it).color() } ?: EventKindTint
                else -> s.note?.color?.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.TaskColor.fromKey(it).color() } ?: NoteKindTint
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .then(if (reorder.isHeld(s.entry.id)) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                    .reorderVisuals(reorder, s.entry.id)
                    .reorderable(reorder, s.entry.id)
                    .clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                    .clickable { onOpen(s) }
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    KindMark(s.entry.kind, tint, 14.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.line, color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val task = s.task
                if (task != null && !task.done) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(999.dp))
                                .clickable { menu = true }.padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(3.dp)).background(taskTint("", task.quadrant)))
                            Spacer(Modifier.width(5.dp))
                            Text(com.quadrant.core.data.boxName(task.quadrant), color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            CaptureList.PLACES.forEach { (id, name) ->
                                QMenuItem(name, onClick = { menu = false; onPlace(task, id) }, leading = { Box(Modifier.size(9.dp).background(taskTint("", id), CircleShape)) })
                            }
                        }
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onRemove(s.entry.id) },
                ) { Icon(QIcons.Close, contentDescription = "Take off the list", tint = TextMuted, modifier = Modifier.size(15.dp)) }
            }
        }
    }
}

