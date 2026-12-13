package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.TaskColor

/**
 * A panel, drawn the way the phone draws its cards (7.0.0): a solid surface with a hairline
 * edge and a 20 dp corner; a box's own colour, when it has one, washes faintly down from the top.
 */
@Composable
fun Card(modifier: Modifier = Modifier, padding: Int = 14, tint: Color? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .arrive()
            .clip(shape)
            .background(Surface1)
            .then(if (tint != null) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.07f), Color.Transparent))) else Modifier)
            .border(1.dp, BorderColor, shape) // modern pass (7.9.0): a quiet hairline, the tint only washes
            .padding(padding.dp),
    ) { content() }
}

/** A label rather than a sentence: small, spaced, monospace. The app's second voice. */
@Composable
fun Marker(text: String, modifier: Modifier = Modifier, color: Color? = null, size: Int = 10) {
    Text(
        text.uppercase(),
        color = color ?: TextMuted,
        fontSize = size.sp,
        fontFamily = Mono,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier,
    )
}

/** A small pill, used for filters, view switches and every secondary action. */
@Composable
fun Chip(
    text: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    enabled: Boolean = true,
    /** Comes with Plus or Ultra: drawn in the logo's glowing outline. */
    premium: Boolean = false,
    onClick: () -> Unit,
) {
    // The phone's chip (7.0.0): plain sans, a tinted fill and edge when picked, a shade on hover.
    val (source, hovered) = rememberHover()
    val accent = tint ?: Accent
    val fill by androidx.compose.animation.animateColorAsState(
        when {
            !enabled -> Surface2
            selected -> accent.copy(alpha = 0.16f)
            hovered.value -> Surface3
            else -> Surface2
        },
        motionTween(160),
    )
    Text(
        text,
        color = when { !enabled -> TextMuted; selected || hovered.value -> TextPrimary; else -> TextSecondary },
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .chosenMark(selected, accent)
            .liftOnHover(lift = 1.03f, press = 0.97f, source = source)
            .drawnOutline(selected, RoundedCornerShape(999.dp), accent, 1.6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(fill)
            .then(if (premium) Modifier.premiumGlow(RoundedCornerShape(999.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(999.dp)))
            .then(if (enabled) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
            .clickable(enabled = enabled, interactionSource = source, indication = null) { onClick() }
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}

/** The one filled button. Anything secondary is a [Chip]. */
@Composable
fun Btn(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val fill = when {
        !enabled -> Surface3
        danger -> Danger
        primary -> Accent
        else -> Surface2
    }
    val (source, hovered) = rememberHover()
    val shown by androidx.compose.animation.animateColorAsState(
        if (hovered.value && enabled && Motion.decorative) fill.brighten(0.10f) else fill,
        motionTween(170),
    )
    // The phone's button (7.0.0): a 13 dp corner, sans, semibold.
    Text(
        text,
        color = if (!enabled) TextMuted else if (primary || danger) contrastOn(fill) else TextPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .liftOnHover(lift = 1.03f, press = 0.97f, source = source)
            .clip(RoundedCornerShape(13.dp))
            .background(shown)
            .border(1.dp, if (primary || danger) Color.Transparent else BorderColor, RoundedCornerShape(13.dp))
            .then(if (enabled) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
            .clickable(enabled = enabled, interactionSource = source, indication = null) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

/** A step towards white, for hover states that should keep their own hue. */
fun Color.brighten(f: Float) = Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, alpha)

/**
 * A text box. Compose's own field owns too much chrome for this layout, so this is a plain
 * [BasicTextField] over the app's surfaces, with the placeholder drawn underneath.
 */
@Composable
fun Field(
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    fontSize: Int = 13,
    weight: FontWeight = FontWeight.Normal,
    enabled: Boolean = true,
    onEnter: (() -> Unit)? = null,
    /** Dots instead of letters: passwords and passcodes. */
    secret: Boolean = false,
    /** No box round it: words edited where they stand (a task's steps). */
    plain: Boolean = false,
    /** Struck through, muted: a finished step. */
    strike: Boolean = false,
) {
    Box(
        if (plain) modifier.padding(vertical = 2.dp) else modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = TextMuted, fontSize = fontSize.sp)
        BasicTextField(
            value = value,
            onValueChange = onValue,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = TextStyle(
                fontFamily = LocalAppFont.current, color = if (strike) TextMuted else TextPrimary, fontSize = fontSize.sp, fontWeight = weight,
                textDecoration = if (strike) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            ),
            cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(imeAction = if (onEnter != null) ImeAction.Done else ImeAction.Default),
            keyboardActions = KeyboardActions(onDone = { onEnter?.invoke() }),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().then(
                if (onEnter != null && !singleLine) Modifier.onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { onEnter(); true } else false
                } else Modifier,
            ),
        )
    }
}

/** A labelled row in an editor or the settings list. */
@Composable
fun Labelled(label: String, hint: String = "", content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Marker(label)
        Spacer(Modifier.height(5.dp))
        content()
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(hint, color = TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Marker(text, modifier)

/** A preference row: name, explanation and a switch. */
@Composable
fun Toggle(label: String, blurb: String = "", checked: Boolean, enabled: Boolean = true, premium: com.quadrant.core.data.Feature? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(10.dp))
            // A Plus or Ultra switch wears the logo's outline round the whole row.
            .then(if (premium != null && locked(premium)) Modifier.premiumGlow(RoundedCornerShape(10.dp)) else Modifier)
            .then(if (enabled) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier).clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 7.dp, horizontal = if (premium != null) 10.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = if (enabled) TextPrimary else TextMuted, fontSize = 13.sp)
                premium?.takeIf { locked(it) }?.let { Spacer(Modifier.width(8.dp)); PremiumBadge(com.quadrant.core.data.Plan.firstWith(it).label) }
            }
            if (blurb.isNotBlank()) Text(blurb, color = TextMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked, onCheckedChange = { onChange(it) }, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent, checkedTrackColor = Accent,
                uncheckedThumbColor = TextMuted, uncheckedTrackColor = Surface3, uncheckedBorderColor = BorderColor,
            ),
        )
    }
}

/**
 * The panel every editor sits in. Clicking away closes it, Escape does too. No dark shade behind
 * it (7.5.1, as on the phone): a shadow parts it from the page.
 */
@Composable
fun Overlay(onDismiss: () -> Unit, width: Int = 520, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().clickable(
            indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        ) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .popIn()
                .widthIn(max = width.dp)
                .heightIn(max = 720.dp)
                .shadow(32.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black.copy(alpha = 0.6f), spotColor = Color.Black.copy(alpha = 0.6f))
                .clip(RoundedCornerShape(18.dp))
                .background(Surface1)
                .border(1.dp, BorderAccent, RoundedCornerShape(18.dp))
                .clickable(
                    indication = null,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                ) {}
                .padding(18.dp),
        ) { ArrivalScope(Unit) { content() } }
    }
}

/**
 * The title row of an overlay: what this is, and a way out. With an [eyebrow] it wears the tool
 * header the phone's full screen tools have (7.5.7): a line in capitals with an icon, a larger title.
 */
@Composable
fun OverlayHeader(title: String, onClose: () -> Unit, eyebrow: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (eyebrow == null) Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        else Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) { androidx.compose.material3.Icon(icon, null, tint = Accent, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(6.dp)) }
                Text(eyebrow.uppercase(), color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium)
            }
            Text(title, color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        trailing()
        Spacer(Modifier.width(8.dp))
        Text(
            "✕", color = TextSecondary, fontSize = 14.sp,
            modifier = Modifier.clip(CircleShape).pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable { onClose() }.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun Confirm(title: String, message: String, confirmLabel: String = "Delete", danger: Boolean = true, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Overlay(onDismiss, width = 380) {
        Column {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, color = TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = onDismiss)
                Btn(confirmLabel, danger = danger) { onConfirm(); onDismiss() }
            }
        }
    }
}

/**
 * Every drop down menu on the computer: a small rounded card sized to its words, with short rows,
 * the same as the phone's menus.
 */
@Composable
fun QMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(max = 300.dp),
        shape = RoundedCornerShape(12.dp),
        containerColor = Surface2,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
    ) { ArrivalScope(expanded, first = 20L, gap = 32L) { androidx.compose.foundation.layout.Column { content() } } }
}

/** One row of a [QMenu]: the words, an optional line under them, and something at the end. */
@Composable
fun QMenuItem(
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    accent: Boolean = false,
    sub: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Comes with Plus or Ultra: the row wears the logo's glowing outline. */
    premium: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .arrive(8.dp)
            .widthIn(min = 140.dp)
            .padding(horizontal = 4.dp, vertical = if (premium) 2.dp else 0.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(if (premium) Modifier.premiumGlow(RoundedCornerShape(8.dp)) else Modifier)
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(onClick = onClick)
            .heightIn(min = 30.dp)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label, color = when { danger -> Danger; accent -> Accent; else -> TextPrimary }, fontSize = 13.sp,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (sub != null) Text(sub, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

/** A menu behind a small trigger — the desktop's answer to a long-press. */
@Composable
fun MenuButton(
    label: String,
    modifier: Modifier = Modifier,
    items: List<Pair<String, () -> Unit>>,
    /** Labels of the items that come with Plus or Ultra, drawn in the glowing outline. */
    premium: Set<String> = emptySet(),
    /** Held open by the tour (7.2.0): shown, its rows still. */
    shownByTour: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Text(
            label, color = TextSecondary, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable { open = true }.padding(horizontal = 6.dp, vertical = 3.dp),
        )
        QMenu(expanded = open || shownByTour, onDismissRequest = { open = false }) {
            items.forEach { (text, action) ->
                if (text == ASK_QUADO) AskQuadoMenuRow { if (!shownByTour) { open = false; action() } }
                else QMenuItem(text, onClick = { if (!shownByTour) { open = false; action() } }, danger = text.startsWith("Delete"), premium = text in premium)
            }
        }
    }
}

/** The colour row used by tasks, events, notes and calendars alike. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColorRow(selected: String, onPick: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        TaskColor.entries.forEach { c ->
            val isSelected = c.key == selected
            Box(
                Modifier.chosenMark(isSelected, TextPrimary).size(22.dp).drawnOutline(isSelected, CircleShape, TextPrimary, outset = 3.dp).clip(CircleShape)
                    .background(if (c == TaskColor.NONE) Surface3 else c.color())
                    .border(1.dp, BorderColor, CircleShape)
                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                    .clickable { onPick(c.key) },
                contentAlignment = Alignment.Center,
            ) {
                if (c == TaskColor.NONE) Text("∕", color = TextMuted, fontSize = 11.sp)
            }
        }
    }
}

/** A column that scrolls, for editors taller than the window. */
@Composable
fun Scroller(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState())) { content() }
}

@Composable
fun Empty(text: String, modifier: Modifier = Modifier) {
    // A slow fade in and out: an empty box still looks like part of a living app.
    val alpha = if (Motion.decorative) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition()
        t.animateFloat(
            initialValue = 0.55f, targetValue = 0.95f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(3400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
        ).value
    } else 1f
    Box(modifier.fillMaxWidth().padding(vertical = 26.dp), contentAlignment = Alignment.Center) {
        Text(text, color = TextMuted.copy(alpha = alpha), fontSize = 12.5.sp)
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(BorderColor))
}

/**
 * A short label that appears when the pointer rests on something — the name of a control, or
 * the key that does the same thing. Half a second's rest, so it never gets in the way of a
 * pointer that is only passing.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Tip(text: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Text(
                text, color = TextPrimary, fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Surface4)
                    .border(1.dp, BorderAccent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
        },
        delayMillis = 500,
        tooltipPlacement = androidx.compose.foundation.TooltipPlacement.CursorPoint(
            offset = androidx.compose.ui.unit.DpOffset(12.dp, 16.dp),
        ),
    ) { content() }
}


/** Ask Quado about something: drawn in the mark's four colours so it never passes for an ordinary chip. */
@Composable
fun AskQuadoButton(label: String = "Ask Quado", onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(10.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = if (hovered.value) 0.6f else 0.25f), RoundedCornerShape(10.dp))
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}


/** The label of the menu item that hands a note, task or event to Quado; drawn in the mark's colours. */
const val ASK_QUADO = "Ask Quado"

/** Hands a note, task or event (its hand over token) to Quado, which asks what to do with it. */
fun AppState.askQuado(token: String) {
    editingNote = null
    editingTask = null
    editingEvent = null
    quadoPending = token
    pane = Pane.QUADO
}

/** "Ask Quado" as a menu item: the same four colour gradient as the Quado button. */
@Composable
fun AskQuadoMenuRow(onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    Row(
        Modifier.padding(horizontal = 6.dp, vertical = 3.dp).fillMaxWidth().height(32.dp).clip(RoundedCornerShape(9.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = if (hovered.value) 0.6f else 0.25f), RoundedCornerShape(9.dp))
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuadoMark(spread = 0f, size = 14.dp)
        Spacer(Modifier.width(8.dp))
        Text(ASK_QUADO, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Right click menus in the app's own clothes rather than the system's grey list, so "Ask Quado"
 * can wear its colours there too. Text fields' Cut, Copy and Paste come through here as well.
 */
object QuadoContextMenu : androidx.compose.foundation.ContextMenuRepresentation {
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Composable
    override fun Representation(state: androidx.compose.foundation.ContextMenuState, items: () -> List<androidx.compose.foundation.ContextMenuItem>) {
        val status = state.status as? androidx.compose.foundation.ContextMenuState.Status.Open ?: return
        val close = { state.status = androidx.compose.foundation.ContextMenuState.Status.Closed }
        androidx.compose.ui.window.Popup(
            popupPositionProvider = androidx.compose.ui.window.rememberPopupPositionProviderAtPosition(status.rect.center),
            onDismissRequest = close,
            properties = androidx.compose.ui.window.PopupProperties(focusable = true),
            onKeyEvent = { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape) { close(); true } else false },
        ) {
            Column(
                Modifier.widthIn(min = 200.dp).shadow(12.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp))
                    .background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(vertical = 4.dp),
            ) {
                items().forEach { item ->
                    if (item.label == ASK_QUADO) AskQuadoMenuRow { close(); item.onClick() }
                    else {
                        val (source, hovered) = rememberHover()
                        Text(
                            item.label, color = if (item.label.startsWith("Delete")) Danger else TextPrimary, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().background(if (hovered.value) Surface3 else Color.Transparent)
                                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                .clickable(interactionSource = source, indication = null) { close(); item.onClick() }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The outline that marks a Plus or Ultra feature: the mark's colours slowly travelling round the edge, with a breathing light. Still when motion is off. */
@Composable
fun Modifier.premiumGlow(shape: androidx.compose.ui.graphics.Shape, width: androidx.compose.ui.unit.Dp = 1.5.dp): Modifier {
    val colors = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    val moving = Motion.decorative
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "premiumGlow")
    val turn = if (moving) t.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(14000, easing = androidx.compose.animation.core.LinearEasing)), label = "glowTurn")
        else androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(35f) }
    val breathe = if (moving) t.animateFloat(0.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(3200, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "glowBreathe")
        else androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0.6f) }
    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = width.toPx()
        val r = maxOf(size.width, size.height)
        onDrawWithContent {
            drawContent()
            val a = Math.toRadians(turn.value.toDouble())
            val dx = (kotlin.math.cos(a) * r / 2).toFloat(); val dy = (kotlin.math.sin(a) * r / 2).toFloat()
            val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
            val brush = androidx.compose.ui.graphics.Brush.linearGradient(colors + colors.first(), start = c - androidx.compose.ui.geometry.Offset(dx, dy), end = c + androidx.compose.ui.geometry.Offset(dx, dy))
            drawOutline(outline, brush, alpha = 0.22f * breathe.value, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke * 5f))
            drawOutline(outline, brush, alpha = 0.55f + 0.4f * breathe.value, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
    }
}

/** "Plus" or "Ultra", small, in the glowing outline. */
@Composable
fun PremiumBadge(label: String) {
    Text(label, color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.premiumGlow(RoundedCornerShape(999.dp), 1.dp).padding(horizontal = 7.dp, vertical = 1.dp))
}

/** One way a [ChoiceOverlay] can go: what it's called, a line on what it does, and doing it. */
class Choice(val title: String, val line: String, val run: () -> Unit)

/**
 * One button's question (7.3.0, the user: import and export as one button that asks): which
 * way, each a row with a line on what it does. Picking one closes it and does it.
 */
@Composable
fun ChoiceOverlay(title: String, choices: List<Choice>, onClose: () -> Unit) {
    Overlay(onClose, width = 440) {
        Column {
            OverlayHeader(title, onClose)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { c ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2)
                            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                            .clickable { onClose(); c.run() }.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(c.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.line, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}


/**
 * A lazy list row that slides to its new place when rows around it come, go or move, and fades
 * as it leaves (7.5.2, the phone's `Glide`). Entrances stay with `Stagger`. Off when motion is off.
 */
@Composable
fun androidx.compose.foundation.lazy.LazyItemScope.Glide(content: @Composable () -> Unit) {
    val moving = LocalAnimationLevel.current != com.quadrant.core.data.AnimationLevel.NONE
    val fade = motionTween<Float>(180)
    Box(if (!moving) Modifier else Modifier.animateItem(fadeInSpec = null, placementSpec = glideSpec(), fadeOutSpec = fade)) { content() }
}

/** The same for a card in a lazy grid. */
@Composable
fun androidx.compose.foundation.lazy.grid.LazyGridItemScope.Glide(content: @Composable () -> Unit) {
    val moving = LocalAnimationLevel.current != com.quadrant.core.data.AnimationLevel.NONE
    val fade = motionTween<Float>(180)
    Box(if (!moving) Modifier else Modifier.animateItem(fadeInSpec = null, placementSpec = glideSpec(), fadeOutSpec = fade)) { content() }
}

private fun glideSpec() = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.86f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)

/**
 * Tools side by side on one rounded surface (7.5.7, as on the phone): each a [ToolAction], its icon
 * above its words, in place of a row of plain chips.
 */
@Composable
fun ToolBar(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

/** One tool in a [ToolBar]: an icon in a tinted square over a short label; [lit] marks one that is on. */
@Composable
fun androidx.compose.foundation.layout.RowScope.ToolAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, lit: Boolean = false, danger: Boolean = false,
    enabled: Boolean = true, flip: Boolean = false, onClick: () -> Unit,
) {
    val (source, hovered) = rememberHover()
    val tint = if (danger) Danger else Accent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
            .background(eased(if (hovered.value && enabled) Surface3 else Color.Transparent))
            .then(if (enabled) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
            .clickable(enabled = enabled, interactionSource = source, indication = null, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f).padding(vertical = 5.dp),
    ) {
        Box(
            Modifier.liftOnHover(lift = 1.06f, press = 0.9f, source = source).size(32.dp).drawnOutline(lit, RoundedCornerShape(10.dp), tint, 1.5.dp)
                .clip(RoundedCornerShape(10.dp)).background(eased(if (lit) tint.copy(alpha = 0.24f) else tint.copy(alpha = 0.12f))),
            contentAlignment = Alignment.Center,
        ) { androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp).graphicsLayer { if (flip) scaleX = -1f }) }
        Spacer(Modifier.height(4.dp))
        Text(label, color = if (danger) Danger else TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** One choice in a [SegmentedBar]: its words, and optionally a colour dot or its own face. */
data class Seg(val label: String, val dot: Color? = null, val font: androidx.compose.ui.text.font.FontFamily? = null, val locked: Boolean = false, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null)

/**
 * A chosen chip or card's mark, drawn just under it (7.6.8): a short pill that grows in when it is
 * picked. Drawn outside the thing's own bounds, so rows don't move when a choice is made.
 */
fun Modifier.chosenMark(on: Boolean, tint: Color, inside: Boolean = false): Modifier = composed {
    val w by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 420f))
    drawWithContent {
        drawContent()
        if (w > 0.01f) {
            val full = 18.dp.toPx() * w; val h = 3.dp.toPx()
            drawRoundRect(tint.copy(alpha = (tint.alpha * w).coerceIn(0f, 1f)), androidx.compose.ui.geometry.Offset((size.width - full) / 2f, if (inside) size.height - h - 2.dp.toPx() else size.height + 4.dp.toPx()), androidx.compose.ui.geometry.Size(full, h), androidx.compose.ui.geometry.CornerRadius(h / 2f))
        }
    }
}

/**
 * Choices as one bar (7.6.1, as on the phone; the user: replace all buttons with bars): one rounded
 * strip, the picked part lit by a highlight that slides there and draws its outline as it lands.
 * Up to five share the width; more, or [scroll], and each part is as wide as its words and the bar
 * scrolls. [selected] -1 lights nothing.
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
    val density = androidx.compose.ui.platform.LocalDensity.current
    val xs = remember(items.size) { androidx.compose.runtime.mutableStateListOf<Float>().apply { repeat(items.size) { add(0f) } } }
    val ws = remember(items.size) { androidx.compose.runtime.mutableStateListOf<Float>().apply { repeat(items.size) { add(0f) } } }
    val lit = tint ?: (if (selected in items.indices) items[selected].dot else null) ?: Accent
    val moving = Motion.essential
    val hx = remember { androidx.compose.animation.core.Animatable(0f) }
    val hw = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestSelected by androidx.compose.runtime.rememberUpdatedState(selected)
    val latestSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val tx = xs.getOrElse(selected) { 0f }; val tw = ws.getOrElse(selected) { 0f }
    // That it slides, shown (7.6.5, as on the phone): the first few bars nudge their highlight
    // across and back once; the highlight wears a grip at each end and can be dragged.
    androidx.compose.runtime.LaunchedEffect(placed) {
        if (!placed || !moving || scroll || SlideHint.left <= 0 || selected !in items.indices || items.size < 2) return@LaunchedEffect
        SlideHint.left--
        kotlinx.coroutines.delay(450)
        val from = hx.value
        val step = with(density) { 14.dp.toPx() } * (if (selected == items.lastIndex) -1 else 1)
        hx.animateTo(from + step, androidx.compose.animation.core.tween(240))
        hx.animateTo(from, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 360f))
    }
    androidx.compose.runtime.LaunchedEffect(selected, tx, tw) {
        if (selected !in items.indices || tw <= 0f) return@LaunchedEffect
        if (!placed || !moving) { hx.snapTo(tx); hw.snapTo(tw); placed = true; return@LaunchedEffect }
        val spec = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.82f, stiffness = 520f)
        kotlinx.coroutines.coroutineScope {
            launch { hx.animateTo(tx, spec) }
            hw.animateTo(tw, spec)
        }
    }
    val scrollState = androidx.compose.foundation.rememberScrollState()
    // A picked part past the edge is brought into view, so the highlight is never off screen.
    androidx.compose.runtime.LaunchedEffect(selected, tx, tw) {
        if (!scroll || selected !in items.indices || tw <= 0f) return@LaunchedEffect
        val view = scrollState.viewportSize.toFloat()
        if (view <= 0f) return@LaunchedEffect
        if (tx < scrollState.value || tx + tw > scrollState.value + view) scrollState.animateScrollTo((tx + tw / 2f - view / 2f).toInt().coerceAtLeast(0))
    }
    Column(modifier.fillMaxWidth()) {
    Box(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(3.dp),
    ) {
        Box(
            if (scroll) Modifier.horizontalScroll(scrollState)
            else Modifier.fillMaxWidth().pointerInput(items.size) {
                // The highlight follows the pointer along the bar and settles on the part it's let go over.
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val c = hx.value + hw.value / 2f
                        val i = xs.indices.minByOrNull { kotlin.math.abs(xs[it] + ws[it] / 2f - c) } ?: return@detectHorizontalDragGestures
                        if (i != latestSelected) { Sfx.play(Sound.TAP); latestSelect(i) }
                        else scope.launch { hx.animateTo(xs[i], androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 520f)) }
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
                        .height(32.dp)
                        .drawnOutline(true, RoundedCornerShape(9.dp), lit, 1.5.dp, replay = selected)
                        .clip(RoundedCornerShape(9.dp))
                        .background(lit.copy(alpha = 0.16f))
                        .then(if (scroll) Modifier else Modifier.drawBehind {
                            // A grip at each end: this can be slid.
                            val h = 9.dp.toPx(); val w = 1.5.dp.toPx(); val inset = 4.dp.toPx(); val y = (size.height - h) / 2f
                            val grip = lit.copy(alpha = 0.45f)
                            drawRoundRect(grip, androidx.compose.ui.geometry.Offset(inset, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w))
                            drawRoundRect(grip, androidx.compose.ui.geometry.Offset(size.width - inset - w, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w))
                        }),
                )
            }
            Row(if (scroll) Modifier else Modifier.fillMaxWidth()) {
                items.forEachIndexed { i, seg ->
                    val on = i == selected
                    val (source, hovered) = rememberHover()
                    val ink by androidx.compose.animation.animateColorAsState(if (on || hovered.value) TextPrimary else TextSecondary, motionTween(160))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .then(if (scroll) Modifier.widthIn(min = 56.dp) else Modifier.weight(1f))
                            .height(32.dp)
                            .onGloballyPositioned { c -> if (i < xs.size) { xs[i] = c.positionInParent().x; ws[i] = c.size.width.toFloat() } }
                            .clip(RoundedCornerShape(9.dp))
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                            .clickable(interactionSource = source, indication = null) { Sfx.play(Sound.TAP); onSelect(i) }
                            .padding(horizontal = if (scroll) 12.dp else 4.dp),
                    ) {
                        seg.dot?.let { Box(Modifier.size(7.dp).clip(CircleShape).background(it)); Spacer(Modifier.width(6.dp)) }
                        seg.icon?.let { androidx.compose.material3.Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(5.dp)) }
                        Text(seg.label, color = ink, fontSize = 12.5.sp, fontFamily = seg.font, maxLines = 1, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                        if (seg.locked) { Spacer(Modifier.width(5.dp)); Box(Modifier.size(6.dp).premiumGlow(CircleShape, 1.dp)) }
                    }
                }
            }
        }
        // More past the edge: a fade and an arrow, so a bar that scrolls says so.
        if (scroll) {
            if (scrollState.canScrollForward) Box(
                Modifier.align(Alignment.CenterEnd).width(28.dp).height(32.dp)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Surface2.copy(alpha = 0f), Surface2))),
                contentAlignment = Alignment.CenterEnd,
            ) { androidx.compose.material3.Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp)) }
            if (scrollState.canScrollBackward) Box(
                Modifier.align(Alignment.CenterStart).width(28.dp).height(32.dp)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Surface2, Surface2.copy(alpha = 0f)))),
                contentAlignment = Alignment.CenterStart,
            ) { androidx.compose.material3.Icon(QIcons.ChevronLeft, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp)) }
        }
    }
    // The mark under the choice made (7.6.8): every bar says where you are.
    val pad = with(density) { 3.dp.toPx() }
    StretchMark(if (selected in items.indices && tw > 0f) pad + tx + tw / 2f else null, Modifier.padding(top = 5.dp), tint = lit, shift = { if (scroll) scrollState.value.toFloat() else 0f })
    }
}
