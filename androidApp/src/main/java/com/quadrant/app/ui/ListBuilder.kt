package com.quadrant.app.ui

import com.quadrant.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Quadrant

/**
 * The list builder: a page of its own for writing several things at once — tasks, events and
 * notes in any mix, one per line — and handing the lot to Quado, which puts each where it
 * belongs. Under every line is what it will become, worked out as you type, so nothing
 * surprises you after it's sent.
 */
@Composable
fun ListBuilderScreen(
    visible: Boolean,
    lines: SnapshotStateList<String>,
    defaultReminder: Int,
    onSend: (String) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 6 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 6 },
    ) {
        BackHandler(onBack = onClose)
        val focus = remember { mutableStateMapOf<Int, FocusRequester>() }
        var focusIndex by remember { mutableStateOf<Int?>(lines.lastIndex) }
        // The row being left while the cursor moves on: letters typed in between go to the new row (7.7.7).
        var leaving by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(focusIndex, lines.size) { focusIndex?.let { i -> androidx.compose.runtime.withFrameNanos { }; runCatching { focus[i]?.requestFocus() } }; leaving = null }
        val filled = lines.count { it.isNotBlank() }
        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
                ToolHeader(Quado.NAME, "Make a list", onClose, subtitle = "One thing per line, and ${Quado.NAME} puts each where it goes", icon = QIcons.ListBullets) {
                    if (lines.any { it.isNotBlank() }) IconChip(QIcons.TrashSweep, "Clear the list", onClick = { lines.clear(); lines.add(""); focusIndex = 0 })
                }
                // A worked example, until the first line is written.
                if (lines.all { it.isBlank() }) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(Surface1)
                            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(12.dp),
                    ) {
                        Text("For example", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        listOf(
                            "Calculus class Tuesday 3 to 4:30pm, remind me 30 min before" to "an event on Tuesday",
                            "Submit the lab report by Friday" to "a task in Schedule, due Friday",
                            "Gym every Mon, Wed and Fri at 7am" to "a repeating event",
                            "Note: questions for the tutor" to "a note",
                        ).forEach { (line, becomes) ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", color = Accent, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                                Text(
                                    androidx.compose.ui.text.buildAnnotatedString {
                                        pushStyle(androidx.compose.ui.text.SpanStyle(color = TextPrimary)); append(line); pop()
                                        pushStyle(androidx.compose.ui.text.SpanStyle(color = TextMuted)); append("  →  $becomes"); pop()
                                    },
                                    fontSize = 13.sp, lineHeight = 18.sp,
                                )
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    lines.forEachIndexed { i, line ->
                        val requester = focus.getOrPut(i) { FocusRequester() }
                        val (made, question) = remember(line) { Quado.preview(line, defaultReminder) }
                        ListLine(
                            index = i, value = line, made = made, question = question, requester = requester,
                            onChange = { v ->
                                // A pasted block becomes one line per line.
                                if (v.contains('\n')) {
                                    val parts = v.split('\n').map { it.trimStart('-', '*', '•', ' ') }
                                    lines[i] = parts.first()
                                    parts.drop(1).forEachIndexed { k, p -> lines.add(i + 1 + k, p) }
                                    focusIndex = i + parts.size - 1
                                } else if (leaving == i && focusIndex != i && focusIndex in lines.indices && v.length > lines[i].length && v.startsWith(lines[i])) {
                                    lines[focusIndex!!] = lines[focusIndex!!] + v.substring(lines[i].length)
                                } else lines[i] = v
                            },
                            onNext = { lines.add(i + 1, ""); leaving = i; focusIndex = i + 1 },
                            onRemove = if (lines.size > 1) ({ lines.removeAt(i); focus.clear(); focusIndex = (i - 1).coerceAtLeast(0) }) else null,
                        )
                    }
                    Text(
                        "+ Add a line", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { lines.add(""); focusIndex = lines.lastIndex }.padding(10.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }
                QButton(
                    text = if (filled == 0) "Send to ${Quado.NAME}" else "Send $filled to ${Quado.NAME}",
                    enabled = filled > 0,
                    onClick = {
                        val batch = lines.map { it.trim() }.filter { it.isNotBlank() }
                        if (batch.isNotEmpty()) onSend(batch.joinToString("\n"))
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ListLine(
    index: Int,
    value: String,
    made: Quado.Proposal?,
    question: String?,
    requester: FocusRequester,
    onChange: (String) -> Unit,
    onNext: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).background(Accent.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Text("${index + 1}", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onChange,
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp, fontFamily = LocalAppFont.current),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onNext() }),
                singleLine = true,
                modifier = Modifier.weight(1f).focusRequester(requester),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) Text(if (index == 0) "e.g. Dentist Thursday at 4pm" else "Next thing…", color = TextMuted, fontSize = 15.sp)
                        inner()
                    }
                },
            )
            onRemove?.let {
                Icon(QIcons.Close, contentDescription = "Remove line", tint = TextMuted, modifier = Modifier.size(18.dp).clip(CircleShape).clickable(onClick = it))
            }
        }
        if (value.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            val (icon, label) = when (val s = made?.suggestion) {
                is Suggestion.NewTask -> QIcons.Matrix to "Task · ${com.quadrant.core.data.boxName(s.task.quadrant)}" + (made.details.substringAfter(" · ", "").takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                is Suggestion.NewEvent -> QIcons.Event to "Event · ${made.details}"
                is Suggestion.NewNote -> QIcons.Note to "Note"
                null -> QIcons.Help to (question ?: "${Quado.NAME} will work this one out")
                else -> QIcons.Quado to made.details
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 34.dp)) {
                Icon(icon, contentDescription = null, tint = if (made == null) TextMuted else Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    (made?.suggestion?.title?.let { "“$it”, " } ?: "") + label,
                    color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}
