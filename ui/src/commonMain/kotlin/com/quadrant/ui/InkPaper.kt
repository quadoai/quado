package com.quadrant.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The papers an ink page or a drawing can sit on (2026-11-28, the user: "have the option for it to be a
 * blank page, grid style and other paper styles that are popular"): the set GoodNotes, Notability and
 * paper notebooks share. The phone's Draw and the computer's ink pages both use these.
 *
 * The page is endless: every pattern repeats in both directions from page (0, 0), so it lines up
 * wherever the page is moved to and at any zoom. Names are stored, so keep them.
 */
enum class InkPaper(val label: String) {
    BLANK("Blank"),
    LINES("Lined"),
    WIDE("Wide lined"),
    GRID("Squares"),
    GRAPH("Graph"),
    DOTS("Dots"),
    ISOMETRIC("Isometric"),
    CORNELL("Cornell"),
    MUSIC("Music");

    companion object {
        fun of(name: String?): InkPaper = entries.firstOrNull { it.name == name } ?: LINES
    }
}

/**
 * Draws [paper] across the whole canvas. A page point p shows at (p - [pan]) * [scale], so this
 * matches strokes drawn with translate(-pan * scale) then scale(scale). [rule] is the line colour.
 */
fun DrawScope.drawInkPaper(paper: InkPaper, rule: Color, scale: Float, pan: Offset) {
    if (paper == InkPaper.BLANK) return
    // Page units: 32 is a college rule line at the computer's page width.
    fun sx(px: Float) = (px - pan.x) * scale
    fun sy(py: Float) = (py - pan.y) * scale
    val left = pan.x; val top = pan.y
    val right = pan.x + size.width / scale; val bottom = pan.y + size.height / scale
    // Far out, a fine pattern turns to a grey wash: thin it to every 2nd, 4th... line instead.
    fun spaced(step: Float): Float { var s = step; while (s * scale < 7f) s *= 2f; return s }
    fun hLines(step: Float, color: Color = rule, width: Float = 1f) {
        val s = spaced(step); var y = floor(top / s) * s
        while (y <= bottom) { drawLine(color, Offset(0f, sy(y)), Offset(size.width, sy(y)), width); y += s }
    }
    fun vLines(step: Float, color: Color = rule, width: Float = 1f) {
        val s = spaced(step); var x = floor(left / s) * s
        while (x <= right) { drawLine(color, Offset(sx(x), 0f), Offset(sx(x), size.height), width); x += s }
    }
    val strong = rule.copy(alpha = (rule.alpha * 1.9f).coerceAtMost(1f))
    when (paper) {
        InkPaper.BLANK -> {}
        InkPaper.LINES -> hLines(32f)
        InkPaper.WIDE -> hLines(44f)
        InkPaper.GRID -> { hLines(40f); vLines(40f) }
        InkPaper.GRAPH -> {
            // Fine squares with a stronger line every fifth, like engineering paper.
            if (10f * scale >= 5f) { hLines(10f, rule.copy(alpha = rule.alpha * 0.6f)); vLines(10f, rule.copy(alpha = rule.alpha * 0.6f)) }
            hLines(50f, strong); vLines(50f, strong)
        }
        InkPaper.DOTS -> {
            val s = spaced(32f)
            var y = floor(top / s) * s
            val r = (1.5f * scale.coerceIn(0.6f, 1.6f))
            while (y <= bottom) {
                var x = floor(left / s) * s
                while (x <= right) { drawCircle(strong, r, Offset(sx(x), sy(y))); x += s }
                y += s
            }
        }
        InkPaper.ISOMETRIC -> {
            // Dots on a triangle lattice: every other row shifts half a step.
            val s = spaced(36f); val rowH = s * sqrt(3f) / 2f
            var row = floor(top / rowH).toInt()
            val r = (1.4f * scale.coerceIn(0.6f, 1.6f))
            while (row * rowH <= bottom) {
                val shift = if (row % 2 == 0) 0f else s / 2f
                var x = floor((left - shift) / s) * s + shift
                while (x <= right) { drawCircle(strong, r, Offset(sx(x), sy(row * rowH))); x += s }
                row++
            }
        }
        InkPaper.CORNELL -> {
            // Ruled, with the cue column on the left and a summary line every page height.
            hLines(32f)
            drawLine(strong, Offset(sx(300f), 0f), Offset(sx(300f), size.height), 1.5f)
            val page = 1800f; var y = ceil(top / page) * page - 300f
            while (y <= bottom + page) { drawLine(strong, Offset(0f, sy(y)), Offset(size.width, sy(y)), 1.5f); y += page }
        }
        InkPaper.MUSIC -> {
            // Staves of five lines, a gap between them.
            val gap = 12f; val staff = gap * 4f + 56f
            var y = floor(top / staff) * staff
            while (y <= bottom) {
                for (k in 0 until 5) { val ly = y + 40f + k * gap; drawLine(strong, Offset(0f, sy(ly)), Offset(size.width, sy(ly)), 1f) }
                y += staff
            }
        }
    }
}
