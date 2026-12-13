package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.data.NumberSpot
import com.quadrant.core.data.ScanMath
import com.quadrant.core.data.Squeeze
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.util.Matrix
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min

/**
 * The phone's PDF tools on the desktop (Apache PDFBox): arranging pages, compressing, page
 * numbers, watermarks, passwords, repair, crop, pictures of pages, searchable text, typed text,
 * blacking out and scans. Positions are fractions of the page as seen, top left origin, as on
 * the phone; [Place] maps them through a page's /Rotate.
 */
object PdfOps {

    class Locked : Exception("This PDF is locked with a password.")

    fun load(file: File, password: String? = null): PDDocument = try {
        if (password == null) Loader.loadPDF(file) else Loader.loadPDF(file, password)
    } catch (e: InvalidPasswordException) { throw Locked() }

    /**
     * Whether [file] says it is encrypted: a quick look for /Encrypt at its start and end, for the
     * lock on its card only (7.6.7, as on the phone). Opening still decides for real.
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

    fun needsPassword(file: File): Boolean = runCatching { load(file).close(); false }.getOrElse { it is Locked }

    class Place(page: PDPage) {
        private val box: PDRectangle = page.cropBox
        val turn = ((page.rotation % 360) + 360) % 360
        val w: Float = if (turn == 90 || turn == 270) box.height else box.width
        val h: Float = if (turn == 90 || turn == 270) box.width else box.height
        fun at(fx: Float, fy: Float): Pair<Float, Float> {
            val x0 = box.lowerLeftX; val y0 = box.lowerLeftY; val bw = box.width; val bh = box.height
            return when (turn) {
                90 -> (x0 + fy * bw) to (y0 + fx * bh)
                180 -> (x0 + (1 - fx) * bw) to (y0 + fy * bh)
                270 -> (x0 + (1 - fy) * bw) to (y0 + (1 - fx) * bh)
                else -> (x0 + fx * bw) to (y0 + (1 - fy) * bh)
            }
        }
        fun matrix(fx: Float, fy: Float, sx: Float, sy: Float, extra: Double = 0.0): Matrix {
            val (x, y) = at(fx, fy)
            val m = Matrix.getTranslateInstance(x, y)
            m.rotate(Math.toRadians(turn.toDouble()) + extra)
            m.scale(sx, sy)
            return m
        }
    }

    private class Fonts(val doc: PDDocument) {
        private var font: PDFont? = null
        private val ok = HashMap<Char, Boolean>()
        fun get(): PDFont = font ?: (runCatching { PdfOps::class.java.getResourceAsStream("/fonts/quadrant-regular.ttf")!!.use { PDType0Font.load(doc, it) } }
            .getOrElse { PDType1Font(Standard14Fonts.FontName.HELVETICA) }).also { font = it }
        fun safe(text: String): String {
            val f = get()
            return text.map { c -> if (ok.getOrPut(c) { runCatching { f.getStringWidth(c.toString()); true }.getOrDefault(false) }) c else ' ' }.joinToString("")
        }
    }

    private fun out(dir: File, name: String, ext: String = "pdf"): File =
        File(dir, name.replace(Regex("""[^\w\- ()]"""), "").trim().take(70).ifBlank { "Document" } + ".$ext")

    data class PageOut(val index: Int, val turn: Int = 0)

    fun arrange(file: File, dir: File, name: String, pages: List<PageOut>): File = load(file).use { doc ->
        PDDocument().use { result ->
            pages.forEach { p ->
                val imported = result.importPage(doc.getPage(p.index))
                imported.rotation = ((imported.rotation + p.turn) % 360 + 360) % 360
            }
            out(dir, name).also { result.save(it) }
        }
    }

    fun compress(file: File, dir: File, level: Squeeze): File = load(file).use { doc ->
        val seen = HashSet<Any>()
        doc.pages.forEach { page -> page.resources?.let { squeeze(doc, it, level, seen, 0) } }
        out(dir, "${file.nameWithoutExtension} (compressed)").also { doc.save(it) }
    }

    private fun squeeze(doc: PDDocument, res: PDResources, level: Squeeze, seen: HashSet<Any>, depth: Int) {
        if (depth > 4) return
        for (key in res.xObjectNames.toList()) {
            val x = runCatching { res.getXObject(key) }.getOrNull() ?: continue
            if (!seen.add(x.cosObject)) continue
            when (x) {
                is PDFormXObject -> x.resources?.let { squeeze(doc, it, level, seen, depth + 1) }
                is PDImageXObject -> runCatching {
                    if (x.isStencil || x.cosObject.containsKey(COSName.SMASK) || x.cosObject.containsKey(COSName.MASK)) return@runCatching
                    val before = x.cosObject.length
                    val img = x.image ?: return@runCatching
                    val scale = min(1f, level.maxEdge.toFloat() / max(img.width, img.height))
                    val w = (img.width * scale).toInt().coerceAtLeast(1); val h = (img.height * scale).toInt().coerceAtLeast(1)
                    val rgb = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
                    rgb.createGraphics().apply {
                        setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                        color = java.awt.Color.WHITE; fillRect(0, 0, w, h); drawImage(img, 0, 0, w, h, null); dispose()
                    }
                    val jpeg = JPEGFactory.createFromImage(doc, rgb, level.quality)
                    if (jpeg.cosObject.length in 1 until before) res.put(key, jpeg)
                }
            }
        }
    }

    /** Saved again (the reader rebuilds a damaged index), or failing that, every page drawn as a picture. */
    fun repair(file: File, dir: File): Pair<File, Boolean> {
        val name = "${file.nameWithoutExtension} (repaired)"
        runCatching { load(file).use { d -> return out(dir, name).also { d.save(it) } to true } }.onFailure { if (it is Locked) throw it }
        error("Nothing in that PDF could be read")
    }

    fun crop(file: File, dir: File, fraction: Float?): File = load(file).use { doc ->
        val renderer = PDFRenderer(doc)
        doc.pages.forEachIndexed { i, page ->
            val place = Place(page)
            val seen = if (fraction != null) floatArrayOf(fraction, fraction, 1 - fraction, 1 - fraction)
            else inkBounds(renderer.renderImage(i, 500f / max(place.w, 1f), ImageType.RGB))?.let {
                floatArrayOf((it[0] - 0.03f).coerceAtLeast(0f), (it[1] - 0.03f).coerceAtLeast(0f), (it[2] + 0.03f).coerceAtMost(1f), (it[3] + 0.03f).coerceAtMost(1f))
            } ?: return@forEachIndexed
            val (ax, ay) = place.at(seen[0], seen[1]); val (bx, by) = place.at(seen[2], seen[3])
            val r = PDRectangle(min(ax, bx), min(ay, by), kotlin.math.abs(bx - ax), kotlin.math.abs(by - ay))
            if (r.width > 20 && r.height > 20) page.cropBox = r
        }
        out(dir, "${file.nameWithoutExtension} (cropped)").also { doc.save(it) }
    }

    /** Every page cut to one frame: left, top, right, bottom as fractions of the page as seen. */
    fun cropTo(file: File, dir: File, seen: FloatArray): File = load(file).use { doc ->
        doc.pages.forEach { page ->
            val place = Place(page)
            val (ax, ay) = place.at(seen[0], seen[1]); val (bx, by) = place.at(seen[2], seen[3])
            val r = PDRectangle(min(ax, bx), min(ay, by), kotlin.math.abs(bx - ax), kotlin.math.abs(by - ay))
            if (r.width > 20 && r.height > 20) page.cropBox = r
        }
        out(dir, "${file.nameWithoutExtension} (cropped)").also { doc.save(it) }
    }

    private fun inkBounds(img: BufferedImage): FloatArray? {
        var l = img.width; var t = img.height; var r = -1; var b = -1
        for (y in 0 until img.height) for (x in 0 until img.width) {
            val p = img.getRGB(x, y)
            if (min(p shr 16 and 0xff, min(p shr 8 and 0xff, p and 0xff)) < 235) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        }
        if (r < 0) return null
        return floatArrayOf(l.toFloat() / img.width, t.toFloat() / img.height, (r + 1f) / img.width, (b + 1f) / img.height)
    }

    fun toPictures(file: File, dir: File, dpi: Float = 150f): List<File> = load(file).use { doc ->
        val renderer = PDFRenderer(doc)
        (0 until doc.numberOfPages).map { i ->
            out(dir, "${file.nameWithoutExtension} page ${i + 1}", "jpg").also { ImageIO.write(renderer.renderImageWithDPI(i, dpi, ImageType.RGB), "jpg", it) }
        }
    }

    /**
     * Searchable: each page is drawn and read by the computer's own text reader, and the lines
     * are laid over the page invisibly so they can be found and copied. Tesseract (Linux) says
     * where each line is; the Windows and macOS readers only give the lines, which are then
     * spread down the page in order.
     */
    fun makeSearchable(file: File, dir: File, onPage: (Int, Int) -> Unit = { _, _ -> }): Pair<File, Int> = load(file).use { doc ->
        val renderer = PDFRenderer(doc)
        val fonts = Fonts(doc)
        var words = 0
        for (i in 0 until doc.numberOfPages) {
            onPage(i + 1, doc.numberOfPages)
            val img = renderer.renderImageWithDPI(i, 200f, ImageType.RGB)
            words += overlay(doc, doc.getPage(i), img, fonts)
        }
        out(dir, "${file.nameWithoutExtension} (searchable)").also { doc.save(it) } to words
    }

    private fun overlay(doc: PDDocument, page: PDPage, img: BufferedImage, fonts: Fonts): Int {
        val tmp = java.nio.file.Files.createTempFile("quado-ocr", ".png").toFile().apply { deleteOnExit() }
        ImageIO.write(img, "png", tmp)
        val lines: List<Pair<String, FloatArray?>> = TextReader.readBoxes(tmp).getOrNull()
            ?: TextReader.read(tmp).getOrNull()?.map { it to null } ?: emptyList()
        tmp.delete()
        if (lines.isEmpty()) return 0
        val place = Place(page)
        val font = fonts.get()
        var words = 0
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.beginText()
            cs.setRenderingMode(RenderingMode.NEITHER)
            lines.forEachIndexed { n, (text, box) ->
                val s = fonts.safe(text).trim()
                if (s.isEmpty()) return@forEachIndexed
                val b = box ?: floatArrayOf(0.08f, 0.06f + n * 0.88f / lines.size, 0.92f, 0.06f + (n + 0.8f) * 0.88f / lines.size)
                val hPt = (b[3] - b[1]) * place.h; val wPt = (b[2] - b[0]) * place.w
                val size = (hPt * 0.85f).coerceAtLeast(1f)
                val natural = font.getStringWidth(s) / 1000f * size
                if (natural <= 0f) return@forEachIndexed
                cs.setFont(font, size)
                cs.setHorizontalScaling((wPt / natural * 100f).coerceIn(10f, 1000f))
                cs.setTextMatrix(place.matrix(b[0], b[3] - (b[3] - b[1]) * 0.18f, 1f, 1f))
                cs.showText(s)
                words += s.split(Regex("""\s+""")).count { it.isNotBlank() }
            }
            cs.endText()
        }
        return words
    }

    fun pageNumbers(file: File, dir: File, spot: NumberSpot, startAt: Int, ofTotal: Boolean): File = load(file).use { doc ->
        val font = Fonts(doc).get()
        val total = doc.numberOfPages + startAt - 1
        doc.pages.forEachIndexed { i, page ->
            val place = Place(page)
            val label = if (ofTotal) "${startAt + i} of $total" else "${startAt + i}"
            val size = (min(place.w, place.h) / 55f).coerceIn(8f, 14f)
            val width = font.getStringWidth(label) / 1000f * size
            val fx = when { spot.fx < 0.3f -> spot.fx; spot.fx > 0.7f -> spot.fx - width / place.w; else -> spot.fx - width / place.w / 2 }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.beginText(); cs.setFont(font, size); cs.setNonStrokingColor(0.25f, 0.25f, 0.25f)
                cs.setTextMatrix(place.matrix(fx, spot.fy, 1f, 1f)); cs.showText(label); cs.endText()
            }
        }
        out(dir, "${file.nameWithoutExtension} (numbered)").also { doc.save(it) }
    }

    /** [text] across the middle of every page, at [opacity], slanted when [slant]. */
    fun watermark(file: File, dir: File, text: String, opacity: Float, slant: Boolean): File =
        watermark(file, dir, text, opacity, if (slant) 50f else 0f, if (slant) 0.95f else 0.8f, 0x8C1A1A)

    /**
     * [text] across the middle of every page: [angle] degrees as seen (rising to the right when
     * positive), its length [span] of the page's width, in [rgb] at [opacity].
     */
    fun watermark(file: File, dir: File, text: String, opacity: Float, angle: Float, span: Float, rgb: Int): File = load(file).use { doc ->
            val fonts = Fonts(doc)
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
            out(dir, "${file.nameWithoutExtension} (watermarked)").also { doc.save(it) }
        }

    data class Stamp(val page: Int, val fx: Float, val fy: Float, val text: String, val size: Float, val rgb: Int)

    fun addText(file: File, dir: File, stamps: List<Stamp>): File = load(file).use { doc ->
        val fonts = Fonts(doc)
        val font = fonts.get()
        stamps.groupBy { it.page }.forEach { (index, list) ->
            val page = doc.getPage(index.coerceIn(0, doc.numberOfPages - 1))
            val place = Place(page)
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                list.forEach { s ->
                    cs.beginText(); cs.setFont(font, s.size)
                    cs.setNonStrokingColor((s.rgb shr 16 and 0xff) / 255f, (s.rgb shr 8 and 0xff) / 255f, (s.rgb and 0xff) / 255f)
                    s.text.lines().forEachIndexed { n, line ->
                        cs.setTextMatrix(place.matrix(s.fx, s.fy + (s.size * (0.85f + n * 1.2f)) / place.h, 1f, 1f))
                        cs.showText(fonts.safe(line))
                    }
                    cs.endText()
                }
            }
        }
        out(dir, "${file.nameWithoutExtension} (edited)").also { doc.save(it) }
    }

    fun protect(file: File, dir: File, password: String): File = load(file).use { doc ->
        doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256 })
        out(dir, "${file.nameWithoutExtension} (protected)").also { doc.save(it) }
    }

    fun unlock(file: File, dir: File, password: String): File = load(file, password).use { doc ->
        doc.isAllSecurityToBeRemoved = true
        out(dir, "${file.nameWithoutExtension} (unlocked)").also { doc.save(it) }
    }

    /** [boxes] (seen fractions: left, top, right, bottom) painted onto pictures of their pages, which replace the pages. */
    fun redact(file: File, dir: File, boxes: Map<Int, List<FloatArray>>): File = load(file).use { doc ->
        val renderer = PDFRenderer(doc)
        val pictures = boxes.filterValues { it.isNotEmpty() }.mapValues { (i, list) ->
            val img = renderer.renderImageWithDPI(i, 170f, ImageType.RGB)
            val g = img.createGraphics(); g.color = java.awt.Color.BLACK
            list.forEach { b -> g.fillRect((b[0] * img.width).toInt(), (b[1] * img.height).toInt(), ((b[2] - b[0]) * img.width).toInt() + 1, ((b[3] - b[1]) * img.height).toInt() + 1) }
            g.dispose(); img
        }
        pictures.forEach { (i, img) ->
            val page = doc.getPage(i)
            val place = Place(page)
            val pic = JPEGFactory.createFromImage(doc, img, 0.85f)
            page.resources = PDResources()
            page.annotations = emptyList()
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, true, true).use { it.drawImage(pic, place.matrix(0f, 1f, place.w, place.h)) }
        }
        out(dir, "${file.nameWithoutExtension} (blacked out)").also { doc.save(it) }
    }

    /** Scanned pages (already straightened) as one PDF, each page shaped like its picture. */
    fun scansToPdf(pages: List<BufferedImage>, dir: File, name: String, searchable: Boolean): File = PDDocument().use { doc ->
        val fonts = Fonts(doc)
        pages.forEach { img ->
            val w = 595f; val h = w * img.height / img.width
            val page = PDPage(PDRectangle(w, h))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { it.drawImage(JPEGFactory.createFromImage(doc, img, 0.82f), 0f, 0f, w, h) }
            if (searchable) runCatching { overlay(doc, page, img, fonts) }
        }
        out(dir, name).also { doc.save(it) }
    }

    /** A photo straightened and cleaned with the shared scanner arithmetic. */
    fun straighten(photo: BufferedImage, corners: FloatArray, look: ScanMath.Look, turns: Int, tilt: Float = 0f): BufferedImage {
        val w = photo.width; val h = photo.height
        val (ow, oh) = ScanMath.outputSize(corners, w, h)
        var px = ScanMath.warp(photo.getRGB(0, 0, w, h, null, 0, w), w, h, corners, ow, oh)
        px = ScanMath.enhance(px, ow, oh, look)
        var cw = ow; var ch = oh
        repeat(((turns % 4) + 4) % 4) { px = ScanMath.rotate(px, cw, ch); val t = cw; cw = ch; ch = t }
        px = ScanMath.rotateBy(px, cw, ch, tilt)
        return BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, cw, ch, px, 0, cw) }
    }

    /** A photo read upright-ish (as stored) and no longer than [maxEdge]. */
    fun readPhoto(file: File, maxEdge: Int = 2400): BufferedImage? = runCatching {
        val raw = ImageIO.read(file) ?: return null
        val scale = min(1f, maxEdge.toFloat() / max(raw.width, raw.height))
        val w = (raw.width * scale).toInt(); val h = (raw.height * scale).toInt()
        BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(raw, 0, 0, w, h, null); dispose() } }
    }.getOrNull()

    fun corners(photo: BufferedImage): FloatArray {
        val scale = 360f / max(photo.width, photo.height)
        val w = max(8, (photo.width * scale).toInt()); val h = max(8, (photo.height * scale).toInt())
        val small = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { drawImage(photo, 0, 0, w, h, null); dispose() } }
        return ScanMath.findCorners(small.getRGB(0, 0, w, h, null, 0, w), w, h)
    }

    fun placeImage(file: File, dir: File, image: BufferedImage, page: Int, cx: Float, cy: Float, width: Float): File = load(file).use { doc ->
        val p = doc.getPage(page.coerceIn(0, doc.numberOfPages - 1))
        val place = Place(p)
        val w = place.w * width; val h = w * image.height / image.width
        val img = LosslessFactory.createFromImage(doc, image)
        PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { it.drawImage(img, place.matrix(cx - width / 2, cy + h / place.h / 2, w, h)) }
        out(dir, "${file.nameWithoutExtension} (signed)").also { doc.save(it) }
    }
}
