package com.quadrant.core.sync

import com.quadrant.core.data.Feature
import com.quadrant.core.data.Settings
import com.quadrant.core.licence.Keys

/**
 * Sync through Quado (7.9): the same file [Sync] writes to a WebDAV folder, kept instead on
 * Quado's server under the account ([com.quadrant.core.account.Account]). It is sealed with the
 * User ID and passcode before it leaves ([Identity.secret]), so the server holds ciphertext only,
 * and the server refuses anything that isn't sealed. Every plan; the person's own WebDAV
 * server stays an Ultra choice.
 *
 * These are the rules both apps and the engine agree on; the jvm side (`CloudSync`) does the calls.
 */
object Cloud {
    /** Server rounds go to Quado rather than the person's own address. */
    fun picked(s: Settings): Boolean = s.syncCloud

    /** What stops a round through Quado, said for the person, or null when one can run. */
    fun blocked(s: Settings): String? = when {
        !Keys.planOf(s.licenceKey).has(Feature.SYNC_CLOUD) -> "This key's plan doesn't include syncing through Quado."
        Identity.secret(s).isBlank() -> "Make a sync passcode first (Settings, Sync)."
        else -> null
    }

    /** What stops a server round of either kind, or null when one can run. */
    fun serverBlocked(s: Settings): String? = when {
        !s.syncEnabled -> "Sync is off."
        picked(s) -> blocked(s)
        s.syncUrl.isBlank() -> "No server address yet."
        !Keys.planOf(s.licenceKey).has(Feature.SYNC_REMOTE) -> "Syncing through your own server comes with Ultra."
        else -> null
    }

    /** True when a server round would run: switched on, pointed somewhere, and the plan allows it. */
    fun serverReady(s: Settings): Boolean = serverBlocked(s) == null

    /** The feature the switch is gated on, for the glow and the plan card. */
    fun feature(s: Settings): Feature = if (picked(s)) Feature.SYNC_CLOUD else Feature.SYNC_REMOTE
}
