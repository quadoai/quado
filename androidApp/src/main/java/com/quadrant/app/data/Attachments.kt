package com.quadrant.app.data

import com.quadrant.ui.*

import com.quadrant.core.data.Attachment
import com.quadrant.core.data.ImageMode

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** One file kept with a note. Lives at files/attachments/<noteId>/<name>. */
/**
 * Files attached to notes: import (with the chosen image treatment), thumbnails, opening
 * PDFs in another app through the FileProvider, and cleanup when a note is gone for good.
 */
object Attachments {
    private const val MAX_EDGE = 1920

    /**
     * Where a note's files are read and written. A locked note that is open reads and writes a
     * plain copy in the cache ([NoteLocks]); its real folder holds only sealed files.
     */
    fun dir(context: Context, noteId: String): File =
        (if (com.quadrant.core.data.NoteLock.Open.isOpen(noteId)) openDir(context, noteId) else storedDir(context, noteId)).apply { mkdirs() }

    /** The folder that is kept, backed up and synced. */
    fun storedDir(context: Context, noteId: String): File = File(File(context.filesDir, "attachments"), noteId)

    /** The plain copy of an open locked note's files. Wiped when the note closes. */
    fun openDir(context: Context, noteId: String): File = File(File(context.cacheDir, "locked-open"), noteId)
    fun file(context: Context, noteId: String, name: String): File = File(dir(context, noteId), name)

    fun importImage(context: Context, noteId: String, uri: Uri, mode: ImageMode): Attachment? = runCatching {
        val resolver = context.contentResolver
        if (mode == ImageMode.ORIGINAL) {
            val ext = (resolver.getType(uri) ?: "image/jpeg").substringAfter('/').take(5).ifBlank { "jpg" }
            val name = "img-${UUID.randomUUID().toString().take(8)}.$ext"
            val out = file(context, noteId, name)
            resolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
            return@runCatching Attachment(name, "image", out.length())
        }
        // Decode at a sensible size, then re-encode as WebP (which drops EXIF, including location).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
            ?.let { PdfTools.upright(context, uri, it) } ?: return@runCatching null
        val longest = maxOf(decoded.width, decoded.height)
        val bmp = if (longest > MAX_EDGE) {
            val scale = MAX_EDGE.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else decoded
        val name = "img-${UUID.randomUUID().toString().take(8)}.webp"
        val out = file(context, noteId, name)
        val format = when {
            mode == ImageMode.LOSSLESS && Build.VERSION.SDK_INT >= 30 -> Bitmap.CompressFormat.WEBP_LOSSLESS
            Build.VERSION.SDK_INT >= 30 -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        }
        out.outputStream().use { bmp.compress(format, if (mode == ImageMode.LOSSLESS) 100 else 85, it) }
        Attachment(name, "image", out.length())
    }.getOrNull()

    /** A finger drawing: kept as a lossless PNG so the transparent background survives. */
    fun saveDrawing(context: Context, noteId: String, bitmap: Bitmap): Attachment? = runCatching {
        val name = "draw-${UUID.randomUUID().toString().take(8)}.png"
        val out = file(context, noteId, name)
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Attachment(name, "image", out.length(), label = "Drawing")
    }.getOrNull()

    fun importPdf(context: Context, noteId: String, uri: Uri, label: String): Attachment? = runCatching {
        val name = "doc-${UUID.randomUUID().toString().take(8)}.pdf"
        val out = file(context, noteId, name)
        context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
        Attachment(name, "pdf", out.length(), label = label.ifBlank { "Document" })
    }.getOrNull()

    /** A voice note's recording, moved in beside the note. */
    fun importAudio(context: Context, noteId: String, recording: File): Attachment? = runCatching {
        val name = "voice-${UUID.randomUUID().toString().take(8)}.wav"
        val out = file(context, noteId, name)
        recording.inputStream().use { i -> out.outputStream().use { i.copyTo(it) } }
        recording.delete()
        Attachment(name, "audio", out.length(), label = "Recording")
    }.getOrNull()

    /**
     * A recording brought in from elsewhere (7.0.7), kept as it came: same format, same sound.
     * Its label is the file's own name, so "Lecture 3.m4a" still reads as Lecture 3 in the note.
     */
    fun importRecording(context: Context, noteId: String, source: File, displayName: String): Attachment? = runCatching {
        val ext = displayName.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } } ?: "m4a"
        val name = "voice-${UUID.randomUUID().toString().take(8)}.$ext"
        val out = file(context, noteId, name)
        source.inputStream().use { i -> out.outputStream().use { i.copyTo(it) } }
        Attachment(name, "audio", out.length(), label = displayName.substringBeforeLast('.').trim().ifBlank { "Recording" }.take(60))
    }.getOrNull()

    /** The type to hand another app for a recording, from its file name. */
    fun audioMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "m4a", "aac", "mp4" -> "audio/mp4"
        "ogg", "oga", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "amr" -> "audio/amr"
        "3gp" -> "audio/3gpp"
        "webm" -> "audio/webm"
        else -> "audio/*"
    }

    /** A small bitmap for cards and the editor strip; null for PDFs or unreadable files. */
    fun thumbnail(context: Context, noteId: String, name: String, edge: Int = 320): Bitmap? = runCatching {
        val f = file(context, noteId, name)
        if (!f.exists()) return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edge) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    fun open(context: Context, noteId: String, att: Attachment) {
        val f = file(context, noteId, att.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, if (att.isPdf) "application/pdf" else if (att.isAudio) audioMime(att.name) else "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, if (att.isPdf) "Open PDF" else "Open image")) }
    }

    /**
     * Copies in a file that belongs to a folder rather than to a note.
     *
     * The bytes live under the file's own id in the same tree as note attachments, so one
     * backup carries both and a note can never overwrite a loose file of the same name.
     */
    fun importFile(context: Context, uri: Uri, displayName: String, folder: String): com.quadrant.core.data.StoredFile? = runCatching {
        val id = UUID.randomUUID().toString()
        val safe = displayName.ifBlank { "file" }.replace(Regex("""[/\\:*?"<>|]"""), "_").take(80)
        val out = file(context, "file-$id", safe)
        context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
        com.quadrant.core.data.StoredFile(
            id = id,
            name = safe,
            label = safe,
            kind = com.quadrant.core.data.StoredFile.kindOf(safe),
            bytes = out.length(),
            folder = folder,
        )
    }.getOrNull()

    /**
     * Shares [f] under the name the person sees (7.7.6, the user: a renamed PDF went out under its old
     * name). The file on disk keeps the name it arrived with, so a copy named [shown] goes to the cache
     * and that copy is sent. False when nothing could be shared.
     */
    fun shareNamed(context: Context, f: File, shown: String, mime: String, chooser: String = "Share"): Boolean = runCatching {
        val ext = f.extension
        val base = shown.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ").replace(Regex("""\s+"""), " ").trim().ifBlank { f.nameWithoutExtension }
        val name = if (ext.isBlank() || base.endsWith(".$ext", ignoreCase = true)) base else "$base.$ext"
        val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val copy = File(dir, name).also { f.copyTo(it, overwrite = true) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
        val intent = Intent(Intent.ACTION_SEND).setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, copy.name).putExtra(Intent.EXTRA_SUBJECT, copy.nameWithoutExtension)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = android.content.ClipData.newUri(context.contentResolver, copy.name, uri)
        context.startActivity(Intent.createChooser(intent, chooser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** Hands a loose file to whatever this phone opens that kind of file with. */
    fun openFile(context: Context, stored: com.quadrant.core.data.StoredFile) {
        val f = file(context, "file-" + stored.id, stored.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val type = when {
            stored.isPdf -> "application/pdf"
            stored.isImage -> "image/*"
            else -> android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(stored.name.substringAfterLast('.', "").lowercase()) ?: "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, "Open " + stored.label)) }
    }

    /** A thumbnail for a loose file, or null when it is not a picture. */
    fun fileThumbnail(context: Context, stored: com.quadrant.core.data.StoredFile, edge: Int = 320): Bitmap? =
        if (!stored.isImage) null else thumbnail(context, "file-" + stored.id, stored.name, edge)

    fun delete(context: Context, noteId: String, name: String) {
        File(openDir(context, noteId), name).delete()
        File(storedDir(context, noteId), name).delete()
    }

    fun deleteAll(context: Context, noteId: String) {
        openDir(context, noteId).deleteRecursively()
        storedDir(context, noteId).deleteRecursively()
    }

    fun sizeLabel(bytes: Long): String = when {
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1048576.0)
        bytes >= 1L shl 10 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}
