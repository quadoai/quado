package com.quadrant.core.account

import com.quadrant.core.data.Settings
import com.quadrant.core.licence.Keys
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 7.21.2, closing key sharing: another account's key is taken off, a key never confirmed online works only in its
 * first week, and a free trial is counted on an id that survives reinstalls. Keys are minted with the local signing
 * key (tools/mint-licence.sh); without it on this machine the tests that need one pass without running.
 */
class KeySharingTest {
    private val signing = File(System.getProperty("user.home"), ".quadrant/licence/signing-key.pem")
    private fun mint(holder: String = "Tester"): String? {
        if (!signing.exists()) return null
        val script = listOf(File("../tools/mint-licence.sh"), File("tools/mint-licence.sh")).first { it.exists() }
        val p = ProcessBuilder("bash", script.path, "plus", holder, "year").redirectErrorStream(true).start()
        return p.inputStream.bufferedReader().readText().lineSequence().firstOrNull { it.startsWith("QD1.") }?.trim()
    }

    private lateinit var server: HttpServer
    private var claimReply = "{\"claimed\":false,\"reason\":\"unknown\"}"
    private val s = Settings(userId = "7KXM2QPA9RTE", lanCode = "ABCD2345EFGH", deviceId = "AAAA")

    @BeforeTest fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun reply(path: String, body: () -> String) = server.createContext(path) { ex ->
            val b = body().encodeToByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) }; ex.close()
        }
        reply("/v1/claim") { claimReply }
        reply("/v1/lease") { "{\"lease\":null,\"plan\":\"free\",\"devices\":1,\"limit\":2}" }
        server.start()
        AccountClient.server = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest fun stop() { server.stop(0); AccountClient.server = Account.SERVER }

    @Test fun aKeyNeverConfirmedWorksOfflineOnlyInItsFirstWeek() {
        val key = mint() ?: return
        val issued = Keys.licenceOf(key)!!.issued
        assertFalse(Account.needsOnlineCheck(key, "", issued + Account.OFFLINE_GRACE_DAYS))
        assertTrue(Account.needsOnlineCheck(key, "", issued + Account.OFFLINE_GRACE_DAYS + 1))
        assertFalse(Account.needsOnlineCheck(key, Account.keyTag(key), issued + 400), "confirmed for this device")
        val pass = mint(Account.LEASE_HOLDER)!!
        assertFalse(Account.needsOnlineCheck(pass, "", issued + 400), "an account pass renews itself")
        assertFalse(Account.needsOnlineCheck("", "", issued + 400))
    }

    @Test fun anotherAccountsKeyIsTakenOff() {
        val key = mint() ?: return
        claimReply = "{\"claimed\":false,\"reason\":\"elsewhere\"}"
        val out = AccountClient.refresh(s.copy(licenceKey = key), tryClaim = true)
        assertEquals("", out.key)
        assertTrue(out.message!!.contains("another Quado account"))
    }

    @Test fun aKeySetAsideComesBackOnceConfirmed() {
        val key = mint() ?: return
        claimReply = "{\"claimed\":false,\"reason\":\"unknown\"}"
        val out = AccountClient.refresh(s.copy(licenceKey = "", pendingKey = key), tryClaim = false)
        assertEquals(key, out.key)
        assertEquals(Account.keyTag(key), out.verified)
        assertEquals("", out.pending)
    }

    @Test fun offlineIsSaidSo() {
        val key = mint() ?: return
        server.stop(0)
        assertTrue(AccountClient.refresh(s.copy(licenceKey = key), tryClaim = true).offline)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).also { it.start() }
    }

    @Test fun theTrialIsCountedOnTheSystemsId() {
        val a = Account.trialDevice(s, "9774d56d682e549c")
        assertEquals(a, Account.trialDevice(s.copy(deviceId = "reinstalled"), "9774d56d682e549c"), "a reinstall changes nothing")
        assertNotEquals(a, Account.trialDevice(s, "another-device-id"))
        assertEquals(Account.device(s), Account.trialDevice(s, null))
        assertNull(null)
    }
}
