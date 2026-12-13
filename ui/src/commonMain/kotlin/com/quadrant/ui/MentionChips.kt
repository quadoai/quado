package com.quadrant.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.quadrant.core.assist.Mentions
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.TaskColor

/**
 * How a mention looks (7.3.1, the user: the "@" in a box, in the colour of what it names, with
 * notes, tasks and events told apart at a glance). One system everywhere a mention shows:
 *
 * - The box is the thing's own colour: a task's colour or its box's, an event's colour or the
 *   calendar spruce, a note's colour or the notes gold.
 * - Where the "@" was sits the kind's mark: a ring for a task (the tick it will get), a little
 *   calendar for an event, a page for a note. The text underneath keeps its "@"; only the drawing
 *   changes, so typing and the cursor behave exactly as before.
 */
fun mentionTint(c: Mentions.Candidate): Color = when (c.kind) {
    "task" -> taskTint(c.color, c.quadrant)
    // An event or note with no colour of its own takes its kind's: spruce for the calendar, gold for
    // notes, neither of them a box's colour, so a task never looks like either.
    "event" -> TaskColor.fromKey(c.color).takeIf { it != TaskColor.NONE }?.color() ?: EventKindTint
    else -> TaskColor.fromKey(c.color).takeIf { it != TaskColor.NONE }?.color() ?: NoteKindTint
}

/**
 * The chips as drawn (7.4.0, the user: "the @ bubbles need to look better"): each "@Title" becomes
 * a pill, the kind's mark in a small round badge at its start, the name in medium weight. The "@"
 * gives way to room for the badge and a thin space ends the pill, so the drawn text is longer than
 * the typed one; the offsets map between the two ([Mentions.toShown], [Mentions.toText]).
 */
class MentionChipsTransform(private val chips: List<Mentions.Chip>, private val ink: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (chips.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val shown = Mentions.shownText(text.text, chips)
        val b = AnnotatedString.Builder(shown)
        Mentions.shownRanges(chips).forEach { (s, e) ->
            if (e <= shown.length) b.addStyle(SpanStyle(color = ink, fontWeight = FontWeight.Medium), s + 2, e - 1)
        }
        val map = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = Mentions.toShown(offset, chips).coerceIn(0, shown.length)
            override fun transformedToOriginal(offset: Int) = Mentions.toText(offset, chips).coerceIn(0, text.length)
        }
        return TransformedText(b.toAnnotatedString(), map)
    }
    override fun equals(other: Any?) = other is MentionChipsTransform && other.chips == chips && other.ink == ink
    override fun hashCode() = chips.hashCode() * 31 + ink.hashCode()
}

/** The same, for text that isn't being typed (a sent message). */
fun mentionAnnotated(text: String, chips: List<Mentions.Chip>, ink: Color): AnnotatedString =
    MentionChipsTransform(chips, ink).filter(AnnotatedString(text)).text

/** Draws each chip's pill and badge behind the text laid out in [layout] (the drawn text). */
fun Modifier.mentionChips(layout: () -> TextLayoutResult?, chips: List<Mentions.Chip>): Modifier =
    if (chips.isEmpty()) this else drawBehind {
        val l = layout() ?: return@drawBehind
        val len = l.layoutInput.text.length
        val sorted = chips.sortedBy { it.start }
        Mentions.shownRanges(sorted).forEachIndexed { i, (s, e) ->
            if (e > len) return@forEachIndexed
            val c = sorted[i].candidate
            val tint = mentionTint(c)
            val inset = 2 * density
            val first = l.getLineForOffset(s)
            val last = l.getLineForOffset((e - 1).coerceAtLeast(s))
            for (line in first..last) {
                val left = if (line == first) l.getHorizontalPosition(s, true) else l.getLineLeft(line)
                val right = if (line == last) l.getHorizontalPosition(e, true) else l.getLineRight(line)
                val r = Rect(left - inset, l.getLineTop(line) + inset * 0.6f, right + inset, l.getLineBottom(line) - inset * 0.6f)
                val radius = CornerRadius(r.height / 2f)
                drawRoundRect(tint.copy(alpha = 0.20f), r.topLeft, r.size, radius)
                drawRoundRect(tint.copy(alpha = 0.38f), r.topLeft, r.size, radius, style = Stroke(density * 0.9f))
            }
            // The badge: a round tinted spot with the kind's mark, where the "@" was.
            val a = l.getHorizontalPosition(s, true)
            val b = l.getHorizontalPosition((s + 2).coerceAtMost(len), true)
            val mid = (l.getLineTop(first) + l.getLineBottom(first)) / 2f
            val rad = minOf((b - a) / 2f, (l.getLineBottom(first) - l.getLineTop(first)) / 2f) * 0.78f
            val centre = Offset((a + b) / 2f - inset * 0.2f, mid)
            drawCircle(tint.copy(alpha = 0.30f), rad, centre)
            kindMark(c.kind, Rect(centre.x - rad * 0.95f, centre.y - rad * 0.95f, centre.x + rad * 0.95f, centre.y + rad * 0.95f), tint)
        }
    }

/** The kind's mark, drawn in the box where the "@" sits. */
private fun DrawScope.kindMark(kind: String, box: Rect, tint: Color) {
    val s = minOf(box.width * 1.05f, box.height * 0.62f)
    val c = box.center
    val w = density * 1.4f
    when (kind) {
        "task" -> drawCircle(tint, s / 2.2f, c, style = Stroke(w))
        "event" -> {
            val r = Rect(c.x - s / 2, c.y - s / 2.2f, c.x + s / 2, c.y + s / 2)
            drawRoundRect(tint, r.topLeft, r.size, CornerRadius(s / 6f), style = Stroke(w))
            drawLine(tint, Offset(r.left, r.top + s * 0.3f), Offset(r.right, r.top + s * 0.3f), w)
        }
        else -> {
            val r = Rect(c.x - s / 2.6f, c.y - s / 2, c.x + s / 2.6f, c.y + s / 2)
            drawRoundRect(tint, r.topLeft, Size(r.width, r.height), CornerRadius(s / 7f), style = Stroke(w))
            drawLine(tint, Offset(r.left + s * 0.18f, c.y - s * 0.12f), Offset(r.right - s * 0.18f, c.y - s * 0.12f), w * 0.8f)
            drawLine(tint, Offset(r.left + s * 0.18f, c.y + s * 0.15f), Offset(r.right - s * 0.3f, c.y + s * 0.15f), w * 0.8f)
        }
    }
}

/** The kind's mark as a small composable, for lists (the @ list's rows). */
@Composable
fun KindMark(kind: String, tint: Color, size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.size(size)) {
        kindMark(kind, Rect(Offset.Zero, this.size), tint)
    }
}

/** The kinds' own colours, for an event or a note with none set. */
// Evergreen (2026-11-23): the calendar wears the brand's spruce (a mint on dark, so it stays apart
// from Schedule's aqua); notes keep a gold. Neither is a box's colour.
val EventKindTint: Color get() = Color(if (BlackAndWhite.dark) 0xFF7FD8B0 else 0xFF00696A).let { if (BlackAndWhite.on) BlackAndWhite.grey(it) else it }
val NoteKindTint: Color get() = Color(if (BlackAndWhite.dark) 0xFFE8C26A else 0xFFB08419).let { if (BlackAndWhite.on) BlackAndWhite.grey(it) else it }

/** Quado's words with each thing they name drawn as its chip (7.6.3); plain text when none. */
@Composable
fun ChipText(text: String, everything: List<Mentions.Candidate>, color: Color, fontSize: androidx.compose.ui.unit.TextUnit, lineHeight: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) {
    val shown = androidx.compose.runtime.remember(text, everything) { Mentions.inReply(text, everything) }
    val chips = androidx.compose.runtime.remember(shown, everything) { Mentions.chips(shown, emptyList(), everything) }
    if (chips.isEmpty()) { androidx.compose.material3.Text(text, color = color, fontSize = fontSize, lineHeight = lineHeight, modifier = modifier); return }
    var layout by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<TextLayoutResult?>(null) }
    androidx.compose.material3.Text(
        mentionAnnotated(shown, chips, color), color = color, fontSize = fontSize, lineHeight = lineHeight,
        onTextLayout = { layout = it }, modifier = modifier.mentionChips({ layout }, chips),
    )
}
