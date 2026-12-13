package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.quadrant.core.data.ExtrasJson
import com.quadrant.core.data.VaultItem
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The vault: documents kept encrypted on this phone.
 *
 * Each file is sealed with AES-256-GCM under a key that lives in the phone's keystore — the
 * hardware-backed part of Android that never lets the key itself out — so the files on disk
 * are unreadable without this phone. The screen in front of them asks for a fingerprint, face
 * or PIN every time. Nothing in the vault is synced or put in a backup: a key that can't
 * leave the phone would make a copy anywhere else useless, and that is the point.
 */
class Vault(private val context: Context) {

    private val dir: File get() = File(context.filesDir, "vault").apply { mkdirs() }
    private val index: File get() = File(dir, "index.json")

    fun items(): List<VaultItem> = read().sortedByDescending { it.addedAt }

    /**
     * The index as stored. A missing file is an empty vault; a damaged one throws, so nothing
     * is ever written over it (that would orphan every sealed file it names).
     */
    private fun read(): List<VaultItem> {
        val f = index
        if (!f.exists()) {
            // A write that died before its move leaves only the new copy.
            val part = File(dir, "index.json.part")
            if (part.exists()) part.renameTo(f)
            if (!f.exists()) return emptyList()
        }
        return ExtrasJson.decodeVault(f.readText())
    }

    /** Written beside the index, then moved over it, so a full disk or a kill mid write can't truncate it. */
    private fun write(list: List<VaultItem>) {
        val part = File(dir, "index.json.part")
        part.writeText(ExtrasJson.encodeVault(list))
        java.nio.file.Files.move(part.toPath(), index.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    /** Seals the file at [uri] into the vault. */
    fun add(uri: Uri): VaultItem? = runCatching {
        val (name, _) = describe(uri)
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        add(bytes, name, mime)
    }.getOrNull()

    fun add(bytes: ByteArray, name: String, mime: String): VaultItem {
        val item = VaultItem(name = name, mime = mime, bytes = bytes.size.toLong())
        File(dir, item.id + ".sealed").writeBytes(seal(bytes))
        write(items() + item)
        return item
    }

    /** The plain file, written to a private corner of the cache for viewing, and wiped on [clearOpened]. */
    fun open(item: VaultItem): File {
        val plain = unseal(File(dir, item.id + ".sealed").readBytes())
        val out = File(File(context.cacheDir, "vault-open").apply { mkdirs() }, item.name.replace(Regex("""[/\\:*?"<>|]"""), "_"))
        out.writeBytes(plain)
        return out
    }

    fun rename(id: String, name: String) = write(items().map { if (it.id == id) it.copy(name = name) else it })

    fun delete(id: String) {
        File(dir, "$id.sealed").delete()
        write(items().filterNot { it.id == id })
    }

    /** Anything opened for viewing is removed again when the vault closes. */
    fun clearOpened() { File(context.cacheDir, "vault-open").deleteRecursively() }

    private fun describe(uri: Uri): Pair<String, Long> {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) return (c.getString(0) ?: "Document") to c.getLong(1)
        }
        return (uri.lastPathSegment ?: "Document") to 0L
    }

    // ---- the key and the sealing ----

    private fun key(): SecretKey {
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

    private fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        return byteArrayOf(iv.size.toByte()) + iv + c.doFinal(plain)
    }

    private fun unseal(sealed: ByteArray): ByteArray {
        val n = sealed[0].toInt()
        val iv = sealed.copyOfRange(1, 1 + n)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return c.doFinal(sealed, 1 + n, sealed.size - 1 - n)
    }

    companion object {
        private const val ALIAS = "quado-vault"
    }
}
