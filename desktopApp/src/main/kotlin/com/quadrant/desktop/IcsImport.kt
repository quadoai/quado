package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Event
import com.quadrant.core.data.Settings
import com.quadrant.core.ics.Ics
import com.quadrant.core.ics.IcsMerge

/**
 * A calendar file opened in Quado on this computer (7.1.0), the same as on the phone: what the
 * file will do, what an invitation keeps, "Don't ask again", then added, moved or taken off with
 * Undo, and the calendar opened on its day. [AppState.incomingIcs] is a file opened with Quado
 * (it waits for onboarding); [AppState.pickedIcs] is one chosen in Quado's own import, which
 * goes straight in.
 */
@Composable
fun IcsImportHost(state: AppState, settings: Settings) {
    // The work runs in the app's scope: taking the file off the queue changes this effect's keys
    // and would cancel it halfway. One question at a time; the lock screen keeps this from running.
    val next = state.incomingIcs.firstOrNull()
    LaunchedEffect(next, state.pickedIcs, settings.onboarded, state.icsAsk == null) {
        val picked = state.pickedIcs
        val text = picked ?: next ?: return@LaunchedEffect
        if (picked == null && (!settings.onboarded || state.icsAsk != null)) return@LaunchedEffect
        if (picked != null) state.pickedIcs = null else state.incomingIcs.removeAt(0)
        val onboarded = settings.onboarded
        val ask = settings.icsNotice && picked == null
        val usual = settings.defaultReminderMin
        state.run {
            val invite = Ics.read(text)
            if (invite.events.isEmpty() && invite.cancelled.isEmpty() && invite.skipped.isEmpty()) { state.say("No events found in that file"); return@run }
            val plan = IcsMerge.plan(invite, state.content.eventsNow(), usual)
            if (plan.isEmpty) {
                plan.linked.forEach { state.content.updateEvent(it) }
                if (onboarded) { state.pane = Pane.CALENDAR; state.calendarDate = plan.firstDate }
                state.say(if (plan.unchanged.size == 1) "Already in your calendar" else "These are already in your calendar")
                return@run
            }
            if (ask) state.icsAsk = plan to invite.invitation else state.applyIcs(plan, onboarded)
        }
    }
    state.icsAsk?.let { (plan, invitation) ->
        IcsImportOverlay(
            plan, invitation,
            onAdd = { dontAsk ->
                state.icsAsk = null
                if (dontAsk) state.run { state.content.editSettings { it.copy(icsNotice = false) } }
                state.applyIcs(plan, settings.onboarded)
            },
            onDismiss = { state.icsAsk = null },
        )
    }
}

@Composable
private fun IcsImportOverlay(plan: IcsMerge.Plan, invitation: Boolean, onAdd: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var dontAsk by remember { mutableStateOf(false) }
    Overlay(onDismiss = onDismiss, width = 520) {
        Column {
            Text(IcsMerge.title(plan), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                plan.added.take(8).forEach { Line(it, null) }
                plan.updated.take(8).forEach { (before, after) -> Line(after, IcsMerge.change(before, after)) }
                plan.removed.take(8).forEach { Line(it, "Cancelled by the sender") }
                val more = plan.count - minOf(plan.added.size, 8) - minOf(plan.updated.size, 8) - minOf(plan.removed.size, 8)
                if (more > 0) Text("And $more more", color = TextMuted, fontSize = 12.sp)
                if (invitation) {
                    Spacer(Modifier.height(6.dp))
                    Text(IcsMerge.KEEPS, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(IcsMerge.MOVES, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { dontAsk = !dontAsk }.padding(vertical = 4.dp),
            ) {
                Box(
                    Modifier.size(18.dp).clip(CircleShape).background(if (dontAsk) Accent else Color.Transparent).border(1.5.dp, if (dontAsk) Accent else BorderAccent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (dontAsk) Text("✓", color = OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(IcsMerge.DONT_ASK, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(IcsMerge.DONT_ASK_LINE, color = TextMuted, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Chip("Not now") { onDismiss() }
                Btn(IcsMerge.confirm(plan)) { onAdd(dontAsk) }
            }
        }
    }
}

@Composable
private fun Line(e: Event, note: String?) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(e.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(IcsMerge.whenOf(e), color = TextSecondary, fontSize = 12.sp)
        if (e.location.isNotBlank()) Text(e.location, color = TextMuted, fontSize = 11.5.sp, maxLines = 2)
        if (note != null) Text(note, color = TextMuted, fontSize = 11.5.sp)
    }
}
