package com.quadrant.core.crypto

import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.math.BigInteger
import javax.crypto.KeyAgreement
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The same JCA calls BackupCrypto, NoteLock, Licence and Identity made before they were shared. */
actual object Crypto {
    private val random = SecureRandom()

    actual fun randomBytes(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)

    actual fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    actual fun pbkdf2Sha256(password: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyBits)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    actual fun aesGcmSeal(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return c.doFinal(plain)
    }

    actual fun aesGcmOpen(key: ByteArray, iv: ByteArray, sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return c.doFinal(sealed)
    }

    actual fun ecdsaP256Sha256Verify(spki: ByteArray, data: ByteArray, derSignature: ByteArray): Boolean = runCatching {
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(pub)
            update(data)
            verify(derSignature)
        }
    }.getOrElse { false }

    private val p256: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
    }

    private fun fixed32(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }

    actual fun ecdhP256KeyPair(): Pair<ByteArray, ByteArray> {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()
        val w = (kp.public as ECPublicKey).w
        return kp.private.encoded to (byteArrayOf(4) + fixed32(w.affineX) + fixed32(w.affineY))
    }

    actual fun ecdhP256Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray {
        require(peerPublic.size == 65 && peerPublic[0] == 4.toByte()) { "not a P-256 point" }
        val kf = KeyFactory.getInstance("EC")
        val point = ECPoint(BigInteger(1, peerPublic.copyOfRange(1, 33)), BigInteger(1, peerPublic.copyOfRange(33, 65)))
        val peer = kf.generatePublic(ECPublicKeySpec(point, p256))
        val mine = kf.generatePrivate(PKCS8EncodedKeySpec(privateKey))
        return KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(peer, true); generateSecret() }
    }
}
