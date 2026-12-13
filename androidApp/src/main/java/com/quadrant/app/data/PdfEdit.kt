package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File

/**
 * Changing PDFs on the phone: putting several together, taking one apart, signing one with a
 * signature drawn by hand, and filling in a PDF form. The text in a PDF stays text — nothing
 * is flattened into pictures — and nothing leaves the phone.
 */
object PdfEdit {

    private fun ready(context: Context) = PDFBoxResourceLoader.init(context.applicationContext)

    private fun out(context: Context, name: String): File {
        val safe = name.replace(Regex("""[^\w\- ()]"""), "").trim().take(60).ifBlank { "Document" }
        return File(File(context.cacheDir, "shared").apply { mkdirs() }, "$safe.pdf")
    }

    private fun load(context: Context, uri: Uri): PDDocument =
        context.contentResolver.openInputStream(uri)!!.use { PDDocument.load(it, MemoryUsageSetting.setupTempFileOnly()) }

    /** The PDFs at [uris], one after another, as one PDF. */
    fun merge(context: Context, uris: List<Uri>, name: String): File {
        ready(context)
        val target = out(context, name)
        val merger = PDFMergerUtility()
        merger.destinationFileName = target.path
        uris.forEach { u -> merger.addSource(context.contentResolver.openInputStream(u)!!) }
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        return target
    }

    fun pageCount(context: Context, uri: Uri): Int { ready(context); return load(context, uri).use { it.numberOfPages } }

    /**
     * Pages [from]..[to] (1-based, inclusive) as their own PDF, or every page on its own when
     * [each] is true. Returns the files made.
     */
    fun split(context: Context, uri: Uri, name: String, each: Boolean, from: Int = 1, to: Int = Int.MAX_VALUE): List<File> {
        ready(context)
        return load(context, uri).use { doc ->
            if (each) {
                Splitter().split(doc).mapIndexed { i, part -> part.use { p -> out(context, "$name (page ${i + 1})").also { p.save(it) } } }
            } else {
                val a = from.coerceIn(1, doc.numberOfPages); val b = to.coerceIn(a, doc.numberOfPages)
                val part = PDDocument()
                (a..b).forEach { part.importPage(doc.getPage(it - 1)) }
                val f = out(context, if (a == b) "$name (page $a)" else "$name (pages $a to $b)")
                part.use { it.save(f) }
                listOf(f)
            }
        }
    }

    /**
     * Puts [signature] on page [page] (0-based), its centre at ([cx], [cy]) and [width] wide —
     * all as fractions of the page, top-left origin, the way the screen shows it.
     */
    fun sign(context: Context, uri: Uri, name: String, signature: Bitmap, page: Int, cx: Float, cy: Float, width: Float): File {
        ready(context)
        return load(context, uri).use { doc ->
            val p = doc.getPage(page.coerceIn(0, doc.numberOfPages - 1))
            val box = p.cropBox
            val w = box.width * width
            val h = w * signature.height / signature.width
            val x = box.lowerLeftX + box.width * cx - w / 2
            val y = box.lowerLeftY + box.height * (1f - cy) - h / 2
            val image = LosslessFactory.createFromImage(doc, signature)
            PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { cs -> cs.drawImage(image, x, y, w, h) }
            val f = out(context, "$name (signed)")
            doc.save(f)
            f
        }
    }

    /** One fillable field: its name as the form calls it, what kind it is, and what's in it now. */
    data class Field(val name: String, val label: String, val kind: String, val value: String, val options: List<String> = emptyList())

    fun fields(context: Context, uri: Uri): List<Field> {
        ready(context)
        return load(context, uri).use { doc ->
            val form = doc.documentCatalog.acroForm ?: return@use emptyList()
            form.fieldTree.mapNotNull { f ->
                val label = (f.alternateFieldName ?: f.partialName ?: f.fullyQualifiedName).orEmpty()
                when (f) {
                    is PDTextField -> Field(f.fullyQualifiedName, label, "text", f.value.orEmpty())
                    is PDCheckBox -> Field(f.fullyQualifiedName, label, "check", if (f.isChecked) "true" else "false")
                    is PDRadioButton -> Field(f.fullyQualifiedName, label, "choice", f.value.orEmpty(), f.exportValues.orEmpty())
                    is PDChoice -> Field(f.fullyQualifiedName, label, "choice", f.value.firstOrNull().orEmpty(), f.options.orEmpty())
                    else -> null
                }
            }
        }
    }

    /** The form with [values] filled in, by field name. */
    fun fill(context: Context, uri: Uri, name: String, values: Map<String, String>, flatten: Boolean = true): File {
        ready(context)
        return load(context, uri).use { doc ->
            val form = doc.documentCatalog.acroForm
            if (form != null) {
                // Values first, with NeedAppearances off, so each field draws its own appearance;
                // otherwise viewers that don't redraw forms (this one included) show it blank.
                form.needAppearances = false
                values.forEach { (k, v) ->
                    when (val f = form.getField(k)) {
                        is PDCheckBox -> if (v == "true") f.check() else f.unCheck()
                        is PDTextField -> runCatching { f.setValue(v) }
                        is PDRadioButton -> if (v.isNotBlank()) runCatching { f.setValue(v) }
                        is PDChoice -> if (v.isNotBlank()) runCatching { f.setValue(v) }
                        else -> {}
                    }
                }
                runCatching { form.refreshAppearances() }
                // Locked in, the answers become part of the page: every viewer shows them, the
                // phone's own included (it doesn't draw form fields at all).
                if (flatten) runCatching { form.flatten() }
            }
            val f = out(context, "$name (filled)")
            doc.save(f)
            f
        }
    }
}
