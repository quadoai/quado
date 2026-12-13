package com.quadrant.core.sync

import com.quadrant.core.data.Content
import com.quadrant.core.data.Note
import com.quadrant.core.data.Settings
import com.quadrant.core.data.SettingsJson
import com.quadrant.core.data.Store
import com.quadrant.core.data.Task
import com.quadrant.core.json.JSONObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Linking's transfer choice (2026-11-28): "start fresh", "choose what" and "keep what's here on this
 * device" decide only what lands on (or leaves) the device; the shared file never loses anything.
 */
class SyncTransferTest {
    private class MemStore : Store {
        val data = MutableStateFlow<Map<String, String>>(emptyMap())
        override fun watch(key: String): Flow<String?> = data.map { it[key] }
        override suspend fun read(key: String) = data.value[key]
        override suspend fun write(key: String, value: String?) { data.value = if (value == null) data.value - key else data.value + (key to value) }
        override suspend fun update(key: String, block: (String?) -> String?) = write(key, block(data.value[key]))
    }

    /** The shared file, held in memory (no sealing: these tests are about what is merged). */
    private class MemRemote : Remote {
        var file: String? = null
        var writes = 0
        override fun read(name: String) = file
        override fun write(name: String, body: String) { file = body; writes++ }
        override fun check(): Result<Unit> = Result.success(Unit)
        fun titles(key: String): Set<String> = JSONObject(file!!).optJSONArray(key)!!.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString(if (key == "notes") "title" else "text") }.toSet() }
    }

    private fun device(settings: Settings = Settings()): Content = Content(MemStore()).also { c ->
        runBlocking { c.editSettings { settings } }
    }

    private fun tasks(c: Content) = runBlocking { c.allTasksNow().map { it.text }.toSet() }
    private fun notes(c: Content) = runBlocking { c.allNotesNow().map { it.title }.toSet() }

    private fun seed(): MemRemote {
        val remote = MemRemote()
        val phone = device()
        runBlocking {
            phone.addTask(Task(text = "Old task", quadrant = "DO_FIRST").copy(updatedAt = 1_000L, createdAt = 1_000L))
            phone.addNote(Note(title = "Old note", body = "x").copy(updatedAt = 1_000L))
            Sync.run(phone, remote, "phone")
        }
        return remote
    }

    @Test fun startFreshTakesOnlyNewThingsAndKeepsTheFileWhole() = runBlocking {
        val remote = seed()
        val laptop = device(Settings(syncSince = 5_000L))
        assertTrue(Sync.run(laptop, remote, "laptop").ok)
        assertEquals(emptySet(), tasks(laptop), "nothing older than the join lands here")
        assertTrue("Old task" in remote.titles("tasks") && "Old note" in remote.titles("notes"), "the shared file still has everything")
        // Something new made on the phone after the join does arrive.
        val phone2 = device(); Sync.run(phone2, remote, "phone")
        phone2.addTask(Task(text = "New task", quadrant = "DO_FIRST")); Sync.run(phone2, remote, "phone")
        Sync.run(laptop, remote, "laptop")
        assertEquals(setOf("New task"), tasks(laptop))
        assertTrue("Old task" in remote.titles("tasks"))
    }

    @Test fun chooseWhatTakesOnlyThoseKinds() = runBlocking {
        val remote = seed()
        val laptop = device(Settings(syncKinds = "notes"))
        Sync.run(laptop, remote, "laptop")
        assertEquals(setOf("Old note"), notes(laptop))
        assertEquals(emptySet(), tasks(laptop))
        assertTrue("Old task" in remote.titles("tasks"), "tasks stay in the shared file for other devices")
    }

    @Test fun keptHereNeverLeavesTheDevice() = runBlocking {
        val remote = seed()
        val laptop = device()
        laptop.addTask(Task(text = "Private task", quadrant = "DO_FIRST"))
        laptop.keepLocal(laptop.allTasksNow().map { it.id }.toSet())
        Sync.run(laptop, remote, "laptop")
        assertTrue("Private task" in tasks(laptop) && "Old task" in tasks(laptop))
        assertTrue("Private task" !in remote.titles("tasks"), "kept here: never in the shared file")
        assertTrue("Old task" in remote.titles("tasks"))
    }

    @Test fun aRoundWithNothingNewUploadsNothing() = runBlocking {
        val remote = seed()
        val laptop = device()
        Sync.run(laptop, remote, "laptop")
        val before = remote.writes
        assertTrue(Sync.run(laptop, remote, "laptop").ok)
        assertEquals(before, remote.writes, "nothing changed: no upload")
        laptop.addTask(Task(text = "Fresh", quadrant = "DO_FIRST"))
        Sync.run(laptop, remote, "laptop")
        assertEquals(before + 1, remote.writes, "a change still travels")
    }
}
