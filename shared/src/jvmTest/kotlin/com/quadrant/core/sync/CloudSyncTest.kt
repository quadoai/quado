package com.quadrant.core.sync

import com.quadrant.core.account.AccountClient
import com.quadrant.core.data.Content
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Store
import com.quadrant.core.data.Task
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Sync through Quado against a stand in for keys-worker's /v1/sync: the same headers, versions
 * and 412s, so the client's side is proved without the real server.
 */
class CloudSyncTest {
    private class MemStore : Store {
        val data = MutableStateFlow<Map<String, String>>(emptyMap())
        override fun watch(key: String): Flow<String?> = data.map { it[key] }
        override suspend fun read(key: String) = data.value[key]
        override suspend fun write(key: String, value: String?) { data.value = if (value == null) data.value - key else data.value + (key to value) }
        override suspend fun update(key: String, block: (String?) -> String?) = write(key, block(data.value[key]))
    }

    private var body: String? = null
    private var version = 0
    private val puts = AtomicInteger()
    /** Before the next PUT lands, this runs once: another device writing in between. */
    private var sneak: (() -> Unit)? = null
    private lateinit var server: HttpServer

    private val plus = Settings(userId = "7KXM2QPA9RTE", lanCode = "ABCD2345EFGH", deviceId = "AAAA", syncEnabled = true, syncCloud = true)

    @BeforeTest fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/sync/") { ex ->
            val ok = ex.requestHeaders.getFirst("x-quado-account")?.length == 22 && ex.requestHeaders.getFirst("x-quado-auth")?.length == 43
            fun send(code: Int, text: String? = null) {
                val bytes = text?.encodeToByteArray()
                if (version > 0) ex.responseHeaders.add("x-quado-version", "v$version")
                ex.sendResponseHeaders(code, bytes?.size?.toLong() ?: -1)
                bytes?.let { ex.responseBody.use { o -> o.write(it) } }
                ex.close()
            }
            when {
                !ok -> send(401)
                ex.requestMethod == "GET" -> if (body == null) send(404) else send(200, body)
                ex.requestMethod == "PUT" -> {
                    sneak?.let { sneak = null; it() }
                    val text = ex.requestBody.readBytes().decodeToString()
                    val want = ex.requestHeaders.getFirst("x-quado-if")
                    val current = if (body == null) "none" else "v$version"
                    when {
                        !text.contains("\"encrypted\"") -> send(422)
                        want != current -> send(412)
                        else -> { body = text; version++; puts.incrementAndGet(); send(204) }
                    }
                }
                else -> send(405)
            }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
        AccountClient.server = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest fun stop() {
        server.stop(0)
        AccountClient.server = com.quadrant.core.account.Account.SERVER
    }

    private fun device(vararg titles: String): Content = Content(MemStore()).also { c ->
        runBlocking { titles.forEach { c.addTask(Task(text = it, quadrant = "DO_FIRST")) } }
    }

    private fun titles(c: Content) = runBlocking { c.allTasksNow().map { it.text }.toSet() }

    // A typed key isn't needed by the stand in; the gate is the server's (keys-worker test/sync.test.ts).
    private fun round(c: Content, s: Settings = plus) = runBlocking { CloudSync.round(c, s.copy(licenceKey = ""), "d") }

    /** Free syncs too since 2026-11-27 (two devices, counted by the server); a missing passcode still stops it before any call. */
    @Test fun noPasscodeStopsBeforeAnyCall() {
        val out = round(device("Milk"), plus.copy(lanCode = ""))
        assertFalse(out.ok)
        assertEquals("Make a sync passcode first (Settings, Sync).", out.message)
        assertEquals(0, puts.get())
        assertTrue(round(device("Milk")).ok, "Free syncs through Quado")
    }

    @Test fun twoDevicesMeetSealed() {
        val phone = device("Milk")
        val laptop = device("Essay")
        assertTrue(roundPaid(phone).ok)
        assertTrue(body!!.contains("\"encrypted\"") && "Milk" !in body!!)
        assertTrue(roundPaid(laptop).ok)
        assertTrue(roundPaid(phone).ok)
        assertEquals(setOf("Milk", "Essay"), titles(phone))
        assertEquals(setOf("Milk", "Essay"), titles(laptop))
    }

    @Test fun aRaceLosesNothing() {
        val phone = device("Milk")
        val laptop = device("Essay")
        assertTrue(roundPaid(phone).ok)
        // The laptop reads, then the phone writes before the laptop's write lands.
        sneak = { runBlocking { phone.addTask(Task(text = "Rent", quadrant = "DO_FIRST")) }; assertTrue(roundPaidNoSneak(phone).ok) }
        assertTrue(roundPaid(laptop).ok)
        assertTrue(roundPaid(phone).ok)
        assertEquals(setOf("Milk", "Essay", "Rent"), titles(laptop))
        assertEquals(setOf("Milk", "Essay", "Rent"), titles(phone))
    }

    @Test fun wrongPasscodeCantOpenIt() {
        assertTrue(roundPaid(device("Milk")).ok)
        val stranger = plus.copy(lanCode = "ZZZZ2345EFGH")
        val out = runBlocking { CloudSync.round(device("Other"), stranger, "d", paid = true) }
        assertFalse(out.ok)
    }

    private fun roundPaid(c: Content) = runBlocking { CloudSync.round(c, plus, "d", paid = true) }
    private fun roundPaidNoSneak(c: Content): Sync.Outcome { val s = sneak; sneak = null; return roundPaid(c).also { sneak = s } }
}
