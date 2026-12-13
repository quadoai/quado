package com.quadrant.core.account

import com.quadrant.core.data.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountTest {
    private val s = Settings(userId = "7KXM2QPA9RTE", lanCode = "ABCD2345EFGH", deviceId = "AAAA-BBBB-CCCC")

    @Test fun hashesAreStableAndShaped() {
        assertEquals(Account.id(s), Account.id(s.copy(deviceId = "other")))
        assertEquals(22, Account.id(s)!!.length)
        assertEquals(43, Account.auth(s)!!.length)
        assertNotEquals(Account.id(s), Account.id(s.copy(lanCode = "ABCD2345EFGJ")))
        assertNull(Account.id(s.copy(lanCode = "")))
        assertTrue(Regex("^[A-Za-z0-9_-]{22}$").matches(Account.device(s)))
        // The codes themselves never appear in what is sent.
        val body = Account.body(s, "device" to Account.device(s))!!
        assertTrue("7KXM" !in body && "ABCD2345" !in body)
    }

    /** The same hashes the delete page (site/delete.js) and the Worker's playTag work out: these values are shared with their tests. */
    @Test fun hashesMatchTheWebsiteAndTheServer() {
        val t = Settings(userId = "7kxm 2qpa 9rte", lanCode = "ABCD EFGH 2345")
        assertEquals("GaBE-8Xwy6UUnAU0G13U9g", Account.id(t))
        assertEquals("vDZ65y9GqGmo3MVaM2V5iFj9FVv1gdx9m83WKqgXq5s", Account.auth(t))
        assertEquals("sWOVB_G3P9_jJ18aaBmBhx7pkvx3Go_itP-o2T0wApM", Account.playTag(t))
        val p = t.copy(lanPin = " 4821 ")
        assertEquals("ez2X-cpsQpVkhlUA10Ct5A", Account.id(p))
        assertEquals("XsdHxHcRVNkaOOr86kpq8k0_vPEjkn_uF8Ju4iUu_UY", Account.auth(p))
    }

    @Test fun noPassMeansFreeOnlyForPasses() {
        assertNull(Account.keyAfter("", null))
        assertNull(Account.keyAfter("not a key", null))
        assertNull(Account.keyAfter("", "QD1.bad.bad"))
    }

    @Test fun asksRoundTrip() {
        val shown = Link.Shown(Link.start(gives = false))
        val code = Link.parse(shown.session.url)
        assertNotNull(code)
        assertEquals(false, code.gives)
        val scanner = Link.Scanner(code)
        val box = scanner.give(Link.Payload("7KXM2QPA9RTE", "ABCD2345EFGH", "Nova"))
        assertTrue("7KXM" !in box)
        assertEquals(Link.Payload("7KXM2QPA9RTE", "ABCD2345EFGH", "Nova"), shown.receive(box))
    }

    @Test fun givesRoundTripWithMatchingCheckCodes() {
        val shown = Link.Shown(Link.start(gives = true))
        val scanner = Link.Scanner(Link.parse("Open https://quadoai.com/link#" + shown.session.url.substringAfter('#'))!!)
        val (name, check) = shown.hello(scanner.hello("Pixel 9"))!!
        assertEquals("Pixel 9", name)
        assertEquals(scanner.check, check)
        val got = scanner.receive(shown.give(Link.Payload("7KXM2QPA9RTE", "ABCD2345EFGH", "")))
        assertEquals("ABCD2345EFGH", got?.passcode)
    }

    @Test fun aStrangerCantOpenTheBox() {
        val shown = Link.Shown(Link.start(gives = false))
        val box = Link.Scanner(Link.parse(shown.session.url)!!).give(Link.Payload("7KXM2QPA9RTE", "ABCD2345EFGH", ""))
        val other = Link.Shown(Link.start(gives = false))
        assertNull(other.receive(box))
        assertNull(Link.parse("https://quadoai.com/link#1xBAD"))
    }

    /** The sync password (2026-11-28) is part of the secret: same codes, different account; and a QR link carries it. */
    @Test fun syncPasswordMakesItsOwnAccountAndTravelsByQr() {
        val withPin = s.copy(lanPin = "correct horse")
        assertNotEquals(Account.id(s), Account.id(withPin))
        assertNotEquals(Account.auth(s), Account.auth(withPin))
        assertNotEquals(Account.id(withPin), Account.id(s.copy(lanPin = "correct house")))
        val shown = Link.Shown(Link.start(gives = false))
        val scanner = Link.Scanner(Link.parse(shown.session.url)!!)
        val got = shown.receive(scanner.give(Link.Payload(s.userId, s.lanCode, "Ada", "correct horse")))!!
        assertEquals("correct horse", got.pin)
        assertEquals("", shown.receive(Link.Scanner(Link.parse(shown.session.url)!!).give(Link.Payload(s.userId, s.lanCode, "Ada")))!!.pin)
    }

    /** Linked devices: a name sealed by one device opens on another with the same codes, and nowhere else. */
    @Test fun deviceNamesOpenOnlyForTheAccount() {
        val sealed = Account.sealName(s, "Ada's laptop")!!
        assertTrue(Regex("^[A-Za-z0-9_.:-]+$").matches(sealed) && "laptop" !in sealed)
        assertEquals("Ada's laptop", Account.openName(s.copy(deviceId = "OTHER"), sealed))
        assertNull(Account.openName(s.copy(lanCode = "ABCD2345EFGJ"), sealed))
        assertNull(Account.openName(s.copy(lanPin = "a password"), sealed))
    }
}
