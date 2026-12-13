package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import com.quadrant.core.time.*

/**
 * The desktop's storage: one JSON file under the user's config directory, written whole on
 * every change. The app's data is a handful of lists, so the file stays small and a plain
 * rewrite is both fast and easy to reason about — and easy to back up by copying.
 *
 * Writes go to a temporary file first and are then moved into place, so an interrupted save
 * can never leave a half-written file behind.
 */
class FileStore(val file: File) : Store {
    /** True when the file was there but couldn't be read: then nothing is written over it. */
    @Volatile private var unreadable = false
    /** The copy of an unreadable file kept aside, for the message that names it. */
    @Volatile private var keptAs: String? = null
    /** Set by the app: a sentence for the person when a save failed or an edit was refused. */
    @Volatile var onProblem: ((String) -> Unit)? = null
    private val state = MutableStateFlow(load())
    private val lock = Mutex()

    private fun load(): Map<String, String> {
        if (!file.exists()) {
            // A save that died between writing and moving leaves only the new copy behind.
            val part = File(file.parentFile, file.name + ".part")
            if (part.exists()) runCatching { java.nio.file.Files.move(part.toPath(), file.toPath()) }
            if (!file.exists()) return emptyMap()
        }
        return runCatching {
            val o = JSONObject(file.readText())
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrElse {
            // Keep the damaged file aside and refuse to overwrite it with an empty one.
            val aside = File(file.parentFile, file.name + ".damaged-" + nowMillis())
            runCatching { file.copyTo(aside, overwrite = false); keptAs = aside.name }
            unreadable = true
            System.err.println("Quado: couldn't read ${file.path} (${it.message}); not saving over it")
            emptyMap()
        }
    }

    private fun save(values: Map<String, String>) = writeAtomic(file, JSONObject(values).toString().toByteArray())

    /** For the app to warn when the store couldn't be read and isn't being written. */
    val damaged: Boolean get() = unreadable

    /** What to tell the person while the file can't be read, naming the files as they are on disk. */
    val damagedMessage: String? get() = if (!unreadable) null else
        "Quado couldn't read ${file.name}, so changes aren't kept until it's fixed or restored from a backup." +
            (keptAs?.let { " A copy is kept next to it as $it." } ?: "")

    // Each key speaks only when its own value changes (7.6.10): saving a note no longer makes
    // every list on screen read itself again.
    override fun watch(key: String): Flow<String?> = state.map { it[key] }.distinctUntilChanged()

    override suspend fun read(key: String): String? = state.value[key]

    override suspend fun write(key: String, value: String?) = update(key) { value }

    override suspend fun update(key: String, block: (String?) -> String?) = lock.withLock {
        // Read only while the file is unreadable: nothing changes on screen that couldn't be kept.
        if (unreadable) { damagedMessage?.let { onProblem?.invoke(it) }; return@withLock }
        val next = state.value.toMutableMap()
        val updated = block(next[key])
        // Nothing changed, nothing written: the file isn't rewritten for a no-op.
        if (updated == next[key]) return@withLock
        if (updated == null) next.remove(key) else next[key] = updated
        // The file is written off the window's thread, so a big save never stalls a frame.
        // A failed save keeps the change in memory; the next save writes the whole file again.
        val saved = withContext(Dispatchers.IO) { runCatching { save(next) } }
        saved.onFailure { System.err.println("Quado: couldn't save ${file.path} (${it.message})"); onProblem?.invoke("Quado couldn't save just now. Your change stays here and is saved with the next one.") }
        state.value = next
    }

    companion object {
        /** Where each desktop keeps application data, following the platform's own habit. */
        fun defaultLocation(): File {
            val home = System.getProperty("user.home")
            val os = System.getProperty("os.name").lowercase()
            val base = when {
                os.contains("win") -> File(System.getenv("APPDATA") ?: "$home/AppData/Roaming")
                os.contains("mac") -> File("$home/Library/Application Support")
                else -> File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share")
            }
            val dir = File(base, "Quado")
            if (dir.isDirectory) ownerOnlyDir(dir)
            // The app was called Quadrant until 6.8.0. Its folder moves across once, whole —
            // data file, attachments, backups — so nobody opens the renamed app to an empty desk.
            val before = File(base, "Quadrant")
            if (!dir.exists() && before.isDirectory) {
                runCatching { before.renameTo(dir) }
            }
            val file = File(dir, "quado.json")
            val oldFile = File(dir, "quadrant.json")
            if (!file.exists() && oldFile.isFile) runCatching { oldFile.renameTo(file) }
            return file
        }
    }
}

/**
 * Writes [bytes] to [target] so a crash never leaves it half written: an owner only temporary file,
 * synced to the disk, then moved into place (a few tries, as Windows may hold the target a moment).
 */
internal fun writeAtomic(target: File, bytes: ByteArray) {
    val dir = target.absoluteFile.parentFile
    ownerOnlyDir(dir)
    val tmp = File(dir, target.name + ".part")
    tmp.delete()
    try {
        java.nio.file.Files.createFile(tmp.toPath(), java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")))
    } catch (e: UnsupportedOperationException) {
        // Windows: the user's own folder keeps it private; narrow it where Java can.
        tmp.createNewFile()
        runCatching { tmp.setReadable(false, false); tmp.setReadable(true, true); tmp.setWritable(false, false); tmp.setWritable(true, true) }
    }
    java.io.FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
    var tries = 0
    while (true) {
        try {
            // File.renameTo quietly fails on Windows when the target exists; this replaces it.
            try {
                java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            return
        } catch (e: java.io.IOException) {
            if (++tries >= 3) throw e
            Thread.sleep(150L * tries)
        }
    }
}

/** Makes [dir] and keeps it to this user (0700) where the system has POSIX permissions. */
internal fun ownerOnlyDir(dir: File) {
    dir.mkdirs()
    runCatching { java.nio.file.Files.setPosixFilePermissions(dir.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")) }
}
