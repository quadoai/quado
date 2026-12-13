package com.quadrant.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebPriceTest {
    /** The plans of 2026-11-27: whole dollars, a third off a year, under every competitor checked. */
    @Test fun pricesAreWholeDollarsAndUnderCompetitors() {
        assertEquals(listOf(600, 4800, 500, 4000), with(Plan.PLUS) { listOf(monthlyCents, yearlyCents, webMonthlyCents, webYearlyCents) })
        assertEquals(listOf(900, 7200, 700, 5600), with(Plan.ULTRA) { listOf(monthlyCents, yearlyCents, webMonthlyCents, webYearlyCents) })
        Plan.entries.forEach { p -> listOf(p.monthlyCents, p.yearlyCents, p.webMonthlyCents, p.webYearlyCents).forEach { assertEquals(0, it % 100, "$p: whole dollars") } }
        assertEquals(33, Plan.PLUS.yearlySavesPercent); assertEquals(33, Plan.ULTRA.yearlySavesPercent)
        assertEquals(33, Plan.PLUS.webYearlySavesPercent); assertEquals(33, Plan.ULTRA.webYearlySavesPercent)
        // Todoist Pro $7 a month or $60 a year, TickTick $49.99 a year; Craft $9.99, Obsidian Sync Plus $10.
        assertTrue(Plan.PLUS.monthlyCents < 700 && Plan.PLUS.yearlyCents < 4999)
        assertTrue(Plan.ULTRA.monthlyCents < 999)
    }

    @Test fun plansGrowByDevicesAndLimits() {
        assertEquals(listOf(2, 5, 10), Plan.entries.map { it.devices })
        assertTrue(Plan.FREE.has(Feature.SYNC_CLOUD))
        // Plans sell abilities, never room (2026-12-05): no plan caps people's own things.
        assertTrue(Plan.entries.all { it.has(Feature.UNLIMITED) })
        assertTrue(!Plan.FREE.has(Feature.APP_LOCK) && !Plan.FREE.has(Feature.CALENDARS) && Plan.PLUS.has(Feature.CALENDARS) && Plan.PLUS.has(Feature.NOTE_LOCK) && Plan.PLUS.has(Feature.APP_LOCK) && !Plan.PLUS.has(Feature.VAULT) && Plan.ULTRA.has(Feature.VAULT))
        assertTrue(listOf(Feature.PROMISES, Feature.BREAKDOWN, Feature.MEETING_MEMORY).all { !Plan.FREE.has(it) && Plan.PLUS.has(it) })
        assertTrue(listOf(Feature.BACK_PLAN, Feature.WEEK_CHECK).all { !Plan.PLUS.has(it) && Plan.ULTRA.has(it) })
        assertTrue(Plan.ULTRA.has(Feature.SYNC_REMOTE) && !Plan.PLUS.has(Feature.SYNC_REMOTE))
    }
}
