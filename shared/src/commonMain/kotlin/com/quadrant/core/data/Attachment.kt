package com.quadrant.core.data
import com.quadrant.core.time.*

data class Attachment(
    val name: String,
    /** "image", "pdf" or "audio" (a voice note's recording). */
    val kind: String,
    val bytes: Long,
    val addedAt: Long = nowMillis(),
    /** What the file was called when it came in, for PDFs. */
    val label: String = "",
    /** A line under the picture, in the person's own words. */
    val caption: String = "",
    /** How large the note draws it: 1 a thumbnail, 2 a band, 3 the width of the page. */
    val size: Int = 2,
) {

    val isImage: Boolean get() = kind == "image"
    val isPdf: Boolean get() = kind == "pdf"
    val isAudio: Boolean get() = kind == "audio"
}

/** How a new image is stored. Already stored images are never reprocessed. */
enum class ImageMode(val key: String, val label: String, val blurb: String) {
    COMPRESSED("compressed", "Compressed", "WebP, resized to at most 1920 px. Smallest files; strips location and camera data."),
    LOSSLESS("lossless", "Lossless", "WebP without quality loss, resized to at most 1920 px. Larger; strips location and camera data."),
    ORIGINAL("original", "Original", "Keeps the file exactly as it is, unresized. Largest; keeps everything inside it.");

    companion object {
        fun fromKey(k: String?): ImageMode = entries.firstOrNull { it.key == k } ?: COMPRESSED
    }
}

/**
 * A file kept on its own, rather than inside a note.
 *
 * Folders hold two kinds of thing now: notes, and files that belong nowhere else — the PDF
 * of a tenancy agreement, a photograph of a receipt, the spreadsheet somebody emailed you.
 * Making those live only inside a note was a filing cabinet that insisted every document be
 * stapled to a letter first.
 *
 * The bytes sit beside the note attachments, under the file's own id, so one backup carries
 * both and neither can tread on the other.
 */
data class StoredFile(
    val id: String = com.quadrant.core.newId(),
    /** The name on disk, unique within this file's own folder on disk. */
    val name: String,
    /** What to call it on screen; the original file name, unless it is renamed. */
    val label: String = name,
    /** "image", "pdf" or "file". */
    val kind: String = "file",
    val bytes: Long = 0L,
    /** The folder it is filed under; blank means loose in All. */
    val folder: String = "",
    val addedAt: Long = nowMillis(),
    val updatedAt: Long = nowMillis(),
    /** When it went to the trash, or 0. */
    val trashedAt: Long = 0L,
) {
    val inTrash: Boolean get() = trashedAt > 0L
    val isImage: Boolean get() = kind == "image"
    val isPdf: Boolean get() = kind == "pdf"

    companion object {
        /** What kind of thing a file name looks like, which decides its icon and preview. */
        fun kindOf(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic" -> "image"
                "pdf" -> "pdf"
                else -> "file"
            }
        }
    }
}

/**
 * The shelves Notes sorts things onto (7.0.0, the user: "show exactly where voice notes, pdfs,
 * other file types, folders sit in an organised fashion"). A note with a recording is a voice
 * note; every other note is a note; a loose file is a PDF, a picture or another file. Both apps
 * draw the same shelves, in this order, with their counts.
 */
enum class Shelf(val key: String, val label: String) {
    ALL("", "Everything"),
    NOTES("notes", "Notes"),
    VOICE("voice", "Voice notes"),
    PDFS("pdfs", "PDFs"),
    PICTURES("pictures", "Pictures"),
    FILES("files", "Other files");

    val forFiles: Boolean get() = this == PDFS || this == PICTURES || this == FILES

    companion object {
        fun fromKey(key: String?): Shelf = entries.firstOrNull { it.key == key } ?: ALL
        fun of(note: Note): Shelf = if (note.attachments.any { it.kind == "audio" }) VOICE else NOTES
        fun of(file: StoredFile): Shelf = when { file.isPdf -> PDFS; file.isImage -> PICTURES; else -> FILES }

        /** Each shelf with something on it, and how much: what the filter row shows. */
        fun counts(notes: List<Note>, files: List<StoredFile>): List<Pair<Shelf, Int>> {
            val n = notes.groupingBy { of(it) }.eachCount()
            val f = files.groupingBy { of(it) }.eachCount()
            return entries.drop(1).map { it to ((n[it] ?: 0) + (f[it] ?: 0)) }.filter { it.second > 0 }
        }
    }
}
