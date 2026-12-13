package com.quadrant.core.sync

import com.quadrant.core.account.AccountClient
import com.quadrant.core.data.Content
import com.quadrant.core.data.Settings

/**
 * The account's sealed file on Quado's server, as a [Remote] (7.9). It remembers the version it
 * read, so its write only lands if nobody wrote in between ([AccountClient.SyncChanged]).
 */
class CloudRemote(private val settings: Settings) : Remote {
    var version: String? = null
        private set
    private var readOnce = false
    /** Set when the write lost a race; the round is run again with a fresh read. */
    var changed = false
        private set

    override fun read(name: String): String? {
        val f = AccountClient.syncGet(settings, name, settings.syncTimeoutSeconds.coerceAtLeast(12))
        version = f.version
        readOnce = true
        return f.body
    }

    override fun write(name: String, body: String) {
        check(readOnce) { "read before write" }
        try {
            version = AccountClient.syncPut(settings, name, body, version, settings.syncTimeoutSeconds.coerceAtLeast(20)) ?: version
        } catch (e: AccountClient.SyncChanged) {
            changed = true
            throw e
        }
    }

    override fun check(): Result<Unit> = runCatching {
        Cloud.blocked(settings)?.let { throw SyncException(it) }
        read(Sync.FILE)
        Unit
    }
}

/** One server round for either kind, the same on the phone and the computer. Call it off the main thread. */
object CloudSync {
    private const val TRIES = 3
    /** Per account and device: the file version the last good round ended on (a failed round forgets it). */
    private val ended = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * The 30 second check (2026-11-28): null when the server's file hasn't moved since this device's
     * last good round, so nothing is downloaded, opened or written; otherwise a full [round]. A change
     * made here runs its own round, so skipping only skips what another device didn't send.
     */
    suspend fun quiet(content: Content, s: Settings, deviceId: String): Sync.Outcome? {
        val id = com.quadrant.core.account.Account.id(s)?.let { "$it|$deviceId" }
        val known = id?.let { ended[it] }
        if (known != null && Cloud.picked(s) && Cloud.serverBlocked(s) == null &&
            runCatching { AccountClient.syncSame(s, Sync.FILE, known) }.getOrDefault(false)) return null
        return round(content, s, deviceId)
    }

    fun remoteFor(s: Settings): Remote =
        if (Cloud.picked(s)) CloudRemote(s)
        else WebDavRemote(s.syncUrl, s.syncUser, s.syncPassword, s.syncFolder, s.syncTimeoutSeconds)

    suspend fun round(content: Content, s: Settings, deviceId: String): Sync.Outcome = round(content, s, deviceId, paid = false)

    /** [paid] skips the plan check, for tests only: a real Plus key can't be minted in one. */
    internal suspend fun round(content: Content, s: Settings, deviceId: String, paid: Boolean): Sync.Outcome {
        val blocked = if (paid) "Sync is off.".takeIf { !s.syncEnabled } else Cloud.serverBlocked(s)
        if (blocked != null) return Sync.Outcome(false, blocked)
        val seal = Identity.secret(s)
        if (!Cloud.picked(s)) return Sync.run(content, remoteFor(s), deviceId, seal, s)
        // Each try merges what is here with the newest file; a lost race only means one more merge.
        var outcome = Sync.Outcome(false, "Sync didn't finish.")
        val id = com.quadrant.core.account.Account.id(s)?.let { "$it|$deviceId" }
        repeat(TRIES) {
            val remote = CloudRemote(s)
            outcome = Sync.run(content, remote, deviceId, seal, s)
            if (!remote.changed) {
                if (id != null) { val v = remote.version; if (outcome.ok && v != null) ended[id] = v else ended.remove(id) }
                return outcome
            }
        }
        id?.let { ended.remove(it) }
        return outcome
    }

    /** Takes this account's file off the server; every device keeps what it has. */
    fun forget(s: Settings): Result<Unit> = AccountClient.syncDelete(s, Sync.FILE)
}
