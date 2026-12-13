package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import org.apache.pdfbox.Loader
import org.apache.pdfbox.printing.PDFPageable
import java.awt.print.PrinterJob
import java.io.File

/**
 * Printing on the desktop: everything becomes a PDF first (a note through [TextPdf], the task
 * list as a checklist), and the PDF goes to the system's print dialog — any printer, or the
 * system's own "print to PDF".
 */
object Printing {

    fun printPdf(state: AppState, file: File, jobName: String) {
        state.run {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    Loader.loadPDF(file).use { doc ->
                        val job = PrinterJob.getPrinterJob()
                        job.jobName = jobName
                        job.setPageable(PDFPageable(doc))
                        if (job.printDialog()) job.print()
                    }
                }.onFailure { state.say("Couldn't print: ${it.message ?: "no printer answered"}") }
            }
        }
    }

    fun printNote(state: AppState, note: Note) {
        val tmp = java.nio.file.Files.createTempFile("quado-note", ".pdf").toFile().apply { deleteOnExit() }
        runCatching { TextPdf.write(note.title.ifBlank { "Note" }, NoteOut.plain(note.copy(title = "")).lines(), tmp) }
            .onSuccess { printPdf(state, tmp, note.title.ifBlank { "Note" }) }
            .onFailure { state.say("That note couldn't be prepared for printing") }
    }
}
