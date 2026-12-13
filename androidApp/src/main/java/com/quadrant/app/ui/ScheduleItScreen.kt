package com.quadrant.app.ui

import com.quadrant.ui.*

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.ScheduleIt
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task
import com.quadrant.core.data.UserCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Schedule it (7.7.0): a whole schedule written as a bulleted list, read by Quado, and checked
 * over before anything goes in ([ScheduleIt]). Two stages on one page: the list, then the check
 * over, which also brings in files from other apps and saves what's there to files.
 *
 * [check] ticks when a list arrives from elsewhere (a long message to Quado, the list builder,
 * quick capture): the page opens straight onto the check over for [seed].
 */
@Composable
fun ScheduleItScreen(
    visible: Boolean,
    seed: String,
    check: Int,
    calendars: List<UserCalendar>,
    defaultReminder: Int,
    tasks: List<Task>,
    events: List<Event>,
    notes: List<Note>,
    onAdd: (String, List<ScheduleIt.Row>) -> Unit,
    onClose: () -> Unit,
    onSay: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // The list, one row per line (7.7.1, the user: "make it look more like a list"). Kept between
    // openings, so closing it by accident loses nothing.
    val lines = remember { mutableStateListOf(TextFieldValue("")) }
    fun listText(): String = lines.joinToString("\n") { it.text }.trim()
    fun setList(words: String) {
        lines.clear()
        words.lines().map { ScheduleIt.unbullet(it) }.filter { it.isNotBlank() }.forEach { lines.add(TextFieldValue(it)) }
        if (lines.isEmpty()) lines.add(TextFieldValue(""))
    }
    var rows by remember { mutableStateOf<List<ScheduleIt.Row>?>(null) }
    var reading by remember { mutableStateOf(false) }
    val brainContext = androidx.compose.ui.platform.LocalContext.current
    val brain = remember(brainContext) { com.quadrant.app.assist.DeviceBrain(brainContext) }

    fun readAll() {
        val text = listText()
        if (text.isBlank() || reading) return
        reading = true
        scope.launch {
            val read = withContext(Dispatchers.Default) { ScheduleIt.read(text, calendars, defaultReminder, tasks, events, notes) }
            rows = read
            reading = false
            // Then Quado thinks each row over (7.7.6), one at a time; a row already changed by hand is left alone.
            read.forEach { row ->
                val better = ScheduleIt.thinkOver(row, brain)
                if (better !== row) rows = rows?.map { if (it === row) better else it }
            }
        }
    }
    // Each opening starts from what was carried in, or the list left unsent last time; a list
    // handed over is read at once.
    LaunchedEffect(visible, seed, check) {
        if (!visible) return@LaunchedEffect
        if (seed.isNotBlank() || check > 0) setList(seed)
        rows = null
        if (check > 0 && seed.isNotBlank()) readAll()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motionTween(200)) + slideInVertically(motionTween(260)) { it / 6 },
        exit = fadeOut(motionTween(180)) + slideOutVertically(motionTween(200)) { it / 6 },
    ) {
        BackHandler { if (rows != null) rows = null else onClose() }
        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
                val checking = rows
                val inSpec = fadeIn(motionTween(220))
                val outSpec = fadeOut(motionTween(160))
                AnimatedContent(
                    targetState = checking != null,
                    transitionSpec = { inSpec togetherWith outSpec },
                    label = "scheduleStage",
                    modifier = Modifier.weight(1f),
                ) { inCheck ->
                    if (!inCheck) WriteStage(
                        lines = lines, reading = reading, tasks = tasks, events = events, notes = notes,
                        onClose = onClose, onSend = { readAll() }, onSay = onSay,
                    ) else CheckStage(
                        rows = rows.orEmpty(),
                        onRows = { rows = it },
                        onBack = { rows = null },
                        onClose = onClose,
                        onAdd = { val list = listText(); setList(""); onAdd(list, rows.orEmpty()) },
                        reread = { row, line -> ScheduleIt.reread(row, line, calendars, defaultReminder, tasks, events, notes) },
                        onSay = onSay,
                        context = context,
                    )
                }
            }
        }
    }
}

/**
 * The list being written: a row per line with its bullet in a margin and a hairline under it, a
 * line ending in ":" drawn as a heading. Enter starts the next row (where the cursor was, so a line
 * can be split), backspace at the start of a row joins it to the one above, and a pasted block
 * becomes one row per line. Speak it listens until Done talking, then Quado sorts what was said
 * into rows under Events:, Tasks: and Notes: ([ScheduleIt.organise]) to change before sending.
 */
@Composable
private fun WriteStage(
    lines: androidx.compose.runtime.snapshots.SnapshotStateList<TextFieldValue>,
    reading: Boolean,
    tasks: List<Task>, events: List<Event>, notes: List<Note>,
    onClose: () -> Unit,
    onSend: () -> Unit,
    onSay: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val requesters = remember { mutableStateMapOf<Int, FocusRequester>() }
    // Where the cursor goes next: a row and a place in it.
    var focusAt by remember { mutableStateOf<Pair<Int, Int>?>(if (lines.size == 1 && lines[0].text.isEmpty()) 0 to 0 else null) }
    // The row the cursor is leaving while it moves: keys typed in between belong to the new row (7.7.7).
    var leaving by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(focusAt) {
        val (i, at) = focusAt ?: return@LaunchedEffect
        // One frame, so a new row exists to take the cursor; a fixed wait let fast typing land in the row above.
        androidx.compose.runtime.withFrameNanos { }
        if (i in lines.indices) {
            lines[i] = lines[i].copy(selection = TextRange(at.coerceIn(0, lines[i].text.length)))
            runCatching { requesters[i]?.requestFocus() }
        }
        focusAt = null; leaving = null
    }
    fun change(i: Int, v: TextFieldValue) {
        val target = focusAt?.first
        if (leaving == i && target != null && target != i && target in lines.indices && !v.text.contains('\n') && v.text.length > lines[i].text.length) {
            // Typed before the cursor reached the new row: those letters go there, where the cursor is headed.
            val old = lines[i].text
            val start = v.text.commonPrefixWith(old).length
            val typed = v.text.substring(start, start + (v.text.length - old.length))
            val t = lines[target]; val at = focusAt!!.second.coerceIn(0, t.text.length)
            lines[target] = TextFieldValue(t.text.substring(0, at) + typed + t.text.substring(at), TextRange(at + typed.length))
            focusAt = target to (at + typed.length)
            return
        }
        if (!v.text.contains('\n')) { lines[i] = v; return }
        // Enter, or a pasted block: the row splits at each line, and the cursor lands where it was.
        val after = v.text.length - v.selection.end
        val parts = v.text.split('\n')
        val pasted = parts.size > 2
        val first = if (pasted) ScheduleIt.unbullet(parts.first()) else parts.first()
        lines[i] = TextFieldValue(first, TextRange(first.length))
        leaving = i
        val rest = parts.drop(1).map { if (pasted) ScheduleIt.unbullet(it) else it }
        rest.forEachIndexed { k, part -> lines.add(i + 1 + k, TextFieldValue(part)) }
        val last = i + rest.size
        focusAt = last to (lines[last].text.length - after)
    }
    fun joinUp(i: Int): Boolean {
        if (i <= 0) return false
        val above = lines[i - 1].text
        lines[i - 1] = TextFieldValue(above + lines[i].text)
        lines.removeAt(i)
        focusAt = (i - 1) to above.length
        return true
    }

    // ---- Speaking it: Quado listens until Done talking, a sentence at a time, then sorts it.
    val dictation = remember(context) { com.quadrant.app.assist.Dictation(context) }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var sorting by remember { mutableStateOf(false) }
    var askAllow by remember { mutableStateOf(false) }
    var quiet by remember { mutableStateOf(0) }
    val known by rememberUpdatedState(Triple(tasks, events, notes))
    val say by rememberUpdatedState(onSay)
    fun finish() {
        listening = false
        dictation.stop()
        val said = (heard + " " + partial).trim()
        heard = ""; partial = ""
        if (said.isBlank()) { say(ScheduleIt.sorted(emptyList())); return }
        sorting = true
        scope.launch {
            val (t, e, n) = known
            val sorted = withContext(Dispatchers.Default) { ScheduleIt.organise(said, t, e, n) }
            val merged = ScheduleIt.merge(lines.map { it.text }, sorted)
            lines.clear(); merged.forEach { lines.add(TextFieldValue(it)) }
            if (lines.isEmpty()) lines.add(TextFieldValue(""))
            sorting = false
            say(ScheduleIt.sorted(sorted))
        }
    }
    lateinit var listener: com.quadrant.app.assist.Dictation.Listener
    fun again() { scope.launch { kotlinx.coroutines.delay(200); if (listening) dictation.start(listener) } }
    val speechScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull { it.isNotBlank() }?.let {
            heard = (heard + " " + com.quadrant.core.assist.SpokenNumbers.tidy(it)).trim()
        }
        finish()
    }
    listener = remember {
        object : com.quadrant.app.assist.Dictation.Listener {
            override fun onPartial(text: String) { partial = text }
            override fun onFinal(text: String) { heard = (heard + " " + text).trim(); partial = ""; quiet = 0; if (listening) again() }
            override fun onStopped(message: String?) {
                partial = ""
                when {
                    !listening -> {}
                    dictation.needsAllow -> { listening = false; askAllow = true }
                    message != null -> { say(message); finish() }
                    // A pause between sentences ends a session; three quiet ones in a row means they're done.
                    else -> { quiet++; if (quiet >= 3) finish() else again() }
                }
            }
            override fun onUseScreen(intent: android.content.Intent) {
                if (!com.quadrant.app.assist.SpeechAccess.serviceMicAllowed(context)) { listening = false; say(com.quadrant.app.assist.SpeechAccess.askServiceMic(context)); return }
                runCatching { speechScreen.launch(intent) }.onFailure { listening = false; say("Speech isn't available just now.") }
            }
        }
    }
    fun listen() {
        focusManager.clearFocus()
        heard = ""; partial = ""; quiet = 0
        listening = true
        dictation.start(listener)
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else say(com.quadrant.app.assist.SpeechAccess.refused(context))
    }
    DisposableEffect(Unit) { onDispose { dictation.stop() } }
    if (askAllow) AllowSpeechDialog(
        onAllow = { askAllow = false; com.quadrant.app.assist.SpeechAccess.allow(); listen() },
        onDismiss = { askAllow = false },
    )

    val filled = lines.count { it.text.isNotBlank() && !ScheduleIt.isHeading(it.text) }
    val empty = lines.all { it.text.isBlank() }
    Column(Modifier.fillMaxSize()) {
        ToolHeader(Quado.NAME, ScheduleIt.TITLE, onClose, subtitle = "Your whole schedule, in one go", icon = QIcons.Calendar) {
            if (!empty) IconChip(QIcons.TrashSweep, "Clear the list", onClick = { lines.clear(); lines.add(TextFieldValue("")); requesters.clear(); focusAt = 0 to 0 })
        }
        Text(ScheduleIt.HINT_PHONE, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
                .border(1.dp, BorderColor, RoundedCornerShape(18.dp)),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                lines.forEachIndexed { i, value ->
                    ListRow(
                        value = value,
                        hint = if (i == 0 && empty) "e.g. Dentist Thursday at 3pm" else if (empty) "" else "Next thing\u2026",
                        requester = requesters.getOrPut(i) { FocusRequester() },
                        last = i == lines.lastIndex,
                        canRemove = lines.size > 1,
                        onValue = { change(i, it) },
                        onJoinUp = { joinUp(i) },
                        onRemove = { lines.removeAt(i); requesters.clear(); focusAt = (i - 1).coerceAtLeast(0).let { j -> j to lines[j].text.length } },
                    )
                }
                // How a list can look, until something is written.
                if (empty) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
                    Text("FOR EXAMPLE", color = TextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                    Spacer(Modifier.height(6.dp))
                    ScheduleIt.PLACEHOLDER.lines().forEach { l ->
                        if (ScheduleIt.isHeading(l)) Text(l, color = TextMuted, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(TextMuted))
                            Spacer(Modifier.width(10.dp))
                            Text(l, color = TextMuted, fontSize = 13.5.sp)
                        }
                    }
                }
                Text(
                    "+ Add a line", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 10.dp).clip(RoundedCornerShape(8.dp))
                        .clickable { lines.add(TextFieldValue("")); focusAt = lines.lastIndex to 0 }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            // Listening, or sorting what was said.
            AnimatedVisibility(visible = listening || sorting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().background(Surface2).padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    val pulse = if (listening && Motion.decorative) {
                        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "ear")
                        t.animateFloat(0.6f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "earPulse").value
                    } else 1f
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Accent.copy(alpha = pulse)), contentAlignment = Alignment.Center) {
                        if (sorting) QuadoOrbit(urgency = 0.5f, size = 20.dp) else Icon(QIcons.Mic, contentDescription = null, tint = OnAccent, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (sorting) ScheduleIt.SORTING else ScheduleIt.LISTENING, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        val words = (heard + " " + partial).trim()
                        if (listening && words.isNotBlank()) Text(if (words.length > 160) "\u2026" + words.takeLast(160).substringAfter(' ') else words, color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(
                if (filled == 0) ScheduleIt.EMPTY else "$filled thing${if (filled == 1) "" else "s"}",
                color = TextMuted, fontSize = 12.5.sp, modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(44.dp).clip(RoundedCornerShape(999.dp)).background(if (listening) Accent else Surface2)
                    .border(1.dp, if (listening) Color.Transparent else BorderColor, RoundedCornerShape(999.dp))
                    .clickable(enabled = !sorting) {
                        when {
                            listening -> finish()
                            !dictation.hasPermission -> mic.launch(android.Manifest.permission.RECORD_AUDIO)
                            else -> listen()
                        }
                    }
                    .padding(horizontal = 14.dp),
            ) {
                Icon(QIcons.Mic, contentDescription = null, tint = if (listening) OnAccent else Accent, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (listening) ScheduleIt.STOP else ScheduleIt.SPEAK, color = if (listening) OnAccent else TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(8.dp))
            QButton(if (reading) ScheduleIt.READING else ScheduleIt.SEND, onClick = { if (listening) finish(); onSend() }, enabled = filled > 0 && !reading && !sorting)
        }
    }
}

/** One line of the list: its bullet in the margin (none for a heading), the words, a hairline under. */
@Composable
private fun ListRow(
    value: TextFieldValue,
    hint: String,
    requester: FocusRequester,
    last: Boolean,
    canRemove: Boolean,
    onValue: (TextFieldValue) -> Unit,
    onJoinUp: () -> Boolean,
    onRemove: () -> Unit,
) {
    val heading = ScheduleIt.isHeading(value.text)
    var focused by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp)) {
            Box(Modifier.width(24.dp).padding(top = if (heading) 0.dp else 20.dp), contentAlignment = Alignment.TopCenter) {
                if (!heading) Box(Modifier.size(7.dp).clip(CircleShape).background(if (value.text.isBlank()) BorderColor else Accent))
            }
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = value,
                onValueChange = onValue,
                textStyle = TextStyle(
                    color = TextPrimary, fontFamily = LocalAppFont.current,
                    fontSize = if (heading) 16.sp else 15.5.sp, lineHeight = 22.sp,
                    fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
                ),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .weight(1f)
                    .padding(top = if (heading) 16.dp else 12.dp, bottom = 12.dp)
                    .focusRequester(requester)
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { e ->
                        e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.Backspace &&
                            value.selection.collapsed && value.selection.start == 0 && onJoinUp()
                    },
                decorationBox = { inner ->
                    Box {
                        if (value.text.isEmpty() && hint.isNotEmpty()) Text(hint, color = TextMuted, fontSize = 15.5.sp, lineHeight = 22.sp)
                        inner()
                    }
                },
            )
            if (focused && canRemove) {
                Icon(
                    QIcons.Close, contentDescription = "Remove this line", tint = TextMuted,
                    modifier = Modifier.padding(top = 10.dp).size(28.dp).clip(CircleShape).clickable(onClick = onRemove).padding(6.dp),
                )
            }
        }
        if (!last) Box(Modifier.padding(start = 42.dp, end = 14.dp).fillMaxWidth().height(1.dp).background(BorderColor.copy(alpha = 0.6f)))
    }
}

@Composable
private fun CheckStage(
    rows: List<ScheduleIt.Row>,
    onRows: (List<ScheduleIt.Row>) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    reread: (ScheduleIt.Row, String) -> ScheduleIt.Row,
    onSay: (String) -> Unit,
    context: android.content.Context,
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }
    // ---- Bringing files in: each kind read the way Settings' import reads it, then shown as rows here.
    fun nameOf(uri: android.net.Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: "a file"
    fun textOf(uri: android.net.Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { s ->
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
            while (out.size() < 4 * 1024 * 1024) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
            out.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()
    fun bring(found: List<ScheduleIt.Row>, what: String) {
        if (found.isEmpty()) { onSay("There were no $what in that file."); return }
        onRows(rows + found)
        onSay("Added ${found.size} from the file to the list. Check them over below.")
    }
    val pickTasks = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val name = nameOf(uri); val text = textOf(uri).orEmpty()
                ScheduleIt.fromTasks(com.quadrant.core.data.Importers.tasksFromFile(name, text), name)
            }
            bring(found, "tasks")
        }
    }
    val pickEvents = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val name = nameOf(uri); val text = textOf(uri).orEmpty()
                runCatching { ScheduleIt.fromEvents(com.quadrant.core.ics.Ics.read(text).events, name) }.getOrDefault(emptyList())
            }
            bring(found, "events")
        }
    }
    val pickNotes = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                uris.flatMap { uri ->
                    val name = nameOf(uri); val text = textOf(uri).orEmpty()
                    if (com.quadrant.core.data.Importers.looksBinary(name, text)) emptyList()
                    else ScheduleIt.fromNotes(com.quadrant.core.data.Importers.notesFromFile(name, text), name)
                }
            }
            bring(found, "notes")
        }
    }
    // ---- Saving out: the file is written once the person has picked where.
    var pending by remember { mutableStateOf<String?>(null) }
    fun saver(mime: String) = ActivityResultContracts.CreateDocument(mime)
    val write: (android.net.Uri?) -> Unit = { uri ->
        val body = pending
        pending = null
        if (uri != null && body != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(body.toByteArray()) } != null }.getOrDefault(false) }
            onSay(if (ok) "Saved" else "That couldn't be saved. Try another place.")
        }
    }
    val saveIcs = rememberLauncherForActivityResult(saver("text/calendar"), write)
    val saveCsv = rememberLauncherForActivityResult(saver("text/csv"), write)
    val saveMd = rememberLauncherForActivityResult(saver("text/markdown"), write)
    val saveTxt = rememberLauncherForActivityResult(saver("text/plain"), write)
    fun export(kind: String) {
        val kept = rows.filter { it.keep }
        when (kind) {
            "events" -> { pending = com.quadrant.core.ics.Ics.export(ScheduleIt.eventsOf(kept)); saveIcs.launch(ScheduleIt.fileName(kind)) }
            "tasks" -> { pending = ScheduleIt.tasksCsv(ScheduleIt.tasksOf(kept)); saveCsv.launch(ScheduleIt.fileName(kind)) }
            "notes" -> { pending = com.quadrant.core.ics.NotesFile.export(ScheduleIt.notesOf(kept)); saveMd.launch(ScheduleIt.fileName(kind)) }
            else -> { pending = ScheduleIt.asText(kept); saveTxt.launch(ScheduleIt.fileName(kind)) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ToolHeader(Quado.NAME, ScheduleIt.CHECK_TITLE, onClose, back = onBack)
        Text(ScheduleIt.summary(rows), color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
        Text(ScheduleIt.CHECK_HINT, color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.key }) { row ->
                CheckRow(
                    row = row,
                    editing = editing == row.key,
                    onToggle = { onRows(rows.map { if (it.key == row.key) it.copy(keep = !it.keep && it.proposal != null) else it }) },
                    onEdit = { editing = row.key },
                    onDone = { line ->
                        editing = null
                        if (line.trim() != row.line) onRows(rows.map { if (it.key == row.key) reread(row, line) else it })
                    },
                )
            }
            item { Spacer(Modifier.height(6.dp)) }
        }
        // Files in and out, right where the list is checked (the user: so nothing is missed).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            var importOpen by remember { mutableStateOf(false) }
            var exportOpen by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f)) {
                FileButton(QIcons.Download, ScheduleIt.IMPORT) { importOpen = true }
                QMenu(expanded = importOpen, onDismissRequest = { importOpen = false }) {
                    ScheduleIt.IMPORTS.forEach { (kind, words) ->
                        QMenuItem(words.first, sub = words.second, maxLines = 2, icon = when (kind) { "events" -> QIcons.Event; "notes" -> QIcons.Note; else -> QIcons.Checklist }, onClick = {
                            importOpen = false
                            when (kind) {
                                "tasks" -> pickTasks.launch(arrayOf("*/*"))
                                "events" -> pickEvents.launch(arrayOf("text/calendar", "text/x-vcalendar", "application/ics", "*/*"))
                                else -> pickNotes.launch(arrayOf("*/*"))
                            }
                        })
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                FileButton(QIcons.Upload, ScheduleIt.EXPORT, enabled = rows.any { it.proposal != null }) { exportOpen = true }
                QMenu(expanded = exportOpen, onDismissRequest = { exportOpen = false }) {
                    ScheduleIt.exports(rows.filter { it.keep }).forEach { (kind, label) ->
                        QMenuItem(label, icon = when (kind) { "events" -> QIcons.Event; "tasks" -> QIcons.Checklist; "notes" -> QIcons.Note; else -> QIcons.ListBullets }, onClick = { exportOpen = false; export(kind) })
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            QButton(ScheduleIt.BACK, onClick = onBack, primary = false)
            val count = rows.count { it.keep && it.proposal != null }
            QButton(ScheduleIt.addLabel(rows), onClick = onAdd, enabled = count > 0, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun FileButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) TextSecondary else TextMuted, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (enabled) TextPrimary else TextMuted, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(4.dp))
        Icon(QIcons.ExpandMore, contentDescription = null, tint = TextMuted, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun CheckRow(row: ScheduleIt.Row, editing: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    val s = row.proposal?.suggestion
    val (icon, tint, kind) = when (s) {
        is Suggestion.NewEvent -> Triple(QIcons.Event, eventTint(s.event.color), "Event")
        is Suggestion.NewTask -> Triple(QIcons.Matrix, taskTint(s.task.color, s.task.quadrant), "Task")
        is Suggestion.NewNote -> Triple(QIcons.Note, Accent, "Note")
        null -> Triple(QIcons.Help, TextMuted, "Not read")
        else -> Triple(QIcons.Edit, Accent, "Change")
    }
    val on = row.keep && s != null
    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1)
            .border(1.dp, if (row.note != null && s == null) Accent.copy(alpha = 0.5f) else BorderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp).animateContentSize(motionTween(200)),
    ) {
        // Keep or leave out.
        Box(
            Modifier.padding(top = 1.dp).size(24.dp).clip(CircleShape)
                .background(if (on) Accent else Color.Transparent)
                .border(1.5.dp, if (on) Accent else BorderColor, CircleShape)
                .clickable(enabled = s != null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(QIcons.Check, contentDescription = "Leave this out", tint = OnAccent, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(12.dp))
        // While its words are being changed the row has no tap of its own: a disabled clickable
        // around the box kept it from ever taking focus (the keyboard never came up).
        Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).then(if (editing) Modifier else Modifier.clickable(onClick = onEdit))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(kind.uppercase(), color = tint, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                s?.title ?: row.line, color = if (on || s == null) TextPrimary else TextMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp,
                textDecoration = if (!on && s != null) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            row.proposal?.details?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp) }
            row.note?.let { Text(it, color = Accent, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp)) }
            if (editing) {
                var value by remember(row.key) { mutableStateOf(TextFieldValue(row.line, TextRange(row.line.length))) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { focus.requestFocus() } }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    BasicTextField(
                        // Enter finishes the line, from a keyboard that sends it as text as well as from Done.
                        value = value, onValueChange = { if (it.text.contains('\n')) onDone(it.text.replace("\n", " ").trim()) else value = it },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 14.5.sp, fontFamily = LocalAppFont.current),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
                        keyboardActions = KeyboardActions(onDone = { onDone(value.text) }),
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Surface2)
                            .border(1.dp, Accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 9.dp).focusRequester(focus),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Done", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDone(value.text) }.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            } else {
                Text(
                    if (row.file != null) "From ${row.file}" else "From “${row.line}”",
                    color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
