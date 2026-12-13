package com.quadrant.core.data

import com.quadrant.core.crypto.Crypto
import com.quadrant.core.json.JSONObject
import kotlin.io.encoding.Base64

/**
 * The password envelope a backup can be wrapped in: PBKDF2 (SHA-256, 120k rounds) derives an
 * AES-256 key and AES-GCM seals the JSON. Everything needed to open it again is in the
 * envelope except the password.
 *
 * Every platform uses this one implementation, so a backup written on the phone opens on the
 * desktop and the other way round.
 */
object BackupCrypto {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    /** Standard Base64; padding written, and accepted with or without it as java.util.Base64 did. */
    internal val b64 = Base64.Default.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

    fun isEncrypted(text: String): Boolean =
        runCatching { JSONObject(text).optBoolean("encrypted", false) }.getOrDefault(false)

    fun encrypt(json: String, password: CharArray): String {
        val salt = Crypto.randomBytes(16)
        val iv = Crypto.randomBytes(12)
        val sealed = Crypto.aesGcmSeal(derive(password, salt), iv, json.encodeToByteArray())
        return JSONObject().apply {
            put("app", "quadrant"); put("encrypted", true); put("kdf", "pbkdf2-sha256"); put("iterations", ITERATIONS)
            put("salt", b64.encode(salt))
            put("iv", b64.encode(iv))
            put("data", b64.encode(sealed))
        }.toString(2)
    }

    /** The JSON inside, or null when the password is wrong or the file is damaged. */
    fun decrypt(envelope: String, password: CharArray): String? = runCatching {
        val o = JSONObject(envelope)
        val salt = b64.decode(o.getString("salt"))
        val iv = b64.decode(o.getString("iv"))
        val data = b64.decode(o.getString("data"))
        val key = derive(password, salt, o.optInt("iterations", ITERATIONS).coerceIn(1_000, 2_000_000) /* a crafted file can't hang the app */)
        Crypto.aesGcmOpen(key, iv, data).decodeToString()
    }.getOrNull()

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray =
        Crypto.pbkdf2Sha256(password, salt, iterations, KEY_BITS)
}
