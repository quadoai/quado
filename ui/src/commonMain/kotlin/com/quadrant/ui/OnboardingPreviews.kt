package com.quadrant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.NotesView

/**
 * Little live renderings for onboarding, so "Agenda" or "Boxes" is a picture, not a word.
 * Sample data only; the real screens draw themselves from the same settings afterwards.
 */

private val sampleEvents = listOf(
    Triple(0, "Team sync", 0xFF6AA0D8), Triple(0, "Gym", 0xFF5BBFB4), Triple(1, "Physics lecture", 0xFF9C8CE0),
    Triple(2, "Dentist", 0xFFE0736A), Triple(3, "Study group", 0xFF6AA0D8), Triple(4, "Dinner with Sam", 0xFFD9A441),
)
private val sampleNotes = listOf(
    "Essay ideas" to "Climate, migration, energy. Start with the 2019 paper and the counterargument.",
    "Packing for Denver" to "Charger, ID, running shoes, the blue jacket.",
    "Questions for supervisor" to "Funding for the summer? Which conference first?",
    "Recipe: dal" to "Red lentils, cumin, garlic, tomato, a lot of coriander.",
)
private val dayNames = listOf("M", "T", "W", "T", "F", "S", "S")

/**
 * A phone-shaped card that crossfades whatever is inside when [key] changes.
 *
 * The little renderings inside were drawn at a size that reads as a diagram rather than as
 * the app. Rather than retune thirty type sizes, the whole thing is laid out at 1/[zoom] of
 * the card and then magnified: everything grows together, taps land where they look, and a
 * person choosing between Agenda and Stacked can actually see the difference.
 */
@Composable
fun <T> PreviewFrame(key: T, height: Int? = 250, zoom: Float = 1.6f, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height.dp) else Modifier)
            .clip(shape)
            .background(AppBg)
            .border(1.dp, BorderColor, shape),
    ) {
        val innerWidth = maxWidth / zoom
        val innerHeight = maxHeight / zoom
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .requiredSize(innerWidth, innerHeight)
                .graphicsLayer { scaleX = zoom; scaleY = zoom },
        ) {
            AnimatedContent(
                targetState = key,
                transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.98f)) togetherWith fadeOut(tween(160)) },
                label = "preview",
                modifier = Modifier.fillMaxSize(),
            ) { content(it) }
        }
    }
}

@Composable
private fun Chip(text: String, tint: Color, modifier: Modifier = Modifier, small: Boolean = false) {
    Text(
        text, color = contrastOn(tint), fontSize = if (small) 7.sp else 8.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(tint).padding(horizontal = 4.dp, vertical = if (small) 1.dp else 2.dp),
    )
}

@Composable
private fun MiniHeader(title: String, eyebrow: String) {
    Column(modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 12.dp)) {
        Text(eyebrow.uppercase(), color = TextMuted, fontSize = 6.5.sp, letterSpacing = 0.6.sp)
        Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Seven columns of day numbers with event dots, for the month-based views. */
@Composable
private fun MiniMonth(rows: Int, dots: Boolean, cellHeight: Int, highlight: Int = 8) {
    Column(modifier = Modifier.padding(horizontal = 10.dp)) {
        Row { dayNames.forEach { Text(it, color = TextMuted, fontSize = 6.5.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        repeat(rows) { r ->
            Row {
                repeat(7) { c ->
                    val n = r * 7 + c + 1
                    val busy = sampleEvents.any { (it.first + 7) == n } || n == 3 || n == 17 || n == 24
                    Box(modifier = Modifier.weight(1f).height(cellHeight.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier.size(13.dp).clip(CircleShape).background(if (n == highlight) Accent else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) { Text("$n", color = if (n == highlight) OnAccent else if (n > 30) TextMuted else TextPrimary, fontSize = 7.sp) }
                            if (dots && busy) Box(Modifier.size(3.dp).background(if (n == highlight) Accent else TextMuted, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CalendarPreview(view: CalendarView) {
    Column(modifier = Modifier.fillMaxSize()) {
        MiniHeader("September", "Calendar · ${view.label}")
        Spacer(Modifier.height(6.dp))
        when (view) {
            CalendarView.AGENDA -> Column(modifier = Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf("Mon 21", "Tue 22", "Wed 23", "Thu 24").forEachIndexed { i, d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d, color = if (i == 0) Accent else TextMuted, fontSize = 7.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(34.dp))
                        val evs = sampleEvents.filter { it.first == i }
                        if (evs.isEmpty()) Text("No events", color = TextMuted, fontSize = 7.5.sp)
                        else Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { evs.forEach { Chip(it.second, Color(it.third)) } }
                    }
                }
            }
            CalendarView.STACKED -> {
                MiniMonth(rows = 3, dots = true, cellHeight = 15)
                Spacer(Modifier.height(4.dp))
                Column(modifier = Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Tuesday 8", color = TextPrimary, fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { Chip("Physics lecture · 1:30", Color(0xFF9C8CE0)); Chip("Gym · 6:00", Color(0xFF5BBFB4)) }
                }
            }
            CalendarView.COMPACT -> {
                MiniMonth(rows = 5, dots = true, cellHeight = 14)
            }
            CalendarView.DETAILED -> Row(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 2.dp)) {
                Column(modifier = Modifier.width(16.dp)) { listOf("9", "11", "1", "3").forEach { Text(it, color = TextMuted, fontSize = 6.sp, modifier = Modifier.height(19.dp)) } }
                repeat(7) { c ->
                    Column(modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 1.dp)) {
                        Text(dayNames[c], color = if (c == 1) Accent else TextMuted, fontSize = 6.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Box(modifier = Modifier.fillMaxSize().border(0.5.dp, BorderColor)) {
                            sampleEvents.filter { it.first == c }.forEachIndexed { i, e ->
                                Box(
                                    modifier = Modifier
                                        .padding(top = (6 + i * 26).dp)
                                        .fillMaxWidth()
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(e.third).copy(alpha = 0.85f)),
                                ) { Text(e.second, color = contrastOn(Color(e.third)), fontSize = 5.5.sp, maxLines = 2, lineHeight = 6.sp, modifier = Modifier.padding(2.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotesPreview(view: NotesView) {
    Column(modifier = Modifier.fillMaxSize()) {
        MiniHeader("Notes", "4 notes · ${view.label}")
        Spacer(Modifier.height(6.dp))
        val pad = Modifier.padding(horizontal = 12.dp)
        when (view) {
            NotesView.COMPACT -> Column(modifier = pad) {
                sampleNotes.forEach { (t, _) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Box(Modifier.size(5.dp).background(Accent, CircleShape)); Spacer(Modifier.width(6.dp))
                        Text(t, color = TextPrimary, fontSize = 8.5.sp, modifier = Modifier.weight(1f)); Text("2d", color = TextMuted, fontSize = 7.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(BorderColor))
                }
            }
            NotesView.DETAILED -> Column(modifier = pad, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sampleNotes.take(2).forEach { (t, b) -> NoteCard(t, b, lines = 2, meta = "Edited 2 days ago · #uni") }
            }
            NotesView.STACKED -> Box(modifier = pad.fillMaxSize()) {
                sampleNotes.take(3).reversed().forEachIndexed { i, (t, b) ->
                    val depth = 2 - i
                    Box(modifier = Modifier.padding(top = (i * 22).dp, start = (depth * 6).dp, end = (depth * 6).dp).fillMaxWidth()) { NoteCard(t, b, lines = 2) }
                }
            }
            NotesView.BOXES -> Row(modifier = pad, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { NoteCard(sampleNotes[0].first, sampleNotes[0].second, 3); NoteCard(sampleNotes[2].first, sampleNotes[2].second, 1) }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { NoteCard(sampleNotes[1].first, sampleNotes[1].second, 1); NoteCard(sampleNotes[3].first, sampleNotes[3].second, 2) }
            }
        }
    }
}

@Composable
private fun NoteCard(title: String, body: String, lines: Int, meta: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(Surface1)
            .border(0.5.dp, BorderColor, RoundedCornerShape(7.dp))
            .padding(horizontal = 7.dp, vertical = 5.dp),
    ) {
        Text(title, color = TextPrimary, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(body, color = TextSecondary, fontSize = 7.sp, lineHeight = 9.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
        meta?.let { Text(it, color = TextMuted, fontSize = 6.5.sp, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/**
 * The bottom bar as it will really look, inside a mini phone (the slide says where Settings is).
 */
@Composable
fun NavBarPreview(
    order: List<com.quadrant.core.data.NavTab> = com.quadrant.core.data.NavTab.entries.toList(),
    onTapTab: ((Int) -> Unit)? = null,
    selected: Int = 0,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // A hint of a page above the bar.
        Column(modifier = Modifier.weight(1f).padding(12.dp)) {
            val names = order.map { it.label }
            // The page's name changes with a short crossfade, not a cut.
            androidx.compose.animation.Crossfade(names.getOrElse(selected) { names.firstOrNull() ?: "Matrix" }, animationSpec = motionTween(200), label = "previewPage") { name ->
                Text(name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            repeat(3) { Box(Modifier.fillMaxWidth(if (it == 2) 0.6f else 1f).height(8.dp).padding(bottom = 3.dp).clip(RoundedCornerShape(3.dp)).background(Surface2)) }

        }
        // The tabs the person picked, in their order.
        // Each tab is placed by its own animated x (as the real bar is), so a new order slides
        // into place instead of the whole preview being redrawn (7.5.2, the user's video).
        val chosen: List<Pair<String, com.quadrant.core.data.NavTab?>> = order.map { it.label to it }
        val tabs = chosen
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Surface1)
                .border(0.5.dp, BorderColor, RoundedCornerShape(12.dp))
                .padding(3.dp),
        ) {
            val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
            Box(Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { i, (label, tab) ->
                    androidx.compose.runtime.key(label) {
                        val x by androidx.compose.animation.core.animateDpAsState(slotWidth * i, androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow), label = "previewSlot")
                        val on = i == selected
                        val hue = tab?.takeIf { it != com.quadrant.core.data.NavTab.QUADO }?.let { navHue(it) }
                        val bg by androidx.compose.animation.animateColorAsState(if (on) hue?.copy(alpha = 0.16f) ?: Surface3 else Color.Transparent, motionTween(200), label = "previewBg")
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .offset(x = x)
                                .width(slotWidth)
                                .clip(RoundedCornerShape(9.dp))
                                .background(bg)
                                .clickable(enabled = onTapTab != null) { onTapTab?.invoke(i) }
                                .padding(vertical = 4.dp),
                        ) {
                            when {
                                tab == com.quadrant.core.data.NavTab.QUADO -> QuadoMark(spread = if (on) 1f else 0f, size = 12.dp)
                                tab == null -> Icon(QIcons.Settings, contentDescription = null, tint = if (on) TextPrimary else TextSecondary, modifier = Modifier.size(12.dp))
                                else -> Icon(navIcon(tab), contentDescription = null, tint = (hue ?: TextSecondary).copy(alpha = if (on) 1f else 0.75f), modifier = Modifier.size(12.dp))
                            }
                            Text(label, color = if (on) TextPrimary else TextMuted, fontSize = 6.sp)
                        }
                    }
                }
                // Holds the bar's height: the tabs above are positioned, not laid out in a row.
                Spacer(Modifier.height(26.dp).width(1.dp))
            }
        }
    }
}
