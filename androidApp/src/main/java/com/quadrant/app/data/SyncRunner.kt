package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.quadrant.core.data.Content
import com.quadrant.core.data.Settings
import com.quadrant.core.sync.Cloud
import com.quadrant.core.sync.CloudSync
import com.quadrant.core.sync.Sync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * When a sync happens on the phone, and what it does when it cannot.
 *
 * One round at a time, never on the main thread, and never at all unless the person has switched
 * it on and it has somewhere to go: Quado's server (sealed, Plus) or their own address (Ultra).
 * "WiFi only" is honoured here rather than in the engine, because only the phone knows what it is
 * connected to.
 */
object SyncRunner {
    private val lock = Mutex()

    /** True when a round would be pointless: nothing set up, no plan for it, or the wrong network. */
    fun blockedReason(context: Context, settings: Settings): String? =
        Cloud.serverBlocked(settings) ?: if (settings.syncWifiOnly && !onWifi(context)) "Waiting for WiFi." else null

    /**
     * [quiet] is the 30 second check: it skips everything when the server's file hasn't moved, and it
     * gives way to a round already running. Any other round waits its turn (2026-11-28 review: a change
     * that arrived mid round used to be dropped with "Already syncing").
     */
    suspend fun run(context: Context, repo: Repository, settings: Settings, force: Boolean = false, quiet: Boolean = false): Sync.Outcome {
        // Sync now skips the WiFi only wait, never the plan or the setup.
        val blocked = if (force) Cloud.serverBlocked(settings.copy(syncEnabled = true)) else blockedReason(context, settings)
        if (blocked != null) return Sync.Outcome(false, blocked)
        if (quiet && lock.isLocked) return Sync.Outcome(true, "")
        return lock.withLock {
            withContext(Dispatchers.IO) {
                val s = settings.copy(syncEnabled = true); val device = settings.deviceId.ifBlank { "this-device" }
                if (quiet) CloudSync.quiet(Content(repo.asStore()), s, device) ?: Sync.Outcome(true, "")
                else CloudSync.round(Content(repo.asStore()), s, device)
            }
        }
    }

    /** Just the reachability part, for the Test connection button. */
    suspend fun test(settings: Settings): Result<Unit> = withContext(Dispatchers.IO) {
        CloudSync.remoteFor(settings).check()
    }

    private fun onWifi(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }.getOrDefault(false)
}
