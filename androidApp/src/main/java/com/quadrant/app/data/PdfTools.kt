package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * PDFs, on the phone and nowhere else: look at one page by page, read the words off it
 * (rendered and run through the same on-device text reader as a photo), and make one from
 * pictures. Notes become PDFs in [NotePdf].
 */
object PdfTools {

    /** Opens a PDF for reading; the caller closes the renderer (and with it the file). */
    fun open(file: File): PdfRenderer =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))

    fun open(context: Context, uri: Uri): PdfRenderer =
        PdfRenderer(context.contentResolver.openFileDescriptor(uri, "r") ?: error("That file couldn't be opened"))

    /** One page as a picture [width] pixels wide, on white (PDF pages are transparent underneath). */
    fun render(renderer: PdfRenderer, index: Int, width: Int): Bitmap = synchronized(renderer) {
        renderer.openPage(index).use { page ->
            val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    /**
     * The words in a PDF, page by page. Pages are rendered and read, so scanned PDFs work as well
     * as typed ones. [onPage] reports progress; at most [maxPages] are read.
     */
    suspend fun readText(context: Context, uri: Uri, maxPages: Int = 60, onPage: (Int, Int) -> Unit = { _, _ -> }): String {
        val renderer = open(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val count = minOf(renderer.pageCount, maxPages)
            val out = StringBuilder()
            for (i in 0 until count) {
                onPage(i + 1, count)
                val bmp = render(renderer, i, 1600)
                val text = suspendCancellableCoroutine { cont ->
                    recognizer.process(InputImage.fromBitmap(bmp, 0))
                        .addOnSuccessListener { cont.resume(it.text) }
                        .addOnFailureListener { cont.resume("") }
                }
                bmp.recycle()
                if (text.isNotBlank()) {
                    if (out.isNotEmpty()) out.append("\n\n")
                    out.append(text.trim())
                }
            }
            if (renderer.pageCount > maxPages) out.append("\n\n(The first $maxPages of ${renderer.pageCount} pages.)")
            return out.toString()
        } finally {
            recognizer.close()
            renderer.close()
        }
    }

    /** Pictures as a PDF, one per A4 page, each fitted inside the margins. Written to the cache. */
    fun fromImages(context: Context, uris: List<Uri>, name: String): File {
        val doc = PdfDocument()
        val w = 595; val h = 842; val margin = 24f
        uris.forEachIndexed { i, uri ->
            val bmp = decodeScaled(context, uri, 2000) ?: return@forEachIndexed
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            val box = RectF(margin, margin, w - margin, h - margin)
            val scale = minOf(box.width() / bmp.width, box.height() / bmp.height)
            val dw = bmp.width * scale; val dh = bmp.height * scale
            val m = Matrix().apply { postScale(scale, scale); postTranslate(box.left + (box.width() - dw) / 2, box.top + (box.height() - dh) / 2) }
            page.canvas.drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
            bmp.recycle()
        }
        val safe = name.replace(Regex("""[^\w\- ]"""), "").trim().ifBlank { "Pictures" }
        val out = File(File(context.cacheDir, "shared").apply { mkdirs() }, "$safe.pdf")
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
        return out
    }

    /** A picture no larger than [maxEdge] on its long side, upright (EXIF rotation applied). */
    private fun decodeScaled(context: Context, uri: Uri, maxEdge: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        upright(context, uri, bmp)
    }.getOrNull()

    /** [bmp] turned the way the camera meant it: the EXIF orientation applied. */
    fun upright(context: Context, uri: Uri, bmp: Bitmap): Bitmap {
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        return if (rotation == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
    }
}
