package com.quadrant.app.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import com.quadrant.core.data.AutoBrief
import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Auto Brief as a picture (7.18.1; redrawn in 7.18.3, the user: "it needs to be a nice image that is actually to scale
 * that reflects the app's theme, colour and design while also providing the information"). A card in the app's own
 * colours, drawn at the size a notification shows it so every word reads: the day on the left, Quado's four boxes on
 * the right (how many in each and the one to do first), and a strip of the day's events along the bottom when there
 * are any. The brief's rows are listed as text under it in the notification, so nothing depends on the picture.
 */
internal object BriefPicture {
    const val W = 900
    const val H = 360

    /** [hue] colours a box or an event the way the notification's dots do; [accent] is the app's own. */
    fun draw(
        context: Context, s: com.quadrant.core.data.Settings, brief: AutoBrief.Brief, day: LocalDate,
        tasks: List<Task>, events: List<Event>, dark: Boolean, accent: Int, hue: (String) -> Int,
    ): Bitmap {
        val font = com.quadrant.core.data.AppFont.fromKey(s.font)
        val regular = com.quadrant.app.widget.typeface(context, font, 'r')
        val bold = com.quadrant.app.widget.typeface(context, font, 'b')
        val pal = com.quadrant.ui.paletteFor(com.quadrant.core.data.ThemeMode.fromKey(s.themeMode), com.quadrant.core.data.AppPalette.fromKey(s.palette), dark)
        fun argb(c: androidx.compose.ui.graphics.Color) = android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
        val bg = argb(pal.bg); val ink = argb(pal.textPrimary); val muted = argb(pal.textMuted); val line = argb(pal.border)
        fun alpha(c: Int, a: Float) = (c and 0x00FFFFFF) or ((a * 255).toInt().coerceIn(0, 255) shl 24)

        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(str: String, x: Float, y: Float, size: Float, color: Int, face: android.graphics.Typeface, maxW: Float, spacing: Float = 0f): Float {
            p.style = Paint.Style.FILL; p.color = color; p.textSize = size; p.typeface = face; p.letterSpacing = spacing
            val t = TextUtils.ellipsize(str, TextPaint(p), maxW, TextUtils.TruncateAt.END).toString()
            c.drawText(t, x, y, p)
            val w = p.measureText(t); p.letterSpacing = 0f
            return w
        }

        // The card: the app's background, a faint wash of the accent from the top, a hairline edge.
        val card = RectF(0f, 0f, W.toFloat(), H.toFloat())
        p.style = Paint.Style.FILL; p.color = bg
        c.drawRoundRect(card, 40f, 40f, p)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, H.toFloat(), alpha(accent, if (dark) 0.16f else 0.10f), alpha(accent, 0f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRoundRect(card, 40f, 40f, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = line
        c.drawRoundRect(RectF(1f, 1f, W - 1f, H - 1f), 39f, 39f, p)

        val pad = 32f
        val timed: List<Triple<Event, Int, Int>> = events.filter { !it.allDay }.mapNotNull { e ->
            runCatching { LocalTime.parse(e.time) }.getOrNull()?.let { t -> val a = t.hour * 60 + t.minute; Triple(e, a, minOf(a + maxOf(e.durationMin, 15), 24 * 60)) }
        }.sortedBy { it.second }
        val allDay = events.filter { it.allDay }
        val strip = timed.isNotEmpty() || allDay.isNotEmpty()

        // The day: weekday in the accent, the date large, the month, then the brief's headline in two lines.
        val leftW = 214f
        text(day.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }.uppercase(), pad, pad + 30f, 26f, accent, bold, leftW, 0.12f)
        text(day.day.toString(), pad - 4f, pad + 146f, 120f, ink, bold, leftW)
        text(day.month.name.lowercase().replaceFirstChar { it.uppercase() }, pad, pad + 190f, 30f, muted, regular, leftW)
        val head = brief.headline.removePrefix("Tomorrow: ")
        p.textSize = 28f; p.typeface = bold
        val words = head.split(' '); var l1 = ""; var rest = ""
        // The first word always starts line one (it ellipsizes if it's too wide on its own).
        for (w in words) { if (rest.isEmpty() && (l1.isEmpty() || p.measureText("$l1 $w") <= leftW)) l1 = ("$l1 $w").trim() else rest = ("$rest $w").trim() }
        text(l1, pad, pad + 242f, 28f, ink, bold, leftW)
        // The to do list isn't on the matrix: say how many wait in To sort, so "Clear" boxes never hide them.
        val toSort = tasks.count { !it.done && !it.inTrash && it.quadrant == com.quadrant.core.data.TODO_LIST }
        if (rest.isNotEmpty()) text(rest, pad, pad + 278f, 28f, ink, bold, leftW)
        else if (toSort > 0) text("$toSort to sort", pad, pad + 278f, 26f, muted, bold, leftW)

        // Quado's four boxes: each one's count and the task to do first in it.
        val open = tasks.filter { !it.done && !it.inTrash && it.quadrant != com.quadrant.core.data.TODO_LIST }
        val iso = day.toString()
        val gx = pad + leftW + 24f; val gr = W - pad
        val gTop = pad; val gBottom = if (strip) H - pad - 64f else H - pad
        val gap = 14f
        val tileW = (gr - gx - gap) / 2; val tileH = (gBottom - gTop - gap) / 2
        Quadrant.entries.forEachIndexed { i, q ->
            val x0 = gx + (i % 2) * (tileW + gap); val y0 = gTop + (i / 2) * (tileH + gap)
            val r = RectF(x0, y0, x0 + tileW, y0 + tileH)
            val h = hue(q.id)
            p.style = Paint.Style.FILL; p.color = alpha(h, if (dark) 0.20f else 0.14f)
            c.drawRoundRect(r, 26f, 26f, p)
            p.color = h; c.drawCircle(x0 + 26f, y0 + 34f, 8f, p)
            text(q.title, x0 + 44f, y0 + 44f, 29f, if (dark) ink else h, bold, tileW - 120f)
            val mine = open.filter { it.quadrant == q.id }
            val count = mine.size.toString()
            p.textSize = 44f; p.typeface = bold
            text(count, r.right - 22f - p.measureText(count), y0 + 50f, 44f, if (mine.isEmpty()) muted else ink, bold, 90f)
            // Late first, then the soonest due, then the rest as they are.
            val top = mine.sortedWith(compareBy({ it.dueDate.isBlank() }, { it.dueDate })).firstOrNull()
            val late = mine.count { it.dueDate.isNotBlank() && it.dueDate < iso }
            val label = top?.text?.trim() ?: "Clear"
            val ty = if (tileH > 120f) y0 + tileH - 30f else y0 + tileH - 22f
            val lw = if (late > 0) { p.textSize = 22f; p.measureText("$late late") + 30f } else 0f
            text(label, x0 + 22f, ty, 34f, if (top == null) muted else ink, if (top == null) regular else bold, tileW - 44f - lw)
            if (late > 0) {
                p.textSize = 22f; p.typeface = bold
                val pw = p.measureText("$late late") + 20f
                val pr = RectF(r.right - 18f - pw, ty - 26f, r.right - 18f, ty + 6f)
                p.style = Paint.Style.FILL; p.color = alpha(argb(pal.danger), if (dark) 0.28f else 0.16f)
                c.drawRoundRect(pr, 16f, 16f, p)
                text("$late late", pr.left + 10f, ty - 3f, 22f, argb(pal.danger), bold, pw)
            }
        }

        // The day's events: all day ones as pills, timed ones as blocks along the person's hours.
        if (strip) {
            val sTop = H - pad - 48f; val sBottom = H - pad
            val dayStart = runCatching { LocalTime.parse(s.dayStart).let { it.hour * 60 + it.minute } }.getOrDefault(8 * 60)
            val dayEnd = runCatching { LocalTime.parse(s.dayEnd).let { it.hour * 60 + it.minute } }.getOrDefault(21 * 60)
            val from = (minOf(dayStart, timed.minOfOrNull { it.second } ?: dayStart) / 60) * 60
            val to = ((maxOf(dayEnd, timed.maxOfOrNull { it.third } ?: dayEnd) + 59) / 60 * 60).coerceAtMost(24 * 60)
            var x = gx
            allDay.take(2).forEach { e ->
                val col = hue(e.color.ifBlank { "event" })
                p.textSize = 24f; p.typeface = bold
                val w = minOf(p.measureText(e.title.trim()) + 44f, (gr - gx) / 3)
                p.style = Paint.Style.FILL; p.color = alpha(col, if (dark) 0.30f else 0.18f)
                c.drawRoundRect(RectF(x, sTop, x + w, sBottom), 24f, 24f, p)
                text(e.title.trim(), x + 22f, sTop + 33f, 24f, ink, bold, w - 34f)
                x += w + 10f
            }
            if (timed.isNotEmpty()) {
                val left = x; val right = gr
                fun xm(m: Int) = left + (right - left) * ((m - from).toFloat() / (to - from).coerceAtLeast(60))
                p.style = Paint.Style.FILL; p.color = alpha(ink, if (dark) 0.08f else 0.06f)
                c.drawRoundRect(RectF(left, sTop, right, sBottom), 24f, 24f, p)
                timed.forEach { (e, a, b) ->
                    val col = hue(e.color.ifBlank { "event" })
                    val r = RectF(xm(a), sTop + 4f, maxOf(xm(b), xm(a) + 18f), sBottom - 4f)
                    p.color = col; c.drawRoundRect(r, 20f, 20f, p)
                    if (r.width() > 90f) {
                        val on = if (luma(col) > 0.6f) 0xFF0A2021.toInt() else 0xFFFFFFFF.toInt()
                        text("${Dates.timeShort(e.time)} ${e.title.trim()}", r.left + 14f, sTop + 33f, 23f, on, bold, r.width() - 24f)
                    }
                }
            }
        }
        return bmp
    }

    private fun luma(c: Int) = (0.2126f * android.graphics.Color.red(c) + 0.7152f * android.graphics.Color.green(c) + 0.0722f * android.graphics.Color.blue(c)) / 255f
}
