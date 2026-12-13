package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * What a note can do beyond being edited — the phone's ⋮ menu, on the desktop: copy it, save it
 * as text or as a PDF, put it on the calendar, turn it into a checklist and back.
 */
object NoteOut {
    /** The note handed to Quado, which asks what to do with it. */
    fun sendToQuado(state: AppState, note: com.quadrant.core.data.Note) {
        if (note.title.isBlank() && note.body.isBlank()) { state.say("That note is empty"); return }
        state.editingNote = null
        state.quadoPending = com.quadrant.core.assist.NoteHandoff.token(note)
        state.pane = Pane.QUADO
    }


    /** The note's words as a person would paste them: checklist marks as · and ✓. */
    fun plain(note: Note): String = buildString {
        if (note.title.isNotBlank()) append(note.title).append("\n\n")
        append(note.body.lines().joinToString("\n") { l ->
            when {
                l.startsWith("# ") -> l.drop(2).uppercase()
                l.startsWith("## ") -> "\n" + l.drop(3).uppercase()
                l.startsWith("### ") -> l.drop(4)
                l.startsWith("> ") -> "    " + l.drop(2)
                l.startsWith("- ") -> "• " + l.drop(2)
                else -> l
            }
        }.replace("[ ] ", "· ").replace("[x] ", "✓ ").replace("[X] ", "✓ "))
    }

    fun copy(state: AppState, note: Note) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(plain(note)), null)
        state.say("Copied")
    }

    fun saveText(state: AppState, note: Note) {
        val target = Attachments.chooseSave("Save the note as text", "${safe(note)}.txt") ?: return
        runCatching { target.writeText(plain(note)) }
            .onSuccess { state.say("Saved as ${target.name}") }.onFailure { state.say("That file couldn't be written") }
    }

    fun savePdf(state: AppState, note: Note) {
        val target = Attachments.chooseSave("Save the note as a PDF", "${safe(note)}.pdf") ?: return
        runCatching { TextPdf.write(note.title.ifBlank { "Note" }, plain(note).lines().let { if (note.title.isNotBlank()) it.drop(2) else it }, target) }
            .onSuccess { state.say("Saved as ${target.name}") }.onFailure { state.say("That PDF couldn't be written") }
    }

    /** "[ ] " on every line, or off again if it already is a checklist. */
    fun toggleChecklist(body: String): String {
        val lines = body.lines()
        val isChecklist = lines.filter { it.isNotBlank() }.let { ls -> ls.isNotEmpty() && ls.all { Note.CHECK_LINE.containsMatchIn(it) } }
        return if (isChecklist) lines.joinToString("\n") { it.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ") }
        else lines.joinToString("\n") { line ->
            val t = line.trimStart().removePrefix("- ").removePrefix("* ").removePrefix("• ")
            if (t.isBlank() || Note.CHECK_LINE.containsMatchIn(t)) t else "[ ] $t"
        }
    }

    /** An event made from the note: its title, its words, and any day or time it mentions. */
    fun addToCalendar(state: AppState, note: Note) {
        val words = listOf(note.title, note.body.lineSequence().firstOrNull().orEmpty()).joinToString(". ")
        val read = (Quado.quick(words, LocalDate.now(), "event")?.suggestion as? Suggestion.NewEvent)?.event
        val event = Event(
            title = note.title.ifBlank { note.body.lineSequence().firstOrNull().orEmpty().take(60) }.ifBlank { "From a note" },
            date = read?.date ?: LocalDate.now().toString(),
            time = read?.time ?: "09:00",
            durationMin = read?.durationMin ?: 60,
            allDay = read?.allDay ?: false,
            notes = plain(note.copy(title = "")),
        )
        state.editingNote = null
        state.edit(EventEdit(event, isNew = true))
    }

    private fun safe(note: Note) = note.title.ifBlank { "Note" }.replace(Regex("""[^\w\- ]"""), "").trim().take(60).ifBlank { "Note" }
}

/**
 * A plain-text PDF, written by hand: A4 pages, Helvetica, the title in bold, lines wrapped to
 * the page. Letters outside Latin-1 come out as "?" — the standard PDF fonts carry no more.
 */
object TextPdf {
    private const val W = 595
    private const val H = 842
    private const val MARGIN = 54
    private const val SIZE = 11f
    private const val LEAD = 15f

    fun write(title: String, lines: List<String>, file: File) {
        val wrapped = lines.flatMap { wrap(it, 88) }
        val perPage = ((H - MARGIN * 2 - 40) / LEAD).toInt()
        val pages = wrapped.chunked(perPage).ifEmpty { listOf(emptyList()) }
        val objects = mutableListOf<String>()
        // 1 catalog, 2 pages, 3 font, 4 bold font, then per page: page + content.
        val kids = pages.indices.map { 5 + it * 2 }
        objects += "<< /Type /Catalog /Pages 2 0 R >>"
        objects += "<< /Type /Pages /Kids [${kids.joinToString(" ") { "$it 0 R" }}] /Count ${pages.size} >>"
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"
        pages.forEachIndexed { i, page ->
            val content = buildString {
                append("BT\n")
                var y = H - MARGIN
                if (i == 0) { append("/F2 18 Tf 1 0 0 1 $MARGIN $y Tm (${esc(title)}) Tj\n"); y -= 34 }
                append("/F1 $SIZE Tf\n")
                page.forEach { line -> append("1 0 0 1 $MARGIN $y Tm (${esc(line)}) Tj\n"); y -= LEAD.toInt() }
                append("ET\n")
            }
            val bytes = content.toByteArray(Charsets.ISO_8859_1)
            objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $W $H] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${6 + i * 2} 0 R >>"
            objects += "<< /Length ${bytes.size} >>\nstream\n$content\nendstream"
        }
        val out = java.io.ByteArrayOutputStream()
        fun put(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        put("%PDF-1.4\n")
        val offsets = objects.mapIndexed { i, body -> val at = out.size(); put("${i + 1} 0 obj\n$body\nendobj\n"); at }
        val xref = out.size()
        put("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { put("%010d 00000 n \n".format(it)) }
        put("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        file.writeBytes(out.toByteArray())
    }

    private fun wrap(line: String, width: Int): List<String> {
        if (line.length <= width) return listOf(line)
        val out = mutableListOf<String>()
        var rest = line
        while (rest.length > width) {
            val cut = rest.lastIndexOf(' ', width).takeIf { it > width / 3 } ?: width
            out += rest.substring(0, cut).trimEnd()
            rest = rest.substring(cut).trimStart()
        }
        out += rest
        return out
    }

    private fun esc(s: String) = s
        .replace("·", "·").replace("✓", "x").replace("—", "-").replace("–", "-").replace("’", "'").replace("“", "\"").replace("”", "\"")
        .map { c -> if (c.code in 32..255) c else '?' }.joinToString("")
        .replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
}
