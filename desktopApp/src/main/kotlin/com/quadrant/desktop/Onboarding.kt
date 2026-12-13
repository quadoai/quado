package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Settings
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.time.*

/**
 * The first run, in the same eight short steps as the phone: a name, the look, the layout, the
 * views, Quado, anything to bring in, reminders with the privacy promise, and the plan. Each step
 * says one thing in one line and shows the choice instead of describing it; none needs a scroll
 * in an ordinary window (a small one still scrolls rather than clipping). There is no Skip (the
 * user asked for it to go); every step has its own way on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Onboarding(state: AppState, settings: Settings, startAt: Int = 0, onDone: () -> Unit) {
    var step by remember { mutableStateOf(startAt) }
    var name by remember { mutableStateOf(settings.userName) }
    var lastName by remember { mutableStateOf(settings.userLastName) }
    // A first name is the one thing onboarding needs.
    val nameMissing = name.isBlank()
    fun set(block: (Settings) -> Settings) = state.run { state.content.editSettings(block) }
    val last = STEP_NAMES.lastIndex
    fun finish() {
        set { it.copy(onboarded = true, userName = name.trim(), userLastName = lastName.trim(), seenVersion = com.quadrant.core.data.WhatsNew.current) }
        // A quiet end: onboarding fades out and the tour fades in.
        state.sound(Sound.WELCOME)
        onDone()
    }
    fun go(to: Int) {
        if (step == 0) set { it.copy(userName = name.trim(), userLastName = lastName.trim()) }
        step = to
    }

    Box(Modifier.fillMaxSize().background(AppBg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxHeight().widthIn(max = 640.dp).padding(horizontal = 30.dp, vertical = 24.dp),
        ) {
            // Where you are: one segment per step and the step's name.
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(last + 1) { i ->
                    val fill by animateFloatAsState(if (i <= step) 1f else 0f, motionTween(320))
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Surface3)) {
                        Box(Modifier.fillMaxWidth(fill).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Accent))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(STEP_NAMES[step], color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            }
            // The step itself; it only scrolls if the window is short.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Spacer(Modifier.height(18.dp))
                val dir = motionDuration(300)
                androidx.compose.animation.AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        val forward = targetState > initialState
                        if (dir <= 0) {
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) togetherWith
                                androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap())
                        } else {
                            (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(dir)) { w -> if (forward) w / 4 else -w / 4 } +
                                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(dir))) togetherWith
                                (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(dir)) { w -> if (forward) -w / 4 else w / 4 } +
                                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(dir / 2)))
                        }
                    },
                ) { page ->
                    // Every step arrives a piece at a time: title, line, then each block.
                    RiseColumn(Modifier.fillMaxWidth()) {
                        when (page) {
                            0 -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    QuadrantLogo(30.dp, animate = true)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Quado", color = TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                }
                                Spacer(Modifier.height(26.dp))
                                Step("What should Quado call you?", "Any name works. It never leaves this computer.")
                                Field(name, { name = it.take(40) }, placeholder = "First name", modifier = Modifier.fillMaxWidth(), onEnter = { if (name.isNotBlank()) go(1) })
                                Spacer(Modifier.height(8.dp))
                                Field(lastName, { lastName = it.take(40) }, placeholder = "Last name (optional)", modifier = Modifier.fillMaxWidth(), onEnter = { if (name.isNotBlank()) go(1) })
                                Spacer(Modifier.height(14.dp))
                                QuadoGreeting(name, textSize = 13.5f)
                            }
                            1 -> {
                                Step("Moving from another app?", "Bring what you have, or just tell Quado how your week goes. Read on this computer; nothing comes in until you say yes.")
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ImportCard("Explain your schedule", "Type or paste your week and I put each thing in its place", listOf(com.quadrant.core.assist.ScheduleIt.TITLE to "schedule"), state)
                                    ImportCard("Tasks", "Todoist, TickTick, Google Tasks or a list on paper", listOf("From an app" to "task-file", "Picture" to "task-picture"), state)
                                    ImportCard("Notes", "Markdown, Keep, Evernote or a photographed page", listOf("Files" to "note-file", "Picture" to "note-picture"), state)
                                    ImportCard("Calendar", "An .ics from Google, Apple, Outlook or Proton", listOf("Calendar file" to "calendar"), state)
                                    MoveGuidesInline(state)
                                }
                            }
                            2 -> {
                                Step("Make it yours", "Everything changes as you click, so you can see it.")
                                Label("Theme")
                                ThemePicker(ThemeMode.fromKey(settings.themeMode), AppPalette.fromKey(settings.palette), { m -> set { it.copy(themeMode = m.key) } }, modifier = Modifier.fillMaxWidth().widthIn(max = 470.dp))
                                Spacer(Modifier.height(18.dp))
                                Label("Accent")
                                // Black and white and black and silver draw in their own ink (7.7.6): no accent to pick.
                                val ink = ThemeMode.fromKey(settings.themeMode)
                                Row(Modifier.alpha(if (ink.fixedAccent) 0.3f else 1f).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                    AppPalette.entries.forEach { p ->
                                        val c = Color(if (IsDarkTheme) p.darkAccent else p.lightAccent)
                                        Box(
                                            Modifier.chosenMark(settings.palette == p.key, c).size(28.dp).drawnOutline(settings.palette == p.key, CircleShape, c, outset = 3.5.dp).clip(CircleShape).background(c)
                                                .border(1.dp, BorderColor, CircleShape)
                                                .pointerHoverIcon(if (ink.fixedAccent) androidx.compose.ui.input.pointer.PointerIcon.Default else androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                                .clickable(enabled = !ink.fixedAccent) { set { it.copy(palette = p.key) } },
                                        )
                                    }
                                }
                                ink.accentNote?.let { Text(it, color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                                Spacer(Modifier.height(18.dp))
                                Label("Size")
                                val sizes = listOf(0.9f, 1f, 1.15f, 1.3f, 1.5f, 1.75f, 2f)
                                SegmentedBar(sizes.map { Seg("${(it * 100).toInt()}%") }, sizes.indexOfFirst { kotlin.math.abs(settings.uiScale - it) < 0.01f }, { i -> set { it.copy(uiScale = sizes[i]) } }, scroll = false)
                                Spacer(Modifier.height(18.dp))
                                // The choices on a real row, so they can be judged together.
                                Card(Modifier.fillMaxWidth(), padding = 14) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(20.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Text("✓", color = contrastOn(Accent), fontSize = 11.sp) }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text("Hand in the essay", color = TextPrimary, fontSize = 13.5.sp)
                                            Text("Friday at 5 PM", color = TextMuted, fontSize = 11.5.sp)
                                        }
                                        Marker("Do first", color = Accent)
                                    }
                                }
                            }
                            3 -> {
                                var notes by remember { mutableStateOf(false) }
                                Step("How things look", "A starting layout for the calendar and your notes. Both switch any time.")
                                SegmentedBar(listOf(Seg("Calendar"), Seg("Notes")), if (notes) 1 else 0, { notes = it == 1 }, Modifier.width(260.dp))
                                Spacer(Modifier.height(12.dp))
                                if (notes) NotesPreview(NotesView.fromKey(settings.notesView)) else CalendarPreview(CalendarView.fromKey(settings.calendarView))
                                Spacer(Modifier.height(12.dp))
                                if (notes) SegmentedBar(NotesView.entries.map { Seg(it.label) }, NotesView.entries.indexOf(NotesView.fromKey(settings.notesView)), { i -> set { it.copy(notesView = NotesView.entries[i].key) } })
                                else SegmentedBar(CalendarView.entries.map { Seg(it.label) }, CalendarView.entries.indexOfFirst { it.key == settings.calendarView }, { i -> set { it.copy(calendarView = CalendarView.entries[i].key) } })
                            }
                            4 -> {
                                Step("Meet Quado", "Say what you need the way you'd say it. Quado does the rest, and it all has an Undo.")
                                QuadoDemo(Modifier.fillMaxWidth())
                                Spacer(Modifier.height(16.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Point("Tasks, events and notes", "From one sentence, or a whole list at once")
                                    Point("Listens and writes it up", "Voice notes, meetings, lectures, your journal")
                                    Point("Runs the app", "Changes settings and answers how anything works")
                                }
                            }
                            5 -> {
                                Step("Shall I remind you?", "Before tasks are due and events start, while Quado is open.")
                                Card(Modifier.fillMaxWidth(), padding = 16) {
                                    Column {
                                        Toggle("Notify me", "Tasks, events, and when a focus session ends.", settings.notificationsEnabled) { v -> set { it.copy(notificationsEnabled = v) } }
                                        Spacer(Modifier.height(8.dp))
                                        Label("How much notice, to start with")
                                        DefaultReminderChoice(settings.defaultReminderMin) { v -> set { it.copy(defaultReminderMin = v) } }
                                    }
                                }
                                Spacer(Modifier.height(22.dp))
                                Label("Private by design")
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Point("Everything stays on this computer", "Tasks, notes, files, and what you tell Quado")
                                    Point("No sign up, no tracking", "No analytics, no ads, none of your things sent to us")
                                    Point("Sync only if you want it", "Between your own devices, sealed with your passcode")
                                }
                            }
                            else -> PlanStep(state, settings) { block -> set(block) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            // One action bar, in the same place on every step: back on the left, the way on at the right.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) Chip("Back") { step-- }
                Spacer(Modifier.weight(1f))
                val freeYet = com.quadrant.core.licence.Keys.licenceOf(settings.licenceKey) == null
                Btn(if (step == last) (if (freeYet) "Continue with Free" else "Start") else "Continue", enabled = !(step == 0 && nameMissing)) {
                    if (step == last) finish() else go(step + 1)
                }
            }
        }
    }
}

/** What each step is, for the line at the top: one name per step, the same as the phone's. */
// Coming from another app comes second (7.21.2, the user: the whole point is people moving in), as on the phone.
private val STEP_NAMES = listOf("You", "Moving in", "Look", "Views", "Quado", "Reminders", "Your plan")

@Composable
private fun Step(title: String, blurb: String) {
    Text(title, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    if (blurb.isNotBlank()) {
        Spacer(Modifier.height(5.dp))
        Text(blurb, color = TextSecondary, fontSize = 13.sp)
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, color = TextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 7.dp))
}

/** A title and one short line, behind an accent mark: the steps' list item. */
@Composable
private fun Point(title: String, line: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(line, color = TextMuted, fontSize = 12.sp)
        }
    }
}

/**
 * How to move from the big apps (7.21.2), as on the phone, but inline: overlays must not open during onboarding (7.8.2).
 * Also used by the Bring things in overlay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoveGuidesInline(state: AppState) {
    var shown by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<com.quadrant.core.data.MoveGuides.Guide?>(null) }
    Text(
        if (shown) "Hide the guides" else "How to move from Todoist, Notion, Google and others  ›", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clickable { shown = !shown; open = null }.padding(vertical = 4.dp),
    )
    if (!shown) return
    Card(Modifier.fillMaxWidth(), padding = 14) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val g = open
            if (g == null) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.quadrant.core.data.MoveGuides.all.forEach { guide -> Chip(guide.app) { open = guide } }
                }
            } else {
                Text("Moving from ${g.app}", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                g.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", color = TextSecondary, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (g.source != "linked") Btn(g.button) { Imports.start(state, g.source) }
                    Chip("All apps") { open = null }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportCard(title: String, line: String, ways: List<Pair<String, String>>, state: AppState) {
    Card(Modifier.fillMaxWidth(), padding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(line, color = TextMuted, fontSize = 11.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ways.forEach { (label, kind) -> Chip(label) { Imports.start(state, kind) } }
            }
        }
    }
}

/**
 * The plans as three tiles, the picked one's few lines under them, and a key box that opens only
 * when asked for. Nobody has to buy anything: "Continue with Free" is always there.
 */
@Composable
private fun PlanStep(state: AppState, settings: Settings, set: ((Settings) -> Settings) -> Unit) {
    val current = com.quadrant.core.licence.Keys.licenceOf(settings.licenceKey)
    val mine = current?.tier ?: com.quadrant.core.data.Plan.FREE
    var picked by remember(mine) { mutableStateOf(mine) }
    var keyOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    fun open(link: String, missing: String) {
        if (link.isBlank()) message = missing
        else runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(link)) }.onFailure { message = "No browser to open that with" }
    }
    fun apply(key: String) {
        when (val r = com.quadrant.core.licence.Keys.check(key)) {
            is com.quadrant.core.licence.KeyResult.Good -> { set { it.copy(licenceKey = key) }; state.sound(Sound.DONE); message = "${r.licence.tier.label} unlocked."; AccountDesk.keyTyped(state) }
            is com.quadrant.core.licence.KeyResult.Bad -> message = r.reason
            com.quadrant.core.licence.KeyResult.Empty -> message = "Paste a key first."
        }
    }
    Step("Pick your plan", "Free is the whole planner, for good. Change your mind any time in Settings.")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        com.quadrant.core.data.Plan.entries.forEach { plan ->
            PlanCard(plan, mine, picked = plan == picked, modifier = Modifier.weight(1f).fillMaxHeight().chosenMark(plan == picked, Accent).pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)) {
                picked = plan; message = null
            }
        }
    }
    if (picked != com.quadrant.core.data.Plan.FREE && picked != mine) {
        Spacer(Modifier.height(10.dp))
        BuyButtons(state, picked, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(10.dp))
    Text(com.quadrant.core.data.Plan.PROMISE, color = TextSecondary, fontSize = 12.sp)
    Text(com.quadrant.core.data.Plan.WEB_WHY, color = TextMuted, fontSize = 11.sp)
    Spacer(Modifier.height(12.dp))
    when {
        current != null -> Text("${current.tier.label} is unlocked.", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        !keyOpen -> Chip("I have a key") { keyOpen = true }
        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(draft, { draft = it.trim(); message = null }, placeholder = "Paste your key", modifier = Modifier.weight(1f), onEnter = { apply(draft) })
            Chip("Use") { apply(draft) }
            Chip("Open a key file") {
                Attachments.choose("Open your key", emptyList()).firstOrNull()?.let { f ->
                    val text = runCatching { f.readText() }.getOrDefault("")
                    apply(text.lines().map { it.trim() }.firstOrNull { it.startsWith("QD1.") } ?: text.trim())
                }
            }
        }
    }
    message?.let { Text(it, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
    Spacer(Modifier.height(12.dp))
    // The phone, in one line: the same key covers it.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("One key covers your phone too.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Chip("Get Quado for Android") { open(com.quadrant.core.licence.Links.PLAY, "Quado for Android is on its way.") }
    }
}

/**
 * The sections as four tiles in their order: drag one sideways to move it, click to hide or show
 * it (two at least). The phone's onboarding has the same tiles, and the same motion (7.5.2): the
 * order is kept here while a tile is held and handed up once on release, every tile glides to its
 * slot, and the held one glides from under the pointer into its place.
 */
@Composable
private fun TabArranger(order: List<com.quadrant.core.data.NavTab>, onOrder: (List<com.quadrant.core.data.NavTab>) -> Unit) {
    val all = com.quadrant.core.data.NavTab.entries
    var mine by remember { mutableStateOf(order) }
    // Hidden tiles stay where they were on a tap; a drag tidies them to the end (7.18.3, as on the phone).
    fun tidy(shown: List<com.quadrant.core.data.NavTab>) = shown + all.filter { it !in shown }
    var rowOrder by remember { mutableStateOf(tidy(order)) }
    androidx.compose.runtime.LaunchedEffect(order) { mine = order; if (rowOrder.filter { it in order } != order) rowOrder = tidy(order) }
    val latest by rememberUpdatedState(mine)
    // Where a held tile started, hidden tiles counted, so it never jumps when the drag begins (7.18.3 review).
    var liftFrom by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf<com.quadrant.core.data.NavTab?>(null) }
    var offset by remember { mutableStateOf(0f) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val tile = (maxWidth - gap * 3) / 4
        val step = with(androidx.compose.ui.platform.LocalDensity.current) { (tile + gap).toPx() }
        val held = dragging
        val from = held?.let { mine.indexOf(it) } ?: -1
        val to = if (held == null || from < 0) -1 else (from + kotlin.math.round(offset / step).toInt()).coerceIn(0, mine.lastIndex)
        val live = if (from >= 0 && to != from) mine.toMutableList().apply { add(to, removeAt(from)) } else mine
        val row = if (held != null) tidy(live) else rowOrder
        Box(Modifier.fillMaxWidth()) {
            row.forEachIndexed { slot, t ->
                key(t) {
                    val shown = t in mine
                    val lifted = held == t
                    var x by remember { mutableStateOf(slot * step) }
                    androidx.compose.runtime.LaunchedEffect(slot, lifted, step) {
                        if (!lifted) androidx.compose.animation.core.animate(x, slot * step, animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) { v, _ -> x = v }
                    }
                    val lift by androidx.compose.animation.core.animateFloatAsState(if (lifted) 1f else 0f, androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMedium))
                    val dim by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0.45f, motionTween(220))
                    val tint = if (t == com.quadrant.core.data.NavTab.QUADO) Accent else navHue(t)
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(tile)
                            .zIndex(if (lifted) 2f else if (lift > 0f) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (lifted) liftFrom + offset else x
                                alpha = dim
                                scaleX = 1f + 0.05f * lift; scaleY = scaleX
                                shadowElevation = 10f * lift
                                this.shape = shape
                            }
                            .drawnOutline(shown, shape, tint, 1.6.dp)
                            .clip(shape)
                            // A solid base under the tint, or the lifted tile's shadow shows through it.
                            .background(AppBg)
                            .background(eased(if (shown) Accent.copy(alpha = 0.12f) else Surface2))
                            .border(1.dp, BorderColor, shape)
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                            .pointerInput(t, shown) {
                                if (!shown) return@pointerInput
                                detectHorizontalDragGestures(
                                    onDragStart = { liftFrom = rowOrder.indexOf(t) * step; dragging = t; offset = 0f },
                                    onDragEnd = {
                                        val cur = latest
                                        val i = cur.indexOf(t)
                                        val j = (i + kotlin.math.round(offset / step).toInt()).coerceIn(0, cur.lastIndex)
                                        val next = if (i >= 0 && j != i) cur.toMutableList().apply { add(j, removeAt(i)) } else cur
                                        x = liftFrom + offset
                                        dragging = null; offset = 0f
                                        rowOrder = tidy(next)
                                        if (next != cur) { mine = next; onOrder(next) }
                                    },
                                    onDragCancel = { x = liftFrom + offset; dragging = null; offset = 0f; rowOrder = tidy(latest) },
                                ) { change, dx ->
                                    change.consume()
                                    val i = latest.indexOf(t)
                                    offset = (offset + dx).coerceIn(-i * step - step / 3, (latest.lastIndex - i) * step + step / 3)
                                }
                            }
                            .clickable {
                                val next = if (shown && mine.size > 2) mine - t else if (!shown) rowOrder.filter { it in mine || it == t } else return@clickable
                                mine = next; onOrder(next)
                            }
                            .padding(vertical = 10.dp),
                    ) {
                        if (t == com.quadrant.core.data.NavTab.QUADO) QuadrantLogo(16.dp)
                        else androidx.compose.material3.Icon(navIcon(t), contentDescription = null, tint = if (shown) tint else TextMuted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(t.label, color = if (shown) TextPrimary else TextMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text(if (shown) "${live.indexOf(t) + 1}" else "Hidden", color = TextMuted, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}

/** A small, real-looking rendering of the chosen calendar, so the choice is visible. */
@Composable
private fun CalendarPreview(view: CalendarView) {
    Card(Modifier.fillMaxWidth().height(300.dp), padding = 14) {
        when (view) {
            CalendarView.AGENDA -> Column {
                listOf("Today" to listOf("09:00 Standup", "13:00 Lecture"), "Tomorrow" to listOf("07:00 Gym")).forEach { (day, rows) ->
                    Text(day, color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    rows.forEach { Text(it, color = TextSecondary, fontSize = 14.9.sp, modifier = Modifier.padding(start = 6.dp, top = 2.dp)) }
                    Spacer(Modifier.height(7.dp))
                }
            }
            CalendarView.DETAILED -> Column {
                Row {
                    listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, color = TextMuted, fontSize = 12.2.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center) }
                }
                repeat(4) { r ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                        repeat(7) { c ->
                            Box(Modifier.weight(1f).height(31.dp).padding(1.dp).clip(RoundedCornerShape(4.dp)).background(if ((r + c) % 4 == 0) Accent.copy(alpha = 0.35f) else Surface2))
                        }
                    }
                }
            }
            else -> Column {
                repeat(4) { r ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                        repeat(7) { c ->
                            Column(Modifier.weight(1f).height(39.dp).padding(1.dp).clip(RoundedCornerShape(5.dp)).background(Surface2).padding(2.dp)) {
                                Text("${r * 7 + c + 1}", color = TextMuted, fontSize = 9.5.sp)
                                if (view == CalendarView.STACKED && (r + c) % 3 == 0) {
                                    Text("Gym", color = Accent, fontSize = 9.5.sp)
                                } else if ((r + c) % 3 == 0) {
                                    Box(Modifier.size(3.dp).clip(CircleShape).background(Accent))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesPreview(view: NotesView) {
    Card(Modifier.fillMaxWidth().height(300.dp), padding = 14) {
        when (view) {
            NotesView.BOXES, NotesView.STACKED -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { i ->
                    Column(Modifier.weight(1f).height(143.dp).clip(RoundedCornerShape(8.dp)).background(Surface2).padding(7.dp)) {
                        Text(listOf("Reading list", "Recipe", "Ideas")[i], color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(5.dp))
                        repeat(3) { Box(Modifier.fillMaxWidth().height(5.dp).padding(vertical = 1.dp).background(Surface3)) }
                    }
                }
            }
            else -> Column {
                repeat(4) { i ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
                        Spacer(Modifier.width(7.dp))
                        Text(listOf("Reading list", "Recipe", "Ideas", "Shopping")[i], color = TextSecondary, fontSize = 14.2.sp)
                    }
                }
            }
        }
    }
}

/**
 * The tour, given by Quado, exactly as on the phone.
 *
 * Being told how a matrix works is not the same as watching something land in it, so each
 * step makes the thing it is describing — a task in Do first, two events on the calendar, a
 * note with a checklist — out of the same examples the phone uses, and the last thing the
 * tour does, finished or skipped, is take every one of them away again.
 */
@Composable
fun Tour(state: AppState, onDone: () -> Unit) {
    val today = remember { kotlinx.datetime.LocalDate.now() }
    var step by remember { mutableStateOf(0) }

    data class Stop(
        val pane: Pane,
        val title: String,
        /** What the card says, a point at a time (the user: blocks of text didn't look good). */
        val points: List<String>,
        /** The step where the person asks Quado things of their own ([com.quadrant.core.data.TourPractice]). */
        val practice: Boolean = false,
        /** The step that holds a sample's menu open, to show right click (7.2.0). */
        val hold: Boolean = false,
        // Last, so a step's example can follow it as a trailing lambda.
        val show: (suspend () -> Unit)? = null,
    )

    val steps = remember {
        listOf(
            Stop(
                Pane.MATRIX, "Let me show you around",
                listOf(
                    "The four boxes sort tasks by two questions: is it urgent, and is it important?",
                    "Watch: four of mine are landing now, one in each box.",
                    "A task I make without being told how urgent it is waits in To sort, above the boxes.",
                    "These are only examples. I take them all back at the end.",
                ),
            ) { state.content.addDemo(tasks = com.quadrant.core.data.TourDemo.tasks(today)) },
            Stop(
                Pane.MATRIX, "Straight into a box",
                listOf(
                    "Type into any box and press Enter. It lands there, no editor needed.",
                    "That is “Water the plants” arriving in Do first just now.",
                    "The ⋯ beside a task moves it, puts it off, or opens it in full.",
                ),
            ) { state.content.addDemo(tasks = listOf(com.quadrant.core.data.TourDemo.quickAdd())) },
            Stop(
                Pane.MATRIX, "Right click anything",
                listOf(
                    "Right click a task, an event or a note to change it, or use its ⋯.",
                    "This one of mine has its menu open: ask me about it, open it, move it, put it off or delete it.",
                    "Try it on yours after the tour.",
                ),
                hold = true,
            ),
            Stop(
                Pane.MATRIX, "Your to do list",
                listOf(
                    "The List button flips to your to do list: the same tasks that wait in To sort.",
                    "Things you add there stay out of the matrix.",
                    "The ⋯ places any of them in a box when you're ready.",
                ),
            ),
            Stop(
                Pane.CALENDAR, "Your calendar, four ways",
                listOf(
                    "Agenda, stacked, compact or a week on a grid. Pick whichever suits the week.",
                    "I have put two on for you: coffee tomorrow, and the gym every Monday and Thursday.",
                ),
            ) { state.content.addDemo(events = com.quadrant.core.data.TourDemo.events(today)) },
            Stop(
                Pane.NOTES, "Notes that stay put",
                listOf(
                    "Checklists, pictures at the size you want them, PDFs and drawings live inside a note.",
                    "Voice notes, PDFs, pictures and files each get their own shelf under Kinds.",
                    "Drag a note to reorder. The ⋯ pins, colours or files it.",
                    "That one is mine. Open it and the boxes tick off.",
                ),
            ) { state.content.addDemo(notes = listOf(com.quadrant.core.data.TourDemo.note())) },
            Stop(
                Pane.SEARCH, "Search",
                listOf(
                    "I search every note, tag and folder at once.",
                    "I can keep a search you come back to.",
                ),
            ),
            Stop(
                Pane.QUADO, "Just say it",
                listOf(
                    "This is me. Say it the way you would out loud.",
                    "“School every Wednesday and Thursday 1:30 to 2:30 for four weeks” and I make it.",
                    "If something is unclear, I ask.",
                ),
            ),
            Stop(
                Pane.QUADO, "Bring your whole schedule",
                listOf(
                    "Coming from another app? Click Schedule it, over my box.",
                    "Type or paste everything, one thing per line. Days can be headings, like “Monday:”.",
                    "I sort it into tasks, events and notes, and you check it over before anything goes in.",
                ),
            ),
            Stop(
                Pane.QUADO, "Your turn",
                listOf(
                    "Ask me three things in my box at the bottom.",
                    "Pick what you want to do and I show you how to say it.",
                    "Change the words to your own, then press Enter. I put it all back after the tour.",
                ),
                practice = true,
            ),
            Stop(
                Pane.QUADO, "My bigger tools",
                listOf(
                    "Tools, at the top middle, holds the rest of me.",
                    "Voice notes, meetings, lectures and your journal write themselves up.",
                    "A brain dump sorts everything you say into the right places.",
                    "Plan my day fits your tasks around your events, and Make it mine sets the app up your way.",
                ),
            ),
            Stop(
                Pane.QUADO, "I work the app too",
                listOf(
                    "I can change any setting and open any screen.",
                    "Try “switch to dark mode”, “make the text bigger” or “open Completed”.",
                    "Every change has an Undo.",
                    "Ask me how anything works, too.",
                ),
            ),
            Stop(
                Pane.QUADO, "I stay on this computer",
                listOf(
                    "I run entirely on this machine.",
                    "Nothing you tell me leaves it.",
                    "With Plus, every chat with me is kept here, to reopen and search.",
                ),
            ),
            Stop(
                Pane.SETTINGS, "Last one",
                listOf(
                    "Themes (black and white, black and silver too), the typeface, sounds, reminders and backups.",
                    "The file on this computer where all of it lives.",
                    "Your User ID is under Account, and Sync joins your other devices to it.",
                ),
            ),
        )
    }

    // Where the tour is going ([step]) and the step on screen ([at]). The card fades out still
    // saying what it said, the pane changes behind it, and the next card fades in once the pane
    // has arrived (7.0.5, the user: the next card showed before the move, and it went too fast).
    var at by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    val stop = steps[at.coerceIn(steps.indices)]

    // Each step makes its example as it arrives — once. Stepping back and forward again
    // must not put a second copy of the same task on the board.
    fun clearExamples() = state.run {
        com.quadrant.core.data.TourDemo.ids().forEach { id ->
            state.content.deleteTaskForever(id)
            state.content.deleteEventForever(id)
            state.content.deleteNoteForever(id)
        }
    }
    val made = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
    androidx.compose.runtime.LaunchedEffect(step) {
        val first = made.isEmpty() && !shown
        if (!first) { shown = false; kotlinx.coroutines.delay(300) }
        // A tour cut short by the app being closed never got to tidy up, so the first step
        // does that before it puts anything out.
        if (first) { state.tourTries = 0; clearExamples().join() }
        val from = steps[at].pane
        at = step
        val next = steps[step]
        state.pane = next.pane
        state.tourPracticing = next.practice
        state.tourHold = null
        kotlinx.coroutines.delay(if (first || from != next.pane) 520 else 200)
        shown = true
        // The menu opens a beat after the card, as a click would open it.
        if (next.hold) { kotlinx.coroutines.delay(360); state.tourHold = com.quadrant.core.data.TourDemo.HOLD_ID }
        if (step !in made) {
            made.add(step)
            kotlinx.coroutines.delay(460)
            next.show?.invoke()
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { state.tourPracticing = false; state.tourHold = null; state.tourCardBottom = 0f } }

    fun finish() {
        clearExamples()
        // What the practice asks made goes too; an answer still on its way is tidied when it lands.
        if (state.tourAwaiting > 0) state.tourTidyLate = true
        state.tidyTour()
        state.tourPracticing = false
        onDone()
    }

    val tries = state.tourTries
    val fade by androidx.compose.animation.core.animateFloatAsState(
        if (shown) 1f else 0f,
        androidx.compose.animation.core.tween(if (shown) 460 else 300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "tourCard",
    )
    Box(Modifier.fillMaxSize()) {
        Row(
            // Practising, the card sits at the top and wider: Quado's box is at the bottom.
            Modifier.align(if (stop.practice) Alignment.TopCenter else Alignment.BottomStart)
                .padding(start = if (stop.practice) 0.dp else 210.dp, top = if (stop.practice) 18.dp else 0.dp, bottom = 26.dp)
                .graphicsLayer { alpha = fade; translationY = (1f - fade) * (if (stop.practice) -14f else 14f) }
                .onGloballyPositioned { if (stop.practice) state.tourCardBottom = it.boundsInWindow().bottom }
                .widthIn(max = if (stop.practice) 760.dp else 470.dp)
                .clip(RoundedCornerShape(16.dp)).background(Surface1)
                .border(1.dp, BorderAccent, RoundedCornerShape(16.dp)).padding(16.dp),
        ) {
            // Quado is the one talking, so Quado is on the card.
            QuadoMark(spread = 1f, size = 30.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stop.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(9.dp))
                TourPoints(stop.points, key = at, on = shown)
                if (stop.practice) PracticeBox(tries) { state.quadoDraft = it }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${at + 1} of ${steps.size}", color = TextMuted, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    if (at > 0) { Chip("Back") { if (shown) step = at - 1 }; Spacer(Modifier.width(8.dp)) }
                    Chip("Skip") { finish() }
                    Spacer(Modifier.width(8.dp))
                    // The practice stop holds Next until its three asks are in (the user, 7.0.2); Skip still leaves.
                    val locked = stop.practice && tries < com.quadrant.core.data.TourPractice.TRIES
                    Btn(if (at == steps.lastIndex) "Done" else "Next", enabled = !locked) {
                        when {
                            locked || !shown -> Unit
                            at == steps.lastIndex -> finish()
                            else -> step = at + 1
                        }
                    }
                }
            }
        }
    }
}

/**
 * The card's points, arriving one after another once the card is up: each dot pops in from
 * nothing and its words slide in beside it, as on the phone. A new step starts them over; the
 * card fading out keeps them, so it leaves still saying what it said.
 */
@Composable
private fun TourPoints(points: List<String>, key: Int, on: Boolean) {
    val moving = Motion.essential
    val slide = if (Motion.decorative) 12.dp else 0.dp
    val shown = remember(key, points) { points.map { androidx.compose.animation.core.Animatable(0f) } }
    androidx.compose.runtime.LaunchedEffect(key, on) {
        if (!on) return@LaunchedEffect
        if (!moving) { shown.forEach { it.snapTo(1f) }; return@LaunchedEffect }
        shown.forEachIndexed { i, a ->
            launch {
                kotlinx.coroutines.delay(TOUR_POINT_FIRST_MS + i * TOUR_POINT_GAP_MS)
                a.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 300f))
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        points.forEachIndexed { i, point ->
            val a = shown.getOrNull(i) ?: return@forEachIndexed
            Row(
                Modifier.graphicsLayer {
                    val v = a.value
                    alpha = v.coerceIn(0f, 1f)
                    translationX = (1f - v) * slide.toPx()
                },
            ) {
                Box(
                    Modifier.padding(top = 6.dp).size(6.dp)
                        .graphicsLayer { val v = a.value; scaleX = v; scaleY = v }
                        .clip(CircleShape).background(Accent),
                )
                Spacer(Modifier.width(9.dp))
                Text(point, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The first point waits for the card to be mostly in; the rest follow a beat apart. Same on the phone. */
private const val TOUR_POINT_FIRST_MS = 140L
private const val TOUR_POINT_GAP_MS = 110L

/**
 * The practice card only coaches (7.0.5, the user): the asking happens in Quado's own box and the
 * answers in its chat. Here: the count to three, and shapes that put their example in that box.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeBox(tries: Int, onFill: (String) -> Unit) {
    val practice = com.quadrant.core.data.TourPractice
    val done = tries >= practice.TRIES
    var picked by remember { mutableStateOf<com.quadrant.core.data.TourPractice.Goal?>(null) }
    androidx.compose.runtime.LaunchedEffect(tries) { picked = null }
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            repeat(practice.TRIES) { i -> Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (i < tries) Accent else Surface3)) }
        }
        Spacer(Modifier.width(12.dp))
        Text("${minOf(tries, practice.TRIES)} of ${practice.TRIES}", color = if (done) Accent else TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    if (!done) {
        // What do you want? Pick it, see how to say it; the example goes in the box (7.6.0, as on the phone).
        Spacer(Modifier.height(14.dp))
        Text("WHAT DO YOU WANT TO DO?", color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        FlowRow(Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            practice.GOALS.forEach { goal ->
                val on = picked == goal
                Text(
                    goal.want, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.drawnOutline(on, RoundedCornerShape(50), width = 1.6.dp).clip(RoundedCornerShape(50))
                        .background(eased(if (on) Accent.copy(alpha = 0.16f) else Surface2))
                        .border(1.dp, BorderColor, RoundedCornerShape(50))
                        .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                        .clickable { picked = goal; onFill(goal.example) }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                )
            }
        }
        picked?.let { g ->
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().enterOn(g).clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(g.how, color = TextPrimary, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("In your box: “${g.example}”. Change it, then press Enter.", color = TextSecondary, fontSize = 12.sp)
            }
        }
    } else {
        Spacer(Modifier.height(12.dp))
        Text(practice.DONE, color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}
