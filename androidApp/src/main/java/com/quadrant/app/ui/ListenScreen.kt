package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.assist.Listening
import com.quadrant.core.assist.LectureNotes
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import java.io.File
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** What listening is for (7.0.0): the kinds live in shared code so the desktop reads them the same way. */
typealias ListenKind = com.quadrant.core.assist.ListenMode

/**
 * Listening mode. Put the phone down and Quado writes down what's said, on the phone. Stop, and
 * the kind decides what it makes of the words ([com.quadrant.core.assist.Listen]): a titled and
 * summed up voice note, a meeting's decisions and who does what, a lecture's terms and dates, a
 * journal entry, or (brain dump) a list of tasks, events and ideas to check before they're added.
 * Every kind but the brain dump keeps the recording with its note.
 */
@Composable
fun ListenScreen(
    kind: ListenKind?,
    onSave: (note: Note?, adds: List<com.quadrant.core.assist.Suggestion>, recording: File?) -> Unit,
    onClose: () -> Unit,
    defaultReminder: Int = com.quadrant.core.data.Reminder.NONE,
    /** A voice note on this task (7.2.0): no kinds to pick, and a summary for the task's notes. */
    forTask: String? = null,
) {
    AnimatedVisibility(visible = kind != null, enter = fadeIn(tween(240)), exit = fadeOut(tween(200))) {
        val startKind = remember(kind) { kind } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val listening = remember { Listening(context) }
        var mode by remember { mutableStateOf(startKind) }
        var running by remember { mutableStateOf(false) }
        var settled by remember { mutableStateOf("") }
        var hearing by remember { mutableStateOf("") }
        var level by remember { mutableStateOf(0f) }
        var problem by remember { mutableStateOf<String?>(null) }
        var startedAt by remember { mutableStateOf(0L) }
        var now by remember { mutableStateOf(nowMillis()) }
        var result by remember { mutableStateOf<Pair<com.quadrant.core.assist.Listen.Result, File?>?>(null) }
        var plainText by remember { mutableStateOf("") }
        var addThem by remember { mutableStateOf(true) }
        // Brain dump: which of the things found are kept, by position.
        var keep by remember { mutableStateOf(emptySet<Int>()) }

        val sfx = com.quadrant.ui.LocalSfx.current
        // Plain functions the listener can call, writing straight into this screen's state.
        fun onHeard(s: String, h: String) { settled = s; hearing = h }
        fun onLoudness(l: Float) { level = l }
        var askAllow by remember { mutableStateOf(false) }
        fun onTrouble(m: String) { running = false; if (listening.needsAllow) askAllow = true else problem = m }
        val listener = remember {
            object : Listening.Listener {
                override fun onText(settled: String, hearing: String) { onHeard(settled, hearing) }
                override fun onLevel(level: Float) { onLoudness(level) }
                override fun onProblem(message: String) { onTrouble(message) }
            }
        }
        fun begin() {
            problem = null; settled = ""; hearing = ""; result = null
            // Every kind keeps its recording except the brain dump, which leaves no note to keep it in.
            val file = if (mode != ListenKind.BRAIN_DUMP) File(context.cacheDir, "voice-${nowMillis()}.wav") else null
            startedAt = nowMillis()
            running = true
            sfx(com.quadrant.ui.Sound.TIMER_START)
            listening.start(listener, file)
        }
        fun finish() {
            val r = listening.stop()
            running = false
            sfx(com.quadrant.ui.Sound.DONE)
            val text = (r.text + " " + hearing).trim()
            plainText = text
            val minutes = (r.millis / 60_000).toInt()
            val organised = com.quadrant.core.assist.Listen.organise(mode, text, LocalDate.now(), minutes, defaultReminder)
            keep = organised.adds.indices.toSet()
            addThem = true
            result = organised to r.recorded
        }
        val micPermission = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) begin() else problem = com.quadrant.app.assist.SpeechAccess.refused(context)
        }
        fun requestStart() {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) begin() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
        if (askAllow) AllowSpeechDialog(
            onAllow = { askAllow = false; com.quadrant.app.assist.SpeechAccess.allow(); begin() },
            onDismiss = { askAllow = false; problem = "Quado can't listen until a speech app is allowed. You can allow it in Settings → Quado." },
        )
        LaunchedEffect(running) { while (running) { now = nowMillis(); kotlinx.coroutines.delay(500) } }
        DisposableEffect(Unit) { onDispose { listening.stop() } }
        // Keep the screen on while listening: a lecture is longer than a screen timeout.
        val view = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(running) { view.keepScreenOn = running; onDispose { view.keepScreenOn = false } }
        BackHandler { if (running) finish() else onClose() }

        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
                // Honest about where the sound goes: the phone itself, or a speech app the person allowed.
                val viaApp = remember(running) { !com.quadrant.app.assist.SpeechAccess.onDeviceAvailable(context) && com.quadrant.app.assist.SpeechAccess.allowService }
                ToolHeader(
                    eyebrow = if (running) "Listening" else "Listen",
                    title = if (forTask != null) "Voice note on \u201c$forTask\u201d" else if (result == null) mode.label else if (mode == ListenKind.BRAIN_DUMP) "What Quado found" else "Your note",
                    onClose = { if (running) listening.stop(); onClose() },
                    subtitle = if (viaApp) "Words by your phone's speech app · it may send the sound away" else "On this phone · nothing is sent anywhere",
                    icon = QIcons.Mic,
                )
                if (result == null) {
                    Spacer(Modifier.height(14.dp))
                    // What it's for decides what Quado makes of it. The paid kinds wear the outline and
                    // are asked for here too, so a voice note opened on Free can't switch into them.
                    val gate = rememberGate()
                    if (forTask == null) {
                        val kinds = ListenKind.entries
                        SegmentedBar(kinds.map { k -> Seg(k.label, locked = k.feature?.let { locked(it) } == true) }, kinds.indexOf(mode), { i ->
                            val k = kinds[i]
                            if (!running && (k.feature == null || gate(k.feature!!))) mode = k
                        }, scroll = true)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(if (forTask != null) "Speak about the task. The recording is kept on it, and a short summary goes in its notes." else mode.blurb, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                    Spacer(Modifier.weight(0.4f))
                    ListeningOrb(level = if (running) level else 0f, running = running, modifier = Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.62f).aspectRatio(1f))
                    Spacer(Modifier.height(14.dp))
                    val secs = if (running) ((now - startedAt) / 1000).coerceAtLeast(0) else 0
                    Text(
                        if (running) "%d:%02d".format(secs / 60, secs % 60) else if (problem != null) "" else "Ready when you are",
                        color = TextSecondary, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                    problem?.let { Text(it, color = Danger, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
                    Spacer(Modifier.height(14.dp))
                    // The last few lines heard, so you can see it's working.
                    val scroll = rememberScrollState()
                    LaunchedEffect(settled, hearing) { scroll.animateScrollTo(scroll.maxValue) }
                    Box(
                        Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(Surface1)
                            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(14.dp),
                    ) {
                        Column(Modifier.verticalScroll(scroll)) {
                            if (settled.isBlank() && hearing.isBlank()) {
                                Text(if (forTask != null) "Speak, and your words appear here." else mode.prompt, color = TextMuted, fontSize = 13.5.sp, lineHeight = 19.sp)
                            }
                            Text(
                                androidx.compose.ui.text.buildAnnotatedString {
                                    append(settled)
                                    if (hearing.isNotBlank()) {
                                        if (settled.isNotBlank()) append(" ")
                                        pushStyle(androidx.compose.ui.text.SpanStyle(color = Accent))
                                        append(hearing)
                                        pop()
                                    }
                                },
                                color = TextPrimary, fontSize = 14.5.sp, lineHeight = 21.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    QButton(
                        text = if (running) (if (mode == ListenKind.BRAIN_DUMP) "Stop and sort it" else "Stop and write it up") else "Start listening",
                        onClick = { if (running) finish() else requestStart() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                } else {
                    val (org, file) = result!!
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface1)
                            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState()).padding(16.dp),
                    ) {
                        val written = org.note
                        if (forTask != null) {
                            Text("Summary", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            val summary = remember(plainText) { com.quadrant.core.assist.Listen.summary(plainText) }
                            if (summary.isBlank()) Text(if (file != null) "Quado didn't catch any words, but the recording is kept." else "Nothing was caught. Try again a little closer to the phone.", color = TextSecondary, fontSize = 14.sp)
                            else RichNoteBody(summary, onToggleLine = null)
                        } else if (written != null) {
                            Text(written.title, color = TextPrimary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            RichNoteBody(written.body, onToggleLine = null)
                        } else if (org.adds.isEmpty()) {
                            Text("Quado didn't catch anything to add. Try again, a thing at a time: “call the dentist tomorrow, pay rent by Friday”.", color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                        } else {
                            Text("Tap any you don't want. Nothing is added until you say so.", color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
                            Spacer(Modifier.height(8.dp))
                            org.adds.forEachIndexed { i, a -> DumpRow(a, picked = i in keep, onToggle = { keep = if (i in keep) keep - i else keep + i }) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (forTask == null && org.note != null && org.adds.isNotEmpty()) {
                        CheckRow("Also add ${org.addsLine}", addThem, { addThem = it })
                    }
                    if (org.note != null && file == null && plainText.isNotBlank()) {
                        Text("This phone couldn't record and write down words at once, so only the words are kept.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                        QButton("Discard", onClick = { result = null }, primary = false, modifier = Modifier.weight(1f))
                        val picked = if (org.note == null) org.adds.filterIndexed { i, _ -> i in keep } else if (addThem) org.adds else emptyList()
                        if (forTask != null) QButton(
                            "Save to the task",
                            onClick = {
                                val summary = com.quadrant.core.assist.Listen.summary(plainText)
                                onSave(Note(title = org.note?.title ?: "Voice note", body = summary), emptyList(), file)
                            },
                            enabled = file != null || plainText.isNotBlank(),
                            modifier = Modifier.weight(1.4f),
                        ) else QButton(
                            if (org.note != null) "Save note" else if (picked.isEmpty()) "Nothing to add" else "Add ${picked.size}",
                            onClick = { if (org.note != null || picked.isNotEmpty()) onSave(org.note, picked, file) },
                            modifier = Modifier.weight(1.4f),
                        )
                    }
                }
            }
        }
    }
}

/** One thing a brain dump found: what it is, when, and whether it's kept. */
@Composable
private fun DumpRow(a: com.quadrant.core.assist.Suggestion, picked: Boolean, onToggle: () -> Unit) {
    val (kind, line) = when (a) {
        is com.quadrant.core.assist.Suggestion.NewTask -> "Task in ${com.quadrant.core.data.boxName(a.task.quadrant)}" to listOfNotNull(
            a.task.dueDate.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.prettyIso(it) },
            a.task.dueTime.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.timeShort(it) },
        ).joinToString(" · ")
        is com.quadrant.core.assist.Suggestion.NewEvent -> "Event" to listOfNotNull(
            com.quadrant.core.time.Dates.prettyIso(a.event.date),
            if (a.event.allDay) "all day" else com.quadrant.core.time.Dates.timeShort(a.event.time),
            com.quadrant.core.data.Repeat.fromKey(a.event.repeat).takeIf { it != com.quadrant.core.data.Repeat.NONE }?.label?.lowercase(),
        ).joinToString(" · ")
        is com.quadrant.core.assist.Suggestion.NewNote -> "Note" to a.note.body.lines().size.let { if (it == 1) "1 idea" else "$it ideas" }
        else -> "" to ""
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle).padding(vertical = 8.dp),
    ) {
        RoundCheck(checked = picked, tint = Accent, onToggle = onToggle, size = 22)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, color = if (picked) TextPrimary else TextMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
            Text(listOf(kind, line).filter { it.isNotBlank() }.joinToString(" · "), color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/**
 * The listening animation: the four cells of Quado's mark breathing slowly, with soft rings
 * spreading out from them as sound comes in. Louder speech, wider rings — never a flicker.
 */
@Composable
fun ListeningOrb(level: Float, running: Boolean, modifier: Modifier = Modifier) {
    val accent = Accent
    val smooth by animateFloatAsState(level, spring(dampingRatio = 0.8f, stiffness = 120f), label = "level")
    val t = rememberInfiniteTransition(label = "orb")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "ripple")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "turn")
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val base = size.minDimension * 0.22f
        if (running) {
            for (k in 0 until 3) {
                val p = (ripple + k / 3f) % 1f
                val r = base * (1.2f + p * (1.2f + smooth * 1.4f))
                drawCircle(accent.copy(alpha = (1f - p) * (0.16f + 0.3f * smooth)), radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
            }
            drawCircle(accent.copy(alpha = 0.07f + 0.1f * smooth), radius = base * (1.35f + 0.25f * smooth), center = c)
        }
        // The mark: four rounded cells, drifting apart a little with each breath and with the sound.
        val spread = (if (running) 0.18f + 0.22f * breathe + 0.35f * smooth else 0.12f) * base
        val cell = base * 0.78f
        val rot = if (running) turn else 0f
        rotate(rot, c) {
            listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1).forEachIndexed { i, (dx, dy) ->
                val cx = c.x + dx * (cell / 2 + spread / 2)
                val cy = c.y + dy * (cell / 2 + spread / 2)
                val a = if (i == 0) 1f else 0.55f + 0.25f * (if (running) smooth else 0f)
                drawRoundRect(
                    accent.copy(alpha = a), topLeft = Offset(cx - cell / 2, cy - cell / 2), size = Size(cell, cell),
                    cornerRadius = CornerRadius(cell * 0.3f),
                )
            }
        }
    }
}



/**
 * Asked once, where the person tried to speak: the phone can't turn speech into words itself,
 * but a speech app on it can. Saying yes turns on Settings → Quado → Use the phone's speech
 * service and carries on listening.
 */
@Composable
internal fun AllowSpeechDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        title = { Text("Use your phone's speech app?", color = TextPrimary) },
        text = {
            Text(
                "This phone can't turn speech into words by itself, but the speech recognition app it uses can. It belongs to your phone, not to Quado, and depending on the app it may send the sound away to be recognised. You can change this any time in Settings → Quado.",
                color = TextSecondary, fontSize = 14.sp, lineHeight = 19.sp,
            )
        },
        confirmButton = { TextButton(onClick = onAllow) { Text("Use it", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now", color = TextSecondary) } },
    )
}
