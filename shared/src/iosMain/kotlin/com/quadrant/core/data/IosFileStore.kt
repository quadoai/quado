package com.quadrant.core.data

import com.quadrant.core.json.JSONObject
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * The iPhone's storage (Phase C): the desktop's FileStore, one JSON file written whole on every change, in the
 * app's Application Support folder. Same rules: Foundation writes atomically (a temporary file moved into place),
 * a file that is there but can't be read is kept aside and never written over, and a no-op writes nothing.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosFileStore(private val path: String = defaultPath()) : Store {
    private var unreadable = false
    private val state = MutableStateFlow(load())
    private val lock = Mutex()

    private fun load(): Map<String, String> {
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(path)) return emptyMap()
        val text = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
        return runCatching {
            val o = JSONObject(text ?: error("unreadable"))
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrElse {
            fm.copyItemAtPath(path, "$path.damaged-${com.quadrant.core.time.nowMillis()}", null)
            unreadable = true
            emptyMap()
        }
    }

    private fun save(values: Map<String, String>) {
        if (unreadable) return
        val text = JSONObject(values).toString()
        val ok = NSString.create(string = text).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        check(ok) { "couldn't save $path" }
    }

    /** For the app to warn when the store couldn't be read and isn't being written. */
    val damaged: Boolean get() = unreadable

    override fun watch(key: String): Flow<String?> = state.map { it[key] }.distinctUntilChanged()

    override suspend fun read(key: String): String? = state.value[key]

    override suspend fun write(key: String, value: String?) = update(key) { value }

    override suspend fun update(key: String, block: (String?) -> String?) = lock.withLock {
        val next = state.value.toMutableMap()
        val updated = block(next[key])
        if (updated == next[key]) return@withLock
        if (updated == null) next.remove(key) else next[key] = updated
        withContext(Dispatchers.IO) { save(next) }
        state.value = next
    }

    companion object {
        /** Application Support/Quado/quado.json, the folder made on first use. */
        fun defaultPath(): String {
            val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
            val dir = "$base/Quado"
            NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            return "$dir/quado.json"
        }
    }
}
