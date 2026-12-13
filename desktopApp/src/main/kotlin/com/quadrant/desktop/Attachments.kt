package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.Log
import com.quadrant.core.data.Attachment
import com.quadrant.core.data.ImageMode
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

/**
 * Files kept with a note, stored beside the data file at `attachments/<noteId>/<name>` —
 * the same layout the phone uses, so a backup zip from either one opens on the other.
 *
 * The phone re-encodes images as WebP; a plain JVM has no WebP encoder, so this writes JPEG
 * (compressed) or PNG (lossless) instead. Both re-encodes drop the camera and location data
 * the original carried, which is the point of the setting.
 */
object Attachments {
    private const val MAX_EDGE = 1920

    /** Set once at start-up: where this computer keeps Quadrant's data. */
    lateinit var root: File

    /**
     * Where a note's files are read and written. A locked note that is open uses a plain copy
     * in a private temporary folder ([NoteLocks]); its kept folder holds only sealed files.
     */
    fun dir(noteId: String): File =
        (if (com.quadrant.core.data.NoteLock.Open.isOpen(noteId)) openDir(noteId) else storedDir(noteId)).apply { mkdirs() }

    /** The folder that is kept, backed up and synced. */
    fun storedDir(noteId: String): File = File(File(root, "attachments"), noteId)

    /** The plain copy of an open locked note's files, wiped when the note closes. */
    fun openDir(noteId: String): File = File(File(root, "locked-open"), noteId)
    fun file(noteId: String, name: String): File = File(dir(noteId), name)

    fun exists(noteId: String, name: String): Boolean = file(noteId, name).isFile

    /** Copies a file the person chose into the note, treating images per [mode]. */
    fun add(noteId: String, source: File, mode: ImageMode): Attachment? = runCatching {
        val ext = source.extension.lowercase()
        if (ext == "pdf") {
            val name = "doc-${UUID.randomUUID().toString().take(8)}.pdf"
            val out = file(noteId, name)
            source.copyTo(out, overwrite = true)
            return@runCatching Attachment(name, "pdf", out.length(), label = source.name)
        }
        if (mode == ImageMode.ORIGINAL) {
            val name = "img-${UUID.randomUUID().toString().take(8)}.${ext.ifBlank { "jpg" }}"
            val out = file(noteId, name)
            source.copyTo(out, overwrite = true)
            return@runCatching Attachment(name, "image", out.length())
        }
        val decoded = ImageIO.read(source) ?: return@runCatching null
        val scaled = scale(decoded)
        val lossless = mode == ImageMode.LOSSLESS
        val name = "img-${UUID.randomUUID().toString().take(8)}." + if (lossless) "png" else "jpg"
        val out = file(noteId, name)
        // JPEG has no alpha; flatten onto white so a transparent PNG doesn't come out black.
        val toWrite = if (lossless) scaled else flatten(scaled)
        ImageIO.write(toWrite, if (lossless) "png" else "jpg", out)
        Attachment(name, "image", out.length())
    }.onFailure { Log.w("Attachments", "could not add ${source.name}: ${it.message}") }.getOrNull()

    /** Saves a drawing as a transparent PNG, exactly like the phone does. */
    fun saveDrawing(noteId: String, image: BufferedImage): Attachment? = runCatching {
        val name = "draw-${UUID.randomUUID().toString().take(8)}.png"
        val out = file(noteId, name)
        ImageIO.write(image, "png", out)
        Attachment(name, "image", out.length(), label = "Drawing")
    }.onFailure { Log.w("Attachments", "could not save the drawing: ${it.message}") }.getOrNull()

    fun delete(noteId: String, name: String) {
        runCatching { File(openDir(noteId), name).delete(); File(storedDir(noteId), name).delete() }
    }

    /**
     * Copies in a file that belongs to a folder rather than to a note. The bytes live under
     * the file's own id beside the note attachments, so one backup carries both.
     */
    fun importFile(source: File, folder: String): com.quadrant.core.data.StoredFile? = runCatching {
        val id = java.util.UUID.randomUUID().toString()
        val safe = source.name.replace(Regex("""[/\\:*?"<>|]"""), "_").take(80)
        val out = file("file-$id", safe)
        source.copyTo(out, overwrite = true)
        com.quadrant.core.data.StoredFile(
            id = id,
            name = safe,
            label = safe,
            kind = com.quadrant.core.data.StoredFile.kindOf(safe),
            bytes = out.length(),
            folder = folder,
        )
    }.onFailure { Log.w("Attachments", "could not take in ${source.name}: ${it.message}") }.getOrNull()

    /** Hands a loose file to whatever this computer opens that kind of file with. */
    fun openFile(stored: com.quadrant.core.data.StoredFile) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file("file-" + stored.id, stored.name))
        }.onFailure { Log.w("Attachments", "could not open ${stored.label}: ${it.message}") }
    }

    fun deleteFile(stored: com.quadrant.core.data.StoredFile) {
        runCatching { File(File(root, "attachments"), "file-" + stored.id).deleteRecursively() }
    }

    fun deleteAll(noteId: String) {
        runCatching { openDir(noteId).deleteRecursively(); storedDir(noteId).deleteRecursively() }
    }

    /** Hands the file to whatever this computer opens that kind of file with. */
    fun open(noteId: String, name: String) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file(noteId, name))
        }.onFailure { Log.w("Attachments", "could not open $name: ${it.message}") }
    }

    /** The native open dialog. Returns nothing when the person closes it. */
    fun choose(title: String, extensions: List<String>): List<File> {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.isMultipleMode = true
        // No extensions given means anything goes — how a folder takes in a loose file.
        dialog.setFilenameFilter { _, name -> extensions.isEmpty() || extensions.any { name.lowercase().endsWith(".$it") } }
        dialog.isVisible = true
        return dialog.files?.toList().orEmpty()
    }

    /** The native save dialog, for backups and exports. */
    fun chooseSave(title: String, suggested: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = suggested
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory ?: ".", name)
    }

    private fun scale(src: BufferedImage): BufferedImage {
        val longest = maxOf(src.width, src.height)
        if (longest <= MAX_EDGE) return src
        val factor = MAX_EDGE.toDouble() / longest
        val w = (src.width * factor).toInt().coerceAtLeast(1)
        val h = (src.height * factor).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(src, 0, 0, w, h, null)
            dispose()
        }
        return out
    }

    private fun flatten(src: BufferedImage): BufferedImage {
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            color = java.awt.Color.WHITE
            fillRect(0, 0, src.width, src.height)
            drawImage(src, 0, 0, null)
            dispose()
        }
        return out
    }
}
