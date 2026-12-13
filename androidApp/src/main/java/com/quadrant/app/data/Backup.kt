package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import com.quadrant.core.data.BackupCrypto
import org.json.JSONObject
import java.io.File
import com.quadrant.core.time.*

/**
 * Backup files are the plain JSON from [Repository.exportAll], optionally wrapped in a
 * password envelope (the envelope itself lives in `BackupCrypto`, shared with the desktop),
 * and carried in a zip alongside the attachments.
 */
object Backup {

    fun isEncrypted(text: String): Boolean = BackupCrypto.isEncrypted(text)

    fun encrypt(json: String, password: CharArray): String = BackupCrypto.encrypt(json, password)

    /** The JSON inside, or null when the password is wrong or the file is damaged. */
    fun decrypt(envelope: String, password: CharArray): String? = BackupCrypto.decrypt(envelope, password)

    // ---- Zip container: backup.json plus every attachment ----

    /** Writes a zip: `backup.json` (plain or an encrypted envelope) plus `attachments/<note>/<file>`. */
    fun writeZip(context: Context, json: String, out: java.io.OutputStream) {
        java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(out)).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("backup.json")); zip.write(json.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            val root = File(context.filesDir, "attachments")
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                zip.putNextEntry(java.util.zip.ZipEntry("attachments/" + f.relativeTo(root).path.replace('\\', '/')))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** True when the stream starts with the zip magic. */
    fun looksLikeZip(head: ByteArray): Boolean = head.size >= 2 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()

    /** Pulls `backup.json` out and restores the attachment files. Returns the JSON text, or null. */
    fun readZip(context: Context, input: java.io.InputStream): String? {
        var json: String? = null
        val root = File(context.filesDir, "attachments").apply { mkdirs() }
        java.util.zip.ZipInputStream(java.io.BufferedInputStream(input)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                when {
                    e.name == "backup.json" -> json = zip.readBytes().toString(Charsets.UTF_8)
                    e.name.startsWith("attachments/") && !e.isDirectory -> {
                        val rel = e.name.removePrefix("attachments/")
                        // Never let a zip entry escape the attachments folder.
                        if (!rel.contains("..")) {
                            val f = File(root, rel); f.parentFile?.mkdirs()
                            f.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                zip.closeEntry(); e = zip.nextEntry
            }
        }
        return json
    }

    // ---- Safety copies, written before any restore ----

    private fun dir(context: Context) = File(context.filesDir, "backups").apply { mkdirs() }

    fun writeSafety(context: Context, json: String): File {
        val f = File(dir(context), "safety-${nowMillis()}.json")
        f.writeText(json)
        // Keep the three most recent.
        dir(context).listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
        return f
    }

    fun latestSafety(context: Context): File? = dir(context).listFiles()?.maxByOrNull { it.lastModified() }
}
