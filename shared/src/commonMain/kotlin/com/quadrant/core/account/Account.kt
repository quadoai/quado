package com.quadrant.core.account

import com.quadrant.core.crypto.Crypto
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Settings
import com.quadrant.core.json.JSONObject
import com.quadrant.core.licence.Keys
import com.quadrant.core.sync.Identity
import kotlin.io.encoding.Base64

/**
 * Quado accounts (7.9), Signal style. The account is the User ID and sync passcode every device
 * already shares ([Identity]); nothing new to remember and no email. The server
 * (keys-worker/src/account.ts) never sees either code: a device sends [id], a hash of them, and
 * [auth], a second hash that proves it holds them. What the server keeps: that hash of [auth],
 * a hashed id and last day per device, what the account paid for and until when, and the sealed
 * sync file. Paid plans arrive as short passes in the usual key format ([LEASE_HOLDER] keys), so
 * [Keys.planOf] decides the plan exactly as before, offline included.
 */
object Account {
    const val SERVER = "https://keys.quadoai.com"

    /** The holder name on every pass the server hands out. */
    const val LEASE_HOLDER = "Quado account"

    private val url64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    internal fun b64(bytes: ByteArray): String = url64.encode(bytes)
    internal fun unb64(text: String): ByteArray = url64.decode(text)
    private fun hash(text: String) = Crypto.sha256(text.encodeToByteArray())

    /** The account as the server knows it (22 characters), or null while there is no User ID and passcode. */
    fun id(settings: Settings): String? = Identity.secret(settings).ifBlank { null }?.let { b64(hash("quado-account|$it").copyOf(16)) }

    /** Proof of holding the codes (43 characters). The server keeps only a hash of this. */
    fun auth(settings: Settings): String? = Identity.secret(settings).ifBlank { null }?.let { b64(hash("quado-auth|$it")) }

    /** This install, as the server counts devices: a hash of the device id, nothing about the device. */
    fun device(settings: Settings): String = b64(hash("quado-device|${settings.deviceId}").copyOf(16))

    /**
     * What a Google Play purchase carries as its obfuscated account id (7.20.1): a hash of [id], so Google
     * never holds the id our server knows the account by (keys-worker/src/play.ts playTag works it out the same).
     */
    fun playTag(settings: Settings): String? = id(settings)?.let { b64(hash("quado-play|$it")) }

    fun isLease(key: String): Boolean = Keys.licenceOf(key)?.holder == LEASE_HOLDER

    // ---- device names, sealed (2026-11-28, Linked devices): the server keeps them but can't read them ----

    private fun nameKey(settings: Settings): ByteArray? = Identity.secret(settings).ifBlank { null }?.let { hash("quado-name|$it") }

    /** "1.<iv>.<sealed>" for the server to keep beside this device, or null with no account yet. */
    fun sealName(settings: Settings, name: String): String? {
        val key = nameKey(settings) ?: return null
        val iv = Crypto.randomBytes(12)
        return "1." + b64(iv) + "." + b64(Crypto.aesGcmSeal(key, iv, name.take(60).encodeToByteArray()))
    }

    /** The name another device on this account sealed, or null when it doesn't open. */
    fun openName(settings: Settings, sealed: String): String? = runCatching {
        val (v, iv, ct) = sealed.split('.').takeIf { it.size == 3 } ?: return null
        if (v != "1") return null
        Crypto.aesGcmOpen(nameKey(settings) ?: return null, unb64(iv), unb64(ct)).decodeToString()
    }.getOrNull()

    /** The body of a sign in: account and auth, plus whatever else the call needs. */
    fun body(settings: Settings, vararg extra: Pair<String, Any?>): String? {
        val id = id(settings) ?: return null
        val auth = auth(settings) ?: return null
        return JSONObject().put("account", id).put("auth", auth).also { o -> extra.forEach { (k, v) -> o.put(k, v) } }.toString()
    }

    /**
     * What the stored key becomes after a check in answered with [lease] (null: nothing paid for).
     * Returns null to leave it alone. A typed key the server didn't sell (a gift, a tester's) is
     * kept unless the account's plan is higher; a pass simply replaces a pass.
     */
    fun keyAfter(current: String, lease: String?): String? {
        val currentPlan = Keys.planOf(current)
        val typed = current.isNotBlank() && !isLease(current) && currentPlan != Plan.FREE
        if (lease == null) return if (current.isNotBlank() && isLease(current)) "" else null
        if (Keys.licenceOf(lease) == null) return null
        if (typed && currentPlan.ordinal >= Keys.planOf(lease).ordinal) return null
        return if (lease == current) null else lease
    }

    /** A typed key that is worth offering to the server to join the account (one it may have sold). */
    /** A typed key the server should see: every real key that isn't a pass, gifts and never ending keys too (7.21.2). */
    fun claimable(current: String): Boolean = current.isNotBlank() && !isLease(current) && Keys.licenceOf(current) != null

    /**
     * Days a typed paid key works before the server has confirmed it once for this account (7.21.2, closing key
     * sharing). Counted from the key's own issue day, so clearing the app or reinstalling can't restart it: a key
     * posted online works offline for at most its first week, and online it either becomes this account's pass
     * (counted against its devices) or, being another account's, is taken off.
     */
    const val OFFLINE_GRACE_DAYS = 7

    /** What this device keeps to remember that [key] was confirmed for it (a hash; the key itself stays in the key field). */
    fun keyTag(key: String): String = b64(hash("quado-key|${key.trim()}").copyOf(12))

    /** True when [key] is a paid key this device must confirm online before it may unlock anything more. */
    fun needsOnlineCheck(key: String, verified: String, todayEpochDay: Long): Boolean {
        val k = key.trim()
        if (k.isBlank() || isLease(k)) return false
        val l = Keys.licenceOf(k) ?: return false
        if (l.tier == Plan.FREE) return false
        return keyTag(k) != verified && todayEpochDay > l.issued + OFFLINE_GRACE_DAYS
    }

    /**
     * The device a free trial is counted on (7.21.2): a hash of an id the system keeps across reinstalls (Android's
     * ANDROID_ID, the computer's machine id), so wiping the app can't start the trial again. Falls back to [device].
     */
    fun trialDevice(settings: Settings, systemId: String?): String =
        systemId?.trim()?.takeIf { it.length >= 8 }?.let { b64(hash("quado-hw|$it").copyOf(16)) } ?: device(settings)
}

/**
 * Linking a device by QR (7.9), as Signal links a computer: the device showing the code makes a
 * one time key pair and a mailbox name, and the code holds only those, so a photo of it gives
 * nobody the account. The two devices agree a key (ECDH P-256) and the account travels sealed
 * (AES-GCM) through the server's mailbox, which keeps it 15 minutes at most and hands it out once.
 *
 * Two ways round, picked by who shows the code:
 * - **asks**: a new device shows it; a device already on the account opens it and sends the account.
 * - **gives**: a device on the account shows it (a computer, which has no camera); the new device
 *   opens it and says hello, the person allows it on the first device, which then sends the account.
 * The QR is a link, https://quadoai.com/link#…, so the phone's own camera opens Quado: no camera
 * permission in the app.
 */
object Link {
    const val BASE = "https://quadoai.com/link#"

    class Session(val gives: Boolean, val channel: String, val privateKey: ByteArray, val publicKey: ByteArray) {
        val url: String get() = BASE + "1" + (if (gives) "g" else "a") + channel + "." + Account.b64(publicKey)
    }

    data class Code(val gives: Boolean, val channel: String, val publicKey: ByteArray)

    /** What travels sealed: the two codes, the sync password if one is set, and the first name for a greeting. */
    data class Payload(val userId: String, val passcode: String, val name: String, val pin: String = "")

    fun start(gives: Boolean): Session {
        val (priv, pub) = Crypto.ecdhP256KeyPair()
        return Session(gives, Account.b64(Crypto.randomBytes(16)), priv, pub)
    }

    /** Reads a link code from a scanned or opened URL (the part after # is enough). */
    fun parse(text: String): Code? = runCatching {
        val frag = text.substringAfter('#', text).trim()
        if (frag.length < 3 || frag[0] != '1' || frag[1] !in "ag") return null
        val (channel, pub) = frag.substring(2).split('.').takeIf { it.size == 2 } ?: return null
        val key = Account.unb64(pub)
        if (channel.length != 22 || key.size != 65) return null
        Code(frag[1] == 'g', channel, key)
    }.getOrNull()

    /** The box key: the shared secret, bound to both public halves, the showing device's first. */
    private fun boxKey(privateKey: ByteArray, peer: ByteArray, shownPub: ByteArray, scannerPub: ByteArray): ByteArray =
        Crypto.sha256(Crypto.ecdhP256Shared(privateKey, peer) + "quado-link-v1".encodeToByteArray() + shownPub + scannerPub)

    /** Four digits both screens show, so the person can see they are linking the device they meant to. */
    fun checkCode(privateKey: ByteArray, peer: ByteArray, shownPub: ByteArray, scannerPub: ByteArray): String {
        val k = Crypto.sha256(boxKey(privateKey, peer, shownPub, scannerPub) + "check".encodeToByteArray())
        val n = ((k[0].toInt() and 0xFF) shl 8 or (k[1].toInt() and 0xFF)) % 10000
        return n.toString().padStart(4, '0')
    }

    private fun seal(key: ByteArray, plain: String, scannerPub: ByteArray?): String {
        val iv = Crypto.randomBytes(12)
        val ct = Crypto.aesGcmSeal(key, iv, plain.encodeToByteArray())
        return JSONObject().also { o -> scannerPub?.let { o.put("pub", Account.b64(it)) } }
            .put("iv", Account.b64(iv)).put("ct", Account.b64(ct)).toString()
    }

    private fun open(key: ByteArray, box: JSONObject): String =
        Crypto.aesGcmOpen(key, Account.unb64(box.getString("iv")), Account.unb64(box.getString("ct"))).decodeToString()

    private fun payloadJson(p: Payload) = JSONObject().put("u", p.userId).put("p", p.passcode).put("n", p.name).also { if (p.pin.isNotBlank()) it.put("s", p.pin) }.toString()
    private fun payloadOf(text: String): Payload? = runCatching {
        val o = JSONObject(text)
        Payload(Identity.normalise(o.getString("u")), Identity.normalise(o.getString("p")), o.optString("n"), o.optString("s")).takeIf { Identity.valid(it.userId) && Identity.valid(it.passcode) }
    }.getOrNull()

    /** The scanning device's side. It makes its own key pair once per code it opens. */
    class Scanner(val code: Code) {
        private val pair = Crypto.ecdhP256KeyPair()
        private val key = boxKey(pair.first, code.publicKey, code.publicKey, pair.second)
        val check: String = checkCode(pair.first, code.publicKey, code.publicKey, pair.second)

        /** asks: the box carrying this account to the new device. */
        fun give(p: Payload): String = seal(key, payloadJson(p), pair.second)

        /** gives: the hello, carrying this device's name sealed. */
        fun hello(deviceName: String): String = seal(key, JSONObject().put("d", deviceName.take(60)).toString(), pair.second)

        /** gives: the account, once the other device allowed it. */
        fun receive(box: String): Payload? = runCatching { payloadOf(open(key, JSONObject(box))) }.getOrNull()
    }

    /** The showing device's side. */
    class Shown(val session: Session) {
        private var scannerPub: ByteArray? = null

        /** asks: the account a device on it sent. */
        fun receive(box: String): Payload? = runCatching {
            val o = JSONObject(box)
            val peer = Account.unb64(o.getString("pub"))
            payloadOf(open(boxKey(session.privateKey, peer, session.publicKey, peer), o))
        }.getOrNull()

        /** gives: who said hello (its name) and the check code; null when it doesn't open. */
        fun hello(box: String): Pair<String, String>? = runCatching {
            val o = JSONObject(box)
            val peer = Account.unb64(o.getString("pub"))
            val name = JSONObject(open(boxKey(session.privateKey, peer, session.publicKey, peer), o)).optString("d").ifBlank { "A device" }
            scannerPub = peer
            name to checkCode(session.privateKey, peer, session.publicKey, peer)
        }.getOrNull()

        /** gives: the account for the device that said hello, once the person allowed it. */
        fun give(p: Payload): String {
            val peer = scannerPub ?: error("no hello yet")
            return seal(boxKey(session.privateKey, peer, session.publicKey, peer), payloadJson(p), null)
        }
    }
}
