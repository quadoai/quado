package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.quadrant.core.data.Note
import java.io.File

/**
 * A note as a PDF: A4 pages, the title, the words (checklists drawn as ○ / ✓), then its
 * pictures. Written to the cache and handed to the share sheet; nothing is kept.
 */
object NotePdf {

    private const val W = 595 // A4 in points
    private const val H = 842
    private const val MARGIN = 54

    fun write(context: Context, note: Note): File {
        val doc = PdfDocument()
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            y = MARGIN.toFloat()
        }
        newPage()
        val width = W - MARGIN * 2

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); color = Color.BLACK }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f; typeface = Typeface.SANS_SERIF; color = Color.rgb(40, 40, 40) }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.GRAY }

        // Lays a block out, breaking onto new pages line by line.
        fun block(text: String, paint: TextPaint, after: Float) {
            if (text.isBlank()) { y += after; return }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
            for (line in 0 until layout.lineCount) {
                val h = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
                if (y + h > H - MARGIN) newPage()
                val start = layout.getLineStart(line)
                val end = layout.getLineEnd(line)
                page!!.canvas.drawText(text, start, end, MARGIN.toFloat(), y - layout.getLineAscent(line), paint)
                y += h
            }
            y += after
        }

        block(note.title.ifBlank { "Note" }, titlePaint, 6f)
        block(com.quadrant.core.time.Dates.prettyIsoLong(com.quadrant.core.time.dateOfMillis(note.updatedAt).toString()), metaPaint, 14f)
        val h1 = TextPaint(titlePaint).apply { textSize = 16f }
        val h2 = TextPaint(titlePaint).apply { textSize = 13.5f }
        val quote = TextPaint(bodyPaint).apply { color = Color.rgb(110, 110, 110); typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC) }
        note.body.lines().forEach { raw ->
            when {
                raw.startsWith("# ") -> { y += 6f; block(raw.drop(2), h1, 4f) }
                raw.startsWith("## ") -> { y += 8f; block(raw.drop(3), h2, 3f) }
                raw.startsWith("### ") -> { y += 4f; block(raw.drop(4), TextPaint(h2).apply { textSize = 12f }, 2f) }
                raw.startsWith("> ") -> block("│ " + raw.drop(2), quote, 3f)
                raw.startsWith("- ") || raw.startsWith("• ") -> block("•  " + raw.drop(2), bodyPaint, 3f)
                raw.startsWith("[ ] ") -> block("○  " + raw.drop(4), bodyPaint, 3f)
                raw.startsWith("[x] ") || raw.startsWith("[X] ") -> block("✓  " + raw.drop(4), bodyPaint, 3f)
                else -> block(raw, bodyPaint, 3f)
            }
        }
        // Pictures, each the width of the text (or less), on whichever page has room.
        note.attachments.filter { it.kind == "image" }.forEach { a ->
            val bmp = runCatching { BitmapFactory.decodeFile(Attachments.file(context, note.id, a.name).path) }.getOrNull() ?: return@forEach
            val scale = minOf(1f, width.toFloat() / bmp.width)
            val h = bmp.height * scale
            if (y + h > H - MARGIN) newPage()
            page!!.canvas.drawBitmap(bmp, null, Rect(MARGIN, (y + 8).toInt(), (MARGIN + bmp.width * scale).toInt(), (y + 8 + h).toInt()), null)
            y += h + 16
            if (a.caption.isNotBlank()) block(a.caption, metaPaint, 8f)
        }
        page?.let { doc.finishPage(it) }

        val safe = note.title.ifBlank { "Note" }.replace(Regex("""[^\w\- ]"""), "").trim().take(60).ifBlank { "Note" }
        val out = File(File(context.cacheDir, "shared").apply { mkdirs() }, "$safe.pdf")
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
        return out
    }
}
