package com.quadrant.desktop

import com.quadrant.ui.*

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.FocusLengths
import com.quadrant.core.data.Settings
import kotlinx.coroutines.delay
import com.quadrant.core.time.*

/**
 * A focus session: one task, a stretch of minutes, and a count kept afterwards. The end time
 * is stored rather than a ticking number, so closing the window mid-session doesn't lose it —
 * the same trick the phone uses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusOverlay(state: AppState, settings: Settings, onClose: () -> Unit) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val open = tasks.filter { !it.done }
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { now = nowMillis(); delay(500) } }

    val running = settings.focusEndAt > now
    val left = ((settings.focusEndAt - now) / 1000).coerceAtLeast(0)
    val chosen = open.firstOrNull { it.id == settings.focusTaskId }
    /** The custom length being typed, or null while the box is closed. */
    var ownLength by remember { mutableStateOf<String?>(null) }

    fun set(block: (Settings) -> Settings) = state.run { state.content.editSettings(block) }

    Overlay(onClose, width = 420) {
        Column {
            OverlayHeader("Focus", onClose)
            Spacer(Modifier.height(12.dp))
            if (running) {
                val total = (settings.focusLengthMin * 60).coerceAtLeast(1)
                val share by androidx.compose.animation.core.animateFloatAsState(
                    (left.toFloat() / total).coerceIn(0f, 1f), androidx.compose.animation.core.tween(600),
                )
                val ringAccent = Accent
                val ringTrack = Surface3
                val beat = breathe(0.99f, 1.02f, 2000)
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(
                        Modifier.size(150.dp).graphicsLayer { scaleX = beat.value; scaleY = beat.value },
                    ) {
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 10f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawArc(ringTrack, -90f, 360f, useCenter = false, style = stroke)
                        drawArc(ringAccent, -90f, -360f * share, useCenter = false, style = stroke)
                    }
                    Text(
                        "%d:%02d".format(left / 60, left % 60),
                        color = TextPrimary, fontSize = 36.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    chosen?.text ?: "Whatever is in front of you",
                    color = TextMuted, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    // Stopping early isn't failing (7.21.0): the minutes count either way.
                    Chip("Stop for now") {
                        val done = ((settings.focusLengthMin * 60_000L - (settings.focusEndAt - nowMillis())) / 60_000L).toInt().coerceIn(0, settings.focusLengthMin)
                        state.run { state.content.recordFocus(done, settings.focusTaskId, completed = false) }
                        set { it.copy(focusEndAt = 0L) }
                        state.say("Stopped. Every minute you focused counts.")
                    }
                }
            } else {
                Labelled("How long") {
                    Column {
                        val custom = settings.focusLengthMin !in FocusLengths.PRESETS
                        val presets = FocusLengths.PRESETS
                        SegmentedBar(
                            presets.map { Seg("$it min") } + Seg(if (custom) "${settings.focusLengthMin} min" else "Custom"),
                            if (custom || ownLength != null) presets.size else presets.indexOf(settings.focusLengthMin),
                            { i -> if (i < presets.size) { set { it.copy(focusLengthMin = presets[i]) }; ownLength = null } else ownLength = if (custom) settings.focusLengthMin.toString() else "" },
                        )
                        // A length of the person's own: typed, then Set or Enter.
                        ownLength?.let { typed ->
                            val minutes = typed.toIntOrNull() ?: 0
                            val ok = FocusLengths.valid(minutes)
                            fun apply() { if (ok) { set { it.copy(focusLengthMin = minutes) }; ownLength = null } }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Field(typed, { v -> ownLength = v.filter(Char::isDigit).take(3) }, Modifier.width(80.dp), placeholder = "40", onEnter = { apply() })
                                Text("minutes", color = TextSecondary, fontSize = 12.5.sp)
                                Btn("Set", enabled = ok) { apply() }
                            }
                            Text(
                                "Anything from ${FocusLengths.MIN} to ${FocusLengths.MAX} minutes.",
                                color = if (typed.isNotEmpty() && !ok) Accent else TextMuted, fontSize = 11.5.sp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                Labelled("Then a break of") {
                    val breaks = listOf(5, 10, 15)
                    SegmentedBar(breaks.map { Seg("$it min") }, breaks.indexOf(settings.breakLengthMin), { i -> set { it.copy(breakLengthMin = breaks[i]) } }, Modifier.width(320.dp))
                }
                Labelled("On what") {
                    Column {
                        Text(
                            "Nothing in particular",
                            color = if (settings.focusTaskId.isBlank()) Accent else TextSecondary, fontSize = 12.5.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { set { it.copy(focusTaskId = "") } }.padding(vertical = 5.dp, horizontal = 6.dp),
                        )
                        Scroller(Modifier.height(140.dp)) {
                            open.take(30).forEach { t ->
                                Text(
                                    t.text, color = if (settings.focusTaskId == t.id) Accent else TextSecondary, fontSize = 12.5.sp, maxLines = 1,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { set { it.copy(focusTaskId = t.id) } }.padding(vertical = 5.dp, horizontal = 6.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    Btn("Start") {
                        set { it.copy(focusEndAt = nowMillis() + settings.focusLengthMin * 60_000L) }
                        state.say(com.quadrant.core.data.Gentle.comeback(settings.focusDay, kotlinx.datetime.LocalDate.now()) ?: "${settings.focusLengthMin} minutes. Go.")
                    }
                }
            }
        }
    }
}

/**
 * Watches a running focus session whether or not the Focus overlay is open (7.21.0): counts a session that
 * ran out, once, and gives the focus buddy's halfway check in. Before, a session ending with the overlay
 * closed was counted only when it was opened again.
 */
@Composable
fun FocusWatch(state: AppState, settings: Settings) {
    if (settings.focusEndAt <= 0L) return
    val tasks by state.content.tasks.collectAsState(emptyList())
    val chosen = tasks.firstOrNull { it.id == settings.focusTaskId }
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(settings.focusEndAt) { while (true) { now = nowMillis(); delay(1000) } }
    // A session that has just run out is counted once, then cleared.
    LaunchedEffect(settings.focusEndAt, now) {
        if (settings.focusEndAt in 1..now) {
            state.content.recordFocus(settings.focusLengthMin, settings.focusTaskId)
            state.content.editSettings { it.copy(focusEndAt = 0L) }
            // With the focus buddy on, the end asks for the next small step (7.21.0, Ultra).
            state.say(if (com.quadrant.core.data.FocusBuddy.on(settings, settings.focusLengthMin)) com.quadrant.core.data.FocusBuddy.debrief(chosen?.text.orEmpty(), settings.focusLengthMin)
                else "Focus session done. Take a ${settings.breakLengthMin} minute break.")
        }
    }
    // The focus buddy's halfway check in, once per session.
    var checkedIn by remember(settings.focusEndAt) { mutableStateOf(false) }
    LaunchedEffect(settings.focusEndAt, now) {
        val start = settings.focusEndAt - settings.focusLengthMin * 60_000L
        if (!checkedIn && settings.focusEndAt > now && com.quadrant.core.data.FocusBuddy.on(settings, settings.focusLengthMin) && now >= com.quadrant.core.data.FocusBuddy.halfwayAt(start, settings.focusLengthMin)) {
            checkedIn = true
            state.say(com.quadrant.core.data.FocusBuddy.halfway(chosen?.text.orEmpty(), (settings.focusEndAt / 60_000L).toInt()))
        }
    }

}
