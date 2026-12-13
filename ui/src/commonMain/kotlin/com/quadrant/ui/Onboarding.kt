package com.quadrant.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.NavTab
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SLIDE_COUNT = 8

/** What each slide is, for the line at the top. */
// Coming from another app comes second (7.21.2, the user: the whole point is people moving in), right after the name.
private val STEP_NAMES = listOf("You", "Moving in", "Look", "Layout", "Views", "Quado", "Reminders", "Your plan")

/** The reminders slide, where Continue means "not now" until reminders are on. */
private const val REMINDERS = 6

/**
 * First launch, in eight short slides: a name, the look, the layout, the views, Quado, anything
 * to bring in, reminders, and the plan. Every slide fits on the screen without scrolling (a
 * small phone at a big text size still scrolls rather than clipping), says one thing in one
 * line, and shows the choice it is asking about instead of describing it.
 *
 * There is no Skip (the user asked for it to go); every slide has its own way on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Onboarding(
    visible: Boolean,
    theme: ThemeMode,
    palette: AppPalette,
    uiScale: Float,
    calendarView: CalendarView,
    notesView: NotesView,
    onThemePreview: (ThemeMode) -> Unit,
    onPalettePreview: (AppPalette) -> Unit,
    onScalePreview: (Float) -> Unit,
    onCalendarView: (CalendarView) -> Unit,
    onNotesView: (NotesView) -> Unit,
    /** Bring tasks, notes or a calendar in — from files, or a picture. */
    onImport: (ImportSource) -> Unit,
    /** Asks the phone for permission to show reminders; a no-op below Android 13. */
    onAskNotifications: () -> Unit = {},
    /** True once the phone has said yes, so the slide can show it landed. */
    notificationsOn: Boolean = false,
    /** The key in Settings now — the plans slide shows when one has been accepted. */
    licenceKey: String = "",
    /** Apply a pasted key (the same check as Settings → Account → Plan). */
    onKey: (String) -> Unit = {},
    /** Open a key that arrived as a file. */
    onOpenKeyFile: () -> Unit = {},
    onDone: (name: String, lastName: String, theme: ThemeMode, palette: AppPalette, uiScale: Float, navOrder: List<NavTab>) -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(300)), exit = fadeOut(tween(450))) {
        // Saveable: a rotation must not blank the name and let onboarding finish without one.
        var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        var lastName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        // The bar's contents, chosen here rather than found in Settings later.
        var navOrder by remember { mutableStateOf(NavTab.entries.toList()) }
        // The splash flies the big mark down onto this — the header logo of the first slide.
        var logoHome by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        val motionOn = Motion.essential
        var splash by remember { mutableStateOf(motionOn) }
        val pager = rememberPagerState { SLIDE_COUNT }
        val scope = rememberCoroutineScope()
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

        val sfx = com.quadrant.ui.LocalSfx.current
        // The end is quiet: onboarding fades out and the tutorial fades in over the app.
        fun finish() {
            sfx(com.quadrant.ui.Sound.WELCOME)
            onDone(name.trim(), lastName.trim(), theme, palette, uiScale, navOrder)
        }
        fun goTo(page: Int) {
            keyboard?.hide()
            focusManager.clearFocus()
            scope.launch { pager.animateScrollToPage(page, animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f)) }
        }
        // Back steps back a slide instead of leaving the app (and starting over next time).
        BackHandler(enabled = pager.currentPage > 0) { goTo(pager.currentPage - 1) }
        // The first name is the one thing onboarding needs: nothing moves on without it.
        val nameMissing = name.isBlank()
        fun next() {
            // Read the name now, not from when this was composed: the pager can hold on to an
            // older copy of this function, and a stale "missing" made Continue do nothing.
            if (pager.currentPage == 0 && name.isBlank()) return
            goTo((pager.currentPage + 1).coerceAtMost(SLIDE_COUNT - 1))
        }

        Box(Modifier.fillMaxSize()) {
        PageBackground {
          // Swallow taps on empty space so nothing reaches the app underneath (the bottom bar sits right below).
          Box(modifier = Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                val page = pager.currentPage
                val last = page == SLIDE_COUNT - 1
                // Where you are: one segment per slide and the step's name. No Skip: the user asked
                // for it to go, and every slide has its own way on (CLAUDE.md 136).
                Column(modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                        repeat(SLIDE_COUNT) { i ->
                            val fill by androidx.compose.animation.core.animateFloatAsState(if (i <= page) 1f else 0f, motionTween(320), label = "seg$i")
                            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(Surface3)) {
                                Box(Modifier.fillMaxWidth(fill).height(4.dp).clip(CircleShape).background(Accent))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(36.dp)) {
                        Text(STEP_NAMES[page], color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    }
                }

                val density = androidx.compose.ui.platform.LocalDensity.current
                var pageHeight by remember { mutableStateOf(0) }
                CompositionLocalProvider(LocalPageHeight provides with(density) { pageHeight.toDp() }) {
                HorizontalPager(
                    state = pager,
                    // No swiping past the name slide until there is a first name.
                    userScrollEnabled = !(pager.currentPage == 0 && nameMissing),
                    modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { pageHeight = it.height },
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = spring(dampingRatio = 0.9f, stiffness = 300f)),
                ) { p ->
                  // Each slide plays its entrance when it becomes the one in view (the first only
                  // once the splash has landed), and resets once it has gone fully off screen.
                  val slideOn = SlideOn(
                      current = pager.currentPage == p && !(p == 0 && splash),
                      away = pager.currentPage != p && pager.settledPage != p,
                  )
                  CompositionLocalProvider(LocalSlideOn provides slideOn) {
                    when (p) {
                        0 -> NameSlide(
                            name = name,
                            lastName = lastName,
                            // Hold the keyboard back until the splash has landed.
                            active = pager.currentPage == 0 && !splash,
                            onName = { name = it },
                            onLastName = { lastName = it },
                            onContinue = ::next,
                            onLogoPositioned = { logoHome = it },
                        )
                        1 -> ImportSlide(onImport)
                        2 -> LookSlide(theme, palette, uiScale, onThemePreview, onPalettePreview, onScalePreview)
                        3 -> LayoutSlide(navOrder, { navOrder = it })
                        4 -> ViewsSlide(calendarView, notesView, onCalendarView, onNotesView)
                        5 -> QuadoSlide()
                        6 -> RemindersSlide(granted = notificationsOn, onAsk = onAskNotifications)
                        7 -> PlansSlide(licenceKey = licenceKey, onKey = onKey, onOpenKeyFile = onOpenKeyFile)
                    }
                  }
                }
                }

                // One action bar, in the same place on every slide: back, and the way on.
                val unlocked = remember(licenceKey) { com.quadrant.core.licence.Keys.licenceOf(licenceKey) != null }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
                ) {
                    androidx.compose.animation.AnimatedVisibility(visible = page > 0, enter = fadeIn(), exit = fadeOut()) {
                        IconChip(QIcons.ArrowBack, "Back", modifier = Modifier.size(46.dp), onClick = { goTo(page - 1) })
                    }
                    QButton(
                        when {
                            last && unlocked -> "Start"
                            last -> "Continue with Free"
                            page == REMINDERS && !notificationsOn -> "Not now"
                            else -> "Continue"
                        },
                        onClick = { if (last) finish() else next() },
                        // Quiet when it can't go yet, and when it means "not now" next to a real choice.
                        primary = !(page == 0 && nameMissing) && !(page == REMINDERS && !notificationsOn),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (splash) IntroSplash(home = logoHome, onDone = { splash = false })
          }
        }
        }
    }
}

/**
 * The height of the pager's page, measured by [Onboarding]. A slide's column is at least this
 * tall, so its stretchy parts fill the page; on a small phone, at a large size or with the
 * keyboard up they keep their least height and the slide scrolls instead.
 */
private val LocalPageHeight = compositionLocalOf { 0.dp }

/**
 * The part of a slide that takes whatever room is left, and never less than [min]. A weight
 * works inside the slide's scrolling column because the column has a least height: Compose
 * shares that out when the most is unbounded.
 */
private fun ColumnScope.grow(min: androidx.compose.ui.unit.Dp, weight: Float = 1f): Modifier =
    Modifier.weight(weight).heightIn(min = min)

/** Whether a slide is the one in view, and whether it has gone fully off screen. */
private data class SlideOn(val current: Boolean, val away: Boolean)

private val LocalSlideOn = compositionLocalOf { SlideOn(current = true, away = false) }

/**
 * A slide's entrance (6.36.0, the user: every slide should have animations). The title, its line
 * and then each block of the slide fade in and rise into place one after another, every time the
 * slide comes into view. [progress] is milliseconds since the slide arrived; [count] hands each
 * [rise] its place in the queue, top to bottom, the order they are first composed in.
 */
private class Reveal(val progress: androidx.compose.runtime.State<Float>) { var count = 0 }

private val LocalReveal = compositionLocalOf<Reveal?> { null }

private const val RISE_GAP = 70f
private const val RISE_LENGTH = 460f
private const val RISE_END = RISE_GAP * 14 + RISE_LENGTH

/** Fades this in and lifts it the last few dp into place, in its turn among the slide's blocks. */
private fun Modifier.rise(): Modifier = composed {
    val reveal = LocalReveal.current ?: return@composed Modifier
    val turn = remember { reveal.count++ }.coerceAtMost(14)
    val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 22.dp.toPx() }
    Modifier.graphicsLayer {
        val t = ((reveal.progress.value - turn * RISE_GAP) / RISE_LENGTH).coerceIn(0f, 1f)
        val f = androidx.compose.animation.core.FastOutSlowInEasing.transform(t)
        alpha = f
        translationY = (1f - f) * lift
    }
}

/**
 * One slide: a short title, one line under it, then the slide's own content, which fills the
 * rest of the page (the user: no empty space under a slide, and no scrolling on a normal phone).
 */
@Composable
private fun SlideFrame(
    title: String,
    subtitle: String,
    onLogoPositioned: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The scroll is always there and never swapped in or out: adding it when the keyboard came
    // up rebuilt the focus tree under the name field and the next key crashed the app ("no
    // active focus target"). The least height is what lets the slide fill the page.
    val page = LocalPageHeight.current
    val on = LocalSlideOn.current
    val moving = Motion.essential
    val clock = remember { Animatable(if (moving) 0f else RISE_END) }
    LaunchedEffect(on.current, moving) {
        if (!moving) clock.snapTo(RISE_END)
        else if (on.current) clock.animateTo(RISE_END, tween((RISE_END - clock.value).toInt().coerceAtLeast(0), easing = androidx.compose.animation.core.LinearEasing))
    }
    LaunchedEffect(on.away, moving) { if (on.away && moving) clock.snapTo(0f) }
    val reveal = remember { Reveal(clock.asState()) }
    CompositionLocalProvider(LocalReveal provides reveal) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = page)
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 8.dp),
        ) {
            // The mark sits on the first slide only (the splash lands on it).
            if (onLogoPositioned != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuadrantLogo(size = 28.dp, modifier = Modifier.onGloballyPositioned { onLogoPositioned(it.boundsInRoot()) })
                    Spacer(Modifier.width(10.dp))
                    Text("Quado", style = MaterialTheme.typography.titleMedium, color = TextSecondary)
                }
                Spacer(Modifier.height(24.dp))
            }
            Text(title, style = MaterialTheme.typography.displaySmall, fontSize = 27.sp, lineHeight = 32.sp, modifier = Modifier.rise())
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = TextSecondary, fontSize = 14.5.sp, lineHeight = 20.sp, modifier = Modifier.rise())
            Spacer(Modifier.height(20.dp))
            content()
        }
    }
}

/** A small heading inside a slide. */
@Composable
private fun Label(text: String) {
    Text(text, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.rise().padding(bottom = 8.dp))
}

/** A row with an icon in a soft tile, a title and one short line: the slides' list item. */
@Composable
private fun Point(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().rise()) {
        Box(Modifier.size(36.dp).background(Accent.copy(alpha = 0.14f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            Text(line, color = TextMuted, fontSize = 12.5.sp, lineHeight = 16.sp)
        }
    }
}

/** A card the slides share: soft surface, thin edge, rounded. */
@Composable
private fun SlideCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    arrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    // Picking a card eases its fill and edge in rather than switching them (7.5.2).
    val fill by animateColorAsState(if (selected) Accent.copy(alpha = 0.12f) else Surface1, motionTween(220), label = "cardFill")
    Column(
        modifier = modifier
            .rise()
            .drawnOutline(selected, shape, tick = true)
            .clip(shape)
            .background(fill)
            .border(1.dp, BorderColor, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = arrangement,
        content = content,
    )
}

// ---- 1 · name ----

@Composable
private fun NameSlide(
    name: String,
    lastName: String,
    active: Boolean,
    onName: (String) -> Unit,
    onLastName: (String) -> Unit,
    onContinue: () -> Unit,
    onLogoPositioned: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
) {
    val lastFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    SlideFrame(
        title = "What should Quado call you?",
        subtitle = "Any name works. It never leaves this phone.",
        onLogoPositioned = onLogoPositioned,
    ) {
        QField(
            value = name,
            onValueChange = { onName(it.take(40)) },
            placeholder = "First name",
            fontSize = 17,
            minHeight = 54,
            imeAction = ImeAction.Next,
            onNext = { runCatching { lastFocus.requestFocus() } },
            modifier = Modifier.fillMaxWidth().rise(),
            autoFocus = active,
        )
        Spacer(Modifier.height(10.dp))
        QField(
            value = lastName,
            onValueChange = { onLastName(it.take(40)) },
            placeholder = "Last name (optional)",
            fontSize = 17,
            minHeight = 54,
            imeAction = ImeAction.Done,
            onSubmit = onContinue,
            modifier = Modifier.fillMaxWidth().rise().focusRequester(lastFocus),
        )
        Spacer(Modifier.height(16.dp))
        // Quado meets them in the room that's left: large with the keyboard down, a row with it up.
        QuadoGreeting(name, modifier = grow(84.dp).rise())
    }
}

// ---- 2 · the look: theme, accent and size together ----

@Composable
private fun LookSlide(
    theme: ThemeMode, palette: AppPalette, uiScale: Float,
    onTheme: (ThemeMode) -> Unit, onPalette: (AppPalette) -> Unit, onScale: (Float) -> Unit,
) {
    SlideFrame(title = "Make it yours", subtitle = "Everything changes as you tap, so you can see it.") {
        Label("Theme")
        ThemePicker(theme, palette, onTheme, modifier = Modifier.fillMaxWidth().rise())
        Spacer(Modifier.height(18.dp))
        Label("Accent")
        // Black and white and black and silver draw in their own ink (7.7.6): no accent to pick.
        Box(Modifier.rise()) { PaletteRow(selected = palette, onSelect = onPalette, enabled = !theme.fixedAccent) }
        theme.accentNote?.let { Text(it, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(18.dp))
        Label("Text size")
        Box(Modifier.rise()) { SizeRow(uiScale, onScale) }
        Spacer(Modifier.height(14.dp))
        // The choices on a real matrix, so all three can be judged together.
        LookSample(grow(170.dp).rise())
    }
}

/** A small matrix in the chosen look: four boxes, a task in each, the accent on the first. */
@Composable
private fun LookSample(modifier: Modifier) {
    val boxes = com.quadrant.core.data.Quadrant.entries
    val samples = listOf("Hand in the essay" to "Friday 5 PM", "Plan the trip" to "Next week", "Reply to the landlord" to "Today", "Sort old photos" to "Some day")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 2).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(row, row + 1).forEach { i ->
                    val q = boxes[i]
                    val tint = q.color()
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(shape)
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.04f))))
                            .border(1.dp, tint.copy(alpha = 0.35f), shape).padding(12.dp),
                    ) {
                        Text(q.title, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RoundCheck(checked = i == 0, tint = if (i == 0) Accent else tint, onToggle = {}, size = 18)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(samples[i].first, color = TextPrimary, fontSize = 13.sp, maxLines = 1)
                                Text(samples[i].second, color = TextMuted, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The size as a slider between a small and a large "Aa", with the step it is on. */
@Composable
private fun SizeRow(uiScale: Float, onScale: (Float) -> Unit) {
    val index = UiScaleSteps.indexOfFirst { it >= uiScale - 0.01f }.coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Aa", color = TextMuted, fontSize = 13.sp)
        Slider(
            value = index.toFloat(),
            onValueChange = { onScale(UiScaleSteps[it.toInt().coerceIn(0, UiScaleSteps.lastIndex)]) },
            valueRange = 0f..UiScaleSteps.lastIndex.toFloat(),
            steps = UiScaleSteps.size - 2,
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Surface3, activeTickColor = OnAccent.copy(alpha = 0.4f), inactiveTickColor = BorderAccent),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text("Aa", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---- 3 · the bottom bar ----

@Composable
private fun LayoutSlide(
    navOrder: List<NavTab>,
    onNavOrder: (List<NavTab>) -> Unit,
) {
    SlideFrame(title = "Your bottom bar", subtitle = "Drag the tabs into the order you like. Settings is one swipe past either end.") {
        var tab by remember { mutableStateOf(0) }
        // A new order slides the preview's tabs, it doesn't redraw it.
        PreviewFrame(key = Unit, height = null, modifier = grow(150.dp).rise()) {
            NavBarPreview(order = navOrder, onTapTab = { tab = it }, selected = tab.coerceAtMost(navOrder.size - 1))
        }
        Spacer(Modifier.height(12.dp))
        // One bar since 7.7.0: the swipe runs straight between the tabs, and off either end to Settings.
        SlideCard(Modifier.fillMaxWidth().rise()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.ChevronLeft, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Swipe for Settings", color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Past the first or last tab. Everything else is one swipe apart.", color = TextMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Icon(QIcons.ChevronRight, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Label("Tabs")
        Box(Modifier.rise()) { TabArranger(navOrder, onNavOrder = { onNavOrder(it); tab = 0 }) }
        Spacer(Modifier.height(8.dp))
        Text("Drag to reorder. Tap one to hide or show it. Two at least.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.rise())
    }
}

/**
 * The bar's tabs as four tiles in a row, in order: drag one sideways to move it, tap to hide or
 * show it. Hidden ones stay where they were, dimmed, until a drag tidies them to the end. The simplest way to say "this order" without a
 * list of arrows.
 *
 * Smooth on purpose (7.5.2, the user's video): the order lives here while a tile is held and is
 * handed up once, when it is let go, so the tiles never wait on the stored setting (they used to
 * jump, and sometimes swap twice). Every tile is placed by its own animated x, so the others slide
 * aside as the held one passes, and the held one glides from under the finger into its slot.
 */
@Composable
private fun TabArranger(order: List<NavTab>, onNavOrder: (List<NavTab>) -> Unit) {
    val sfx = com.quadrant.ui.LocalSfx.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // What is shown: the setting, or what this screen just set while the setting catches up.
    var mine by remember { mutableStateOf(order) }
    // Where each tile sits, hidden ones included: a tap hides or shows a tile where it is, so the next
    // tap never lands on a tile that jumped under the finger (7.18.3 play test). A drag tidies hidden ones to the end.
    fun tidy(shown: List<NavTab>) = shown + NavTab.entries.filter { it !in shown }
    var rowOrder by remember { mutableStateOf(tidy(order)) }
    LaunchedEffect(order) { mine = order; if (rowOrder.filter { it in order } != order) rowOrder = tidy(order) }
    // Where a held tile started, hidden tiles counted, so it never jumps when the drag begins (7.18.3 review).
    var liftFrom by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf<NavTab?>(null) }
    var offset by remember { mutableStateOf(0f) }
    val latest by rememberUpdatedState(mine)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val tileWidth = (maxWidth - gap * 3) / 4
        val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { (tileWidth + gap).toPx() }
        // Where the held tile would land if let go now, and the order that makes.
        val held = dragging
        val from = held?.let { mine.indexOf(it) } ?: -1
        val to = if (held == null || from < 0) -1 else (from + kotlin.math.round(offset / stepPx).toInt()).coerceIn(0, mine.lastIndex)
        val live = if (from >= 0 && to != from) mine.toMutableList().apply { add(to, removeAt(from)) } else mine
        LaunchedEffect(to) { if (to >= 0 && to != from) { sfx(com.quadrant.ui.Sound.TAP); haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) } }
        val row = if (held != null) tidy(live) else rowOrder
        Box(Modifier.fillMaxWidth()) {
            row.forEachIndexed { slot, t ->
                key(t) {
                    val shown = t in mine
                    val lifted = held == t
                    var x by remember { mutableFloatStateOf(slot * stepPx) }
                    // Not held: ease to the slot. A tile let go has x set to where the finger left
                    // it (in the same frame), so its glide home starts exactly there.
                    LaunchedEffect(slot, lifted, stepPx) {
                        if (!lifted) androidx.compose.animation.core.animate(x, slot * stepPx, animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> x = v }
                    }
                    val lift by animateFloatAsState(if (lifted) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "tabLift")
                    val dim by animateFloatAsState(if (shown) 1f else 0.45f, motionTween(220), label = "tabDim")
                    val fill by animateColorAsState(if (shown) Accent.copy(alpha = 0.12f + 0.10f * lift) else Surface2, motionTween(220), label = "tabFill")
                    val tint = if (t == NavTab.QUADO) Accent else navHue(t)
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(tileWidth)
                            .zIndex(if (lifted) 2f else if (lift > 0f) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (lifted) liftFrom + offset else x
                                scaleX = 1f + 0.06f * lift; scaleY = scaleX
                                shadowElevation = 10f * lift
                                this.shape = shape
                                alpha = dim
                            }
                            .drawnOutline(shown, shape, tint, 1.6.dp)
                            .clip(shape)
                            // A solid base under the tint, or the lifted tile's shadow shows through it.
                            .background(AppBg)
                            .background(fill)
                            .border(1.dp, BorderColor, shape)
                            .pointerInput(t, shown) {
                                if (!shown) return@pointerInput
                                detectHorizontalDragGestures(
                                    onDragStart = { liftFrom = rowOrder.indexOf(t) * stepPx; dragging = t; offset = 0f },
                                    onDragEnd = {
                                        val cur = latest
                                        val i = cur.indexOf(t)
                                        val j = (i + kotlin.math.round(offset / stepPx).toInt()).coerceIn(0, cur.lastIndex)
                                        // Hand x the spot it was let go at, then let it glide home.
                                        val at = (liftFrom + offset).coerceIn(-stepPx / 2, cur.lastIndex * stepPx + stepPx / 2)
                                        val next = if (i >= 0 && j != i) cur.toMutableList().apply { add(j, removeAt(i)) } else cur
                                        x = at
                                        dragging = null; offset = 0f
                                        rowOrder = tidy(next)
                                        if (next != cur) { mine = next; onNavOrder(next) }
                                    },
                                    onDragCancel = { x = liftFrom + offset; dragging = null; offset = 0f; rowOrder = tidy(latest) },
                                ) { change, dx ->
                                    change.consume()
                                    val cur = latest
                                    val i = cur.indexOf(t)
                                    // Held within the row, with a little give past either end.
                                    offset = (offset + dx).coerceIn(-i * stepPx - stepPx / 3, (cur.lastIndex - i) * stepPx + stepPx / 3)
                                }
                            }
                            .clickable {
                                val next = if (shown && mine.size > 2) mine - t else if (!shown) rowOrder.filter { it in mine || it == t } else return@clickable
                                mine = next; onNavOrder(next)
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        if (t == NavTab.QUADO) QuadoMark(spread = 0f, size = 20.dp, alpha = if (shown) 1f else 0.6f)
                        else Icon(navIcon(t), contentDescription = null, tint = if (shown) tint else TextMuted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(5.dp))
                        Text(t.label, color = if (shown) TextPrimary else TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(if (shown) "${live.indexOf(t) + 1}" else "Hidden", color = TextMuted, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}

// ---- 4 · default views ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewsSlide(
    calendarView: CalendarView,
    notesView: NotesView,
    onCalendarView: (CalendarView) -> Unit,
    onNotesView: (NotesView) -> Unit,
) {
    // One preview, for whichever of the two is being chosen: both fit without a scroll.
    var notes by remember { mutableStateOf(false) }
    SlideFrame(title = "How things look", subtitle = "A starting layout for the calendar and your notes. Both switch any time.") {
        SegmentedControl(options = listOf("Calendar", "Notes"), selected = if (notes) 1 else 0, onSelect = { notes = it == 1 }, modifier = Modifier.fillMaxWidth().rise())
        Spacer(Modifier.height(14.dp))
        if (notes) PreviewFrame(key = notesView, height = null, modifier = grow(240.dp).rise()) { NotesPreview(it) }
        else PreviewFrame(key = calendarView, height = null, modifier = grow(240.dp).rise()) { CalendarPreview(it) }
        Spacer(Modifier.height(14.dp))
        // One bar, every layout in sight at once.
        if (notes) SegmentedBar(NotesView.entries.map { Seg(it.label) }, NotesView.entries.indexOf(notesView), { onNotesView(NotesView.entries[it]) }, Modifier.rise())
        else SegmentedBar(CalendarView.entries.map { Seg(it.label) }, CalendarView.entries.indexOf(calendarView), { onCalendarView(CalendarView.entries[it]) }, Modifier.rise())
    }
}

// ---- 5 · Quado ----

@Composable
private fun QuadoSlide() {
    SlideFrame(title = "Meet Quado", subtitle = "Say what you need the way you'd say it. Quado does the rest, and it all has an Undo.") {
        QuadoDemo(grow(300.dp).rise())
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Point(QIcons.Quado, "Tasks, events and notes", "From one sentence, or a whole list at once")
            Point(QIcons.Wave, "Listens and writes it up", "Voice notes, meetings, lectures, your journal")
            Point(QIcons.Settings, "Runs the app", "Changes settings and answers how anything works")
        }
    }
}

// ---- 2 · moving in: bring things in, or explain your schedule (second since 7.21.2) ----

@Composable
private fun ImportSlide(onImport: (ImportSource) -> Unit) {
    var guides by remember { mutableStateOf(false) }
    if (guides) MoveGuidesDialog(onDismiss = { guides = false }, onImport = onImport)
    SlideFrame(title = "Moving from another app?", subtitle = "Bring what you have, or just tell Quado how your week goes. Read on this phone; nothing comes in until you say yes.") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = grow(390.dp)) {
            // The quickest way in, first and biggest: say the week in your own words and Quado files it.
            ImportCard(QIcons.ListBullets, "Explain your schedule", "Type or paste your week and I put each thing in its place",
                listOf(com.quadrant.core.assist.ScheduleIt.TITLE to ImportSource.SCHEDULE), onImport)
            ImportCard(QIcons.Matrix, "Tasks", "Todoist, TickTick, Google Tasks or a list on paper",
                listOf("From an app" to ImportSource.TASK_FILE, "Picture" to ImportSource.TASK_PICTURE, "Camera" to ImportSource.TASK_CAMERA), onImport)
            ImportCard(QIcons.Note, "Notes", "Markdown, Keep, Evernote or a page you photograph",
                listOf("Files" to ImportSource.NOTE_FILE, "Picture" to ImportSource.NOTE_PICTURE, "Camera" to ImportSource.NOTE_CAMERA), onImport)
            ImportCard(QIcons.Calendar, "Calendar", "An .ics from Google, Apple, Outlook or Proton",
                listOf("Calendar file" to ImportSource.CALENDAR), onImport)
        }
        Spacer(Modifier.height(10.dp))
        // Step by step guides for the big apps (7.21.2): where each one hides its export.
        Text(
            "How to move from Todoist, Notion, Google and others  ›", color = Accent, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.rise().clickable { guides = true }.padding(vertical = 6.dp),
        )
        Text("Starting fresh? Continue. You can bring things in later from Settings.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.rise())
    }
}

@Composable
private fun ColumnScope.ImportCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String,
    ways: List<Pair<String, ImportSource>>, onImport: (ImportSource) -> Unit,
) {
    SlideCard(Modifier.fillMaxWidth().weight(1f), arrangement = Arrangement.Center) {
        Point(icon, title, line)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 48.dp)) {
            ways.forEach { (label, source) -> ChoiceChip(label = label, selected = false, onClick = { onImport(source) }) }
        }
    }
}

// ---- 7 · reminders, and the promise ----

/**
 * Reminders, asked for rather than assumed: the phone only ever asks once, so it is asked here,
 * with the reason beside it, not the first time something is due. Under it, the privacy promise
 * in three lines, said early because it is the reason to choose Quado.
 */
@Composable
private fun RemindersSlide(granted: Boolean, onAsk: () -> Unit) {
    SlideFrame(title = "Shall I remind you?", subtitle = "Before tasks are due and events start, at the notice you pick.") {
        SlideCard(Modifier.fillMaxWidth().then(grow(190.dp, 1f)), arrangement = Arrangement.SpaceEvenly) {
            Point(QIcons.Bell, "Tasks and events", "Five minutes, an hour or the night before")
            Point(QIcons.Timer, "Focus sessions", "A chime when the timer ends")
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(46.dp)) {
                    Icon(QIcons.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Reminders are on", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            } else QButton("Turn reminders on", onClick = onAsk, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(18.dp))
        Label("Private by design")
        SlideCard(Modifier.fillMaxWidth().then(grow(200.dp, 1f)), arrangement = Arrangement.SpaceEvenly) {
            Point(QIcons.Lock, "Everything stays on this phone", "Tasks, notes, files, and what you tell Quado")
            Point(QIcons.Person, "No sign up, no tracking", "No analytics, no ads, none of your things sent to us")
            Point(QIcons.SwapVert, "Sync only if you want it", "Between your own devices, sealed with your passcode")
        }
    }
}

// ---- 8 · the plan, and the computer ----

/**
 * The three plans as tiles side by side with their prices, the picked one's lines under them,
 * the promise, and a key box that opens only when asked for. Nobody has to buy anything:
 * "Continue with Free" is always there. Buying goes through the Quado page; the Play build
 * will take Play Billing here instead (CLAUDE.md, LAUNCH.md).
 */
@Composable
private fun PlansSlide(licenceKey: String, onKey: (String) -> Unit, onOpenKeyFile: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val web = rememberWebPrices()
    val current = remember(licenceKey) { com.quadrant.core.licence.Keys.licenceOf(licenceKey) }
    val mine = current?.tier ?: com.quadrant.core.data.Plan.FREE
    // Plus is shown first: it's the plan most people should look at, and Free is one tap away.
    var picked by remember(mine) { mutableStateOf(if (mine == com.quadrant.core.data.Plan.FREE) com.quadrant.core.data.Plan.PLUS else mine) }
    var keyOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    fun buy(what: String) {
        val link = com.quadrant.core.licence.Keys.WHERE_TO_BUY
        if (link.isBlank()) message = "$what isn't on sale yet. It will be on the Quado page soon."
        else runCatching { uri.openUri(link) }.onFailure { message = "No browser to open that with" }
    }
    SlideFrame(title = "Pick your plan", subtitle = "Free is the whole planner, for good. Change your mind any time in Settings.") {
        // Equal tiles, prices on each, so the three can be compared at a glance.
        val planMark = rememberMarkTrack()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            com.quadrant.core.data.Plan.entries.forEach { plan ->
                val on = plan == picked
                val shape = RoundedCornerShape(18.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .markChoice(planMark, plan)
                        .fillMaxHeight()
                        .rise()
                        .drawnOutline(on, shape)
                        .clip(shape)
                        .background(eased(if (on) Accent.copy(alpha = 0.12f) else Surface1))
                        .then(if (plan != com.quadrant.core.data.Plan.FREE) Modifier.premiumGlow(shape) else Modifier.border(1.dp, BorderColor, shape))
                        .clickable { picked = plan; message = null }
                        .padding(vertical = 14.dp, horizontal = 6.dp),
                ) {
                    Text(plan.label, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    if (plan == com.quadrant.core.data.Plan.FREE) {
                        Text("$0", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("for good", color = TextMuted, fontSize = 11.sp)
                    } else {
                        Text(com.quadrant.core.data.Plan.dollars(if (web) plan.webMonthlyCents else plan.monthlyCents), color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("a month", color = TextMuted, fontSize = 11.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    when {
                        plan == mine && current != null -> Text("Yours", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        plan == com.quadrant.core.data.Plan.PLUS && mine == com.quadrant.core.data.Plan.FREE -> Box(Modifier.padding(top = 6.dp)) { Tag("Our pick") }
                        plan == com.quadrant.core.data.Plan.FREE && current == null -> Text("You start here", color = TextSecondary, fontSize = 10.5.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        MarkUnder(planMark, picked, Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(12.dp))
        // The picked plan, in full: what it holds, what it adds, the honest arithmetic, the way to get it.
        SlideCard(Modifier.fillMaxWidth().then(grow(200.dp)), selected = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(picked.label, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                PlanPrice(picked, web)
            }
            Text(priceNote(picked, web), color = TextMuted, fontSize = 11.5.sp)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = true), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PlanLine(picked.allowanceLine, strong = true)
                picked.highlights.drop(if (picked == com.quadrant.core.data.Plan.FREE) 0 else 1).forEach { PlanLine(it) }
            }
            if (picked != com.quadrant.core.data.Plan.FREE && picked != mine) {
                Spacer(Modifier.height(10.dp))
                val platform = LocalPlatform.current
                BuyButtons(picked, web) { p, term -> platform.buyPlan(p, term) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(com.quadrant.core.data.Plan.PROMISE, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.rise())
        if (web) Text(com.quadrant.core.data.Plan.WEB_WHY, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
        Spacer(Modifier.height(6.dp))
        if (current != null) {
            Text("${current.tier.label} is unlocked.", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        } else if (!keyOpen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "I have a key", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { keyOpen = true }.padding(vertical = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Quado for your computer", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                        val link = com.quadrant.core.licence.Links.DOWNLOADS
                        if (link.isBlank()) message = "The computer version will be on the Quado page. One key covers both."
                        else runCatching { uri.openUri(link) }.onFailure { message = "No browser to open that with" }
                    }.padding(vertical = 6.dp),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QField(
                    value = draft, onValueChange = { draft = it.trim(); message = null }, placeholder = "Paste your key",
                    fontSize = 14, minHeight = 46, modifier = Modifier.weight(1f), onSubmit = {},
                )
                QButton("Use", onClick = {
                    when (val r = com.quadrant.core.licence.Keys.check(draft)) {
                        is com.quadrant.core.licence.KeyResult.Good -> { onKey(draft); message = "${r.licence.tier.label} unlocked." }
                        is com.quadrant.core.licence.KeyResult.Bad -> message = r.reason
                        com.quadrant.core.licence.KeyResult.Empty -> message = "Paste a key first."
                    }
                }, primary = draft.isNotBlank())
            }
            Text(
                "Open a key file", color = Accent, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpenKeyFile).padding(vertical = 6.dp),
            )
        }
        message?.let { Text(it, color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp)) }
    }
}

@Composable
private fun PlanLine(line: String, strong: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Text("✓", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Text(line, color = TextPrimary, fontSize = 13.5.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    }
}
