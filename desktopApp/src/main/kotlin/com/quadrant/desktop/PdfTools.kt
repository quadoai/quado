package com.quadrant.desktop

import com.quadrant.ui.*

import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * PDFs on the desktop, the phone's PDF tools in desktop clothes: pages rendered for the viewer,
 * the words read out (typed text directly; scanned pages through the system's text reader),
 * and a PDF made from pictures. All on this computer.
 */
object PdfTools {

    fun pageCount(file: File): Int = runCatching { Loader.loadPDF(file).use { it.numberOfPages } }.getOrDefault(0)

    /** Every page as a picture [width] pixels wide. */
    fun renderAll(file: File, width: Int, maxPages: Int = 200): List<BufferedImage> = Loader.loadPDF(file).use { doc ->
        val renderer = PDFRenderer(doc)
        (0 until minOf(doc.numberOfPages, maxPages)).map { i ->
            val box = doc.getPage(i).mediaBox
            renderer.renderImage(i, width / box.width)
        }
    }

    /** The words: the PDF's own text where it has some, otherwise its pages read like photos. */
    fun readText(file: File, onPage: (Int, Int) -> Unit = { _, _ -> }): String = Loader.loadPDF(file).use { doc ->
        val typed = PDFTextStripper().getText(doc).trim()
        if (typed.count { it.isLetter() } > 20) return typed
        val renderer = PDFRenderer(doc)
        val count = minOf(doc.numberOfPages, 60)
        (0 until count).mapNotNull { i ->
            onPage(i + 1, count)
            val img = renderer.renderImageWithDPI(i, 200f)
            val tmp = java.nio.file.Files.createTempFile("quado-page", ".png").toFile().apply { deleteOnExit() }
            ImageIO.write(img, "png", tmp)
            TextReader.read(tmp).getOrNull()?.joinToString("\n").also { tmp.delete() }
        }.filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** Pictures as a PDF, one per A4 page, each fitted inside the margins. */
    fun fromImages(images: List<File>, out: File) {
        PDDocument().use { doc ->
            images.forEach { f ->
                val img = runCatching { ImageIO.read(f) }.getOrNull() ?: return@forEach
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val pdImage = LosslessFactory.createFromImage(doc, img)
                val margin = 24f
                val bw = PDRectangle.A4.width - margin * 2
                val bh = PDRectangle.A4.height - margin * 2
                val scale = minOf(bw / img.width, bh / img.height)
                val w = img.width * scale; val h = img.height * scale
                PDPageContentStream(doc, page).use { it.drawImage(pdImage, margin + (bw - w) / 2, margin + (bh - h) / 2, w, h) }
            }
            doc.save(out)
        }
    }
}

/** Merge, split, sign and fill — the phone's PDF editing, with PDFBox on this computer. */
object PdfEdit {
    fun merge(files: List<File>, out: File): File {
        val m = org.apache.pdfbox.multipdf.PDFMergerUtility()
        m.destinationFileName = out.path
        files.forEach { m.addSource(it) }
        m.mergeDocuments(org.apache.pdfbox.io.IOUtils.createMemoryOnlyStreamCache())
        return out
    }

    fun split(file: File, outDir: File, each: Boolean, from: Int, to: Int): List<File> = Loader.loadPDF(file).use { doc ->
        val base = file.nameWithoutExtension
        if (each) org.apache.pdfbox.multipdf.Splitter().split(doc).mapIndexed { i, part -> part.use { p -> File(outDir, "$base (page ${i + 1}).pdf").also { p.save(it) } } }
        else {
            val a = from.coerceIn(1, doc.numberOfPages); val b = to.coerceIn(a, doc.numberOfPages)
            PDDocument().use { part ->
                (a..b).forEach { part.importPage(doc.getPage(it - 1)) }
                listOf(File(outDir, if (a == b) "$base (page $a).pdf" else "$base (pages $a to $b).pdf").also { part.save(it) })
            }
        }
    }

    /** [signature] on page [page], centred at ([cx], [cy]) as fractions from the top left, [width] of the page wide. */
    fun sign(file: File, out: File, signature: BufferedImage, page: Int, cx: Float, cy: Float, width: Float): File = Loader.loadPDF(file).use { doc ->
        val p = doc.getPage(page.coerceIn(0, doc.numberOfPages - 1))
        val box = p.cropBox
        val w = box.width * width
        val h = w * signature.height / signature.width
        val image = LosslessFactory.createFromImage(doc, signature)
        PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use {
            it.drawImage(image, box.lowerLeftX + box.width * cx - w / 2, box.lowerLeftY + box.height * (1 - cy) - h / 2, w, h)
        }
        doc.save(out); out
    }

    data class Field(val name: String, val label: String, val kind: String, val value: String, val options: List<String> = emptyList())

    fun fields(file: File): List<Field> = Loader.loadPDF(file).use { doc ->
        val form = doc.documentCatalog.acroForm ?: return@use emptyList()
        form.fieldTree.mapNotNull { f ->
            val label = (f.alternateFieldName ?: f.partialName ?: f.fullyQualifiedName).orEmpty()
            when (f) {
                is org.apache.pdfbox.pdmodel.interactive.form.PDTextField -> Field(f.fullyQualifiedName, label, "text", f.value.orEmpty())
                is org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox -> Field(f.fullyQualifiedName, label, "check", f.isChecked.toString())
                is org.apache.pdfbox.pdmodel.interactive.form.PDRadioButton -> Field(f.fullyQualifiedName, label, "choice", f.value.orEmpty(), f.exportValues.orEmpty())
                is org.apache.pdfbox.pdmodel.interactive.form.PDChoice -> Field(f.fullyQualifiedName, label, "choice", f.value.firstOrNull().orEmpty(), f.options.orEmpty())
                else -> null
            }
        }
    }

    fun fill(file: File, out: File, values: Map<String, String>, flatten: Boolean = true): File = Loader.loadPDF(file).use { doc ->
        doc.documentCatalog.acroForm?.let { form ->
            form.needAppearances = false
            values.forEach { (k, v) ->
                when (val f = form.getField(k)) {
                    is org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox -> if (v == "true") f.check() else f.unCheck()
                    is org.apache.pdfbox.pdmodel.interactive.form.PDTextField -> f.setValue(v)
                    is org.apache.pdfbox.pdmodel.interactive.form.PDRadioButton -> if (v.isNotBlank()) runCatching { f.setValue(v) }
                    is org.apache.pdfbox.pdmodel.interactive.form.PDChoice -> if (v.isNotBlank()) runCatching { f.setValue(v) }
                    else -> {}
                }
            }
            runCatching { form.refreshAppearances() }
            if (flatten) runCatching { form.flatten() }
        }
        doc.save(out); out
    }
}
