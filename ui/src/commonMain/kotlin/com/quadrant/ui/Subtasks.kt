package com.quadrant.ui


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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Subtask
import kotlinx.coroutines.launch

/**
 * A task's steps (7.6.0, the user: "the break it into steps function isn't great, either re-do it
 * or just build it into sub tasks and make sub tasks better, more sophisticated and a cleaner
 * look"). One box: how far along it is, each step tickable and editable where it stands, held to
 * move up or down or remove, a line to add the next one (Enter keeps it open for the one after),
 * and Suggest steps, which offers steps as suggestions to add one by one or all at once instead
 * of dropping them in. [suggest] is null where there's nothing to ask.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SubtaskEditor(
    steps: SnapshotStateList<Subtask>,
    tint: Color,
    suggest: (suspend () -> List<String>)?,
    /** Ask for suggestions as soon as the box appears (from the read view's Add steps). */
    suggestNow: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    val offered = remember { mutableStateListOf<String>() }
    fun ask() {
        val s = suggest ?: return
        if (thinking) return
        thinking = true
        scope.launch {
            val got = runCatching { s() }.getOrDefault(emptyList())
            offered.clear()
            offered.addAll(got.filter { g -> steps.none { it.text.equals(g, true) } })
            thinking = false
        }
    }
    LaunchedEffect(suggestNow) { if (suggestNow) ask() }
    fun add(text: String) { val t = text.trim(); if (t.isNotBlank()) steps.add(Subtask(text = t)) }

    Column(
        Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(16.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
            .animateContentSize(motionTween(240)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmblemHeader(QIcons.Steps, "Steps", tint) {
                if (steps.isNotEmpty()) Text("${steps.count { it.done }} of ${steps.size} done", color = TextMuted, fontSize = 12.sp)
            }
        }
        if (steps.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            StepProgress(steps.count { it.done }, steps.size, tint)
            Spacer(Modifier.height(4.dp))
        }
        steps.forEachIndexed { i, s ->
            key(s.id) { StepRow(s, i, steps, tint) }
        }
        Spacer(Modifier.height(6.dp))
        // The next step, typed straight in; Enter adds it and keeps the line open.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Box(Modifier.size(20.dp).clip(CircleShape).border(1.4.dp, BorderAccent.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(QIcons.Add, contentDescription = null, tint = TextMuted, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = draft, onValueChange = { draft = it }, singleLine = true,
                textStyle = TextStyle(fontFamily = LocalAppFont.current, color = TextPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
                keyboardActions = KeyboardActions(onDone = { add(draft); draft = "" }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner -> Box { if (draft.isEmpty()) Text("Add a step", color = TextMuted, fontSize = 15.sp); inner() } },
            )
            if (draft.isNotBlank()) Text(
                "Add", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { add(draft); draft = "" }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        // Quado's suggestions, each added with a tap; nothing lands without being chosen.
        if (suggest != null) {
            AnimatedVisibility(offered.isNotEmpty(), enter = fadeIn(motionTween(200)) + expandVertically(motionTween(240)), exit = fadeOut(motionTween(140)) + shrinkVertically(motionTween(200))) {
                ArrivalScope(offered.toList()) {
                    Column(Modifier.padding(top = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QuadoMark(spread = 0f, size = 13.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("SUGGESTED", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(1f))
                            Text("Add all", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { offered.forEach { add(it) }; offered.clear() }.padding(horizontal = 6.dp, vertical = 3.dp))
                            Text("Dismiss", color = TextMuted, fontSize = 12.5.sp,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { offered.clear() }.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        offered.toList().forEach { o ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).arrive().clip(RoundedCornerShape(12.dp))
                                    .background(tint.copy(alpha = 0.08f)).border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                                    .clickable { add(o); offered.remove(o) }.padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Icon(QIcons.Add, contentDescription = "Add", tint = tint, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(o, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Accent.copy(alpha = 0.10f))
                    .clickable(enabled = !thinking) { ask() }.padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                if (thinking) QuadoOrbit(urgency = 0.4f, size = 14.dp) else QuadoMark(spread = 0f, size = 14.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (thinking) "Thinking of steps…" else if (steps.isEmpty()) "Suggest steps" else "Suggest more",
                    color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** How far along: a thin bar in the task's colour that fills as steps are ticked. */
@Composable
fun StepProgress(done: Int, total: Int, tint: Color) {
    val f by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, motionTween(360), label = "stepProgress")
    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Surface3)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(tint))
    }
}

/** One step: its tick, its words (edited where they stand), and a held menu to move or remove it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StepRow(s: Subtask, i: Int, steps: SnapshotStateList<Subtask>, tint: Color) {
    var words by remember(s.id) { mutableStateOf(s.text) }
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(10.dp))
                .combinedClickable(onClick = {}, onLongClick = { menu = true }).padding(vertical = 6.dp),
        ) {
            RoundCheck(checked = s.done, tint = tint, onToggle = { steps.indexOfFirst { it.id == s.id }.takeIf { it >= 0 }?.let { steps[it] = s.copy(done = !s.done) } }, size = 20)
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = words,
                onValueChange = { w -> words = w; steps.indexOfFirst { it.id == s.id }.takeIf { it >= 0 }?.let { steps[it] = steps[it].copy(text = w) } },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = LocalAppFont.current, fontSize = 15.sp,
                    color = if (s.done) TextMuted else TextPrimary, textDecoration = if (s.done) TextDecoration.LineThrough else null,
                ),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
            )
            Icon(
                QIcons.More, contentDescription = "Step options", tint = TextMuted,
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable { menu = true }.padding(6.dp),
            )
        }
        QMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (i > 0) QMenuItem("Move up", onClick = { menu = false; val at = steps.indexOfFirst { it.id == s.id }; if (at > 0) steps.add(at - 1, steps.removeAt(at)) }, icon = QIcons.ArrowUp)
            if (i < steps.size - 1) QMenuItem("Move down", onClick = { menu = false; val at = steps.indexOfFirst { it.id == s.id }; if (at in 0 until steps.size - 1) steps.add(at + 1, steps.removeAt(at)) }, icon = QIcons.SwapVert)
            QMenuItem("Remove", onClick = { menu = false; steps.removeAll { it.id == s.id } }, icon = QIcons.Trash, danger = true)
        }
    }
}
