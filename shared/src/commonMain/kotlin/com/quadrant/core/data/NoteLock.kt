package com.quadrant.core.data

import com.quadrant.core.json.JSONObject
import com.quadrant.core.crypto.Crypto
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import com.quadrant.core.time.*

/**
 * Locked notes.
 *
 * Each locked note has a key of its own (256 bits, random). The title (when hidden), the words,
 * the captions and every attached file are sealed with it (AES-256-GCM), and the key itself is
 * kept only wrapped, in one of two ways:
 *  - [CODE]: by a key made from the note's passcode (PBKDF2, 210,000 rounds). The passcode is
 *    never stored; a wrong one simply fails to unwrap. Works on every device the note reaches.
 *  - [DEVICE]: by the device's own key ([DeviceKey]): the phone's hardware keystore behind the
 *    fingerprint, face or screen lock, or the computer's Quado password. Only that device can
 *    open it; anywhere else the note arrives sealed and stays that way.
 *
 * What is stored is always the sealed form: [guard] runs on every write of the notes list on
 * both platforms, so no path (the editor, Quado, sync, a restore) can put the words of a locked
 * note back on disk in the clear. While a note is open its key and words live in [Open], in
 * memory only, and leave again when the note closes.
 */
object NoteLock {
    const val CODE = "code"
    const val DEVICE = "device"

    /** Marks a sealed attachment file, so a file is never sealed twice. */
    internal val MAGIC = "QLK1".encodeToByteArray()
    private const val ROUNDS = 210_000
    private val b64 = BackupCrypto.b64

    /** The device's own key, for [DEVICE] locks. */
    interface DeviceKey {
        /** Stable for this install; tells a note locked here from one locked elsewhere. */
        val id: String
        /** "phone" or "computer", for the words shown on another device. */
        val where: String
        fun wrap(key: ByteArray): ByteArray
        fun unwrap(wrapped: ByteArray): ByteArray
    }

    /** What a locked note keeps sealed. */
    data class Plain(
        val title: String,
        val body: String,
        val captions: Map<String, String> = emptyMap(),
        val labels: Map<String, String> = emptyMap(),
    )

    /** A note that is open: its key and its words. Never written anywhere. */
    class Session(val key: ByteArray, @Volatile var plain: Plain)

    /** The parts of a sealed note that may be read without the key. */
    data class Envelope(
        val kind: String,
        val hideTitle: Boolean,
        val hint: String,
        val device: String,
        val where: String,
        internal val salt: ByteArray?,
        internal val wrapped: ByteArray,
        internal val data: ByteArray,
    )

    fun envelope(note: Note): Envelope? = runCatching {
        val o = JSONObject(note.sealed)
        Envelope(
            kind = o.getString("kind"),
            hideTitle = o.optBoolean("hideTitle"),
            hint = o.optString("hint"),
            device = o.optString("device"),
            where = o.optString("where"),
            salt = o.optString("salt").takeIf { it.isNotEmpty() }?.let { b64.decode(it) },
            wrapped = b64.decode(o.getString("wrapped")),
            data = b64.decode(o.getString("data")),
        )
    }.getOrNull()

    private fun encode(e: Envelope): String = JSONObject().apply {
        put("v", 1); put("kind", e.kind); put("hideTitle", e.hideTitle); put("hint", e.hint)
        put("device", e.device); put("where", e.where)
        e.salt?.let { put("salt", b64.encode(it)) }
        put("wrapped", b64.encode(e.wrapped)); put("data", b64.encode(e.data))
    }.toString()

    /** The name a locked note goes by in lists, widgets and Quado. */
    fun shownTitle(note: Note): String = note.title.ifBlank { if (note.isLocked) "Locked note" else firstLine(note.body) }

    /**
     * A note with no title is named by its first line in lists (7.0.0), rather than "Untitled":
     * markers off, sixty characters at most. [shownBody] then starts after that line.
     */
    fun firstLine(body: String): String = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }.orEmpty()
        .replace(Regex("""^(?:#+\s*|[-*•]\s+|\[[ xX]\]\s*|>\s*)"""), "").let { if (it.length > 60) it.take(57).substringBeforeLast(' ') + "…" else it }

    /** The words a list shows under the title: without the line the title was taken from. */
    fun shownBody(note: Note): String =
        if (note.title.isNotBlank() || note.isLocked) note.body
        else note.body.lineSequence().dropWhile { it.isBlank() }.drop(1).joinToString("\n").trimStart('\n')

    /** True when this device can open [note] at all (a [DEVICE] lock made elsewhere can't be). */
    fun opensHere(note: Note, device: DeviceKey?): Boolean {
        val e = envelope(note) ?: return false
        return e.kind == CODE || (device != null && e.device == device.id)
    }

    /** Words for a note this device can't open. */
    fun elsewhere(note: Note): String {
        val where = envelope(note)?.where?.ifBlank { null } ?: "other device"
        return "This note was locked with your $where's own lock, so only that $where can open it."
    }

    // ---- locking and opening ----

    private fun derive(code: String, salt: ByteArray): ByteArray =
        Crypto.pbkdf2Sha256(code.toCharArray(), salt, ROUNDS, 256)

    /** The IV, then the ciphertext and its tag. */
    private fun seal(key: ByteArray, plain: ByteArray): ByteArray {
        val iv = Crypto.randomBytes(12)
        return iv + Crypto.aesGcmSeal(key, iv, plain)
    }

    private fun unseal(key: ByteArray, sealed: ByteArray): ByteArray {
        require(sealed.size >= 12 + 16) { "Too short to be sealed" }
        return Crypto.aesGcmOpen(key, sealed.copyOfRange(0, 12), sealed.copyOfRange(12, sealed.size))
    }

    private fun plainBytes(p: Plain): ByteArray = JSONObject().apply {
        put("title", p.title); put("body", p.body)
        put("captions", JSONObject(p.captions)); put("labels", JSONObject(p.labels))
    }.toString().encodeToByteArray()

    private fun plainOf(bytes: ByteArray): Plain {
        val o = JSONObject(bytes.decodeToString())
        fun map(name: String): Map<String, String> = o.optJSONObject(name)?.let { m -> m.keys().asSequence().associateWith { m.optString(it) } }.orEmpty()
        return Plain(o.optString("title"), o.optString("body"), map("captions"), map("labels"))
    }

    /** What is sealed of a note as it is shown. */
    fun plainOf(note: Note): Plain = Plain(
        note.title, note.body,
        note.attachments.filter { it.caption.isNotEmpty() }.associate { it.name to it.caption },
        note.attachments.filter { it.label.isNotEmpty() }.associate { it.name to it.label },
    )

    /**
     * Locks [note] (as shown, with its words): returns the note as it must be stored, and the
     * session that keeps it open. [code] for a passcode lock, [device] for the device's own.
     */
    fun lock(note: Note, code: String?, device: DeviceKey?, hideTitle: Boolean, hint: String): Pair<Note, Session> {
        val key = Crypto.randomBytes(32)
        val salt = if (code != null) Crypto.randomBytes(16) else null
        val wrapped = if (code != null) seal(derive(code, salt!!), key) else device!!.wrap(key)
        val plain = plainOf(note)
        val e = Envelope(
            kind = if (code != null) CODE else DEVICE, hideTitle = hideTitle, hint = hint.trim().take(80),
            device = if (code != null) "" else device!!.id, where = if (code != null) "" else device!!.where,
            salt = salt, wrapped = wrapped, data = seal(key, plainBytes(plain)),
        )
        return stored(note, e, plain) to Session(key, plain)
    }

    private fun stored(note: Note, e: Envelope, plain: Plain): Note = note.copy(
        title = if (e.hideTitle) "" else plain.title,
        body = "",
        lock = e.kind,
        sealed = encode(e),
        attachments = note.attachments.map { it.copy(caption = "", label = "") },
    )

    /** Opens a passcode lock; null when the passcode is wrong. Slow on purpose: run it off the main thread. */
    fun openWithCode(note: Note, code: String): Session? = runCatching {
        val e = envelope(note)!!
        val key = unseal(derive(code, e.salt!!), e.wrapped)
        Session(key, plainOf(unseal(key, e.data)))
    }.getOrNull()

    /** Opens a device lock, after the device has checked who is asking. */
    fun openWithDevice(note: Note, device: DeviceKey): Session? = runCatching {
        val e = envelope(note)!!
        if (e.device != device.id) return null
        val key = device.unwrap(e.wrapped)
        Session(key, plainOf(unseal(key, e.data)))
    }.getOrNull()

    /** The stored note with its words put back, for the editor. */
    fun shown(note: Note, plain: Plain): Note = note.copy(
        title = plain.title,
        body = plain.body,
        attachments = note.attachments.map { a -> a.copy(caption = plain.captions[a.name] ?: a.caption, label = plain.labels[a.name] ?: a.label) },
    )

    /** The note as it was before it was locked, to store when the lock is taken off. */
    fun unlocked(note: Note, plain: Plain): Note = shown(note, plain).copy(lock = "", sealed = "")

    // ---- files ----

    fun isSealed(bytes: ByteArray): Boolean = bytes.size > MAGIC.size && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    fun sealBytes(key: ByteArray, plain: ByteArray): ByteArray = MAGIC + seal(key, plain)

    fun openBytes(key: ByteArray, bytes: ByteArray): ByteArray =
        if (isSealed(bytes)) unseal(key, bytes.copyOfRange(MAGIC.size, bytes.size)) else bytes

    // ---- the guard ----

    /**
     * Run on every write of the notes list. A locked note carrying words in the clear (the editor
     * saving, Quado appending) is sealed again with the open note's key; with no open key the
     * words are dropped and the last sealed form kept. Plain words never reach the store.
     */
    fun guard(before: List<Note>, after: List<Note>): List<Note> {
        if (after.none { it.isLocked }) return after
        val old = before.associateBy { it.id }
        return after.map { n ->
            if (!n.isLocked) return@map n
            val e = envelope(n) ?: return@map n.copy(body = "")
            val clear = n.body.isNotEmpty() || (e.hideTitle && n.title.isNotEmpty()) || n.attachments.any { it.caption.isNotEmpty() || it.label.isNotEmpty() }
            if (!clear) return@map n
            val s = Open.get(n.id)
            if (s != null) {
                val plain = plainOf(n)
                val prev = old[n.id]
                // Nothing changed: keep the sealed form as it was, so a save of the same words isn't an edit.
                if (plain == s.plain && prev != null && prev.isLocked && prev.sealed.isNotEmpty()) return@map stored(n, envelope(prev) ?: e, plain).copy(sealed = prev.sealed)
                s.plain = plain
                stored(n, e.copy(data = seal(s.key, plainBytes(plain))), plain)
            } else {
                val prev = old[n.id]
                if (prev != null && prev.isLocked) n.copy(title = prev.title, body = "", sealed = prev.sealed, attachments = n.attachments.map { it.copy(caption = "", label = "") })
                else n.copy(title = if (e.hideTitle) "" else n.title, body = "", attachments = n.attachments.map { it.copy(caption = "", label = "") })
            }
        }
    }

    /** Notes open right now. In memory only; each platform closes them when the note or the app is left. */
    @OptIn(ExperimentalAtomicApi::class)
    object Open {
        // Copy on write: read from the UI and from saving threads, changed rarely.
        private val sessions = AtomicReference<Map<String, Session>>(emptyMap())
        private val listeners = AtomicReference<List<() -> Unit>>(emptyList())

        /** Applies [f] atomically and returns the value it replaced. */
        private inline fun <T> AtomicReference<T>.swap(f: (T) -> T): T {
            while (true) {
                val old = load()
                if (compareAndSet(old, f(old))) return old
            }
        }

        fun get(id: String): Session? = sessions.load()[id]
        fun isOpen(id: String): Boolean = sessions.load().containsKey(id)
        fun ids(): Set<String> = sessions.load().keys.toSet()

        fun put(id: String, s: Session) { sessions.swap { it + (id to s) }; changed() }
        fun close(id: String) {
            val gone = sessions.swap { it - id }[id] ?: return
            gone.key.fill(0)
            changed()
        }
        fun closeAll() {
            val old = sessions.swap { emptyMap() }
            if (old.isEmpty()) return
            old.values.forEach { it.key.fill(0) }
            changed()
        }

        /** The note as the editor should see it: its words when open, the sealed form when not. */
        fun shown(note: Note): Note = sessions.load()[note.id]?.let { NoteLock.shown(note, it.plain) } ?: note

        fun listen(l: () -> Unit) { listeners.swap { it + l } }
        private fun changed() = listeners.load().forEach { runCatching { it() } }
    }
}
