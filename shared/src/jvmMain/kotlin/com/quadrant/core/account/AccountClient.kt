package com.quadrant.core.account

import com.quadrant.core.data.Settings
import com.quadrant.core.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The phone's and the computer's side of Quado accounts (7.9): one blocking call each, run them off
 * the main thread. Every call sends only the hashes [Account] makes, never the codes.
 */
object AccountClient {
    class Reply(val code: Int, val body: String, val version: String? = null) {
        val ok get() = code in 200..299
        fun json(): JSONObject = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
    }

    /** Where calls go: always [Account.SERVER] in the apps; tests point it at a stand in. */
    internal var server: String = Account.SERVER

    private fun call(method: String, path: String, body: String? = null, headers: Map<String, String> = emptyMap(), timeoutSeconds: Int = 20): Reply {
        val c = URL(server + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 12_000
            c.readTimeout = timeoutSeconds * 1000
            c.setRequestProperty("User-Agent", "Quado")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.encodeToByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: ""
            return Reply(code, text, c.getHeaderField("x-quado-version"))
        } finally {
            c.disconnect()
        }
    }

    class CheckIn(val lease: String?, val plan: String, val devices: Int, val reason: String, val limit: Int = 10)

    /** What this device is called in the owner's Linked devices list: its own name, or what it is. */
    fun deviceLabel(s: Settings): String = s.deviceName.ifBlank {
        val os = System.getProperty("os.name").orEmpty()
        when {
            System.getProperty("java.vendor").orEmpty().contains("Android", true) -> "Android phone"
            os.startsWith("Windows") -> "Windows computer"
            os.startsWith("Mac") -> "Mac"
            else -> "Linux computer"
        }
    }

    fun checkIn(s: Settings): Result<CheckIn> = runCatching {
        val body = Account.body(s, "device" to Account.device(s), "name" to Account.sealName(s, deviceLabel(s))) ?: error("no account yet")
        val r = call("POST", "/v1/lease", body)
        if (!r.ok) error("check in failed (${r.code})")
        val o = r.json()
        CheckIn(o.optString("lease").ifBlank { null }?.takeIf { it != "null" }, o.optString("plan", "free"), o.optInt("devices", 0), o.optString("reason"), o.optInt("limit", 10))
    }

    /** claimed, unknown (a key we didn't sell: keep it), revoked (refunded), elsewhere (on another account). */
    fun claim(s: Settings, key: String): Result<String> = runCatching {
        val r = call("POST", "/v1/claim", Account.body(s, "key" to key) ?: error("no account yet"))
        if (!r.ok) error("claim failed (${r.code})")
        val o = r.json()
        if (o.optBoolean("claimed")) "claimed" else o.optString("reason", "unknown")
    }

    /** The Polar checkout page for this account; the plan arrives at the next check in. */
    fun checkout(s: Settings, plan: String, term: String): Result<String> = runCatching {
        val r = call("POST", "/v1/checkout", Account.body(s, "plan" to plan, "term" to term) ?: error("no account yet"))
        r.json().optString("url").ifBlank { error("checkout failed (${r.code})") }
    }

    /** A new passcode makes a new account hash: this moves what was paid for across. */
    fun rekey(old: Settings, new: Settings): Result<Unit> = runCatching {
        val to = Account.id(new) ?: error("no new account")
        val toAuth = Account.auth(new) ?: error("no new account")
        val r = call("POST", "/v1/rekey", Account.body(old, "to" to to, "toAuth" to toAuth) ?: error("no old account"))
        if (!r.ok && r.code != 401) error("rekey failed (${r.code})")
    }

    /**
     * Joining another account (QR or typed codes): what this device's account paid for moves to the
     * joined one, or the plan would be stranded on an account no device uses any more. Only when the
     * device holds a pass, so a device with no plan still never talks to us.
     */
    fun carryPlan(old: Settings, new: Settings): Result<Unit> =
        if (Account.isLease(old.licenceKey) && Account.id(old) != null && Account.id(old) != Account.id(new)) runCatching {
            // "join": the server leaves the old account alone while other devices still use it (2026-11-28).
            val r = call("POST", "/v1/rekey", Account.body(old, "to" to Account.id(new)!!, "toAuth" to Account.auth(new)!!, "join" to true, "device" to Account.device(old)) ?: error("no old account"))
            if (!r.ok && r.code != 401) error("rekey failed (${r.code})")
        }
        else Result.success(Unit)

    /** 14 days of Ultra, no card and no email: "started", "used" (this account or device had one) or "paid". */
    fun trial(s: Settings, systemId: String? = null): Result<String> = runCatching {
        val r = call("POST", "/v1/trial", Account.body(s, "device" to Account.trialDevice(s, systemId)) ?: error("Make a sync passcode first (Settings, Sync)."))
        if (!r.ok) error("trial failed (${r.code})")
        val o = r.json()
        if (o.optBoolean("started")) "started" else o.optString("reason", "used")
    }

    /** A code to a school address: "sent", "school" (not a school address) or "busy". */
    fun studentStart(email: String): Result<String> = runCatching {
        val r = call("POST", "/v1/student", JSONObject().put("email", email.trim()).toString())
        if (!r.ok) error(r.json().optString("error", "student check failed (${r.code})"))
        val o = r.json()
        if (o.optBoolean("sent")) "sent" else o.optString("reason", "school")
    }

    /** The code from the school email: the account gets the student price for a year. */
    fun studentConfirm(s: Settings, email: String, code: String): Result<Unit> = runCatching {
        val r = call("POST", "/v1/student/confirm", Account.body(s, "email" to email.trim(), "code" to code.trim()) ?: error("no account yet"))
        if (!r.ok) error(r.json().optString("error", "student check failed (${r.code})"))
    }

    /**
     * Deletes the account on the server (7.20.1): its devices, what it paid for, the sealed sync file.
     * Everything on this device stays. The caller then gives the device fresh codes with sync off.
     */
    fun deleteAccount(s: Settings): Result<Unit> = runCatching {
        val r = call("POST", "/v1/account/delete", Account.body(s) ?: error("no account yet"))
        // 401: the server has no such account (this device never talked to it), so there is nothing to delete.
        if (!r.ok && r.code != 401) error("delete failed (${r.code})")
    }

    /**
     * A Google Play purchase (7.20.1): the server asks Google about [token], puts the plan on this
     * account and acknowledges it. The plan's pass then arrives with the next check in.
     */
    fun play(s: Settings, token: String): Result<String> = runCatching {
        val r = call("POST", "/v1/play", Account.body(s, "token" to token) ?: error("no account yet"), timeoutSeconds = 30)
        if (!r.ok) error("play failed (${r.code})")
        r.json().optString("plan", "free")
    }

    /** One device on the account, as the owner sees it in Linked devices. */
    class LinkedDevice(val id: String, val name: String, val lastDay: Int, val mine: Boolean)

    fun devices(s: Settings): Result<List<LinkedDevice>> = runCatching {
        val r = call("POST", "/v1/devices", Account.body(s) ?: error("no account yet"))
        if (!r.ok) error("devices failed (${r.code})")
        val a = r.json().optJSONArray("devices") ?: com.quadrant.core.json.JSONArray()
        val me = Account.device(s)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            val id = o.optString("device")
            LinkedDevice(id, Account.openName(s, o.optString("name")) ?: if (id == me) deviceLabel(s) else "A device", o.optInt("last"), id == me)
        }
    }

    /** Unlinks [device]: it gets no plan and can't sync. A new passcode afterwards locks it out fully. */
    fun unlink(s: Settings, device: String): Result<Unit> = runCatching {
        val r = call("POST", "/v1/devices/unlink", Account.body(s, "device" to device) ?: error("no account yet"))
        if (!r.ok) error("unlink failed (${r.code})")
    }

    /**
     * This device linked again (2026-11-28): takes it off the account's unlinked list, so a device once
     * unlinked syncs after a fresh QR code or typed codes. Called by [join] on both apps.
     */
    fun relink(s: Settings): Result<Unit> = runCatching {
        val r = call("POST", "/v1/devices/relink", Account.body(s, "device" to Account.device(s)) ?: error("no account yet"))
        // 401: the server hasn't met this account yet (its devices never checked in), so nothing to clear.
        if (!r.ok && r.code != 401) error("relink failed (${r.code})")
    }

    /** [relink] with two more tries, for the moment a link lands on a weak connection. */
    fun relinkSurely(s: Settings): Result<Unit> {
        var last = relink(s)
        repeat(2) { if (last.isSuccess) return last; Thread.sleep(1500); last = relink(s) }
        return last
    }

    fun restore(email: String): Result<Unit> = runCatching {
        val r = call("POST", "/v1/restore", JSONObject().put("email", email.trim()).toString())
        if (!r.ok) error("restore failed (${r.code})")
    }

    /** How many purchases came back, or the server's reason when the code is wrong or old. */
    fun restoreConfirm(s: Settings, email: String, code: String): Result<Int> = runCatching {
        val r = call("POST", "/v1/restore/confirm", Account.body(s, "email" to email.trim(), "code" to code.trim()) ?: error("no account yet"))
        if (!r.ok) error(r.json().optString("error", "restore failed (${r.code})"))
        r.json().optInt("restored", 0)
    }

    fun linkPost(channel: String, slot: String, box: String): Result<Boolean> = runCatching {
        val r = call("POST", "/v1/link/$channel/$slot", box)
        when {
            r.ok -> true
            r.code == 409 -> false
            else -> error("link failed (${r.code})")
        }
    }

    /** The waiting box, or null while there is none yet. */
    fun linkGet(channel: String, slot: String): Result<String?> = runCatching {
        val r = call("GET", "/v1/link/$channel/$slot")
        when {
            r.ok -> r.body
            r.code == 404 -> null
            else -> error("link failed (${r.code})")
        }
    }

    /* ---------- the sealed sync file (7.9) ---------- */

    /** The server's copy of a sync file and its version, or a null body when there is none yet. */
    class SyncFile(val body: String?, val version: String?)

    /** A write that lost a race: another device wrote first, so merge with theirs and go again. */
    class SyncChanged : Exception("Another device synced at the same moment.")

    private fun syncHeaders(s: Settings): Map<String, String> {
        val id = Account.id(s) ?: error("Make a sync passcode first (Settings, Sync).")
        val auth = Account.auth(s) ?: error("Make a sync passcode first (Settings, Sync).")
        // The device (a hash, as check ins send it) so the server can keep to the plan's device count.
        return mapOf("x-quado-account" to id, "x-quado-auth" to auth, "x-quado-device" to Account.device(s))
    }

    private fun syncError(r: Reply): Nothing = throw java.io.IOException(when {
        r.code == 403 && r.json().optString("error") == "unlinked" -> "This device was unlinked from your Quado account. Link it again with a QR code to sync."
        r.code == 403 && r.json().optString("error").startsWith("devices:") -> r.json().optString("error").removePrefix("devices:").let { n ->
            "This account already syncs $n devices, the most its plan allows. Plus syncs 5 and Ultra 10, or unlink a device you stopped using."
        }
        else -> when (r.code) {
        401 -> "The server didn't know this User ID and passcode. Open Quado on a device that syncs and check they match."
        402 -> "The server wouldn't take this sync for your plan. Check Settings, Plan."
        413 -> "Too much to sync in one file. Empty the trash, then try again."
        503 -> "Syncing through Quado isn't open yet. Try again later."
        else -> "The server answered ${r.code}."
        }
    })

    fun syncGet(s: Settings, name: String, timeoutSeconds: Int = 20): SyncFile {
        val r = call("GET", "/v1/sync/$name", headers = syncHeaders(s), timeoutSeconds = timeoutSeconds)
        return when {
            r.ok -> SyncFile(r.body, r.version)
            r.code == 404 -> SyncFile(null, null)
            else -> syncError(r)
        }
    }

    /**
     * Writes the sealed file. [after] is the version this device merged with (null: there was none),
     * so a write that crossed another device's throws [SyncChanged] instead of overwriting it.
     * A typed key (a gift, a tester's) rides along as proof of a plan the account didn't buy.
     */
    fun syncPut(s: Settings, name: String, body: String, after: String?, timeoutSeconds: Int = 20): String? {
        val h = syncHeaders(s).toMutableMap()
        h["x-quado-if"] = after ?: "none"
        s.licenceKey.trim().takeIf { it.isNotBlank() && !Account.isLease(it) }?.let { h["x-quado-key"] = it }
        val r = call("PUT", "/v1/sync/$name", body, h, timeoutSeconds)
        if (r.code == 412) throw SyncChanged()
        if (!r.ok) syncError(r)
        return r.version
    }

    /**
     * True when the server's file is still [version], the one this device last merged with: the
     * 30 second check (2026-11-28) asks this first, so a quiet minute costs a head, not a round.
     */
    fun syncSame(s: Settings, name: String, version: String): Boolean {
        val h = syncHeaders(s).toMutableMap(); h["x-quado-since"] = version
        val r = call("GET", "/v1/sync/$name", headers = h, timeoutSeconds = 12)
        if (r.code == 304) return true
        if (r.ok || r.code == 404) return false
        syncError(r)
    }

    /** Removes this account's file from the server. Devices keep everything they hold. */
    fun syncDelete(s: Settings, name: String): Result<Unit> = runCatching {
        val r = call("DELETE", "/v1/sync/$name", headers = syncHeaders(s))
        if (!r.ok && r.code != 404) syncError(r)
    }

    /**
     * [verified]: a new [Settings.keyVerified] (null leaves it). [pending]: a new [Settings.pendingKey] (null leaves it,
     * "" clears it). [offline]: the server couldn't be reached, so the caller applies [Account.needsOnlineCheck].
     */
    class Outcome(val key: String?, val message: String?, val unlinked: Boolean = false, val verified: String? = null, val pending: String? = null, val offline: Boolean = false)

    /**
     * One check in, the whole decision: offers a typed key to the account first (once per run),
     * then asks for this account's pass. [Outcome.key] is the key to store (null: leave it), and
     * [Outcome.message] what to tell the person, if anything.
     */
    fun refresh(s: Settings, tryClaim: Boolean): Outcome {
        var current = s.licenceKey.trim()
        var message: String? = null
        var forced = false
        var verified: String? = null
        var pending: String? = null
        // A key set aside while offline (7.21.2) is offered again first, every time, until it's decided.
        val parked = s.pendingKey.trim()
        val fromPending = current.isBlank() && parked.isNotBlank()
        val candidate = if (fromPending) parked else current
        if ((tryClaim || fromPending) && Account.claimable(candidate)) {
            when (claim(s, candidate).getOrNull()) {
                // Ours now: the account's pass replaces it below, counted against the plan's devices.
                "claimed" -> { forced = true; if (fromPending) pending = "" }
                // A key we didn't sell (a gift, a tester's): confirmed for this device and kept.
                "unknown" -> { verified = Account.keyTag(candidate); if (fromPending) { current = candidate; pending = "" } }
                "revoked" -> { current = ""; pending = ""; message = "That key was refunded, so it no longer unlocks Quado" }
                // Another account's key is taken off (7.21.2, closing key sharing): link this device to that account instead.
                "elsewhere" -> { current = ""; pending = ""; message = "That key belongs to another Quado account, so it was taken off this device. Link this device to that account with a QR code (Settings, Sync), or write to ask@quadoai.com" }
                null -> return Outcome(null, null, offline = true)
                else -> {}
            }
        }
        val c = checkIn(s).getOrElse { return Outcome(if (current != s.licenceKey.trim()) current else null, message, verified = verified, pending = pending, offline = true) }
        // Unlinked by the owner on another device: this one leaves the account, keeping what it holds.
        if (c.reason == "unlinked") return Outcome(if (current.isNotBlank() && Account.isLease(current)) "" else null,
            "This device was unlinked from your Quado account. What's here stays; link it again with a QR code to sync", unlinked = true, pending = pending)
        if (c.reason == "devices") message = "Your account is on ${c.devices} devices, the most your plan allows (${c.limit}). Plus allows 5 and Ultra 10. A device you stop using drops off after 45 days"
        val next = when {
            forced && c.lease != null -> c.lease
            else -> Account.keyAfter(current, c.lease) ?: current.takeIf { it != s.licenceKey.trim() }
        }
        return Outcome(next, message, verified = verified, pending = pending)
    }
}
