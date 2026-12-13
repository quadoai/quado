package com.quadrant.ui


import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.FocusLengths
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import kotlinx.coroutines.delay
import com.quadrant.core.time.*

/**
 * The focus timer. The end time lives in Settings so it survives the app
 * being closed; an alarm posts the "session complete" notification.
 */
@Composable
fun FocusSheet(
    visible: Boolean,
    settings: Settings,
    tasks: List<Task>,
    preselected: Task?,
    onStart: (task: Task?, minutes: Int) -> Unit,
    onStop: (completed: Boolean) -> Unit,
    onLengths: (focus: Int, brk: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sfx = com.quadrant.ui.LocalSfx.current
    val running = settings.focusEndAt > nowMillis()
    var task by remember(visible) { mutableStateOf(preselected ?: tasks.firstOrNull { it.id == settings.focusTaskId }) }
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(visible, running) {
        while (visible && running) { now = nowMillis(); delay(1000) }
    }
    val remainingMs = (settings.focusEndAt - now).coerceAtLeast(0L)
    // The bell when the stretch runs out, whether or not anyone is looking at the screen.
    androidx.compose.runtime.LaunchedEffect(running, remainingMs == 0L) {
        if (!running && remainingMs == 0L && settings.focusEndAt > 0L) sfx(Sound.TIMER_END)
    }
    val totalMs = settings.focusLengthMin * 60_000L
    val progress by animateFloatAsState(if (running) 1f - remainingMs / totalMs.toFloat() else 0f, tween(600), label = "focus")
    val open = tasks.filter { !it.done }
    var askLength by remember { mutableStateOf(false) }
    if (askLength) FocusLengthDialog(settings.focusLengthMin, onPick = { onLengths(it, settings.breakLengthMin) }, onDismiss = { askLength = false })

    BottomSheet(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("FOCUS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Text(if (running) "In session" else "Focus timer", style = MaterialTheme.typography.titleLarge)
            }
            IconChip(QIcons.Close, "Close", onClick = onDismiss)
        }
        Spacer(Modifier.height(18.dp))

        Box(modifier = Modifier.size(190.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxSize(), color = Surface3, strokeWidth = 9.dp, trackColor = Color.Transparent)
            CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize(), color = Accent, strokeWidth = 9.dp, trackColor = Color.Transparent, strokeCap = StrokeCap.Round)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val mins = if (running) remainingMs / 60_000 else settings.focusLengthMin.toLong()
                val secs = if (running) (remainingMs / 1000) % 60 else 0L
                Text("$mins:${secs.toString().padStart(2, '0')}", fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, fontFamily = FontFamily.Monospace, letterSpacing = (-1).sp)
                Text(if (running) "remaining" else "minutes", color = TextMuted, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(18.dp))
        val current = task
        if (current != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Box(Modifier.size(8.dp).background(taskTint(current.color, current.quadrant), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(current.text, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        } else {
            Text("No task attached", color = TextMuted, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }

        if (!running) {
            Spacer(Modifier.height(20.dp))
            SectionLabel("Length")
            // A length of their own shows as itself; tapping it again changes it.
            val custom = settings.focusLengthMin !in FocusLengths.PRESETS
            SegmentedBar(
                FocusLengths.PRESETS.map { Seg("${it}m") } + Seg(if (custom) "${settings.focusLengthMin}m" else "Custom"),
                if (custom) FocusLengths.PRESETS.size else FocusLengths.PRESETS.indexOf(settings.focusLengthMin),
                { i -> if (i < FocusLengths.PRESETS.size) onLengths(FocusLengths.PRESETS[i], settings.breakLengthMin) else askLength = true },
            )
            if (open.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                SectionLabel("Work on")
                val some = open.take(12)
                SegmentedBar(
                    listOf(Seg("Nothing specific")) + some.map { t -> Seg(t.text.take(28), dot = taskTint(t.color, t.quadrant)) },
                    if (task == null) 0 else some.indexOfFirst { it.id == task?.id }.let { if (it < 0) -1 else it + 1 },
                    { i -> task = if (i == 0) null else some[i - 1] },
                    scroll = true,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.weight(1f))
            if (running) {
                // Stopping early isn't failing (7.21.0): the minutes count either way.
                QButton("Stop for now", onClick = { sfx(Sound.CLOSE); onStop(false) }, primary = false)
                QButton("Finish early", onClick = { sfx(Sound.TIMER_END); onStop(true) })
            } else {
                QButton("Cancel", onClick = onDismiss, primary = false)
                QButton("Start", onClick = { sfx(Sound.TIMER_START); onStart(task, settings.focusLengthMin) })
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** A focus length of the person's own, in minutes. */
@Composable
private fun FocusLengthDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(if (current in FocusLengths.PRESETS) "" else current.toString()) }
    val minutes = amount.toIntOrNull() ?: 0
    val valid = FocusLengths.valid(minutes)
    fun pick() { if (valid) { onPick(minutes); onDismiss() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Focus length", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QField(
                        value = amount,
                        onValueChange = { new -> amount = new.filter { it.isDigit() }.take(3) },
                        placeholder = "40",
                        fontSize = 16,
                        minHeight = 50,
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        onSubmit = { pick() },
                        modifier = Modifier.width(110.dp),
                        autoFocus = true,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("minutes", color = TextSecondary, fontSize = 15.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Anything from ${FocusLengths.MIN} to ${FocusLengths.MAX} minutes.",
                    color = if (amount.isNotEmpty() && !valid) Accent else TextMuted,
                    fontSize = 12.5.sp,
                )
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { pick() }) { Text("Set", color = if (valid) Accent else TextMuted, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
