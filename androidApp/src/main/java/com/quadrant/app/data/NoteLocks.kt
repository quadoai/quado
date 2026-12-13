package com.quadrant.app.data

import com.quadrant.ui.*

import com.quadrant.core.data.commit
import com.quadrant.core.data.copyOpen
import com.quadrant.core.data.openDir
import com.quadrant.core.data.sealDir
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLock
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The phone's half of locked notes ([NoteLock] holds the sealing itself).
 *
 * A fingerprint lock wraps the note's key with a key in the phone's keystore, the hardware
 * backed part of Android that never lets a key out, so the note can't be read anywhere but
 * this phone. The fingerprint, face or screen lock prompt stands in front of it every time,
 * as it does for the vault. (The keystore key isn't bound to the prompt itself on purpose:
 * Android destroys such keys when the screen lock is turned off, which would lose the notes.)
 *
 * While a locked note is open its files are a plain copy under the cache ([Attachments.openDir]),
 * sealed back as they change and wiped when the note closes or the app goes to the background.
 */
object NoteLocks {
    private const val ALIAS = "quado-notes"

    fun device(context: Context): NoteLock.DeviceKey = object : NoteLock.DeviceKey {
        override val id: String = deviceId(context)
        override val where: String = "phone"
        override fun wrap(key: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, keystoreKey())
            return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(key)
        }
        override fun unwrap(wrapped: ByteArray): ByteArray {
            val n = wrapped[0].toInt()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, wrapped, 1, n))
            return c.doFinal(wrapped, 1 + n, wrapped.size - 1 - n)
        }
    }

    private fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences("note_locks", Context.MODE_PRIVATE)
        return prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    /** True when this phone can open [note] (a fingerprint lock from another device can't be). */
    fun opensHere(context: Context, note: Note): Boolean = NoteLock.opensHere(note, device(context))

    /** Makes [session] the open copy of [note]: its files decrypted into the cache. */
    fun open(context: Context, note: Note, session: NoteLock.Session) {
        val open = Attachments.openDir(context, note.id).apply { deleteRecursively() }
        NoteLock.copyOpen(session.key, Attachments.storedDir(context, note.id), open)
        NoteLock.Open.put(note.id, session)
    }

    /** Seals anything new in an open note's files into its kept folder. */
    fun commit(context: Context, id: String) {
        val s = NoteLock.Open.get(id) ?: return
        runCatching { NoteLock.commit(s.key, Attachments.openDir(context, id), Attachments.storedDir(context, id)) }
    }

    /** Seals and forgets an open note. */
    fun close(context: Context, id: String) {
        commit(context, id)
        Attachments.openDir(context, id).deleteRecursively()
        NoteLock.Open.close(id)
    }

    /** Every open note closed, and any plain copy left behind by a crash wiped. */
    fun closeAll(context: Context) {
        NoteLock.Open.ids().forEach { close(context, it) }
        java.io.File(context.cacheDir, "locked-open").deleteRecursively()
    }

    /**
     * Locks [shown] (the note as the editor has it). Its files are sealed where they lie, and the
     * note stays open until it is left. [code] null means this phone's own lock.
     */
    suspend fun lock(context: Context, repo: Repository, shown: Note, code: String?, hideTitle: Boolean, hint: String) {
        val (stored, session) = NoteLock.lock(shown, code, if (code == null) device(context) else null, hideTitle, hint)
        NoteLock.sealDir(session.key, Attachments.storedDir(context, shown.id))
        open(context, stored, session)
        repo.putNote(stored)
    }

    /** Takes the lock off an open note for good: its words and files go back to plain. */
    suspend fun unlock(context: Context, repo: Repository, stored: Note) {
        val s = NoteLock.Open.get(stored.id) ?: return
        commit(context, stored.id)
        NoteLock.openDir(s.key, Attachments.storedDir(context, stored.id))
        val plain = NoteLock.unlocked(stored, s.plain)
        Attachments.openDir(context, stored.id).deleteRecursively()
        NoteLock.Open.close(stored.id)
        repo.putNote(plain)
    }
}
