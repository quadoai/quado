package com.quadrant.core.crypto

/**
 * The few primitives Quado's locks are built from: locked notes, sealed backups, the app lock,
 * sealed sync files, licence keys and the sync codes.
 *
 * On the JVM (Android and the desktop) each one is the platform's JCA call, exactly the calls the
 * code made before it was shared, so everything already sealed opens as it did. On Apple systems
 * they come from CommonCrypto and Security, with AES-GCM in [Gcm] on top of CommonCrypto's AES.
 * The formats are the standard ones, so a note sealed on one system opens on another.
 */
expect object Crypto {
    /** Bytes from the system's secure random source. */
    fun randomBytes(n: Int): ByteArray

    fun sha256(data: ByteArray): ByteArray

    /** PBKDF2 with HMAC SHA 256; the password is read as UTF 8, as JCA does. */
    fun pbkdf2Sha256(password: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray

    /** AES-GCM, 12 byte IV, 16 byte tag. Returns the ciphertext followed by the tag, as JCA does. */
    fun aesGcmSeal(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray

    /** The reverse of [aesGcmSeal]. Throws when the key is wrong or the bytes were changed. */
    fun aesGcmOpen(key: ByteArray, iv: ByteArray, sealed: ByteArray): ByteArray

    /** ECDSA P-256 with SHA 256 over [data]; [spki] is an X.509 public key, the signature DER. */
    fun ecdsaP256Sha256Verify(spki: ByteArray, data: ByteArray, derSignature: ByteArray): Boolean

    /**
     * A fresh P-256 key pair for one device link (7.9): the private half in this platform's own
     * format (it never leaves the device), the public half as the 65 byte uncompressed point.
     */
    fun ecdhP256KeyPair(): Pair<ByteArray, ByteArray>

    /** ECDH on P-256: the 32 byte shared secret of our private half and their 65 byte public point. */
    fun ecdhP256Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray
}

/** A uniformly random number in 0 until [bound], from [Crypto.randomBytes]. */
fun Crypto.randomInt(bound: Int): Int {
    require(bound > 0)
    val limit = (1L shl 32) - ((1L shl 32) % bound)
    while (true) {
        val b = randomBytes(4)
        val v = ((b[0].toLong() and 0xFF) shl 24) or ((b[1].toLong() and 0xFF) shl 16) or
            ((b[2].toLong() and 0xFF) shl 8) or (b[3].toLong() and 0xFF)
        if (v < limit) return (v % bound).toInt()
    }
}
