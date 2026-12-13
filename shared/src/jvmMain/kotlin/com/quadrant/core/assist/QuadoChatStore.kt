package com.quadrant.core.assist

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Quado's chats in one JSON file on this device (7.6.6, [QuadoChats]): read once when [attach]ed,
 * written after each change through a temporary file. It never leaves the device and isn't in
 * backups or sync. The phone keeps it in the app's files, the desktop beside its data file.
 *
 * Every read and write of the file happens under one lock, and a write takes the list as it is
 * when its turn comes, so two saves close together can't leave the older list on disk. The first
 * read is merged with anything saved before it finished, and a [clear] before it lands wins.
 */
object QuadoChatStore {
    private val _chats = MutableStateFlow<List<QuadoChats.Chat>>(emptyList())
    val chats: StateFlow<List<QuadoChats.Chat>> = _chats
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    @Volatile private var file: File? = null
    @Volatile private var cleared = false

    fun attach(at: File) {
        if (file != null) return
        file = at
        io.launch {
            lock.withLock {
                if (cleared) return@withLock
                val read = runCatching { at.takeIf { it.exists() }?.readText() }.getOrNull() ?: return@withLock
                val stored = QuadoChats.fromJson(read)
                // Anything saved while the file was being read is newer than the file.
                val now = _chats.value
                _chats.value = (now + stored.filter { s -> now.none { it.id == s.id } }).sortedByDescending { it.updatedAt }.take(QuadoChats.MAX)
            }
        }
    }

    fun save(chat: QuadoChats.Chat) { _chats.value = QuadoChats.upsert(_chats.value, chat); write() }

    /** A name of the person's own; the chat keeps its place in the list (7.6.9). */
    fun rename(id: String, title: String) {
        val t = title.trim().take(60)
        if (t.isBlank()) return
        _chats.value = _chats.value.map { if (it.id == id) it.copy(title = t, auto = false) else it }
        write()
    }

    /** Quado's own better name for a chat, unless the person named it themselves meanwhile (7.7.6). */
    fun retitle(id: String, title: String) {
        val t = title.trim().take(60)
        if (t.isBlank() || _chats.value.none { it.id == id && it.auto }) return
        _chats.value = _chats.value.map { if (it.id == id) it.copy(title = t) else it }
        write()
    }

    fun delete(id: String) {
        if (_chats.value.none { it.id == id }) return
        _chats.value = _chats.value.filter { it.id != id }
        write()
    }

    /**
     * Every chat gone (Settings → Delete everything). [at] is the file, so chats are removed from
     * disk even when Quado's page was never opened this session.
     */
    fun clear(at: File) {
        cleared = true
        if (file == null) file = at
        _chats.value = emptyList()
        io.launch { lock.withLock { runCatching { at.delete(); File(at.parentFile, at.name + ".tmp").delete() } } }
    }

    private fun write() {
        val f = file ?: return
        io.launch {
            lock.withLock {
                val now = _chats.value
                runCatching {
                    f.parentFile?.mkdirs()
                    val tmp = File(f.parentFile, f.name + ".tmp")
                    tmp.writeText(QuadoChats.toJson(now))
                    java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
