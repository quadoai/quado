package com.quadrant.ui


import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.TourPractice
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.VectorConverter

/**
 * Where the tour can point. Screens tag the things worth showing with
 * [Modifier.tutorialAnchor] and the overlay cuts a hole in its scrim around them.
 */
object TutorialAnchors {
    // A plain map, deliberately: these are written on every layout pass of every tagged control,
    // and while a page is scrolling that is a dozen writes a frame. Snapshot state here made the
    // whole app invalidate on each of them, which is what made swiping between sections stutter.
    // Written by layout and read by the tour, both on the main thread, so a plain map will do.
    private val rects = HashMap<String, Rect>()

    fun put(id: String, rect: Rect) { rects[id] = rect }
    fun get(id: String?): Rect? = id?.let { rects[it] }
}

fun Modifier.tutorialAnchor(id: String): Modifier = onGloballyPositioned { TutorialAnchors.put(id, it.boundsInRoot()) }

/** The tabs the tour can walk to. Mapped onto the real pager by MainActivity. */
enum class TourTarget { MATRIX, CALENDAR, NOTES, QUADO, SETTINGS }

/** What a step puts on screen while it talks. */
enum class TourShow { NOTHING, MATRIX_TASKS, QUICK_TASK, EVENTS, NOTE }

private class TourStep(
    val target: TourTarget,
    /** Anchor id to spotlight, or null to talk about the page as a whole. */
    val anchor: String?,
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    /** What the card says, a point at a time (the user: blocks of text didn't look good). */
    val points: List<String>,
    /** The example this step makes, if any. */
    val show: TourShow = TourShow.NOTHING,
    /** The step where the person asks Quado things of their own ([TourPractice]). */
    val practice: Boolean = false,
    /** The step that holds a sample down to show its menu ([TourHold]). */
    val hold: Boolean = false,
)

/**
 * The task the tour is holding down (7.2.0, the user: "show how you can press and hold things to
 * change them"). Its row opens its own long press menu, as a finger would, and the menu's rows do
 * nothing while the tour is showing it.
 */
object TourHold { var taskId by mutableStateOf<String?>(null) }

/**
 * The tour that follows onboarding. Each step walks to the tab it is about, cuts the
 * scrim open around the control it describes, and rides its card alongside. Replayable
 * from Settings → How to use.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Tutorial(
    visible: Boolean,
    onNavigate: (TourTarget) -> Unit,
    onDone: () -> Unit,
    /** Puts the step's example into the app, so the person watches it happen. */
    onShow: (TourShow) -> Unit = {},
    /** Takes every example away again, however the tour ends. */
    onClearExamples: () -> Unit = {},
    /** How many asks the person has sent from Quado's own box during the practice step. */
    tries: Int = 0,
    /** True while the practice step is the one on screen, so the host counts what is sent. */
    onPractice: (Boolean) -> Unit = {},
    /** Puts a shape's example into Quado's box, ready to change and send. */
    onFill: (String) -> Unit = {},
    /** How far the practice card reaches into Quado's chat, so the chat starts below it. */
    onPracticeInset: (androidx.compose.ui.unit.Dp) -> Unit = {},
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(320)), exit = fadeOut(tween(220))) {
        val do_ = QuadrantColors["do"] ?: Color.Gray
        val schedule = QuadrantColors["schedule"] ?: Color.Gray
        val delegate = QuadrantColors["delegate"] ?: Color.Gray
        val eliminate = QuadrantColors["eliminate"] ?: Color.Gray
        val steps = remember {
            listOf(
                TourStep(TourTarget.MATRIX, "matrix.grid", QIcons.Matrix, do_, "Let me show you around",
                    listOf(
                        "The four boxes sort tasks by two questions: is it urgent, and is it important?",
                        "Watch: four of mine are landing now, one in each box.",
                        "A task I make without being told how urgent it is waits in To sort, above the boxes.",
                        "These are only examples. I take them all back at the end.",
                    ),
                    TourShow.MATRIX_TASKS),
                TourStep(TourTarget.MATRIX, "matrix.quickadd.do", QIcons.Matrix, schedule, "Quick add",
                    listOf(
                        "Type straight into a box and press Enter.",
                        "It lands in that quadrant, no editor needed.",
                        "That is “Water the plants” arriving in Do first just now.",
                    ),
                    TourShow.QUICK_TASK),
                TourStep(TourTarget.MATRIX, "matrix.hold", QIcons.Matrix, delegate, "Press and hold",
                    listOf(
                        "Press and hold a task, an event or a note to change it.",
                        "This one of mine is held down: ask me about it, edit it, mark it done or delete it.",
                        "Try it on yours after the tour.",
                    ),
                    hold = true),
                TourStep(TourTarget.MATRIX, "matrix.fab", QIcons.Matrix, do_, "The full editor",
                    listOf(
                        "Open it with this when you want every detail.",
                        "Dates, times, reminders, colour and a mirror on the calendar.",
                    )),
                TourStep(TourTarget.MATRIX, "matrix.mode", QIcons.Matrix, delegate, "Your to do list",
                    listOf(
                        "This flips to your to do list: the same tasks that wait in To sort.",
                        "Things you add there stay out of the matrix.",
                        "Place any of them in a box when you're ready.",
                    )),
                TourStep(TourTarget.CALENDAR, "calendar.view", QIcons.Calendar, delegate, "Your calendar, four ways",
                    listOf(
                        "Agenda, stacked, compact and detailed.",
                        "This unrolls them. Pick whichever suits the week.",
                    )),
                TourStep(TourTarget.CALENDAR, "calendar.add", QIcons.Calendar, schedule, "Events and repeats",
                    listOf(
                        "Add an event here, or tell me in words.",
                        "I have put two on for you: coffee tomorrow, and the gym every Monday and Thursday.",
                    ),
                    TourShow.EVENTS),
                TourStep(TourTarget.CALENDAR, "calendar.transfer", QIcons.Calendar, eliminate, "Bring a calendar along",
                    listOf(
                        "Import an .ics from anywhere, or export yours.",
                        "Repeating series come across intact.",
                    )),
                TourStep(TourTarget.NOTES, "notes.new", QIcons.Notes, eliminate, "Notes that stay put",
                    listOf(
                        "Checklists, images, PDFs, scans and drawings live inside a note.",
                        "Voice notes, PDFs, pictures and files each get their own shelf.",
                        "Hold a note to move, pin or colour it.",
                        "That one is mine. Open it and the boxes tick off.",
                    ),
                    TourShow.NOTE),
                TourStep(TourTarget.NOTES, "notes.research", QIcons.Notes, delegate, "Search",
                    listOf(
                        "I search every note, tag and folder at once.",
                        "I can keep a search you come back to.",
                    )),
                TourStep(TourTarget.QUADO, "quado.composer", QIcons.Quado, Color(0xFF1A93A8), "Just say it",
                    listOf(
                        "This is me. Say it the way you would out loud.",
                        "“School every Wednesday and Thursday 1:30 to 2:30 for four weeks” and I make it.",
                        "If something is unclear, I ask.",
                    )),
                TourStep(TourTarget.QUADO, "quado.schedule", QIcons.Calendar, Color(0xFF1A93A8), "Bring your whole schedule",
                    listOf(
                        "Coming from another app? Tap Schedule it.",
                        "Type or paste everything, one thing per line, or tap Speak it and just say it all.",
                        "I sort it into tasks, events and notes, and you check it over before anything goes in.",
                    )),
                TourStep(TourTarget.QUADO, "quado.page", QIcons.Quado, Color(0xFF1A93A8), "Your turn",
                    listOf(
                        "Ask me three things in my box at the bottom.",
                        "Pick what you want to do and I show you how to say it.",
                        "Change the words to your own, then send. I put it all back after the tour.",
                    ),
                    practice = true),
                TourStep(TourTarget.QUADO, "quado.tools", QIcons.Quado, Color(0xFF1A93A8), "My tools live up here",
                    listOf(
                        "Tap my name for the bigger tools.",
                        "Voice notes, meetings, lectures and your journal write themselves up.",
                        "A brain dump sorts everything you say into the right places.",
                        "Plan my day fits your tasks around your events, and Make it mine sets the app up your way.",
                    )),
                TourStep(TourTarget.QUADO, "quado.composer", QIcons.Settings, Color(0xFF1A93A8), "I work the app too",
                    listOf(
                        "I can change any setting and open any screen.",
                        "Try “switch to dark mode”, “make the text bigger” or “open Completed”.",
                        "Every change has an Undo.",
                        "Ask me how anything in the app works, too.",
                    )),
                TourStep(TourTarget.QUADO, "quado.history", QIcons.Quado, Color(0xFF1A93A8), "I stay on this phone",
                    listOf(
                        "I run entirely on this phone.",
                        "Nothing you tell me leaves it.",
                        "With Plus, every chat with me is kept here, to reopen and search.",
                    )),
                TourStep(TourTarget.SETTINGS, "nav.bar", QIcons.Settings, Color(0xFF8A9099),
                    "Settings is one swipe away",
                    listOf(
                        "Swipe past either end of the bar for Settings.",
                        "Themes (black and white, black and silver too), size, sounds, backups, and what I know about you.",
                        "Your User ID is under Account, and Sync joins your other devices to it.",
                        "There's a version of me for your computer too, under About.",
                    )),
            )
        }
        // Where the tour is going ([index]) and the step on screen ([at]). They differ only while
        // the card is out of sight: the old card fades out still saying what it said, the page
        // moves, the spotlight opens on the new place, and only then does the new card fade in
        // (7.0.5, the user: the next card flashed up before the move, and it all went too fast).
        var index by remember { mutableIntStateOf(0) }
        var at by remember { mutableIntStateOf(0) }
        val step = steps[at.coerceIn(steps.indices)]
        val last = at == steps.lastIndex
        // Whether the page has arrived (the spotlight may look) and whether the card is up.
        var settled by remember { mutableStateOf(false) }
        var shown by remember { mutableStateOf(false) }
        // Back goes to the previous stop; on the first one it is simply swallowed, so the tour
        // can't be lost by accident (Skip is there to leave it). Nothing moves mid change.
        BackHandler { if (shown && index > 0) index-- }

        // However this ends (finished, skipped, or the tour closed from under it) the
        // examples go. Nothing of the person's carries the tour's mark, so nothing else can.
        DisposableEffect(Unit) { onDispose { onPractice(false); TourHold.taskId = null; onClearExamples() } }
        // And before it starts: a tour cut short by the app being closed never got to tidy up.
        // A tour started from Quado's box would open under the keyboard: put it away first.
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val platform = LocalPlatform.current
        LaunchedEffect(Unit) { focusManager.clearFocus(); platform.hideKeyboard(); onClearExamples() }

        // The anchors are a plain map, so the tour looks at it a few times a second while a step
        // is up rather than having every control shout at the composition. Keyed on the step
        // only, reading `settled` as it goes (the 7.0.3 flake: an effect keyed on a flag that
        // fell and rose between two frames never restarted).
        var target by remember { mutableStateOf<Rect?>(null) }
        LaunchedEffect(at) {
            while (true) {
                val r = if (settled) TutorialAnchors.get(step.anchor) else null
                if (r != target) target = r
                delay(120)
            }
        }

        // One step change, start to finish, in one place so no part of it can run ahead.
        LaunchedEffect(index) {
            val from = at
            val first = !shown && !settled && from == index
            shown = false
            settled = false
            if (!first) delay(TOUR_OUT_MS)
            at = index
            val s = steps[index]
            onPractice(s.practice)
            // Held before the spotlight looks, so the row it lights is the one with its menu open.
            TourHold.taskId = if (s.hold) com.quadrant.core.data.TourDemo.HOLD_ID else null
            onNavigate(s.target)
            // A new tab needs time to slide in and lay out; the same tab only a breath.
            delay(if (first || steps[from].target != s.target) TOUR_PAGE_MS else TOUR_SAME_PAGE_MS)
            settled = true
            // The spotlight opens first, so the eye is already there when the card arrives.
            if (s.anchor != null) kotlinx.coroutines.withTimeoutOrNull(900) {
                snapshotFlow { target }.first { it != null }
            }
            delay(TOUR_SPOT_MS)
            shown = true
            // The example lands a beat after the card, so it is seen arriving.
            if (s.show != TourShow.NOTHING) {
                delay(TOUR_IN_MS)
                onShow(s.show)
            }
        }

        var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
        val density = LocalDensity.current
        val pad = with(density) { 8.dp.toPx() }
        val hole = target?.let { Rect(it.left - pad - overlayOrigin.x, it.top - pad - overlayOrigin.y, it.right + pad - overlayOrigin.x, it.bottom + pad - overlayOrigin.y) }
        val open by animateFloatAsState(
            if (hole != null) 1f else 0f,
            tween(if (hole != null) 420 else 280, easing = FastOutSlowInEasing),
            label = "open",
        )
        // The hole glides while it is open (a control that moves under it), but a closed hole
        // jumps straight to the next place, so it opens where it is going instead of sliding
        // there from the last step. Closing, it keeps the last place, so it shrinks where it was.
        val spot = remember { androidx.compose.animation.core.Animatable(Rect.Zero, Rect.VectorConverter) }
        LaunchedEffect(hole) {
            val h = hole ?: return@LaunchedEffect
            if (open < 0.05f || spot.value == Rect.Zero) spot.snapTo(h)
            else spot.animateTo(h, spring(dampingRatio = 0.85f, stiffness = 260f))
        }
        val pulse = rememberInfiniteTransition(label = "pulse")
        val ring by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "ring")
        val scrim = Color.Black.copy(alpha = if (IsDarkTheme) 0.66f else 0.46f)
        val tint = step.tint
        // Practising, the person uses Quado itself: taps inside the opening reach the page.
        val passThrough = step.practice && settled && hole != null
        var cardBox by remember { mutableStateOf(Rect.Zero) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { overlayOrigin = it.boundsInRoot().topLeft }
                .then(
                    if (passThrough) Modifier
                    else Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = {}),
                ),
        ) {
            // Scrim with the spotlight cut out of it, and a soft pulsing ring around the hole.
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
                drawRect(scrim)
                if (open > 0.01f) {
                    val rect = spot.value
                    val radius = CornerRadius(with(density) { 18.dp.toPx() })
                    // Grow the hole from its centre as it opens.
                    val cx = rect.center.x; val cy = rect.center.y
                    val w = rect.width * open; val h = rect.height * open
                    val cut = Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
                    drawRoundRect(Color.Transparent, cut.topLeft, cut.size, radius, blendMode = BlendMode.Clear)
                    // The practice opening is the whole page: a frame around it would only be noise.
                    if (!step.practice) {
                        val grow = with(density) { (6 + 14 * ring).dp.toPx() }
                        drawRoundRect(
                            tint.copy(alpha = (1f - ring) * 0.55f * open),
                            Offset(cut.left - grow, cut.top - grow), Size(cut.width + grow * 2, cut.height + grow * 2),
                            CornerRadius(radius.x + grow), style = Stroke(width = with(density) { 2.dp.toPx() }),
                        )
                        drawRoundRect(tint.copy(alpha = (0.9f * open).coerceIn(0f, 1f)), cut.topLeft, cut.size, radius, style = Stroke(width = with(density) { 2.dp.toPx() }))
                    }
                }
            }
            if (passThrough) {
                // Everything outside the opening still belongs to the tour: the tab bar, the
                // status bar, and the strip the card sits in.
                val h = hole!!
                val top = maxOf(h.top, cardBox.bottom)
                TourBlock(0f, 0f, Float.MAX_VALUE, top)
                TourBlock(0f, h.bottom, Float.MAX_VALUE, Float.MAX_VALUE)
                TourBlock(0f, top, h.left, h.bottom)
                TourBlock(h.right, top, Float.MAX_VALUE, h.bottom)
                // The chat starts below the card, so the first exchanges aren't hidden behind it.
                val chatTop = TutorialAnchors.get("quado.chat")?.top?.minus(overlayOrigin.y)
                LaunchedEffect(cardBox.bottom, chatTop) {
                    val inset = if (chatTop == null) 0f else (cardBox.bottom - chatTop).coerceAtLeast(0f)
                    onPracticeInset(with(density) { inset.toDp() })
                }
            } else LaunchedEffect(Unit) { onPracticeInset(0.dp) }

            Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                // The card has two homes (the bottom of the screen and the top) and it stays in
                // the one it is in. It only crosses to the other end when the thing being
                // pointed at would be underneath it.
                var cardHeight by remember { mutableIntStateOf(0) }
                var boxHeight by remember { mutableIntStateOf(0) }
                val margin = with(density) { 18.dp.toPx() }
                var atTop by remember { mutableStateOf(false) }
                LaunchedEffect(at, hole, cardHeight, boxHeight) {
                    // Practising, the card sits at the top: Quado's box is at the bottom.
                    if (step.practice) { atTop = true; return@LaunchedEffect }
                    val h = hole ?: return@LaunchedEffect
                    if (cardHeight == 0 || boxHeight == 0) return@LaunchedEffect
                    // A spotlight that covers most of the screen is the page itself, not a
                    // control: there is nowhere to stand clear of it, so the card stays home.
                    if (h.height > boxHeight * 0.6f) { atTop = false; return@LaunchedEffect }
                    val cardTopWhenLow = boxHeight - cardHeight - margin
                    val cardBottomWhenHigh = cardHeight + margin
                    val clashesLow = h.bottom > cardTopWhenLow - margin
                    val clashesHigh = h.top < cardBottomWhenHigh + margin
                    atTop = when {
                        atTop && !clashesHigh -> true
                        !atTop && !clashesLow -> false
                        else -> clashesLow
                    }
                }
                // Where the card is drawn changes only while it can't be seen; a change of end
                // while it is up fades it out and back in rather than making it jump.
                var placedTop by remember { mutableStateOf(false) }
                // True while this hid the card to move it. If the end flips again mid move (the
                // keyboard going down resizes everything twice), the next run must still bring the
                // card back: it used to see "not shown", take that for a step change and leave the
                // card hidden for good, with only the spotlight on screen (7.6.0).
                var crossing by remember { mutableStateOf(false) }
                LaunchedEffect(atTop) {
                    if (!shown && !crossing) { placedTop = atTop; return@LaunchedEffect }
                    if (atTop == placedTop) { if (crossing) { crossing = false; shown = true }; return@LaunchedEffect }
                    crossing = true
                    shown = false
                    delay(TOUR_OUT_MS)
                    placedTop = atTop
                    shown = true
                    crossing = false
                }
                LaunchedEffect(shown) { if (!shown) return@LaunchedEffect; placedTop = atTop }
                val fade by animateFloatAsState(
                    if (shown) 1f else 0f,
                    tween(if (shown) TOUR_IN_MS.toInt() else TOUR_OUT_MS.toInt(), easing = FastOutSlowInEasing),
                    label = "cardFade",
                )
                val rise = with(density) { 10.dp.toPx() }

                Box(
                    modifier = Modifier
                        .onGloballyPositioned { boxHeight = (it.parentLayoutCoordinates?.size?.height ?: 0) }
                        .align(if (placedTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                        .graphicsLayer { alpha = fade; translationY = (1f - fade) * if (placedTop) -rise else rise },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned {
                                cardHeight = it.size.height
                                val r = it.boundsInRoot()
                                cardBox = Rect(r.left - overlayOrigin.x, r.top - overlayOrigin.y, r.right - overlayOrigin.x, r.bottom - overlayOrigin.y)
                            }
                            .clip(RoundedCornerShape(22.dp))
                            .background(Surface1)
                            .border(1.dp, BorderColor, RoundedCornerShape(22.dp))
                            // The card is the tour's own: a tap on it never reaches the page.
                            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = {})
                            .padding(20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Quado is the one talking, so the mark speaks rather than an icon.
                            val breath by pulse.animateFloat(
                                0.94f, 1.06f,
                                infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                                label = "quadoBreath",
                            )
                            Box(
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(Surface2)
                                    .border(1.dp, BorderAccent, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                QuadrantLogo(size = 20.dp, modifier = Modifier.graphicsLayer { scaleX = breath; scaleY = breath })
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Quado", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(step.icon, contentDescription = null, tint = step.tint, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.weight(1f))
                                    Text("${at + 1} of ${steps.size}", color = TextMuted, fontSize = 11.sp)
                                }
                                Text(step.title, style = MaterialTheme.typography.titleLarge, fontSize = 17.sp)
                            }
                        }
                        // Typing in Quado's box, the keyboard takes half the screen: the card keeps
                        // only the count and the shapes, so the chat between them has room.
                        val typing = step.practice && imeVisible()
                        if (!typing) {
                            Spacer(Modifier.height(14.dp))
                            TourPoints(step.points, key = at, on = shown, tint = step.tint)
                        }
                        if (step.practice) {
                            // The card only coaches (7.0.5, the user): the asking happens in Quado's
                            // own box at the bottom and the answers in its chat, as they always will.
                            // Here: the count to three, and shapes that fill that box.
                            val done = tries >= TourPractice.TRIES
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                    repeat(TourPractice.TRIES) { i ->
                                        val c by animateColorAsState(if (i < tries) Accent else Surface3, label = "tryBar")
                                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(c))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Text("${minOf(tries, TourPractice.TRIES)} of ${TourPractice.TRIES}", color = if (done) Accent else TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (!done) {
                                // What do you want? Pick it, see how to say it, and the example is in
                                // the box to change (7.6.0, the user: easy to follow by what you want).
                                var picked by remember { mutableStateOf<TourPractice.Goal?>(null) }
                                LaunchedEffect(tries) { picked = null }
                                Spacer(Modifier.height(14.dp))
                                Text("WHAT DO YOU WANT TO DO?", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Spacer(Modifier.height(8.dp))
                                SegmentedBar(
                                    TourPractice.GOALS.map { Seg(it.want, goalIcon(it.kind)) },
                                    TourPractice.GOALS.indexOf(picked),
                                    { i -> val goal = TourPractice.GOALS[i]; picked = goal; onFill(goal.example) },
                                    tint = step.tint, scroll = true,
                                )
                                // How to say it, and what is now in the box.
                                val enter = fadeIn(motionTween(220)) + androidx.compose.animation.expandVertically(motionTween(260))
                                val exit = fadeOut(motionTween(140)) + androidx.compose.animation.shrinkVertically(motionTween(200))
                                androidx.compose.animation.AnimatedVisibility(visible = picked != null, enter = enter, exit = exit) {
                                    val g = picked ?: TourPractice.GOALS.first()
                                    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2).padding(horizontal = 14.dp, vertical = 11.dp)) {
                                        Text(g.how, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
                                        Spacer(Modifier.height(6.dp))
                                        Text("In your box: “${g.example}”. Change it, then send.", color = TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp)
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(12.dp))
                                Text(TourPractice.DONE, color = Accent, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                                steps.indices.forEach { i ->
                                    val on = i == at
                                    val w by animateDpAsState(if (on) 16.dp else 5.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "tourDot")
                                    val c by animateColorAsState(if (on) Accent else BorderAccent, label = "tourDotColor")
                                    Box(Modifier.height(5.dp).width(w).clip(CircleShape).background(c))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (!last) {
                                Text(
                                    "Skip", color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onDone).padding(horizontal = 8.dp, vertical = 8.dp),
                                )
                            }
                            if (at > 0) {
                                Text(
                                    "Back", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { if (shown) index = at - 1 }.padding(horizontal = 8.dp, vertical = 8.dp),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            // The practice stop holds Next until its three asks are in (the user, 7.0.2); Skip still leaves.
                            val locked = step.practice && tries < TourPractice.TRIES
                            QButton(if (last) "Got it" else "Next", enabled = !locked, onClick = {
                                when {
                                    locked || !shown -> Unit
                                    last -> onDone()
                                    else -> index = at + 1
                                }
                            })
                        }
                    }
                }
            }
        }
    }
}

/** How the tour moves from one step to the next: out, across, the spotlight, then in. */
private const val TOUR_OUT_MS = 300L
private const val TOUR_PAGE_MS = 620L
private const val TOUR_SAME_PAGE_MS = 240L
private const val TOUR_SPOT_MS = 380L
private const val TOUR_IN_MS = 460L

/**
 * The card's points, arriving one after another once the card is up: each dot pops in from
 * nothing in the step's colour and its words slide in beside it. A new step starts them over;
 * the card fading out keeps them, so it leaves still saying what it said.
 */
@Composable
private fun TourPoints(points: List<String>, key: Int, on: Boolean, tint: Color) {
    val moving = Motion.essential
    val slide = if (Motion.decorative) 14.dp else 0.dp
    val shown = remember(key, points) { points.map { androidx.compose.animation.core.Animatable(0f) } }
    LaunchedEffect(key, on) {
        if (!on) return@LaunchedEffect
        if (!moving) { shown.forEach { it.snapTo(1f) }; return@LaunchedEffect }
        shown.forEachIndexed { i, a ->
            launch {
                delay(TOUR_POINT_FIRST_MS + i * TOUR_POINT_GAP_MS)
                a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 300f))
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        points.forEachIndexed { i, point ->
            val a = shown.getOrNull(i) ?: return@forEachIndexed
            Row(
                modifier = Modifier.graphicsLayer {
                    val v = a.value
                    alpha = v.coerceIn(0f, 1f)
                    translationX = (1f - v) * slide.toPx()
                },
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(7.dp)
                        .graphicsLayer { val v = a.value; scaleX = v; scaleY = v }
                        .clip(CircleShape)
                        .background(tint),
                )
                Spacer(Modifier.width(11.dp))
                Text(point, color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The first point waits for the card to be mostly in; the rest follow a beat apart. Same on the desktop. */
private const val TOUR_POINT_FIRST_MS = 140L
private const val TOUR_POINT_GAP_MS = 110L

/** A patch of the tour's overlay that takes taps, given in the overlay's own pixels. */
@Composable
private fun TourBlock(left: Float, top: Float, right: Float, bottom: Float) {
    if (right <= left || bottom <= top) return
    Box(
        Modifier
            .layout { measurable, constraints ->
                val r = minOf(right, constraints.maxWidth.toFloat())
                val b = minOf(bottom, constraints.maxHeight.toFloat())
                val w = (r - left).toInt().coerceAtLeast(0)
                val h = (b - top).toInt().coerceAtLeast(0)
                val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) { p.place(left.toInt(), top.toInt()) }
            }
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = {}),
    )
}

/**
 * Lets a scrolling row run to the edges of a padded card: measured [by] wider on each side and
 * pulled back by the same, so it scrolls under the padding instead of stopping hard at it.
 */
private fun Modifier.bleed(by: androidx.compose.ui.unit.Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = by.roundToPx() * 2
        val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
        layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
    },
)

/** The mark beside each thing the practice step offers to do. */
private fun goalIcon(kind: String): androidx.compose.ui.graphics.vector.ImageVector = when (kind) {
    "task" -> QIcons.Check
    "event" -> QIcons.Calendar
    "remind" -> QIcons.Bell
    "repeat" -> QIcons.Repeat
    "urgent" -> QIcons.Flame
    "note" -> QIcons.Note
    "several" -> QIcons.ListBullets
    "ask" -> QIcons.Search
    "setting" -> QIcons.Settings
    else -> QIcons.Quado
}
