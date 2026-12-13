package com.quadrant.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportMailTest {
    @Test fun replyIsQuotedAndEncoded() {
        val m = reportMail("Moved “Gym” to 7 & done?")
        assertTrue(m.startsWith("mailto:ask@quadoai.com?subject=Reporting%20a%20Quado%20reply&body="), m)
        assertTrue("%26" in m && "%E2%80%9C" in m && " " !in m, m)
        val body = java.net.URLDecoder.decode(m.substringAfter("&body=").replace("+", "%2B"), "UTF-8")
        assertTrue("Moved “Gym” to 7 & done?" in body, body)
        assertEquals(1, Regex("""\?""").findAll(m.substringBefore("&body=")).count())
    }
}
