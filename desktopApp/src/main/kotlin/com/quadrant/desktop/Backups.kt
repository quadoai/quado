package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.Log
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.quadrant.core.time.*

/**
 * A backup file: `backup.json` (plain or a password envelope) plus every attachment, in a
 * zip — byte for byte what the phone writes, so either one restores the other's file.
 *
 * A copy of what is here now is written first, so a restore that turns out to be the wrong
 * file is never the end of it.
 */
object Backups {

    fun writeZip(target: File, json: String) {
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            val root = File(Attachments.root, "attachments")
            if (root.isDirectory) {
                root.walkTopDown().filter { it.isFile }.forEach { f ->
                    zip.putNextEntry(ZipEntry("attachments/" + f.relativeTo(root).path.replace('\\', '/')))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    /** The JSON inside a backup file, zip or plain. Nothing is written: attachments wait for [unpackAttachments]. */
    fun read(file: File): String? {
        val head = runCatching { file.inputStream().use { ByteArray(2).also { b -> it.read(b) } } }.getOrNull() ?: return null
        if (!looksLikeZip(head)) return runCatching { file.readText() }.getOrNull()
        var json: String? = null
        eachEntry(file) { name, zip -> if (name == "backup.json") json = zip.readBytes().toString(Charsets.UTF_8) }
        return json
    }

    /** Puts a backup's attachments back; only once the restore was confirmed and its data taken in. */
    fun unpackAttachments(file: File) {
        val root = File(Attachments.root, "attachments").apply { mkdirs() }
        val rootPath = root.canonicalPath + File.separator
        eachEntry(file) { name, zip ->
            if (name.startsWith("attachments/") && !name.endsWith("/")) {
                val out = File(root, name.removePrefix("attachments/"))
                // Never let a zip entry escape the attachments folder.
                if (!name.contains("..") && out.canonicalPath.startsWith(rootPath)) {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    private fun eachEntry(file: File, block: (String, ZipInputStream) -> Unit) {
        val head = runCatching { file.inputStream().use { ByteArray(2).also { b -> it.read(b) } } }.getOrNull() ?: return
        if (!looksLikeZip(head)) return
        runCatching {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    block(e.name, zip)
                    zip.closeEntry()
                    e = zip.nextEntry
                }
            }
        }.onFailure { Log.w("Backups", "could not read ${file.name}: ${it.message}") }
    }

    private fun looksLikeZip(head: ByteArray): Boolean =
        head.size >= 2 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()

    // ---- safety copies, written before any restore ----

    private fun dir(): File = File(Attachments.root, "backups").apply { mkdirs() }

    fun writeSafety(json: String): File {
        val f = File(dir(), "safety-${nowMillis()}.json")
        f.writeText(json)
        dir().listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
        return f
    }

    fun latestSafety(): File? = dir().listFiles()?.maxByOrNull { it.lastModified() }
}
