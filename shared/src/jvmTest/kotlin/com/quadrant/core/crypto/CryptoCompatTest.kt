package com.quadrant.core.crypto

import com.quadrant.core.data.BackupCrypto
import com.quadrant.core.data.NoteLock
import com.quadrant.core.licence.KeyResult
import com.quadrant.core.licence.Keys
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Phase A moved Quado's locks into shared code. These check that nothing already sealed stops
 * opening: the new code against copies of the exact JCA code it replaced, and the pure Kotlin
 * AES-GCM the iPhone uses against JCA's, byte for byte.
 */
class CryptoCompatTest {
    private val rnd = SecureRandom()
    private fun bytes(n: Int) = ByteArray(n).also(rnd::nextBytes)

    private fun jcaEcb(key: ByteArray, blocks: ByteArray): ByteArray =
        Cipher.getInstance("AES/ECB/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(blocks) }

    private fun jcaGcm(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); doFinal(data) }

    @Test fun kotlinGcmMatchesJca() {
        val sizes = (0..70).toList() + listOf(127, 128, 129, 1000, 4095 * 16, 4096 * 16, 4096 * 16 + 5, 200_003)
        repeat(3) {
            for (n in sizes) {
                val key = bytes(listOf(16, 24, 32)[rnd.nextInt(3)]); val iv = bytes(12); val plain = bytes(n)
                val want = jcaGcm(Cipher.ENCRYPT_MODE, key, iv, plain)
                val got = Gcm.seal(key, iv, plain, ::jcaEcb)
                assertContentEquals(want, got, "seal, $n bytes")
                assertContentEquals(plain, Gcm.open(key, iv, want, ::jcaEcb), "open, $n bytes")
                // A changed byte anywhere, or the wrong key, must refuse.
                val bad = want.copyOf().also { it[rnd.nextInt(it.size)] = (it[rnd.nextInt(it.size)] + 1).toByte() }
                if (!bad.contentEquals(want)) assertFailsWith<IllegalStateException> { Gcm.open(key, iv, bad, ::jcaEcb) }
                assertFailsWith<IllegalStateException> { Gcm.open(bytes(key.size), iv, want, ::jcaEcb) }
            }
        }
    }

    // ---- the code that was replaced, verbatim in what it does ----

    private fun legacyDerive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password, salt, iterations, 256)).encoded

    private fun legacyBackupEncrypt(json: String, password: CharArray): String {
        val salt = bytes(16); val iv = bytes(12)
        val sealed = jcaGcm(Cipher.ENCRYPT_MODE, legacyDerive(password, salt, 120_000), iv, json.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return com.quadrant.core.json.JSONObject().apply {
            put("app", "quadrant"); put("encrypted", true); put("kdf", "pbkdf2-sha256"); put("iterations", 120_000)
            put("salt", b64.encodeToString(salt)); put("iv", b64.encodeToString(iv)); put("data", b64.encodeToString(sealed))
        }.toString(2)
    }

    private fun legacyBackupDecrypt(envelope: String, password: CharArray): String? = runCatching {
        val o = com.quadrant.core.json.JSONObject(envelope)
        val d = Base64.getDecoder()
        String(jcaGcm(Cipher.DECRYPT_MODE, legacyDerive(password, d.decode(o.getString("salt")), o.optInt("iterations", 120_000)), d.decode(o.getString("iv")), d.decode(o.getString("data"))), Charsets.UTF_8)
    }.getOrNull()

    @Test fun backupsOpenBothWays() {
        val json = """{"tasks":[{"title":"Café ☕ naïve 日本語 🎉","n":1}]}"""
        val pw = "correct horse ✓ battery".toCharArray()
        assertEquals(json, BackupCrypto.decrypt(legacyBackupEncrypt(json, pw), pw), "old backup, new code")
        assertEquals(json, legacyBackupDecrypt(BackupCrypto.encrypt(json, pw), pw), "new backup, old code")
        assertNull(BackupCrypto.decrypt(legacyBackupEncrypt(json, pw), "wrong".toCharArray()))
        assertTrue(BackupCrypto.isEncrypted(BackupCrypto.encrypt(json, pw)))
        // An envelope written without Base64 padding still opens, as java.util.Base64 allowed.
        val env = com.quadrant.core.json.JSONObject(legacyBackupEncrypt(json, pw))
        for (k in listOf("salt", "iv", "data")) env.put(k, env.getString(k).trimEnd('='))
        assertEquals(json, BackupCrypto.decrypt(env.toString(), pw))
    }

    @Test fun lockedNoteFilesOpenBothWays() {
        val key = bytes(32)
        val plain = bytes(5000)
        // Old: "QLK1" + IV + JCA AES-GCM.
        val iv = bytes(12)
        val old = "QLK1".toByteArray() + iv + jcaGcm(Cipher.ENCRYPT_MODE, key, iv, plain)
        assertContentEquals(plain, NoteLock.openBytes(key, old))
        val new = NoteLock.sealBytes(key, plain)
        assertTrue(NoteLock.isSealed(new))
        val body = new.copyOfRange(4, new.size)
        assertContentEquals(plain, jcaGcm(Cipher.DECRYPT_MODE, key, body.copyOfRange(0, 12), body.copyOfRange(12, body.size)))
    }

    @Test fun lockedNotesLockAndOpen() {
        val note = com.quadrant.core.data.Note(id = "n1", title = "Secret", body = "The words ✓")
        val (stored, session) = NoteLock.lock(note, "1234", null, hideTitle = true, hint = "pin")
        assertEquals("", stored.body); assertEquals("", stored.title)
        assertFalse(stored.sealed.contains("The words"))
        val opened = NoteLock.openWithCode(stored, "1234")!!
        assertEquals("The words ✓", opened.plain.body); assertEquals("Secret", opened.plain.title)
        assertContentEquals(session.key, opened.key)
        assertNull(NoteLock.openWithCode(stored, "4321"))
        NoteLock.Open.put("n1", opened); assertTrue(NoteLock.Open.isOpen("n1"))
        NoteLock.Open.close("n1"); assertFalse(NoteLock.Open.isOpen("n1"))
    }

    @Test fun pbkdf2MatchesJca() {
        for (pw in listOf("", "a", "pässwörd ✓ 🎉", "x".repeat(200))) {
            val salt = bytes(16)
            assertContentEquals(legacyDerive(pw.toCharArray(), salt, 1000), Crypto.pbkdf2Sha256(pw.toCharArray(), salt, 1000, 256))
        }
    }

    @Test fun ecdsaVerifies() {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val data = "QD1;scholar;1;2;id;Sam".toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(kp.private); update(data); sign() }
        assertTrue(Crypto.ecdsaP256Sha256Verify(kp.public.encoded, data, sig))
        assertFalse(Crypto.ecdsaP256Sha256Verify(kp.public.encoded, data + 1, sig))
        assertEquals(91, kp.public.encoded.size) // what the Apple side relies on
        assertTrue(Keys.check("QD1.AAAA.BBBB") is KeyResult.Bad)
        assertTrue(Keys.check("   ") is KeyResult.Empty)
    }

    @Test fun base64MatchesJava() {
        repeat(500) {
            val b = bytes(rnd.nextInt(80))
            assertEquals(Base64.getEncoder().encodeToString(b), BackupCrypto.b64.encode(b))
            val url = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
            assertContentEquals(Base64.getUrlDecoder().decode(url), kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL).decode(url))
        }
    }

    @Test fun randomIntInRange() {
        val seen = IntArray(31)
        repeat(31_000) { seen[Crypto.randomInt(31)]++ }
        assertTrue(seen.all { it in 700..1300 }, seen.joinToString())
    }
}
