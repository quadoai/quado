package com.quadrant.ui


import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.drawOutline
import com.quadrant.core.time.Dates
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.time.*

/** Full-bleed page background: a soft vertical gradient so the black doesn't feel flat. */
@Composable
fun PageBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to AppBgTop, 0.35f to AppBg, 1f to AppBg)),
        content = content,
    )
}

/** Screen header. Sits below the status bar and carries the page's actions on the right. */
@Composable
fun PageHeader(
    title: String,
    eyebrow: String? = null,
    /**
     * Drops the title so wide actions get the whole header — the view picker unrolls into
     * this space, and without it the title wraps down to one character per line.
     */
    collapseTitle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // Title and buttons share a line when the whole title fits beside them. When it doesn't
    // (a narrow phone, a large text size) the buttons drop to a line of their own under it
    // rather than cutting the title to "Octob…" (7.0.0, the user's 1.4x screenshots).
    // Collapsing keeps the header's height (7.7.6, the user's video: picking a notes view made
    // the whole page jump up and back down as the title left and came back). The title fades
    // where it stands; nothing under the header moves.
    val titleAlpha by animateFloatAsState(if (collapseTitle) 0f else 1f, motionTween(if (collapseTitle) 120 else 220), label = "headerTitle")
    // The last height and title width seen with the title shown: [0] height, [1] title width.
    val kept = remember { IntArray(2) }
    androidx.compose.ui.layout.Layout(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        content = {
            Column(Modifier.graphicsLayer { alpha = titleAlpha }) {
                run {
                    if (eyebrow != null) {
                        Text(
                            eyebrow.uppercase(),
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        title,
                        style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        },
    ) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val acts = measurables[1].measure(loose)
        if (collapseTitle) {
            // The actions take the line; the header stays the height it had, and the fading title
            // keeps the width it had so it never rewraps on its way out.
            val t = if (kept[1] > 0) measurables[0].measure(loose.copy(maxWidth = kept[1])) else null
            val h = maxOf(kept[0], acts.height, t?.height ?: 0)
            return@Layout layout(constraints.maxWidth, h) {
                t?.placeRelative(0, (h - t.height) / 2)
                acts.placeRelative(constraints.maxWidth - acts.width, (h - acts.height) / 2)
            }
        }
        val titleWants = measurables[0].maxIntrinsicWidth(constraints.maxHeight)
        val side = titleWants + gap + acts.width <= constraints.maxWidth
        if (side) {
            val tw = (constraints.maxWidth - acts.width - gap).coerceAtLeast(0)
            val t = measurables[0].measure(loose.copy(maxWidth = tw))
            val h = maxOf(t.height, acts.height)
            kept[0] = h; kept[1] = tw
            layout(constraints.maxWidth, h) {
                t.placeRelative(0, (h - t.height) / 2)
                acts.placeRelative(constraints.maxWidth - acts.width, (h - acts.height) / 2)
            }
        } else {
            val t = measurables[0].measure(loose.copy(maxWidth = constraints.maxWidth))
            val between = 10.dp.roundToPx()
            kept[0] = t.height + between + acts.height; kept[1] = constraints.maxWidth
            layout(constraints.maxWidth, t.height + between + acts.height) {
                t.placeRelative(0, 0)
                acts.placeRelative(constraints.maxWidth - acts.width, t.height + between)
            }
        }
    }
}

/** Square icon button used in headers. */
@Composable
fun IconChip(icon: ImageVector, description: String, filled: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "chipScale")
    Box(
        modifier = modifier
            .size(38.dp)
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) Accent else Surface2)
            .border(1.dp, if (filled) Color.Transparent else BorderColor, RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = if (filled) OnAccent else TextSecondary, modifier = Modifier.size(19.dp))
    }
}

/**
 * [IconChip] with arbitrary contents, for glyphs that aren't a single [ImageVector] —
 * the calendar-plus in the Calendar header, for instance.
 */
@Composable
fun IconChip(description: String, filled: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "chipScale")
    Box(
        modifier = modifier
            .size(38.dp)
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) Accent else Surface2)
            .border(1.dp, if (filled) Color.Transparent else BorderColor, RoundedCornerShape(12.dp))
            .semantics { contentDescription = description }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * A small calendar with an outsized plus beside it — "add a calendar", as opposed to
 * the plain + that adds an event.
 */
@Composable
fun CalendarPlusIcon(tint: Color = TextSecondary) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        Icon(QIcons.Calendar, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Icon(QIcons.Add, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
    }
}

/**
 * Circular checkbox, reads as "task", not "form" (2026-12-01, the launch set): the tick writes
 * itself like a pen stroke, the circle dips and springs back, a soft ring ripples out, and the
 * device gives a confirm tap. Minimal keeps the tick and the haptic; Off snaps.
 */
@Composable
fun RoundCheck(checked: Boolean, tint: Color, onToggle: () -> Unit, size: Int = 24) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val fill by animateColorAsState(if (checked) tint else Color.Transparent, motionSpring(Feel.EffectFast), label = "checkFill")
    val stroke by animateColorAsState(if (checked) tint else BorderAccent, motionSpring(Feel.EffectFast), label = "checkStroke")
    val draw by animateFloatAsState(if (checked) 1f else 0f, if (checked) motionTween(240) else motionTween(110), label = "checkDraw")
    val press = remember { androidx.compose.animation.core.Animatable(1f) }
    val ring = remember { androidx.compose.animation.core.Animatable(1f) }
    val decorative = Motion.decorative
    val dip = motionSpring<Float>(Feel.SpatialFast, decorative = true)
    val ripple = motionTween<Float>(420, decorative = true)
    // Only a change the person made plays the flourish, never the first draw of a done task.
    var seen by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (seen == checked) return@LaunchedEffect
        seen = checked
        if (checked && decorative) {
            launch { press.snapTo(0.82f); press.animateTo(1f, dip) }
            ring.snapTo(0f); ring.animateTo(1f, ripple)
        }
    }
    val ink = contrastOn(tint)
    Box(
        modifier = Modifier
            .size(size.dp)
            .drawBehind {
                val r = ring.value
                if (r < 1f) drawCircle(tint.copy(alpha = (0.35f * (1f - r)).coerceIn(0f, 1f)), radius = this.size.minDimension / 2f * (1f + 0.7f * r))
            }
            .scale(press.value)
            .clip(CircleShape)
            .background(fill)
            .border(1.6.dp, stroke, CircleShape)
            // A checkbox to screen readers, with its state (audit: TalkBack said only "double tap to activate").
            .toggleable(value = checked, interactionSource = remember { MutableInteractionSource() }, indication = null, role = androidx.compose.ui.semantics.Role.Checkbox) {
                haptic.performHapticFeedback(
                    if (checked) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff
                    else androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm,
                )
                onToggle()
            }
            .drawWithContent {
                drawContent()
                val d = draw.coerceIn(0f, 1f)
                if (d > 0.01f) {
                    val w = this.size.width
                    val tick = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * 0.29f, w * 0.52f); lineTo(w * 0.44f, w * 0.66f); lineTo(w * 0.72f, w * 0.37f)
                    }
                    val m = androidx.compose.ui.graphics.PathMeasure().apply { setPath(tick, false) }
                    val part = androidx.compose.ui.graphics.Path()
                    m.getSegment(0f, m.length * d, part, true)
                    drawPath(part, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.11f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                }
            },
    )
}

/** Small rounded label, e.g. a count or a tag. */
@Composable
fun Pill(text: String, color: Color = TextSecondary, background: Color = Surface3) {
    Text(
        text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(background, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Selectable chip used for quadrant and colour pickers. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color = Accent,
    leading: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Draw the label in a particular face — used where the choice *is* a typeface. */
    font: androidx.compose.ui.text.font.FontFamily? = null,
    /** A choice that comes with Plus or Ultra: drawn in the logo's glowing outline. */
    premium: Boolean = false,
) {
    val bg by animateColorAsState(if (selected) accent.copy(alpha = 0.16f) else Surface2, tween(150), label = "chipBg")
    Row(
        modifier = Modifier
            .chosenMark(selected, accent)
            .drawnOutline(selected, RoundedCornerShape(999.dp), accent, 1.6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .then(if (premium) Modifier.premiumGlow(RoundedCornerShape(999.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(999.dp)))
            .then(if (onLongClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading?.invoke()
        Text(label, color = if (selected) TextPrimary else TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = font)
    }
}

/** App-styled text field. Single line submits on the keyboard's action key. */
@Composable
fun QField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Int = 44,
    fontSize: Int = 14,
    imeAction: ImeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    onSubmit: () -> Unit = {},
    /** What the keyboard's Next key does; null keeps the default (move to the next field). */
    onNext: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    /** Request focus (and the keyboard) as soon as the field appears. */
    autoFocus: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    // Passwords and PINs show dots (a digits only sync PIN uses the number pad, 2026-11-28).
    val hidden = keyboardType == androidx.compose.ui.text.input.KeyboardType.Password || keyboardType == androidx.compose.ui.text.input.KeyboardType.NumberPassword
    LaunchedEffect(autoFocus) { if (autoFocus) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus() } } }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = TextStyle(fontFamily = LocalAppFont.current, color = TextPrimary, fontSize = fontSize.sp),
        cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, keyboardType = keyboardType, capitalization = if (hidden) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
        visualTransformation = if (hidden) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardActions = KeyboardActions(onDone = { onSubmit() }, onGo = { onSubmit() }, onSend = { onSubmit() }, onNext = onNext?.let { f -> { f() } }),
        modifier = modifier
            .arrive()
            .focusRequester(focus)
            .heightIn(min = minHeight.dp)
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top) {
                if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, color = TextMuted, fontSize = fontSize.sp)
                    inner()
                }
            }
        },
    )
}

/** Primary / secondary buttons with a press-scale so taps feel responsive. */
@Composable
fun QButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "btnScale")
    val bg = when {
        danger -> Danger.copy(alpha = 0.16f)
        primary -> Accent
        else -> Surface2
    }
    val fg = when {
        danger -> Danger
        primary -> OnAccent
        else -> TextPrimary
    }
    Box(
        modifier = modifier
            .arrive()
            .scale(scale)
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .border(1.dp, if (primary || danger) Color.Transparent else BorderColor, RoundedCornerShape(13.dp))
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Bottom sheet drawn inside the activity window (not a Dialog) so the keyboard
 * insets, back button and page animations all behave predictably. Drag the handle
 * strip down to dismiss; tap the scrim or press back.
 */
@Composable
fun BottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    /** The sheet may refuse to close (it asks about typed words first): a refused pull springs back. */
    mayRefuse: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    // A short pull or a flick is enough: at 120dp a read view's sheet, which is barely taller
    // than that, took a long deliberate drag to put away (6.36.1).
    val dismissPx = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    // Put the keyboard away in the same frame the sheet starts leaving, so the two motions
    // read as one. The drag offset is deliberately *not* reset here — snapping it to zero
    // before the exit animation was what made a swiped-down sheet flash back up.
    val latestDismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val dismiss: () -> Unit = remember {
        {
            keyboard?.hide()
            focusManager.clearFocus()
            latestDismiss()
        }
    }
    if (visible) BackHandler(onBack = dismiss)
    // A pull that asks to close but is answered "keep editing" (a sheet with typed words asks
    // first) puts the sheet back where it was; it used to stay wherever the finger left it (7.6.1,
    // the user's video).
    val stillShown by androidx.compose.runtime.rememberUpdatedState(visible)
    val pulledAway: suspend () -> Unit = {
        dismiss()
        // Only a sheet that can say no springs back; the rest are leaving (an activity finishing
        // keeps `visible` true to the end, and must not flash back up on its way out).
        if (mayRefuse) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (stillShown) drag.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
        }
    }
    // Reset the drag when the sheet opens, not when it closes.
    LaunchedEffect(visible) { if (visible) drag.snapTo(0f) }

    // Pulling down anywhere on the sheet once its content is scrolled to the top moves the
    // sheet itself; let go past the threshold (or fling) and it closes.
    val nested = remember(dismiss) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (drag.value > 0f && available.y < 0f) {
                    val next = (drag.value + available.y).coerceAtLeast(0f)
                    val used = next - drag.value
                    scope.launch { drag.snapTo(next) }
                    return androidx.compose.ui.geometry.Offset(0f, used)
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y > 0f && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.Drag) {
                    scope.launch { drag.snapTo(drag.value + available.y) }
                    return androidx.compose.ui.geometry.Offset(0f, available.y)
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (drag.value <= 0f) return androidx.compose.ui.unit.Velocity.Zero
                if (drag.value > dismissPx || available.y > 1100f) pulledAway()
                else drag.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
                return available
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // No dark shade behind a sheet (7.5.1, the user: "black background tint every time
                    // I press on quick capture isn't a good look"); a tap outside still closes it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = dismiss),
            )
        }
        // The sheet may never reach the status bar: a strip of the page always stays visible
        // above it, and with the keyboard up the scrolling part shrinks rather than the sheet
        // growing to fill the screen.
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 44.dp),
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { androidx.compose.ui.unit.IntOffset(0, drag.value.toInt()) }
                    // A soft shadow parts the sheet from the page now that nothing dims it.
                    .shadow(24.dp, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(Surface1)
                    .border(1.dp, BorderColor, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // Grab handle — the whole strip is the drag target.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .pointerInput(dismiss) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dy -> scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) } },
                                onDragEnd = {
                                    scope.launch {
                                        if (drag.value > dismissPx) pulledAway()
                                        else drag.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
                                    }
                                },
                                onDragCancel = { scope.launch { drag.animateTo(0f) } },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(38.dp).height(4.dp).background(BorderAccent, RoundedCornerShape(2.dp)))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .nestedScroll(nested)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                ) {
                    // Each opening, what's in the sheet arrives in turn, as the tour's points do (7.6.0).
                    ArrivalScope(visible) { content() }
                }
            }
            }
        }
    }
}


/** Card container used across Settings and lists. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    padding: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .arrive()
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(22.dp))
            .padding(padding.dp),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String) {
    // With an emblem where the section has one (7.4.0): the same header the answer boxes wear.
    val icon = sectionEmblem(text)
    if (icon == null) Text(
        text.uppercase(),
        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
        color = TextMuted,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    ) else Box(Modifier.padding(start = 4.dp, bottom = 8.dp)) { EmblemHeader(icon, text, Accent) }
}

/** The emblem for a section of Settings and the like, by its name. */
private fun sectionEmblem(text: String): ImageVector? = when (text.lowercase()) {
    "your day" -> QIcons.Sun
    "invitations", "my calendars" -> QIcons.Event
    "backup and restore" -> QIcons.Backup
    "bring things in" -> QIcons.Download
    "starting over" -> QIcons.Trash
    "your sync account" -> QIcons.Person
    "security" -> QIcons.Lock
    "appearance", "size and motion" -> QIcons.Palette
    "asking and alerting" -> QIcons.Bell
    "profile" -> QIcons.Person
    "plan" -> QIcons.Quado
    "performance" -> QIcons.Check
    "using quado for" -> QIcons.Quado
    "notes" -> QIcons.Note
    else -> null
}

/** Transient message at the top of the content area. */
@Composable
fun Banner(message: String?, action: Pair<String, () -> Unit>? = null, onDismiss: (() -> Unit)? = null) {
    AnimatedVisibility(visible = message != null, enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut()) {
        var last by remember { mutableStateOf(message ?: "") }
        if (message != null) last = message
        // Swiped away (7.3.0, the user: "be able to swipe away notification bars within the app"):
        // sideways, up or down; it follows the finger, and past a short way it goes.
        val drag = remember(last) { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
        val scope = rememberCoroutineScope()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val far = with(density) { 72.dp.toPx() }
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .graphicsLayer {
                        translationX = drag.value.x; translationY = drag.value.y
                        alpha = 1f - (drag.value.getDistance() / (far * 2.4f)).coerceIn(0f, 0.85f)
                    }
                    .then(if (onDismiss == null) Modifier else Modifier.pointerInput(last) {
                        detectDragGestures(
                            onDragEnd = {
                                val d = drag.value
                                val gone = kotlin.math.abs(d.x) > far || kotlin.math.abs(d.y) > far * 0.5f
                                scope.launch {
                                    if (gone) { drag.animateTo(androidx.compose.ui.geometry.Offset(d.x * 3f, d.y * 3f), tween(160)); onDismiss() }
                                    else drag.animateTo(androidx.compose.ui.geometry.Offset.Zero, spring(dampingRatio = 0.7f))
                                }
                            },
                            onDragCancel = { scope.launch { drag.animateTo(androidx.compose.ui.geometry.Offset.Zero) } },
                        ) { change, amount -> change.consume(); scope.launch { drag.snapTo(drag.value + amount) } }
                    })
                    .background(Surface3, RoundedCornerShape(999.dp))
                    .border(1.dp, BorderAccent, RoundedCornerShape(999.dp))
                    .padding(start = 14.dp, end = if (action != null) 6.dp else 14.dp, top = if (action != null) 4.dp else 8.dp, bottom = if (action != null) 4.dp else 8.dp),
            ) {
                Text(last, color = TextPrimary, fontSize = 13.sp)
                if (action != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        action.first,
                        color = OnAccent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Accent)
                            .clickable(onClick = action.second)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

/** Row of equal width options with a sliding highlight, used for view modes and appearance: a [SegmentedBar]. */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = SegmentedBar(options.map { Seg(it) }, selected, onSelect, modifier)


/**
 * View switcher that unrolls to the *left* of its button rather than dropping a menu over
 * the content — so changing calendar or notes view never hides the thing you're looking at.
 * The option row scrolls horizontally, so it can't push the button off the header.
 */
@Composable
fun ViewSelector(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    icon: ImageVector,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.expandHorizontally(motionTween(300), expandFrom = Alignment.End) +
                androidx.compose.animation.fadeIn(motionTween(220)),
            exit = androidx.compose.animation.shrinkHorizontally(motionTween(220), shrinkTowards = Alignment.End) +
                androidx.compose.animation.fadeOut(motionTween(140)),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { i, label ->
                    ChoiceChip(label = label, selected = i == selected, onClick = { onSelect(i); onExpandedChange(false) })
                }
            }
        }
        IconChip(
            icon = icon,
            description = if (expanded) "Close the view picker" else "Change view",
            filled = expanded,
            onClick = { onExpandedChange(!expanded) },
        )
    }
}

/**
 * A Settings section that starts closed: the label is the button. Keeps long reference
 * sections (holidays, the guide, about) from burying the settings people actually change.
 */
@Composable
fun CollapsibleSection(
    label: String,
    summary: String,
    premium: com.quadrant.core.data.Feature? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "collapseChevron")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Surface1)
            .then(if (premium != null && locked(premium)) Modifier.premiumGlow(RoundedCornerShape(18.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(18.dp)))
            .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 500f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 15.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                    premium?.takeIf { locked(it) }?.let { Spacer(Modifier.width(8.dp)); PremiumBadge(com.quadrant.core.data.Plan.firstWith(it).label) }
                }
                if (!expanded) {
                    Spacer(Modifier.height(2.dp))
                    Text(summary, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Icon(QIcons.ExpandMore, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp).rotate(rotation))
        }
        // The contents fade in as the card opens, and out as it folds (7.5.2): before, they
        // popped in at full strength while only the card's height eased.
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.fadeIn(motionTween(240, delayMillis = 60)),
            exit = androidx.compose.animation.fadeOut(motionTween(140)),
        ) { Column(content = content) }
    }
}

/** Switch row used by Settings and the editors. */
@Composable
fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, padded: Boolean = true, premium: com.quadrant.core.data.Feature? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .arrive()
            .then(if (premium != null && locked(premium)) Modifier.premiumRow() else Modifier)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onChange(!checked) }
            .padding(horizontal = if (padded) 16.dp else 0.dp, vertical = if (padded) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
                premium?.takeIf { locked(it) }?.let { Spacer(Modifier.width(8.dp)); PremiumBadge(com.quadrant.core.data.Plan.firstWith(it).label) }
            }
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        QSwitch(checked = checked, onChange = onChange)
    }
}

/** App-coloured switch, shared by [ToggleRow] and the editor rows. */
@Composable
fun QSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = OnAccent,
            checkedTrackColor = Accent,
            uncheckedThumbColor = TextSecondary,
            uncheckedTrackColor = Surface3,
            uncheckedBorderColor = BorderAccent,
        ),
    )
}

/** Checkbox-style row (round check + label) used for "add to calendar" and similar. */
@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .arrive()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 6.dp)
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        RoundCheck(checked = checked, tint = Accent, onToggle = { if (enabled) onChange(!checked) }, size = 20)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = TextPrimary, fontSize = 14.sp)
            if (subtitle != null) Text(subtitle, color = TextMuted, fontSize = 11.5.sp)
        }
    }
}

/** Horizontal scroll of chips — keeps long option lists (reminders, durations) on one line. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()),
        content = content,
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun QDatePickerDialog(initial: kotlinx.datetime.LocalDate, onDismiss: () -> Unit, onPick: (kotlinx.datetime.LocalDate) -> Unit) {
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = initial.startMillis(kotlinx.datetime.TimeZone.UTC),
        yearRange = (Dates.today().year - Dates.YEAR_SPAN)..(Dates.today().year + Dates.YEAR_SPAN),
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            DialogAction(confirm = true) {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onPick(dateOfMillis(it, kotlinx.datetime.TimeZone.UTC)) }
                    onDismiss()
                }) { Text("Set", color = Accent, fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = { DialogAction(confirm = false) { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } } },
        colors = androidx.compose.material3.DatePickerDefaults.colors(containerColor = Surface1),
    ) { NoDialogShade(); androidx.compose.material3.DatePicker(state = state, colors = quadrantDatePickerColors()) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun QTimePickerDialog(title: String, initial: kotlinx.datetime.LocalTime, onDismiss: () -> Unit, onPick: (kotlinx.datetime.LocalTime) -> Unit) {
    val state = androidx.compose.material3.rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        NoDialogShade()
        Column(
            modifier = Modifier
                .shadow(28.dp, RoundedCornerShape(24.dp))
                .background(Surface1, RoundedCornerShape(24.dp))
                .border(1.dp, BorderColor, RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.TimePicker(
                state = state,
                colors = androidx.compose.material3.TimePickerDefaults.colors(
                    clockDialColor = Surface2,
                    clockDialSelectedContentColor = OnAccent,
                    clockDialUnselectedContentColor = TextPrimary,
                    selectorColor = Accent,
                    periodSelectorBorderColor = BorderColor,
                    periodSelectorSelectedContainerColor = Accent.copy(alpha = 0.2f),
                    periodSelectorSelectedContentColor = TextPrimary,
                    periodSelectorUnselectedContentColor = TextSecondary,
                    timeSelectorSelectedContainerColor = Accent.copy(alpha = 0.2f),
                    timeSelectorSelectedContentColor = TextPrimary,
                    timeSelectorUnselectedContainerColor = Surface2,
                    timeSelectorUnselectedContentColor = TextSecondary,
                ),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DialogAction(confirm = false) { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
                DialogAction(confirm = true) {
                    TextButton(onClick = { onPick(kotlinx.datetime.LocalTime.of(state.hour, state.minute)); onDismiss() }) {
                        Text("Set", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun quadrantDatePickerColors() = androidx.compose.material3.DatePickerDefaults.colors(
    containerColor = Surface1,
    titleContentColor = TextSecondary,
    headlineContentColor = TextPrimary,
    weekdayContentColor = TextMuted,
    subheadContentColor = TextSecondary,
    yearContentColor = TextSecondary,
    currentYearContentColor = Accent,
    selectedYearContentColor = OnAccent,
    selectedYearContainerColor = Accent,
    dayContentColor = TextPrimary,
    selectedDayContentColor = OnAccent,
    selectedDayContainerColor = Accent,
    todayContentColor = Accent,
    todayDateBorderColor = Accent,
    navigationContentColor = TextSecondary,
)



/**
 * Ask Quado about something. The one control drawn in the mark's own four colours, so it never
 * reads as just another grey chip: a note's way to Quado, and anywhere else Quado is offered.
 */
@Composable
fun AskQuadoChip(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "Ask Quado") {
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "askScale")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .height(38.dp)
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .semantics { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
    ) {
        Icon(QIcons.Quado, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Hands a note, task or event to Quado: given the hand over token, MainActivity moves to Quado and
 * sends it. Null where there is no Quado to hand to (the widgets' dialogs), and then the long press
 * menus leave the row out.
 */
val LocalAskQuado = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * "Ask Quado" at the top of a long press menu, in the same four colours as the Quado button, so the
 * way to Quado looks the same wherever it is offered.
 */
@Composable
fun AskQuadoMenuItem(onClick: () -> Unit) {
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .semantics { contentDescription = "Ask Quado" }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Icon(QIcons.Quado, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text("Ask Quado", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Every drop down menu in the app: a small rounded card sized to its words, with rows short
 * enough that a long menu still leaves most of the screen showing.
 */
@Composable
fun QMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    /** False for a menu shown only to be seen (the tour's): taps around it go to what's beneath. */
    focusable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.material3.MaterialTheme(
        colorScheme = androidx.compose.material3.MaterialTheme.colorScheme.copy(surface = Surface2, surfaceContainer = Surface2),
        shapes = androidx.compose.material3.MaterialTheme.shapes.copy(extraSmall = shape),
    ) {
        androidx.compose.material3.DropdownMenu(
            expanded = expanded, onDismissRequest = onDismissRequest,
            modifier = modifier.background(Surface2).border(1.dp, BorderColor, shape).widthIn(max = 280.dp),
            properties = androidx.compose.ui.window.PopupProperties(focusable = focusable, dismissOnClickOutside = focusable),
        ) { ArrivalScope(expanded, first = 20L, gap = 32L) { Column { content() } } }
    }
}

/** One row of a [QMenu]: an icon (or a dot), the words, and an optional line under them. */
@Composable
fun QMenuItem(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    danger: Boolean = false,
    accent: Boolean = false,
    sub: String? = null,
    maxLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Comes with Plus or Ultra: the row wears the logo's glowing outline. */
    premium: Boolean = false,
) {
    val color = when { danger -> Danger; accent -> Accent; else -> TextPrimary }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(min = 150.dp)
            .arrive(8.dp)
            .then(if (premium) Modifier.padding(horizontal = 4.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp)).premiumGlow(RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick)
            .heightIn(min = 38.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        when {
            leading != null -> { Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) { leading() }; Spacer(Modifier.width(10.dp)) }
            icon != null -> {
                Icon(icon, contentDescription = null, tint = if (danger) Danger else if (accent) Accent else TextSecondary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = color, fontSize = 14.sp, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(10.dp)); trailing() }
    }
}

/** One plain row of a long press menu. */
@Composable
fun MenuRow(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) =
    QMenuItem(label, onClick, icon = icon, danger = danger)

/**
 * The long press menu of a task or an event: Ask Quado first (when there is a Quado to ask), then
 * whatever the place offers.
 */
@Composable
fun ItemMenu(expanded: Boolean, onDismiss: () -> Unit, token: String, inert: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val ask = LocalAskQuado.current
    QMenu(expanded = expanded, onDismissRequest = onDismiss, focusable = !inert) {
        // Shown by the tour (inert): there to be seen, not used.
        if (ask != null) AskQuadoMenuItem { if (!inert) { onDismiss(); ask(token) } }
        content()
    }
}

/**
 * The outline that marks a Plus or Ultra feature: the mark's four colours running slowly round
 * the edge, with a soft light that breathes in and out every few seconds. Quiet by design: thin,
 * slow, and still when the person has turned animation down (Settings → Animation).
 *
 * It goes on the control itself (a tile, a chip, a row, a menu item) for everything that comes
 * with Plus or Ultra, wherever it appears and whatever plan the person is on (the user, 6.35.0:
 * "every feature in the app that is not available in free mode"). [premiumRow] is the same for
 * a row in a list, inset a little so the outline doesn't touch the card's edges.
 */
@Composable
fun Modifier.premiumGlow(shape: androidx.compose.ui.graphics.Shape, width: androidx.compose.ui.unit.Dp = 1.5.dp): Modifier {
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    // A page beside the one on screen stays composed; its glow holds still until it's shown (7.6.10).
    val moving = Motion.decorative && LocalPageShown.current
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "premiumGlow")
    val turn = if (moving) t.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(14000, easing = androidx.compose.animation.core.LinearEasing)), label = "glowTurn")
        else remember { mutableStateOf(35f) }
    val breathe = if (moving) t.animateFloat(0.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(3200, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "glowBreathe")
        else remember { mutableStateOf(0.6f) }
    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = width.toPx()
        val r = maxOf(size.width, size.height)
        onDrawWithContent {
            drawContent()
            // A gradient whose direction turns: the colours seem to travel round the edge.
            val a = (turn.value.toDouble() * kotlin.math.PI / 180.0)
            val dx = (kotlin.math.cos(a) * r / 2).toFloat(); val dy = (kotlin.math.sin(a) * r / 2).toFloat()
            val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
            val brush = Brush.linearGradient(colors + colors.first(), start = c - androidx.compose.ui.geometry.Offset(dx, dy), end = c + androidx.compose.ui.geometry.Offset(dx, dy))
            // The light: a wide, faint stroke under the line, breathing.
            drawOutline(outline, brush, alpha = 0.22f * breathe.value, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke * 5f))
            drawOutline(outline, brush, alpha = 0.55f + 0.4f * breathe.value, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
    }
}

/** [premiumGlow] for a row in a list or settings card. */
@Composable
fun Modifier.premiumRow(): Modifier = this
    .padding(horizontal = 8.dp, vertical = 3.dp)
    .clip(RoundedCornerShape(14.dp))
    .premiumGlow(RoundedCornerShape(14.dp))

/** "Plus" or "Ultra", small, in the glowing outline: which plan a feature comes with. */
@Composable
fun PremiumBadge(label: String) {
    Text(
        label, color = TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp,
        modifier = Modifier.premiumGlow(RoundedCornerShape(999.dp), 1.dp).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * A lazy list row that slides to its new place when the rows around it come, go or move, instead
 * of jumping there (7.5.2, the user: "any place in the app that doesn't have a smooth animation
 * should be updated"). Wrap an item's content in it; the list must give its items keys.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun androidx.compose.foundation.lazy.LazyItemScope.Glide(content: @Composable () -> Unit) {
    Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))) { content() }
}

/**
 * Fades and lifts the content in whenever [key] changes, so swapping what a page shows (a view,
 * a scope, a settings page, list or matrix) never cuts straight from one to the other (7.5.2).
 * The new content's first frame is already transparent: the [Animatable] is made in composition
 * with the key, not reset by an effect a frame later. The first showing doesn't fade.
 */
fun Modifier.enterOn(key: Any?): Modifier = composed {
    var first by remember { mutableStateOf(true) }
    val a = remember(key) { androidx.compose.animation.core.Animatable(if (first) 1f else 0f) }
    val spec = motionTween<Float>(260)
    LaunchedEffect(key) { 
        first = false
        // Start once the new content has drawn a frame: on a heavy page the first frame can
        // take longer than the whole fade, which then ends before anything is seen.
        androidx.compose.runtime.withFrameNanos { }
        a.animateTo(1f, spec)
     }
    graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 10.dp.toPx()
    }
}

/** A colour that eases to each new value instead of switching (7.5.2): picked, on and off states. */
@Composable
fun eased(target: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
    animateColorAsState(target, motionTween(200), label = "eased").value

/**
 * The picked mark (7.5.7, the user: "use the same outline wrap around animation and style for the
 * theme … on every single other option"). When [on] turns true an outline in [color] draws itself
 * round the control from its top left corner, the way the theme picker's screens do, and fades
 * when it turns false. [outset] puts the line outside the edge (leave room for it: a scrolling row
 * clips); at 0 it runs along the edge itself. [tick] pops the theme picker's tick into the top right
 * corner as the line closes, for cards. A new [replay] draws it again from the start (a highlight
 * that slides to another place). Motion off snaps it on and off.
 */
fun Modifier.drawnOutline(
    on: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    color: Color? = null,
    width: androidx.compose.ui.unit.Dp = 2.dp,
    outset: androidx.compose.ui.unit.Dp = 0.dp,
    tick: Boolean = false,
    replay: Any? = Unit,
): Modifier = composed {
    val moving = Motion.essential
    val ink = color ?: Accent
    val tickInk = contrastOn(ink)
    var first by remember { mutableStateOf(true) }
    val ring = remember(replay) { androidx.compose.animation.core.Animatable(if (on && first) 1f else 0f) }
    LaunchedEffect(on, moving, replay) {
        first = false
        if (!moving) { ring.snapTo(if (on) 1f else 0f); return@LaunchedEffect }
        if (!on) { ring.animateTo(0f, tween(180)); return@LaunchedEffect }
        if (ring.value >= 1f) return@LaunchedEffect
        ring.snapTo(0f)
        ring.animateTo(1f, tween(620, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    drawWithCache {
        val w = width.toPx()
        // Where the middle of the line runs: outside the edge, or just inside it.
        val e = if (outset > 0.dp) outset.toPx() else -w / 2f
        val grown = androidx.compose.ui.geometry.Size(size.width + 2 * e, size.height + 2 * e)
        val path = androidx.compose.ui.graphics.Path().apply {
            when (val o = shape.createOutline(grown, layoutDirection, this@drawWithCache)) {
                is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(o.rect)
                is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(o.roundRect)
                is androidx.compose.ui.graphics.Outline.Generic -> addPath(o.path)
            }
            translate(androidx.compose.ui.geometry.Offset(-e, -e))
        }
        val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
        val drawn = androidx.compose.ui.graphics.Path()
        onDrawWithContent {
            drawContent()
            val g = ring.value
            if (g <= 0.001f) return@onDrawWithContent
            drawn.reset()
            measure.getSegment(0f, measure.length * g, drawn, true)
            drawPath(drawn, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            if (!tick) return@onDrawWithContent
            val t = ((g - 0.55f) / 0.45f).coerceIn(0f, 1f)
            if (t <= 0f) return@onDrawWithContent
            val pop = if (t < 0.7f) t / 0.7f * 1.18f else 1.18f - (t - 0.7f) / 0.3f * 0.18f
            val rad = 8.dp.toPx() * pop
            val c = androidx.compose.ui.geometry.Offset(size.width - 11.dp.toPx(), 11.dp.toPx())
            drawCircle(ink, rad, c)
            val u = rad / 8f
            val mark = androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x - 3.4f * u, c.y + 0.2f * u); lineTo(c.x - 0.9f * u, c.y + 2.6f * u); lineTo(c.x + 3.6f * u, c.y - 2.4f * u)
            }
            drawPath(mark, tickInk, style = androidx.compose.ui.graphics.drawscope.Stroke(1.7f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

/**
 * The header of a full screen tool (7.5.7, the user: the scanner's and PDF tools' screens looked
 * out of date beside the rest): the tab pages' look, a small line in capitals over a large title,
 * with an optional line under it, the screen's own buttons, and close at the right. [back] puts a
 * back arrow at the left instead, for a step inside the tool.
 */
@Composable
fun ToolHeader(
    eyebrow: String,
    title: String,
    onClose: () -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp)) {
        if (back != null) { IconChip(QIcons.ArrowBack, "Back", onClick = back); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) { Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(6.dp)) }
                Text(eyebrow.uppercase(), style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
            }
            Spacer(Modifier.height(2.dp))
            // Specs are built here: transitionSpec isn't composable scope.
            val enter = androidx.compose.animation.fadeIn(motionTween(200)); val exit = androidx.compose.animation.fadeOut(motionTween(140))
            androidx.compose.animation.AnimatedContent(
                targetState = title, label = "toolTitle",
                transitionSpec = { enter togetherWith exit },
            ) { t -> Text(t, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, color = TextPrimary, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = TextMuted, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        if (back == null) { Spacer(Modifier.width(8.dp)); IconChip(QIcons.Close, "Close", onClick = onClose) }
    }
}

/**
 * Tools laid side by side on one rounded surface (7.5.7): each a [ToolAction], its icon above its
 * words, in place of a row of plain chips. Children share the width evenly.
 */
@Composable
fun ToolBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.arrive().fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

/** One tool in a [ToolBar]: an icon in a tinted square over a short label. [lit] marks one that is on. */
@Composable
fun RowScope.ToolAction(icon: ImageVector, label: String, lit: Boolean = false, danger: Boolean = false, enabled: Boolean = true, flip: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "toolPress")
    val tint = if (danger) Danger else Accent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f).padding(vertical = 6.dp),
    ) {
        Box(
            Modifier.scale(scale).size(38.dp).drawnOutline(lit, RoundedCornerShape(12.dp), tint, 1.5.dp).clip(RoundedCornerShape(12.dp))
                .background(eased(if (lit) tint.copy(alpha = 0.24f) else tint.copy(alpha = 0.12f))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp).graphicsLayer { if (flip) scaleX = -1f }) }
        Spacer(Modifier.height(5.dp))
        Text(
            label, color = if (danger) Danger else TextSecondary, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * The tour's entrance, everywhere (7.6.0, the user: "make sure the animation used in the tutorial
 * is present on almost all interactions within the app where it is appropriate"). The tour's
 * points arrive one after another, each fading in as it slides the last few dp into place on a
 * soft spring. An [ArrivalScope] opens a queue (a sheet, a dialog, a menu, a settings page, one of
 * Quado's answers); each [arrive] inside it takes the next place, in the order first composed.
 * Menus and dialogs use a quicker beat than the tour. Anything composed well after the scope opened
 * (rows scrolled into view later, a row added) is simply there. Outside a scope [arrive] does
 * nothing, so components can wear it everywhere. Minimal keeps the fade without the slide; Off
 * shows everything at once.
 */
class Arrival(internal val opened: Long, internal val first: Long, internal val gap: Long) {
    internal var count = 0
}

val LocalArrival = androidx.compose.runtime.compositionLocalOf<Arrival?> { null }

/** Opens a new queue whenever [key] changes. [first] is the wait before the first, [gap] between the rest. */
@Composable
fun ArrivalScope(key: Any?, first: Long = 70L, gap: Long = 60L, content: @Composable () -> Unit) {
    val arrival = remember(key) { Arrival(uptimeMillis(), first, gap) }
    CompositionLocalProvider(LocalArrival provides arrival, content = content)
}

/** Takes this content's turn in the nearest [ArrivalScope]: fade in and slide [by] into place. */
fun Modifier.arrive(by: androidx.compose.ui.unit.Dp = 12.dp): Modifier = composed {
    val a = LocalArrival.current ?: return@composed Modifier
    val moving = Motion.essential
    val slide = Motion.decorative
    val order = remember(a) { a.count++ }.coerceAtMost(ARRIVE_MAX)
    val late = remember(a) { uptimeMillis() - a.opened > a.first + a.gap * ARRIVE_MAX + 250 }
    val v = remember(a) { androidx.compose.animation.core.Animatable(if (!moving || late) 1f else 0f) }
    LaunchedEffect(a, moving) {
        if (!moving) { v.snapTo(1f); return@LaunchedEffect }
        if (v.value >= 1f) return@LaunchedEffect
        kotlinx.coroutines.delay(a.first + a.gap * order)
        v.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 300f))
    }
    graphicsLayer {
        alpha = v.value.coerceIn(0f, 1f)
        if (slide) translationX = (1f - v.value) * by.toPx()
    }
}

/** Past this many, the rest of a queue arrive together: a long list shouldn't keep people waiting. */
private const val ARRIVE_MAX = 9

/** One choice in a [SegmentedBar]: its words, and optionally an icon, a colour dot, its own face. */
/**
 * The little mark under a choice (7.6.8, the user: the bar under the picked theme "should
 * literally be under every single place where there is a bar or button or any place where select
 * from more than 1 option, so that way the user knows where they are and what they selected").
 * [target] is the middle of the chosen thing in this row's own pixels, null for nothing chosen.
 * Like the theme picker's, its two ends move on their own springs, so it stretches across to the
 * new choice and gathers itself. [shift] is read while drawing (a scrolling row's offset).
 */
@Composable
fun StretchMark(
    target: Float?, modifier: Modifier = Modifier, tint: Color = Accent, half: androidx.compose.ui.unit.Dp = 10.dp, shift: () -> Float = { 0f },
    /** What is chosen. When given, the mark only stretches when it changes and otherwise stays under its thing as that moves (a sliding row). */
    choice: Any? = null,
) {
    val moving = Motion.essential
    val left = remember { androidx.compose.animation.core.Animatable(0f) }
    val right = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    var lastChoice by remember { mutableStateOf<Any?>(null) }
    val halfPx = with(androidx.compose.ui.platform.LocalDensity.current) { half.toPx() }
    val shown by androidx.compose.animation.core.animateFloatAsState(if (target != null) 1f else 0f, motionTween(180), label = "markShown")
    LaunchedEffect(target) {
        val c = target ?: return@LaunchedEffect
        val l = c - halfPx; val r = c + halfPx
        val same = choice != null && choice == lastChoice
        lastChoice = choice
        if (!placed || !moving || same) { left.snapTo(l); right.snapTo(r); placed = true; return@LaunchedEffect }
        val forward = r > right.value
        val quick = spring<Float>(dampingRatio = 0.78f, stiffness = 620f)
        val slow = spring<Float>(dampingRatio = 0.72f, stiffness = 150f)
        launch { left.animateTo(l, if (forward) slow else quick) }
        launch { right.animateTo(r, if (forward) quick else slow) }
    }
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(4.dp)) {
        if (!placed || shown <= 0f) return@Canvas
        val s = shift()
        val a = minOf(left.value, right.value) - s; val b = maxOf(left.value, right.value) - s
        drawRoundRect(tint.copy(alpha = (tint.alpha * shown).coerceIn(0f, 1f)), androidx.compose.ui.geometry.Offset(a, 0f), androidx.compose.ui.geometry.Size(b - a, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2f))
    }
}

/** Where each choice in a row sits, so [MarkUnder] can sit under the chosen one (7.6.8). */
class MarkTrack {
    val centres = androidx.compose.runtime.mutableStateMapOf<Any, Float>()
    internal var origin by mutableStateOf(0f)
}

@Composable
fun rememberMarkTrack(): MarkTrack = remember { MarkTrack() }

/** One choice in a row with a [MarkUnder]: it reports where its middle is. */
fun Modifier.markChoice(track: MarkTrack, key: Any): Modifier = this.then(
    // The unclipped position: a choice half scrolled out of a row still says where its middle is.
    Modifier.onGloballyPositioned { c -> track.centres[key] = c.positionInWindow().x + c.size.width / 2f },
)

/** The mark under whichever choice of [track] is [selected] (null for none), sliding between them. */
@Composable
fun MarkUnder(track: MarkTrack, selected: Any?, modifier: Modifier = Modifier, tint: Color = Accent) {
    val at = selected?.let { track.centres[it] }
    StretchMark(at?.let { it - track.origin }, modifier.onGloballyPositioned { track.origin = it.positionInWindow().x }, tint = tint)
}

/** The mark under a chosen card in a list that runs down the page (7.6.8): grows in under it. */
@Composable
fun ChosenPill(on: Boolean, tint: Color = Accent) {
    val w by androidx.compose.animation.core.animateDpAsState(if (on) 22.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 420f), label = "chosenPill")
    if (w > 0.5.dp) Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(w).height(4.dp).clip(CircleShape).background(tint))
    }
}

/**
 * A chosen chip or card's mark, drawn just under it (7.6.8): a short pill that grows in when it is
 * picked. Drawn outside the thing's own bounds, so rows don't move when a choice is made.
 */
fun Modifier.chosenMark(on: Boolean, tint: Color): Modifier = composed {
    val w by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 420f), label = "chosenMark")
    drawWithContent {
        drawContent()
        if (w > 0.01f) {
            val full = 18.dp.toPx() * w; val h = 3.dp.toPx()
            drawRoundRect(tint.copy(alpha = (tint.alpha * w).coerceIn(0f, 1f)), androidx.compose.ui.geometry.Offset((size.width - full) / 2f, size.height + 4.dp.toPx()), androidx.compose.ui.geometry.Size(full, h), androidx.compose.ui.geometry.CornerRadius(h / 2f))
        }
    }
}

/** How many bars may still nudge to show they slide, this session (7.6.5). */
object SlideHint { var left = 3 }

data class Seg(
    val label: String,
    val icon: ImageVector? = null,
    val dot: Color? = null,
    val font: androidx.compose.ui.text.font.FontFamily? = null,
    /** Comes with Plus or Ultra and isn't on this plan: a small badge in the logo's outline. */
    val locked: Boolean = false,
)

/**
 * Choices as one bar (7.6.1, the user: "replace all buttons with bars for a cleaner and simpler
 * UI look in the app"), the look of Notes' All / Folders / Trash: one rounded strip, the picked
 * part lit by a highlight that slides there and draws its outline as it lands. Up to five share
 * the width; more, or [scroll], and the bar scrolls sideways with each part as wide as its words.
 * [selected] -1 lights nothing. [tint] colours the highlight (a box's hue); the accent otherwise.
 */
@Composable
fun SegmentedBar(
    items: List<Seg>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    // Scroll only when the words won't share the width: a handful of short ones fit side by side.
    scroll: Boolean = items.size > 6 || items.sumOf { it.label.length + (if (it.dot != null) 2 else 0) } > 38,
) {
    val sfx = com.quadrant.ui.LocalSfx.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val xs = remember(items.size) { mutableStateListOf<Float>().apply { repeat(items.size) { add(0f) } } }
    val ws = remember(items.size) { mutableStateListOf<Float>().apply { repeat(items.size) { add(0f) } } }
    val lit = tint ?: (if (selected in items.indices) items[selected].dot else null) ?: Accent
    val moving = Motion.essential
    val hx = remember { androidx.compose.animation.core.Animatable(0f) }
    val hw = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val latestSelected by rememberUpdatedState(selected)
    val latestSelect by rememberUpdatedState(onSelect)
    val tx = xs.getOrElse(selected) { 0f }; val tw = ws.getOrElse(selected) { 0f }
    LaunchedEffect(selected, tx, tw) {
        if (selected !in items.indices || tw <= 0f) return@LaunchedEffect
        if (!placed || !moving) { hx.snapTo(tx); hw.snapTo(tw); placed = true; return@LaunchedEffect }
        val spec = spring<Float>(dampingRatio = 0.82f, stiffness = 520f)
        launch { hx.animateTo(tx, spec) }
        hw.animateTo(tw, spec)
    }
    // That it slides, shown (7.6.5, the user: "have an indication that it slides in some way"): the
    // first few bars of a session nudge their highlight across and back once; the highlight wears a
    // grip at each end, and it can be dragged to another part.
    LaunchedEffect(placed) {
        if (!placed || !moving || scroll || SlideHint.left <= 0 || selected !in items.indices || items.size < 2) return@LaunchedEffect
        SlideHint.left--
        kotlinx.coroutines.delay(450)
        val from = hx.value
        val step = with(density) { 16.dp.toPx() } * (if (selected == items.lastIndex) -1 else 1)
        hx.animateTo(from + step, tween(240))
        hx.animateTo(from, spring(dampingRatio = 0.45f, stiffness = 360f))
    }
    val scrollState = rememberScrollState()
    // A picked part past the edge is brought into view, so the highlight is never off screen.
    LaunchedEffect(selected, tx, tw) {
        if (!scroll || selected !in items.indices || tw <= 0f) return@LaunchedEffect
        val view = scrollState.viewportSize.toFloat()
        if (view <= 0f) return@LaunchedEffect
        if (tx < scrollState.value || tx + tw > scrollState.value + view) scrollState.animateScrollTo((tx + tw / 2f - view / 2f).toInt().coerceAtLeast(0))
    }
    Column(modifier.fillMaxWidth()) {
    Box(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(3.dp),
    ) {
        Box(
            if (scroll) Modifier.horizontalScroll(scrollState)
            else Modifier.fillMaxWidth().pointerInput(items.size) {
                // The highlight follows a finger along the bar and settles on the part it's let go over.
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val c = hx.value + hw.value / 2f
                        val i = xs.indices.minByOrNull { kotlin.math.abs(xs[it] + ws[it] / 2f - c) } ?: return@detectHorizontalDragGestures
                        if (i != latestSelected) { sfx(com.quadrant.ui.Sound.TAP); latestSelect(i) }
                        if (i == latestSelected || latestSelected !in xs.indices) scope.launch { hx.animateTo(xs.getOrElse(latestSelected) { xs[i] }, spring(dampingRatio = 0.82f, stiffness = 520f)) }
                    },
                    onDragCancel = { scope.launch { hx.animateTo(xs.getOrElse(latestSelected) { 0f }) } },
                ) { change, dx ->
                    if (latestSelected !in xs.indices) return@detectHorizontalDragGestures
                    change.consume()
                    val end = (xs.lastOrNull() ?: 0f) + (ws.lastOrNull() ?: 0f) - hw.value
                    scope.launch { hx.snapTo((hx.value + dx).coerceIn(0f, end.coerceAtLeast(0f))) }
                }
            },
        ) {
            if (selected in items.indices && placed) {
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(hx.value.toInt(), 0) }
                        .width(with(density) { hw.value.toDp() })
                        .height(38.dp)
                        .drawnOutline(true, RoundedCornerShape(11.dp), lit, 1.5.dp, replay = selected)
                        .clip(RoundedCornerShape(11.dp))
                        .background(lit.copy(alpha = 0.16f))
                        .then(if (scroll) Modifier else Modifier.drawBehind {
                            // A grip at each end: this can be slid.
                            val h = 10.dp.toPx(); val w = 1.6.dp.toPx(); val inset = 4.dp.toPx(); val y = (size.height - h) / 2f
                            val grip = lit.copy(alpha = 0.45f)
                            drawRoundRect(grip, androidx.compose.ui.geometry.Offset(inset, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w))
                            drawRoundRect(grip, androidx.compose.ui.geometry.Offset(size.width - inset - w, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w))
                        }),
                )
            }
            Row(if (scroll) Modifier else Modifier.fillMaxWidth()) {
                items.forEachIndexed { i, seg ->
                    val on = i == selected
                    val ink by animateColorAsState(if (on) TextPrimary else TextSecondary, motionTween(180), label = "segInk")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .then(if (scroll) Modifier.widthIn(min = 64.dp) else Modifier.weight(1f))
                            .height(38.dp)
                            .onGloballyPositioned { c -> if (i < xs.size) { xs[i] = c.positionInParent().x; ws[i] = c.size.width.toFloat() } }
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { sfx(com.quadrant.ui.Sound.TAP); onSelect(i) }
                            .semantics { this.selected = on; role = androidx.compose.ui.semantics.Role.Tab }
                            .padding(horizontal = if (scroll) 14.dp else 4.dp),
                    ) {
                        seg.dot?.let { Box(Modifier.size(7.dp).clip(CircleShape).background(it)); Spacer(Modifier.width(6.dp)) }
                        seg.icon?.let { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(5.dp)) }
                        Text(
                            seg.label, color = ink, fontSize = 12.5.sp, fontFamily = seg.font, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        )
                        if (seg.locked) { Spacer(Modifier.width(5.dp)); Box(Modifier.size(6.dp).premiumGlow(CircleShape, 1.dp)) }
                    }
                }
            }
        }
        // More past the edge: a fade and an arrow, so a bar that scrolls says so.
        if (scroll) {
            if (scrollState.canScrollForward) Box(
                Modifier.align(Alignment.CenterEnd).width(30.dp).height(38.dp)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Surface2.copy(alpha = 0f), Surface2))),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp)) }
            if (scrollState.canScrollBackward) Box(
                Modifier.align(Alignment.CenterStart).width(30.dp).height(38.dp)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Surface2, Surface2.copy(alpha = 0f)))),
                contentAlignment = Alignment.CenterStart,
            ) { Icon(QIcons.ChevronLeft, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp)) }
        }
    }
    // The mark under the choice made (7.6.8): every bar says where you are.
    val pad = with(density) { 3.dp.toPx() }
    StretchMark(if (selected in items.indices && tw > 0f) pad + tx + tw / 2f else null, Modifier.padding(top = 5.dp), tint = lit, shift = { if (scroll) scrollState.value.toFloat() else 0f })
    }
}

/** A box's header: the emblem, the label in small capitals, and anything on the right. */
@Composable
fun EmblemHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label.uppercase(), color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}
