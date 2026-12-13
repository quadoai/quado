package com.quadrant.ui


import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * The new task and new event sheets ask one thing at a time (7.6.0, the user: "have it ask
 * chronologically what it needs first to build the task/event and then slowly reveal the other
 * options… it doesn't clutter your screen… its easier to follow that way"). Each [GuidedStep] is a
 * question that unfolds once the one before it is answered, its choices arriving in turn as the
 * tour's points do. Everything else waits behind [MoreOptions].
 */
@Composable
fun GuidedStep(shown: Boolean, question: String, done: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(motionTween(220)) + expandVertically(motionTween(300)),
        exit = fadeOut(motionTween(140)) + shrinkVertically(motionTween(220)),
    ) {
        ArrivalScope(Unit) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                    Box(
                        Modifier.size(18.dp).clip(CircleShape).background(eased(if (done) Accent else Accent.copy(alpha = 0.16f))),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(QIcons.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(12.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Text(question, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
                content()
            }
        }
    }
}

/**
 * When it is (7.6.5, the user: "instead of having buttons for today and tomorrow, just have pick a
 * date or no date"): one bar with the day picked (or Pick a date) and [noneLabel]. With no "none"
 * (an event always has a day) it's a row that opens the calendar. [date] is ISO or blank.
 */
@Composable
fun DayChoices(date: String, answered: Boolean, onDate: (String) -> Unit, onPick: () -> Unit, noneLabel: String? = "No date") {
    if (noneLabel == null) {
        RowBar(QIcons.Calendar, "Date", if (answered && date.isNotBlank()) Dates.prettyIsoLong(date) else null, "Pick a date", onPick)
        return
    }
    val picked = date.isNotBlank()
    SegmentedBar(
        listOf(Seg(if (picked) Dates.prettyIsoLong(date) else "Pick a date", QIcons.Calendar), Seg(noneLabel)),
        when { !answered -> -1; picked -> 0; else -> 1 },
        { i -> if (i == 0) onPick() else onDate("") },
    )
}

/**
 * What time (7.6.5, the user: "any time, all day or pick a time as the only options"), as one bar.
 * Events have no "any time" ([onAnyTime] null): all day or a time. [time] is HH:mm.
 */
@Composable
fun TimeChoices(time: String, allDay: Boolean, answered: Boolean, onAnyTime: (() -> Unit)?, onAllDay: () -> Unit, onPick: () -> Unit) {
    val lead = if (onAnyTime != null) 1 else 0
    val showTime = answered && !allDay && time.isNotBlank()
    val items = listOfNotNull(onAnyTime?.let { Seg("Any time") }, Seg("All day"), Seg(if (showTime) Dates.time12(time) else "Pick a time", QIcons.Clock))
    val selected = when {
        !answered -> -1
        allDay -> lead
        time.isBlank() -> if (onAnyTime != null) 0 else -1
        else -> lead + 1
    }
    SegmentedBar(items, selected, { i -> when { i < lead -> onAnyTime?.invoke(); i == lead -> onAllDay(); else -> onPick() } })
}

/** A choice that opens a picker, as one full width row in a bar: its icon, what it is, what's set, and an arrow. */
@Composable
fun RowBar(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String?, placeholder: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(vertical = 2.dp, horizontal = 6.dp),
    ) { EditorRow(icon = icon, label = label, value = value, placeholder = placeholder, onClick = onClick) }
}

/** The fold for everything the first questions didn't ask, with what's already set said in it. */
@Composable
fun MoreOptions(open: Boolean, summary: String, onToggle: () -> Unit) {
    val turn = androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, motionTween(240), label = "moreTurn")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 16.dp).fillMaxWidth().arrive().drawnOutline(open, RoundedCornerShape(14.dp), width = 1.5.dp)
            .clip(RoundedCornerShape(14.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(QIcons.More, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (open) "Fewer options" else "More options", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (summary.isNotBlank()) Text(summary, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(QIcons.ExpandMore, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp).rotate(turn.value))
    }
}

/** A small "Next" under an answer, for when the keyboard's own key isn't the obvious way on. */
@Composable
fun NextPill(label: String = "Next", onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(999.dp)).background(Accent)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = OnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Icon(QIcons.ChevronRight, contentDescription = null, tint = OnAccent, modifier = Modifier.size(14.dp))
    }
}

/** The four boxes and the to do list as one bar, each with its colour. */
@Composable
fun BoxChoices(quadrant: String, onPick: (String) -> Unit) {
    val ids = listOf(com.quadrant.core.data.TODO_LIST) + com.quadrant.core.data.Quadrant.entries.map { it.id }
    SegmentedBar(
        ids.map { id -> Seg(if (id == com.quadrant.core.data.TODO_LIST) "To sort" else com.quadrant.core.data.boxName(id), dot = taskTint("", id)) },
        ids.indexOf(quadrant), { onPick(ids[it]) },
    )
}

/** Faint words under a choice: what it means. */
@Composable
fun ChoiceHint(text: String, color: Color = TextMuted) {
    Text(text, color = color, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp, start = 2.dp).arrive())
}
