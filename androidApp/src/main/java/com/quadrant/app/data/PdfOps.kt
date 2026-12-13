package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.quadrant.app.R
import com.quadrant.core.data.NumberSpot
import com.quadrant.core.data.Squeeze
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/**
 * The PDF tools that change a document, all on the phone: arranging pages, compressing, page
 * numbers, watermarks, passwords, repair, cropping, pictures of pages, searchable text, typed
 * text and blacking out. [PdfEdit] keeps merge, split, sign and fill.
 *
 * Positions are given the way the page is seen on screen (fractions, top left origin) and
 * turned into the PDF's own coordinates by [Place], which accounts for a page that is stored
 * turned (its /Rotate), so a stamp lands where the person put it.
 */
object PdfOps {

    /** A PDF that needs a password before anything can be done with it. */
    class Locked : Exception("This PDF is locked with a password.")

    private fun ready(context: Context) = PDFBoxResourceLoader.init(context.applicationContext)

    fun out(context: Context, name: String, ext: String = "pdf"): File {
        val safe = name.replace(Regex("""[^\w\- ()]"""), "").trim().take(70).ifBlank { "Document" }
        return File(File(context.cacheDir, "shared").apply { mkdirs() }, "$safe.$ext")
    }

    fun load(context: Context, uri: Uri, password: String? = null): PDDocument {
        ready(context)
        return try {
            context.contentResolver.openInputStream(uri)!!.use {
                if (password == null) PDDocument.load(it, MemoryUsageSetting.setupTempFileOnly())
                else PDDocument.load(it, password, MemoryUsageSetting.setupTempFileOnly())
            }
        } catch (e: InvalidPasswordException) { throw Locked() }
    }

    /** True when the PDF can't be opened without a password. */
    fun needsPassword(context: Context, uri: Uri): Boolean =
        runCatching { load(context, uri).close(); false }.getOrElse { it is Locked }

    fun pageCount(context: Context, uri: Uri): Int = load(context, uri).use { it.numberOfPages }

    // ---- placing things on a page as it is seen ----

    /** The page as seen: its width and height after its /Rotate, and how to map onto it. */
    class Place(page: PDPage) {
        private val box: PDRectangle = page.cropBox
        val turn = ((page.rotation % 360) + 360) % 360
        /** Width and height as seen. */
        val w: Float = if (turn == 90 || turn == 270) box.height else box.width
        val h: Float = if (turn == 90 || turn == 270) box.width else box.height

        /** The PDF point under the seen fraction ([fx], [fy]), top left origin. */
        fun at(fx: Float, fy: Float): Pair<Float, Float> {
            val x0 = box.lowerLeftX; val y0 = box.lowerLeftY; val bw = box.width; val bh = box.height
            return when (turn) {
                90 -> (x0 + fy * bw) to (y0 + fx * bh)
                180 -> (x0 + (1 - fx) * bw) to (y0 + fy * bh)
                270 -> (x0 + (1 - fy) * bw) to (y0 + (1 - fx) * bh)
                else -> (x0 + fx * bw) to (y0 + (1 - fy) * bh)
            }
        }

        /** The angle, in radians, that makes "rightwards as seen" in PDF space. */
        val angle: Double get() = Math.toRadians(turn.toDouble())

        /** A matrix putting a w by h thing with its seen bottom left at ([fx], [fy]), turned [extra] radians as seen. */
        fun matrix(fx: Float, fy: Float, sx: Float, sy: Float, extra: Double = 0.0): Matrix {
            val (x, y) = at(fx, fy)
            val m = Matrix.getTranslateInstance(x, y)
            m.rotate(angle + extra)
            m.scale(sx, sy)
            return m
        }
    }

    private class Fonts(val doc: PDDocument, val context: Context) {
        private var font: PDFont? = null
        private val ok = HashMap<Char, Boolean>()
        fun get(): PDFont = font ?: (runCatching { context.resources.openRawResource(com.quadrant.ui.R.font.quadrant_regular).use { PDType0Font.load(doc, it) } }
            .getOrElse { PDType1Font.HELVETICA }).also { font = it }
        /** [text] with anything the font can't draw replaced by a space. */
        fun safe(text: String): String {
            val f = get()
            return text.map { c -> if (ok.getOrPut(c) { runCatching { f.getStringWidth(c.toString()); true }.getOrDefault(false) }) c else ' ' }.joinToString("")
        }
    }

    private fun write(doc: PDDocument, context: Context, name: String): File = out(context, name).also { doc.save(it) }

    // ---- organising ----

    /** One page of the result: which page of the original, turned by [turn] more degrees. */
    data class PageOut(val index: Int, val turn: Int = 0)

    /** A new PDF of [pages] in that order, each turned as asked. Covers reorder, remove, extract and rotate. */
    fun arrange(context: Context, uri: Uri, name: String, pages: List<PageOut>, password: String? = null): File =
        load(context, uri, password).use { doc ->
            val result = PDDocument()
            pages.forEach { p ->
                val imported = result.importPage(doc.getPage(p.index))
                imported.rotation = ((imported.rotation + p.turn) % 360 + 360) % 360
            }
            val f = out(context, name)
            result.use { it.save(f) }
            f
        }

    // ---- shrinking and fixing ----

    /**
     * The pictures inside re-encoded as JPEG at [level], and shrunk to its longest side. Text
     * and drawings are untouched; a picture is only replaced when the new one is smaller.
     */
    fun compress(context: Context, uri: Uri, name: String, level: Squeeze): File =
        load(context, uri).use { doc ->
            val seen = HashSet<Any>()
            doc.pages.forEach { page -> page.resources?.let { squeeze(doc, it, level, seen, 0) } }
            write(doc, context, "$name (compressed)")
        }

    private fun squeeze(doc: PDDocument, res: PDResources, level: Squeeze, seen: HashSet<Any>, depth: Int) {
        if (depth > 4) return
        for (key in res.xObjectNames.toList()) {
            val x = runCatching { res.getXObject(key) }.getOrNull() ?: continue
            if (!seen.add(x.cosObject)) continue
            when (x) {
                is PDFormXObject -> x.resources?.let { squeeze(doc, it, level, seen, depth + 1) }
                is PDImageXObject -> runCatching {
                    // Masks and stencils carry transparency that JPEG cannot: leave those alone.
                    if (x.isStencil || x.cosObject.containsKey(COSName.SMASK) || x.cosObject.containsKey(COSName.MASK)) return@runCatching
                    val before = x.cosObject.length
                    val bmp = x.image ?: return@runCatching
                    val scale = min(1f, level.maxEdge.toFloat() / max(bmp.width, bmp.height))
                    val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
                    val opaque = if (small.hasAlpha()) Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(small, 0f, 0f, null) } } else small
                    val jpeg = JPEGFactory.createFromImage(doc, opaque, level.quality)
                    if (jpeg.cosObject.length in 1 until before) res.put(key, jpeg)
                }
            }
        }
    }

    /**
     * A PDF that wouldn't open properly, saved again: the reader rebuilds a damaged index as it
     * loads. When even that fails, every page the phone can still draw is kept as a picture.
     */
    fun repair(context: Context, uri: Uri, name: String): Pair<File, Boolean> {
        val rebuilt = runCatching { load(context, uri).use { write(it, context, "$name (repaired)") } }
        rebuilt.getOrNull()?.let { return it to true }
        if (rebuilt.exceptionOrNull() is Locked) throw Locked()
        val renderer = PdfTools.open(context, uri)
        return renderer.use { r ->
            val doc = PDDocument()
            for (i in 0 until r.pageCount) runCatching { addPicturePage(doc, PdfTools.render(r, i, 1700), 0.8f) }
            if (doc.numberOfPages == 0) error("Nothing in that PDF could be read")
            write(doc, context, "$name (repaired)").also { doc.close() } to false
        }
    }

    /** Trims each page: by a fraction of each side, or (null) to the edges of what's printed. */
    fun crop(context: Context, uri: Uri, name: String, fraction: Float?): File {
        val bounds: List<RectF?>? = if (fraction == null) PdfTools.open(context, uri).use { r -> (0 until r.pageCount).map { inkBounds(r, it) } } else null
        return load(context, uri).use { doc ->
            doc.pages.forEachIndexed { i, page ->
                val place = Place(page)
                val seen = if (fraction != null) RectF(fraction, fraction, 1 - fraction, 1 - fraction)
                else bounds?.getOrNull(i)?.let { RectF((it.left - 0.03f).coerceAtLeast(0f), (it.top - 0.03f).coerceAtLeast(0f), (it.right + 0.03f).coerceAtMost(1f), (it.bottom + 0.03f).coerceAtMost(1f)) }
                    ?: return@forEachIndexed
                val (ax, ay) = place.at(seen.left, seen.top)
                val (bx, by) = place.at(seen.right, seen.bottom)
                val r = PDRectangle(min(ax, bx), min(ay, by), kotlin.math.abs(bx - ax), kotlin.math.abs(by - ay))
                if (r.width > 20 && r.height > 20) page.cropBox = r
            }
            write(doc, context, "$name (cropped)")
        }
    }

    /** Every page cut to the same frame, [seen] as fractions of the page as it shows. */
    fun cropTo(context: Context, uri: Uri, name: String, seen: RectF): File =
        load(context, uri).use { doc ->
            doc.pages.forEach { page ->
                val place = Place(page)
                val (ax, ay) = place.at(seen.left, seen.top)
                val (bx, by) = place.at(seen.right, seen.bottom)
                val r = PDRectangle(min(ax, bx), min(ay, by), kotlin.math.abs(bx - ax), kotlin.math.abs(by - ay))
                if (r.width > 20 && r.height > 20) page.cropBox = r
            }
            write(doc, context, "$name (cropped)")
        }

    /** Where the ink is on page [index], as seen, in fractions; null for a blank page. */
    fun inkOf(context: Context, uri: Uri, index: Int): RectF? = PdfTools.open(context, uri).use { r -> inkBounds(r, index.coerceIn(0, r.pageCount - 1)) }

    /** Where the ink is on a page, as seen, in fractions; null for a blank page. */
    private fun inkBounds(r: PdfRenderer, index: Int): RectF? {
        val bmp = PdfTools.render(r, index, 500)
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h); bmp.recycle()
        var l = w; var t = h; var rr = -1; var b = -1
        for (y in 0 until h) for (x in 0 until w) {
            val p = px[y * w + x]
            if (min(p shr 16 and 0xff, min(p shr 8 and 0xff, p and 0xff)) < 235) { if (x < l) l = x; if (x > rr) rr = x; if (y < t) t = y; if (y > b) b = y }
        }
        if (rr < 0) return null
        return RectF(l.toFloat() / w, t.toFloat() / h, (rr + 1f) / w, (b + 1f) / h)
    }

    // ---- converting ----

    /** Every page as a JPG at about [dpi]; files land in the cache for the caller to keep. */
    fun toPictures(context: Context, uri: Uri, name: String, dpi: Int = 150, onPage: (Int, Int) -> Unit = { _, _ -> }): List<File> =
        PdfTools.open(context, uri).use { r ->
            (0 until r.pageCount).map { i ->
                onPage(i + 1, r.pageCount)
                val widthPt = synchronized(r) { r.openPage(i).use { it.width } }
                val bmp = PdfTools.render(r, i, (widthPt * dpi / 72).coerceIn(400, 3000))
                val f = out(context, "$name page ${i + 1}", "jpg")
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bmp.recycle()
                f
            }
        }

    /**
     * Searchable: each page is read by the on-device text reader and the words are laid over
     * it invisibly, in the places they were read, so a viewer can find and copy them. Pages
     * that already carry text keep theirs and are read anyway; the hidden layer does no harm.
     */
    suspend fun makeSearchable(context: Context, uri: Uri, name: String, onPage: (Int, Int) -> Unit = { _, _ -> }): Pair<File, Int> {
        val renderer = PdfTools.open(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            return load(context, uri).use { doc ->
                val fonts = Fonts(doc, context)
                var words = 0
                for (i in 0 until min(doc.numberOfPages, renderer.pageCount)) {
                    onPage(i + 1, renderer.pageCount)
                    val bmp = PdfTools.render(renderer, i, 2000)
                    words += overlayText(doc, doc.getPage(i), bmp, recognizer, fonts)
                    bmp.recycle()
                }
                write(doc, context, "$name (searchable)") to words
            }
        } finally {
            recognizer.close(); renderer.close()
        }
    }

    /** Reads [bmp] (the page as seen) and writes its lines invisibly onto [page]. Returns how many words. */
    private suspend fun overlayText(doc: PDDocument, page: PDPage, bmp: Bitmap, recognizer: com.google.mlkit.vision.text.TextRecognizer, fonts: Fonts): Int {
        val text = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text?> { cont ->
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        } ?: return 0
        val place = Place(page)
        val font = fonts.get()
        var words = 0
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.beginText()
            cs.setRenderingMode(RenderingMode.NEITHER)
            for (block in text.textBlocks) for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val s = fonts.safe(line.text).trim()
                if (s.isEmpty()) continue
                val hPt = box.height().toFloat() / bmp.height * place.h
                val wPt = box.width().toFloat() / bmp.width * place.w
                val size = (hPt * 0.85f).coerceAtLeast(1f)
                val natural = font.getStringWidth(s) / 1000f * size
                if (natural <= 0f) continue
                cs.setFont(font, size)
                cs.setHorizontalScaling((wPt / natural * 100f).coerceIn(10f, 1000f))
                // Baseline a little above the bottom of the box, as seen.
                cs.setTextMatrix(place.matrix(box.left.toFloat() / bmp.width, (box.bottom.toFloat() - box.height() * 0.18f) / bmp.height, 1f, 1f))
                cs.showText(s)
                words += s.split(Regex("""\s+""")).count { it.isNotBlank() }
            }
            cs.endText()
        }
        return words
    }

    // ---- stamping ----

    /** Numbers every page from [startAt] at [spot]; [ofTotal] writes "3 of 12". */
    fun pageNumbers(context: Context, uri: Uri, name: String, spot: NumberSpot, startAt: Int, ofTotal: Boolean): File =
        load(context, uri).use { doc ->
            val fonts = Fonts(doc, context)
            val font = fonts.get()
            val total = doc.numberOfPages + startAt - 1
            doc.pages.forEachIndexed { i, page ->
                val place = Place(page)
                val label = if (ofTotal) "${startAt + i} of $total" else "${startAt + i}"
                val size = (min(place.w, place.h) / 55f).coerceIn(8f, 14f)
                val width = font.getStringWidth(label) / 1000f * size
                val fx = when {
                    spot.fx < 0.3f -> spot.fx
                    spot.fx > 0.7f -> spot.fx - width / place.w
                    else -> spot.fx - width / place.w / 2
                }
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(font, size)
                    cs.setNonStrokingColor(0.25f, 0.25f, 0.25f)
                    cs.setTextMatrix(place.matrix(fx, spot.fy, 1f, 1f))
                    cs.showText(label)
                    cs.endText()
                }
            }
            write(doc, context, "$name (numbered)")
        }

    /** [text] across the middle of every page, at [opacity], slanted when [slant]. */
    fun watermark(context: Context, uri: Uri, name: String, text: String, opacity: Float, slant: Boolean): File =
        watermark(context, uri, name, text, opacity, if (slant) 50f else 0f, if (slant) 0.95f else 0.8f, 0x8C1A1A)

    /**
     * [text] across the middle of every page: [angle] degrees as seen (rising to the right when
     * positive), its length [span] of the page's width, in [rgb] at [opacity].
     */
    fun watermark(context: Context, uri: Uri, name: String, text: String, opacity: Float, angle: Float, span: Float, rgb: Int): File =
        load(context, uri).use { doc ->
            val fonts = Fonts(doc, context)
            val font = fonts.get()
            val words = fonts.safe(text).trim().ifBlank { "Copy" }
            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = opacity }
            val turn = Math.toRadians(angle.toDouble())
            doc.pages.forEach { page ->
                val place = Place(page)
                val natural = font.getStringWidth(words) / 1000f
                val size = (place.w * span / natural).coerceIn(6f, 400f)
                val width = natural * size
                // Start so the line's middle sits on the page's middle, along the angle; the
                // baseline sits a third of a letter below the centre so the letters straddle it.
                val cx = 0.5f - (width / 2 * Math.cos(turn)).toFloat() / place.w + (size * 0.35f * Math.sin(turn)).toFloat() / place.w
                val cy = 0.5f + (width / 2 * Math.sin(turn)).toFloat() / place.h + (size * 0.35f * Math.cos(turn)).toFloat() / place.h
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setGraphicsStateParameters(gs)
                    cs.beginText()
                    cs.setFont(font, size)
                    cs.setNonStrokingColor((rgb shr 16 and 0xff) / 255f, (rgb shr 8 and 0xff) / 255f, (rgb and 0xff) / 255f)
                    cs.setTextMatrix(place.matrix(cx, cy, 1f, 1f, turn))
                    cs.showText(words)
                    cs.endText()
                }
            }
            write(doc, context, "$name (watermarked)")
        }

    /** Text typed onto a page: where its first line starts (seen fractions), size in points and colour. */
    data class Stamp(val page: Int, val fx: Float, val fy: Float, val text: String, val size: Float, val color: Int)

    fun addText(context: Context, uri: Uri, name: String, stamps: List<Stamp>): File =
        load(context, uri).use { doc ->
            val fonts = Fonts(doc, context)
            val font = fonts.get()
            stamps.groupBy { it.page }.forEach { (index, list) ->
                val page = doc.getPage(index.coerceIn(0, doc.numberOfPages - 1))
                val place = Place(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    list.forEach { s ->
                        cs.beginText()
                        cs.setFont(font, s.size)
                        cs.setNonStrokingColor(Color.red(s.color), Color.green(s.color), Color.blue(s.color))
                        s.text.lines().forEachIndexed { n, line ->
                            // fy is the top of the text as seen; each line's baseline sits one size lower.
                            val fy = s.fy + (s.size * (0.85f + n * 1.2f)) / place.h
                            cs.setTextMatrix(place.matrix(s.fx, fy, 1f, 1f))
                            cs.showText(fonts.safe(line))
                        }
                        cs.endText()
                    }
                }
            }
            write(doc, context, "$name (edited)")
        }

    /** A picture placed on page [page], centred at the seen ([cx], [cy]), [width] of the seen width. */
    fun placeImage(context: Context, uri: Uri, name: String, image: Bitmap, page: Int, cx: Float, cy: Float, width: Float): File =
        load(context, uri).use { doc ->
            val p = doc.getPage(page.coerceIn(0, doc.numberOfPages - 1))
            val place = Place(p)
            val w = place.w * width
            val h = w * image.height / image.width
            val img = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, image)
            PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(img, place.matrix(cx - width / 2, cy + h / place.h / 2, w, h))
            }
            write(doc, context, "$name (signed)")
        }

    // ---- security ----

    /** Locked with [password] (AES 256): it opens only with the password. */
    fun protect(context: Context, uri: Uri, name: String, password: String): File =
        load(context, uri).use { doc ->
            val policy = StandardProtectionPolicy(password, password, AccessPermission())
            policy.encryptionKeyLength = 256
            doc.protect(policy)
            write(doc, context, "$name (protected)")
        }

    /**
     * Whether [file] says it is encrypted: a quick look for /Encrypt at its start and end (where a
     * trailer or cross reference stream names it), for the lock on its card only. Opening still
     * decides for real.
     */
    fun looksLocked(file: File): Boolean = runCatching {
        java.io.RandomAccessFile(file, "r").use { raf ->
            fun has(from: Long, len: Int): Boolean {
                val n = len.coerceAtMost((raf.length() - from).coerceAtLeast(0).toInt())
                if (n <= 0) return false
                val buf = ByteArray(n); raf.seek(from); raf.readFully(buf)
                return String(buf, Charsets.ISO_8859_1).contains("/Encrypt")
            }
            has((raf.length() - 65536).coerceAtLeast(0), 65536) || has(0, 16384)
        }
    }.getOrDefault(false)

    /**
     * A reading copy of a locked PDF opened with [password] (7.6.7), in the app's private cache and
     * never shared from there; the viewer deletes it when it closes. Throws [Locked] when wrong.
     */
    fun openWithPassword(context: Context, uri: Uri, password: String): File {
        val made = unlock(context, uri, "reading", password)
        val dir = File(context.cacheDir, "pdf-open").apply { mkdirs() }
        val target = File(dir, java.util.UUID.randomUUID().toString() + ".pdf")
        if (!made.renameTo(target)) { made.copyTo(target, overwrite = true); made.delete() }
        return target
    }

    /** The same PDF without its password. Throws [Locked] when [password] is wrong. */
    fun unlock(context: Context, uri: Uri, name: String, password: String): File =
        load(context, uri, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            write(doc, context, "$name (unlocked)")
        }

    /**
     * Blacks out [boxes] (seen fractions, per page index). A page with boxes is replaced by a
     * picture of itself with the boxes painted in, so the words underneath are gone, not just
     * covered: a covered word can still be copied out from under a black rectangle.
     */
    fun redact(context: Context, uri: Uri, name: String, boxes: Map<Int, List<RectF>>): File {
        val pictures = PdfTools.open(context, uri).use { r ->
            boxes.filterValues { it.isNotEmpty() }.mapValues { (i, list) ->
                val bmp = PdfTools.render(r, i, 1700).copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(bmp)
                val paint = Paint().apply { color = Color.BLACK }
                list.forEach { b -> c.drawRect(b.left * bmp.width, b.top * bmp.height, b.right * bmp.width, b.bottom * bmp.height, paint) }
                bmp
            }
        }
        return load(context, uri).use { doc ->
            pictures.forEach { (i, bmp) ->
                val page = doc.getPage(i)
                val place = Place(page)
                val img = JPEGFactory.createFromImage(doc, bmp, 0.85f)
                page.resources = PDResources()
                page.annotations = emptyList()
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, true, true).use { cs ->
                    cs.drawImage(img, place.matrix(0f, 1f, place.w, place.h))
                }
                bmp.recycle()
            }
            write(doc, context, "$name (blacked out)")
        }
    }

    // ---- pictures to pages ----

    /** Adds [bmp] as a page of its own shape, about A4 wide, as a JPEG at [quality]. */
    fun addPicturePage(doc: PDDocument, bmp: Bitmap, quality: Float): PDPage {
        val w = 595f
        val h = w * bmp.height / bmp.width
        val page = PDPage(PDRectangle(w, h))
        doc.addPage(page)
        val img = JPEGFactory.createFromImage(doc, bmp, quality)
        PDPageContentStream(doc, page).use { it.drawImage(img, 0f, 0f, w, h) }
        return page
    }

    /**
     * Scanned pages as one PDF, page sized to each picture. With [searchable], each page's
     * words are read and laid over it invisibly, as [makeSearchable] does.
     */
    suspend fun scansToPdf(context: Context, pages: List<File>, name: String, searchable: Boolean): File {
        ready(context)
        val doc = PDDocument()
        val recognizer = if (searchable) TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null
        try {
            val fonts = Fonts(doc, context)
            pages.forEach { f ->
                val bmp = android.graphics.BitmapFactory.decodeFile(f.path) ?: return@forEach
                val page = addPicturePage(doc, bmp, 0.82f)
                if (recognizer != null) runCatching { overlayText(doc, page, bmp, recognizer, fonts) }
                bmp.recycle()
            }
            if (doc.numberOfPages == 0) error("No pages")
            return write(doc, context, name)
        } finally {
            recognizer?.close(); doc.close()
        }
    }
}
