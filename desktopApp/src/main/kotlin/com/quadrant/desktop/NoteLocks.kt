package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.data.commit
import com.quadrant.core.data.copyOpen
import com.quadrant.core.data.openDir
import com.quadrant.core.data.sealDir
import com.quadrant.core.data.BackupCrypto
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLock
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The computer's half of locked notes ([NoteLock] holds the sealing itself).
 *
 * A computer has no fingerprint reader or hardware keystore to lean on, so "this computer's own
 * lock" is the Quado password from Settings → Locking it. A key of the computer's own wraps
 * each such note's key; that computer key is kept only sealed with the password (the same
 * envelope as encrypted backups), so a note locked this way opens with the password, on this
 * computer only. Changing the password seals the computer key again; nothing else changes.
 *
 * While a locked note is open its files are a plain copy under `locked-open/`, sealed back
 * when it closes and wiped; anything left by a crash is wiped at the next start.
 */
object NoteLocks {
    private val keyFile get() = File(Attachments.root, "notes.key")
    private val idFile get() = File(Attachments.root, "device-id")

    /** The computer key, held from the moment the app is unlocked until it closes. */
    @Volatile private var held: ByteArray? = null

    private fun deviceId(): String = runCatching { idFile.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: java.util.UUID.randomUUID().toString().also { runCatching { idFile.writeText(it) } }

    /** True when there's a Quado password to lock notes with. */
    fun canUseComputer(settings: com.quadrant.core.data.Settings) = settings.appLock

    private fun device(key: ByteArray): NoteLock.DeviceKey = object : NoteLock.DeviceKey {
        override val id = deviceId()
        override val where = "computer"
        override fun wrap(key2: ByteArray): ByteArray {
            val iv = ByteArray(12).also(SecureRandom()::nextBytes)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            return iv + c.doFinal(key2)
        }
        override fun unwrap(wrapped: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, wrapped, 0, 12))
            return c.doFinal(wrapped, 12, wrapped.size - 12)
        }
    }

    /** The computer key, opened with [password]; made the first time. Null when the password is wrong. */
    fun computerKey(password: String): NoteLock.DeviceKey? {
        val f = keyFile
        val key = if (f.exists()) {
            BackupCrypto.decrypt(f.readText(), password.toCharArray())?.let { Base64.getDecoder().decode(it) } ?: return null
        } else {
            ByteArray(32).also(SecureRandom()::nextBytes).also { writeAtomic(f, BackupCrypto.encrypt(Base64.getEncoder().encodeToString(it), password.toCharArray()).toByteArray()) }
        }
        held = key
        return device(key)
    }

    /** Called when the app is unlocked with [password], so a later password change can carry the key over. */
    fun unlockedWith(password: String) { if (keyFile.exists()) computerKey(password) }

    /** The id this computer stamps on notes it locks, to tell them from a phone's. */
    fun opensHere(note: Note): Boolean = NoteLock.envelope(note)?.let { it.kind == NoteLock.CODE || it.device == deviceId() } ?: false

    /**
     * The Quado password changed (or was turned off: [password] null). The computer key is sealed
     * again with the new one. Returns false when it can't be (the key isn't held this session),
     * which only matters if notes are locked with it.
     */
    fun passwordChanged(password: String?): Boolean {
        val f = keyFile
        if (!f.exists()) return true
        val key = held ?: return false
        if (password == null) return false
        writeAtomic(f, BackupCrypto.encrypt(Base64.getEncoder().encodeToString(key), password.toCharArray()).toByteArray())
        return true
    }

    /** No note needs the computer key any more: drop it, so the next lock makes a fresh one with the current password. */
    fun forgetKey() { keyFile.delete(); held = null }

    /** Wrong tries and the wait after them, per locked note for this run of the app: closing the prompt doesn't reset them. */
    val wrongTries = java.util.concurrent.ConcurrentHashMap<String, Int>()
    val waitUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Notes locked with this computer's password, among [notes]. */
    fun computerLocked(notes: List<Note>): List<Note> = notes.filter { it.lock == NoteLock.DEVICE && opensHere(it) }

    fun open(note: Note, session: NoteLock.Session) {
        val open = Attachments.openDir(note.id).apply { deleteRecursively() }
        NoteLock.copyOpen(session.key, Attachments.storedDir(note.id), open)
        NoteLock.Open.put(note.id, session)
    }

    fun commit(id: String) {
        val s = NoteLock.Open.get(id) ?: return
        runCatching { NoteLock.commit(s.key, Attachments.openDir(id), Attachments.storedDir(id)) }
    }

    fun close(id: String) {
        commit(id)
        Attachments.openDir(id).deleteRecursively()
        NoteLock.Open.close(id)
    }

    fun closeAll() {
        NoteLock.Open.ids().forEach { close(it) }
        File(Attachments.root, "locked-open").deleteRecursively()
    }

    /** Locks [shown]; returns the note to store. [code] null means this computer's password, given as [password]. */
    fun lock(shown: Note, code: String?, password: String?, hideTitle: Boolean, hint: String): Note? {
        val device = if (code == null) computerKey(password ?: return null) ?: return null else null
        val (stored, session) = NoteLock.lock(shown, code, device, hideTitle, hint)
        NoteLock.sealDir(session.key, Attachments.storedDir(shown.id))
        open(stored, session)
        return stored
    }

    /** Opens a locked note with its passcode, or this computer's password; null when it's wrong. */
    fun unlock(note: Note, secret: String): NoteLock.Session? {
        val s = if (note.lock == NoteLock.CODE) NoteLock.openWithCode(note, secret)
        else computerKey(secret)?.let { NoteLock.openWithDevice(note, it) }
        if (s != null) open(note, s)
        return s
    }

    /** Takes the lock off an open note for good; returns the plain note to store. */
    fun removeLock(stored: Note): Note? {
        val s = NoteLock.Open.get(stored.id) ?: return null
        commit(stored.id)
        NoteLock.openDir(s.key, Attachments.storedDir(stored.id))
        Attachments.openDir(stored.id).deleteRecursively()
        val plain = NoteLock.unlocked(stored, s.plain)
        NoteLock.Open.close(stored.id)
        return plain
    }
}
