package com.quadrant.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

/**
 * Notes keep checklist lines as plain text ("[ ] milk", "[x] eggs") so they survive export,
 * search and backups. While editing, that marker is shown as a circle instead of brackets;
 * the stored text never changes, only what the field draws. Each 4-character marker becomes
 * a 2-character one, so the offset maps shift by two per marker before the caret.
 * The circle is drawn a size up and in [tint], so it reads as a box to tick, not a letter.
 */
class ChecklistTransformation(private val tint: Color = Color.Unspecified) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        // Start offset (in the original) of every marker that was shortened.
        val markers = ArrayList<Int>()
        val shown = buildAnnotatedString {
            var i = 0
            while (true) {
                val lineEnd = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                val line = src.substring(i, lineEnd)
                val open = line.startsWith("[ ] ")
                val done = line.startsWith("[x] ", ignoreCase = true)
                if (open || done) {
                    withStyle(SpanStyle(fontSize = 1.45.em, color = tint, fontWeight = FontWeight.Bold)) { append(if (done) DONE else OPEN) }
                    append(' ')
                    append(line, 4, line.length)
                    markers += i
                } else if (line.startsWith("- ")) {
                    // A point drawn as a bullet: the same two characters, so nothing shifts.
                    withStyle(SpanStyle(color = tint, fontWeight = FontWeight.Bold)) { append(BULLET) }
                    append(line, 1, line.length)
                } else append(line)
                if (lineEnd >= src.length) break
                append('\n')
                i = lineEnd + 1
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                var shift = 0
                for (m in markers) {
                    if (offset >= m + 4) shift += 2
                    else if (offset > m) return offset - shift - (offset - m) + minOf(offset - m, 2)
                    else break
                }
                return offset - shift
            }

            override fun transformedToOriginal(offset: Int): Int {
                var shift = 0
                for (m in markers) {
                    val t = m - shift // where this marker starts in the transformed text
                    if (offset >= t + 2) shift += 2
                    else if (offset > t) return m + (offset - t)
                    else break
                }
                return offset + shift
            }
        }
        return TransformedText(shown, mapping)
    }

    companion object {
        const val OPEN = "○"
        const val DONE = "●"
        const val BULLET = "•"
        /** The plain look, for places with no tint to hand. */
        val Plain = ChecklistTransformation()
    }
}

/**
 * Edits that land inside a hidden marker. Backspace beside a circle deletes one of the four
 * characters underneath, which used to leave "[ ]" and then "[" showing for a moment; a
 * marker is all or nothing, so a delete that touches one takes the whole marker away.
 */
object ChecklistEdit {
    private fun markerAt(text: String, lineStart: Int): Boolean =
        text.startsWith("[ ] ", lineStart) || text.startsWith("[x] ", lineStart, ignoreCase = true)

    /**
     * Where [old] and [new] differ when [new] is [old] with one stretch removed: (start, length), or null.
     * The caret after the edit says where it happened ([caret], when known): by common prefix alone, a
     * backspace on an empty line above an item read as joining the item and took its marker (2026-12-06 audit).
     */
    private fun removed(old: String, new: String, caret: Int = -1): Pair<Int, Int>? {
        if (new.length >= old.length) return null
        val n0 = old.length - new.length
        if (caret in 0..new.length && old.regionMatches(0, new, 0, caret) && old.regionMatches(caret + n0, new, caret, new.length - caret)) return caret to n0
        var a = 0
        while (a < new.length && old[a] == new[a]) a++
        val n = old.length - new.length
        return if (old.regionMatches(a + n, new, a, new.length - a)) a to n else null
    }

    /** [new] with any partly deleted marker removed whole, and where the caret goes; null when nothing needed fixing. */
    fun repair(old: String, new: String, caret: Int = -1): Pair<String, Int>? {
        val (at, n) = removed(old, new, caret) ?: return null
        // Joining a checklist item onto the line above: its marker goes with the line break,
        // or "[ ]" would sit in the middle of the line as plain brackets.
        // An empty line above just closes up; the item stays an item.
        if (n == 1 && old[at] == '\n' && markerAt(old, at + 1) && at > 0 && old[at - 1] != '\n') return old.removeRange(at, at + 5) to at
        val lineStart = old.lastIndexOf('\n', at - 1).let { if (it < 0) 0 else it + 1 }
        if (!markerAt(old, lineStart)) return null
        if (at >= lineStart + 4) return null // the deletion was in the item's words
        if (at == lineStart && n >= 4) return null // the marker went whole already
        val end = maxOf(lineStart + 4, at + n)
        return old.removeRange(lineStart, end) to lineStart
    }

    fun repair(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        val (text, caret) = repair(old.text, new.text, if (new.selection.collapsed) new.selection.start else -1) ?: return new
        return TextFieldValue(text, TextRange(caret))
    }

    /**
     * Keeps the caret and the keyboard's composing word out of a hidden "[ ] " (2026-12-06, the monkey test
     * crash): the drawn text shows two characters for those four, so a caret inside typed "[a ] " and a
     * composition over "]" or the space drew as nothing, which made the keyboard's cursor report read
     * past the end ("offset out of bounds"). A caret inside a marker moves to after it; such a
     * composition is dropped (the word just stops being underlined).
     */
    fun settle(v: TextFieldValue): TextFieldValue {
        val t = v.text
        fun lineStart(o: Int) = t.lastIndexOf('\n', o - 1).let { if (it < 0) 0 else it + 1 }
        fun inside(o: Int): Int? { val ls = lineStart(o); return if (o in ls + 1..ls + 3 && markerAt(t, ls)) ls + 4 else null }
        fun snap(o: Int) = inside(o) ?: o
        val sel = TextRange(snap(v.selection.start), snap(v.selection.end))
        val comp = v.composition?.takeIf { c -> (c.min..c.max).none { inside(it) != null } }
        return if (sel == v.selection && comp == v.composition) v else TextFieldValue(t, sel, comp)
    }

    /**
     * What typing does to lists, the way note apps people know behave: Enter after a checklist
     * item, a "- " point or a "1. " step starts the next one; Enter on an empty one ends the
     * list; "[] " typed at the start of a line becomes a checklist item.
     */
    fun typing(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        val at = new.selection.start
        val text = new.text
        // "[] " at the start of a line: a checklist item.
        if (text.length == old.text.length + 1 && at >= 3 && text.regionMatches(at - 3, "[] ", 0, 3)) {
            val lineStart = text.lastIndexOf('\n', at - 4).let { if (it < 0) 0 else it + 1 }
            if (lineStart == at - 3) {
                val next = text.substring(0, at - 3) + "[ ] " + text.substring(at)
                return TextFieldValue(next, TextRange(at + 1))
            }
        }
        val newline = at > 0 && text.length == old.text.length + 1 && text[at - 1] == '\n'
        if (!newline) return new
        val prev = text.substring(0, at - 1).substringAfterLast('\n')
        val prevStart = at - 1 - prev.length
        val restOfLine = text.substring(at).substringBefore('\n')
        val item = Regex("""^(\[[ xX]\] |[-•*] |(\d{1,3})[.)] )""").find(prev) ?: return new
        val marker = item.value
        // Enter on an empty item ends the list: the marker goes, the new line stays.
        if (prev.length == marker.length && restOfLine.isBlank()) {
            val next = text.substring(0, prevStart) + text.substring(at)
            return TextFieldValue(next, TextRange(prevStart))
        }
        val nextMarker = when {
            marker.startsWith("[") -> "[ ] "
            item.groupValues[2].isNotEmpty() -> "${item.groupValues[2].toInt() + 1}${marker[item.groupValues[2].length]} "
            else -> marker
        }
        val next = text.substring(0, at) + nextMarker + text.substring(at)
        return TextFieldValue(next, TextRange(at + nextMarker.length))
    }
}
