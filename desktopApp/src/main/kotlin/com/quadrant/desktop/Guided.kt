package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Subtask
import kotlinx.coroutines.launch

/**
 * New tasks and events ask one thing at a time (7.6.0, as on the phone): each [GuidedStep] is a
 * question that unfolds once the one before is answered, its choices arriving in turn; the rest
 * waits behind [MoreOptions].
 */
@Composable
fun GuidedStep(shown: Boolean, question: String, done: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(motionTween(220)) + expandVertically(motionTween(300)),
        exit = fadeOut(motionTween(140)) + shrinkVertically(motionTween(220)),
    ) {
        ArrivalScope(Unit) {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                    Box(
                        Modifier.size(16.dp).clip(CircleShape).background(eased(if (done) Accent else Accent.copy(alpha = 0.16f))),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(QIcons.Check, contentDescription = null, tint = contrastOn(Accent), modifier = Modifier.size(11.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Text(question, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

/** The fold for everything the first questions didn't ask, with what's already set said in it. */
@Composable
fun MoreOptions(open: Boolean, summary: String, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, motionTween(240))
    val (source, hovered) = rememberHover()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 14.dp).fillMaxWidth().arrive().drawnOutline(open, RoundedCornerShape(12.dp), width = 1.5.dp)
            .clip(RoundedCornerShape(12.dp)).background(if (hovered.value) Surface3 else Surface2).border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = source, indication = null, onClick = onToggle).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(QIcons.More, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (open) "Fewer options" else "More options", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (summary.isNotBlank()) Text(summary, color = TextMuted, fontSize = 11.5.sp, maxLines = 1)
        }
        Icon(QIcons.ExpandMore, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp).rotate(turn))
    }
}

/**
 * A choice that opens a list or a picker, as one full width row (7.6.5, the user: bars, with the
 * sliding strip where it fits and rows where it doesn't): its icon, what it is, what's set, an
 * arrow. [menu] is drawn in the row's box, so a menu drops from it.
 */
@Composable
fun RowBar(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String?, placeholder: String, onClick: () -> Unit, menu: @Composable () -> Unit = {}) {
    val (source, hovered) = rememberHover()
    Box(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp)).background(if (hovered.value) Surface3 else Surface2)
                .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).pointerHoverIcon(PointerIcon.Hand)
                .clickable(interactionSource = source, indication = null, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(value ?: placeholder, color = if (value == null) TextMuted else TextPrimary, fontSize = 13.sp, fontWeight = if (value == null) FontWeight.Normal else FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp))
        }
        menu()
    }
}

/** A [RowBar] whose list drops from it: for choices too many for one strip (reminders, lengths, times). */
@Composable
fun <T> MenuBar(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: T, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    RowBar(icon, label, options.firstOrNull { it.first == value }?.second, "Choose", { open = true }) {
        QMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, text) -> QMenuItem(text, onClick = { onPick(v); open = false }, accent = v == value) }
        }
    }
}

/** The content [MoreOptions] opens, unfolding with its parts arriving in turn. */
@Composable
fun MoreContent(open: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(motionTween(220)) + expandVertically(motionTween(300)),
        exit = fadeOut(motionTween(140)) + shrinkVertically(motionTween(220)),
    ) { ArrivalScope(Unit) { Column(Modifier.padding(top = 4.dp), content = content) } }
}

/** How far along: a thin bar in the task's colour that fills as steps are ticked. */
@Composable
fun StepProgress(done: Int, total: Int, tint: Color) {
    val f by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, motionTween(360))
    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Surface3)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(tint))
    }
}

/**
 * A task's steps (7.6.0, as on the phone): progress, steps ticked, renamed where they stand, moved
 * or removed from their menu, a line to add the next (Enter keeps it open), and Suggest steps,
 * which offers steps to add one by one or all at once.
 */
@Composable
fun SubtaskEditor(steps: List<Subtask>, onSteps: (List<Subtask>) -> Unit, tint: Color, suggest: (suspend () -> List<String>)?, suggestNow: Boolean = false) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var offered by remember { mutableStateOf<List<String>>(emptyList()) }
    val latest by rememberUpdatedState(steps)
    fun add(text: String) { val t = text.trim(); if (t.isNotBlank()) onSteps(latest + Subtask(text = t)) }
    fun ask() {
        val s = suggest ?: return
        if (thinking) return
        thinking = true
        scope.launch {
            val got = runCatching { s() }.getOrDefault(emptyList())
            offered = got.filter { g -> latest.none { it.text.equals(g, true) } }
            thinking = false
        }
    }
    LaunchedEffect(suggestNow) { if (suggestNow) ask() }
    Column(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp).animateContentSize(motionTween(240)),
    ) {
        EmblemHeader(QIcons.Steps, "Steps", tint) {
            if (steps.isNotEmpty()) Text("${steps.count { it.done }} of ${steps.size} done", color = TextMuted, fontSize = 11.5.sp)
        }
        if (steps.isNotEmpty()) { Spacer(Modifier.height(8.dp)); StepProgress(steps.count { it.done }, steps.size, tint); Spacer(Modifier.height(4.dp)) }
        steps.forEachIndexed { i, s ->
            key(s.id) {
                var menu by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().arrive().padding(vertical = 3.dp)) {
                    Box(
                        Modifier.size(18.dp).clip(CircleShape).background(if (s.done) tint else Color.Transparent).border(1.5.dp, if (s.done) tint else BorderAccent, CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand).clickable { onSteps(latest.map { if (it.id == s.id) it.copy(done = !it.done) else it }) },
                        contentAlignment = Alignment.Center,
                    ) { if (s.done) Icon(QIcons.Check, contentDescription = null, tint = contrastOn(tint), modifier = Modifier.size(11.dp)) }
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        Field(s.text, { w -> onSteps(latest.map { if (it.id == s.id) it.copy(text = w) else it }) }, modifier = Modifier.fillMaxWidth(), plain = true, strike = s.done)
                    }
                    Box {
                        Text("⋯", color = TextMuted, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).pointerHoverIcon(PointerIcon.Hand).clickable { menu = true }.padding(horizontal = 8.dp, vertical = 2.dp))
                        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (i > 0) QMenuItem("Move up", { menu = false; val l = latest.toMutableList(); val at = l.indexOfFirst { it.id == s.id }; if (at > 0) { l.add(at - 1, l.removeAt(at)); onSteps(l) } })
                            if (i < steps.size - 1) QMenuItem("Move down", { menu = false; val l = latest.toMutableList(); val at = l.indexOfFirst { it.id == s.id }; if (at in 0 until l.size - 1) { l.add(at + 1, l.removeAt(at)); onSteps(l) } })
                            QMenuItem("Remove", { menu = false; onSteps(latest.filter { it.id != s.id }) }, danger = true)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Field(draft, { draft = it }, placeholder = "Add a step and press Enter", modifier = Modifier.fillMaxWidth(), onEnter = { add(draft); draft = "" })
        if (suggest != null) {
            AnimatedVisibility(offered.isNotEmpty(), enter = fadeIn(motionTween(200)) + expandVertically(motionTween(240)), exit = fadeOut(motionTween(140)) + shrinkVertically(motionTween(200))) {
                ArrivalScope(offered) {
                    Column(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QuadoMark(spread = 0f, size = 12.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("SUGGESTED", color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                            Chip("Add all") { offered.forEach { add(it) }; offered = emptyList() }
                            Spacer(Modifier.width(6.dp))
                            Chip("Dismiss") { offered = emptyList() }
                        }
                        Spacer(Modifier.height(6.dp))
                        offered.forEach { o ->
                            val (src, hov) = rememberHover()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).arrive().clip(RoundedCornerShape(10.dp))
                                    .background(tint.copy(alpha = if (hov.value) 0.14f else 0.08f)).border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                                    .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = src, indication = null) { add(o); offered = offered - o }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Icon(QIcons.Add, contentDescription = "Add", tint = tint, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(o, color = TextPrimary, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Chip(if (thinking) "Thinking of steps…" else if (steps.isEmpty()) "Suggest steps" else "Suggest more", enabled = !thinking) { ask() }
        }
    }
}

/**
 * The usual reminder (7.6.7, as on the phone): No reminder, At time, or a custom length typed in,
 * in minutes, hours or days.
 */
@Composable
fun DefaultReminderChoice(value: Int, onChange: (Int) -> Unit) {
    val isCustom = value != com.quadrant.core.data.Reminder.NONE && value != 0
    var typing by remember { mutableStateOf<String?>(null) }
    var unit by remember { mutableStateOf(1) }
    Column {
        SegmentedBar(
            listOf(Seg("No reminder"), Seg("At time"), Seg(if (isCustom) com.quadrant.core.data.Reminder.label(value) else "Custom")),
            when { typing != null -> 2; value == com.quadrant.core.data.Reminder.NONE -> 0; value == 0 -> 1; else -> 2 },
            { i ->
                when (i) {
                    0 -> { typing = null; onChange(com.quadrant.core.data.Reminder.NONE) }
                    1 -> { typing = null; onChange(0) }
                    else -> typing = if (isCustom) value.toString() else ""
                }
            },
        )
        typing?.let { t ->
            val n = t.toIntOrNull() ?: 0
            val minutes = n * unit
            val ok = n > 0 && minutes <= 60 * 24 * 30
            fun apply() { if (ok) { onChange(minutes); typing = null } }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(t, { v -> typing = v.filter(Char::isDigit).take(4) }, Modifier.width(80.dp), placeholder = "15", onEnter = { apply() })
                SegmentedBar(listOf(Seg("minutes"), Seg("hours"), Seg("days")), listOf(1, 60, 1440).indexOf(unit), { unit = listOf(1, 60, 1440)[it] }, Modifier.width(260.dp))
                Text("before", color = TextSecondary, fontSize = 12.5.sp)
                Btn("Set", enabled = ok) { apply() }
            }
        }
    }
}
