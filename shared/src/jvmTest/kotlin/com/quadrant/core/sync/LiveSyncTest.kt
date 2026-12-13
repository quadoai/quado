package com.quadrant.core.sync

import com.quadrant.core.account.AccountClient
import com.quadrant.core.data.Content
import com.quadrant.core.data.Store
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Two devices against the real server (2026-11-28, the user: "test adding a task on the desktop and
 * see if it syncs on the phone and the other way around"). Off unless LIVE_SYNC=1, since it makes a
 * throwaway account on keys.quadoai.com. Covers: a task each way, and an unlinked device that links
 * again (the bug that kept the user's computer refused).
 *
 *   LIVE_SYNC=1 ./gradlew :shared:jvmTest --tests '*LiveSyncTest*'
 */
class LiveSyncTest {
    private class MemStore : Store {
        private val data = MutableStateFlow<Map<String, String>>(emptyMap())
        override fun watch(key: String): Flow<String?> = data.map { it[key] }
        override suspend fun read(key: String) = data.value[key]
        override suspend fun write(key: String, value: String?) { data.value = if (value == null) data.value - key else data.value + (key to value) }
        override suspend fun update(key: String, block: (String?) -> String?) = write(key, block(data.value[key]))
    }

    private fun device(s: Settings) = Content(MemStore()).also { c -> runBlocking { c.editSettings { s } } }
    private fun texts(c: Content) = runBlocking { c.allTasksNow().map { it.text }.toSet() }
    private suspend fun round(c: Content): Sync.Outcome { val s = c.settingsNow(); return CloudSync.round(c, s, s.deviceId) }

    @Test fun aTaskGoesEachWayAndAnUnlinkedDeviceComesBack() = runBlocking {
        if (System.getenv("LIVE_SYNC") != "1") return@runBlocking
        val user = Identity.newUserId(); val pass = Identity.newPasscode()
        val base = Settings(userId = user, lanCode = pass, syncEnabled = true, syncCloud = true)
        val desk = device(base.copy(deviceId = Identity.newDeviceId(), deviceName = "Test computer"))
        val phone = device(base.copy(deviceId = Identity.newDeviceId(), deviceName = "Test phone"))
        // Both check in, as the apps do, so the server knows the account and the devices.
        AccountClient.refresh(desk.settingsNow(), false); AccountClient.refresh(phone.settingsNow(), false)

        desk.addTask(Task(text = "From the computer", quadrant = "DO_FIRST"))
        println("desk  " + round(desk).message)
        println("phone " + round(phone).message)
        assertTrue("From the computer" in texts(phone), "the phone got the computer's task")

        phone.addTask(Task(text = "From the phone", quadrant = "SCHEDULE"))
        println("phone " + round(phone).message)
        println("desk  " + round(desk).message)
        assertTrue("From the phone" in texts(desk), "the computer got the phone's task")

        // The 30 second check: nothing moved, so nothing runs; once the phone sends something, it runs.
        assertTrue(CloudSync.quiet(desk, desk.settingsNow(), desk.settingsNow().deviceId) == null, "a quiet check with nothing new does nothing")
        phone.addTask(Task(text = "Seen by the quiet check", quadrant = "DO_FIRST"))
        println("phone " + round(phone).message)
        val q = CloudSync.quiet(desk, desk.settingsNow(), desk.settingsNow().deviceId)
        println("desk quiet: ${q?.message}")
        assertTrue(q != null && "Seen by the quiet check" in texts(desk), "a quiet check brings in what the phone sent")

        // The phone unlinks the computer: its rounds are refused.
        AccountClient.unlink(phone.settingsNow(), com.quadrant.core.account.Account.device(desk.settingsNow())).getOrThrow()
        desk.addTask(Task(text = "While unlinked", quadrant = "DO_FIRST"))
        val refused = round(desk)
        println("desk unlinked: ok=${refused.ok} ${refused.message}")
        assertTrue(!refused.ok, "an unlinked computer can't sync")

        // Linked again (what join does): it syncs once more.
        AccountClient.relink(desk.settingsNow()).getOrThrow()
        val back = round(desk)
        println("desk relinked: ok=${back.ok} ${back.message}")
        assertTrue(back.ok, "a computer linked again syncs")
        round(phone)
        assertTrue("While unlinked" in texts(phone), "and its task reaches the phone")

        CloudSync.forget(desk.settingsNow())
    }
}
