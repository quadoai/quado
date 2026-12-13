package com.quadrant.core.crypto

/**
 * AES-GCM (NIST SP 800-38D) for a 12 byte IV and a 16 byte tag, built on AES in ECB mode.
 *
 * Apple systems need it because CommonCrypto has no public GCM call. It is common code so the
 * JVM tests can check it, byte for byte, against JCA's own AES/GCM/NoPadding.
 * [aesEcb] encrypts a whole number of 16 byte blocks with the key.
 */
object Gcm {
    private const val CHUNK_BLOCKS = 4096

    fun seal(key: ByteArray, iv: ByteArray, plain: ByteArray, aesEcb: (ByteArray, ByteArray) -> ByteArray): ByteArray {
        require(iv.size == 12) { "GCM IV must be 12 bytes" }
        val h = aesEcb(key, ByteArray(16))
        val j0 = iv + byteArrayOf(0, 0, 0, 1)
        val cipher = ctr(key, j0, plain, aesEcb)
        return cipher + tag(key, h, j0, cipher, aesEcb)
    }

    fun open(key: ByteArray, iv: ByteArray, sealed: ByteArray, aesEcb: (ByteArray, ByteArray) -> ByteArray): ByteArray {
        require(iv.size == 12) { "GCM IV must be 12 bytes" }
        require(sealed.size >= 16) { "Too short to be sealed" }
        val cipher = sealed.copyOfRange(0, sealed.size - 16)
        val given = sealed.copyOfRange(sealed.size - 16, sealed.size)
        val h = aesEcb(key, ByteArray(16))
        val j0 = iv + byteArrayOf(0, 0, 0, 1)
        val want = tag(key, h, j0, cipher, aesEcb)
        var diff = 0
        for (i in 0 until 16) diff = diff or (want[i].toInt() xor given[i].toInt())
        if (diff != 0) throw IllegalStateException("Tag mismatch")
        return ctr(key, j0, cipher, aesEcb)
    }

    /** CTR from inc32(J0): the keystream for counter blocks 2, 3, 4… XORed over [input]. */
    private fun ctr(key: ByteArray, j0: ByteArray, input: ByteArray, aesEcb: (ByteArray, ByteArray) -> ByteArray): ByteArray {
        val out = ByteArray(input.size)
        val blocks = (input.size + 15) / 16
        val base = ((j0[12].toLong() and 0xFF) shl 24) or ((j0[13].toLong() and 0xFF) shl 16) or
            ((j0[14].toLong() and 0xFF) shl 8) or (j0[15].toLong() and 0xFF)
        var done = 0
        while (done < blocks) {
            val n = minOf(CHUNK_BLOCKS, blocks - done)
            val counters = ByteArray(n * 16)
            for (b in 0 until n) {
                val c = (base + 1 + done + b) and 0xFFFFFFFFL
                j0.copyInto(counters, b * 16, 0, 12)
                counters[b * 16 + 12] = (c ushr 24).toByte()
                counters[b * 16 + 13] = (c ushr 16).toByte()
                counters[b * 16 + 14] = (c ushr 8).toByte()
                counters[b * 16 + 15] = c.toByte()
            }
            val stream = aesEcb(key, counters)
            val from = done * 16
            val until = minOf(input.size, (done + n) * 16)
            for (i in from until until) out[i] = (input[i].toInt() xor stream[i - from].toInt()).toByte()
            done += n
        }
        return out
    }

    private fun tag(key: ByteArray, h: ByteArray, j0: ByteArray, cipher: ByteArray, aesEcb: (ByteArray, ByteArray) -> ByteArray): ByteArray {
        val hHi = long(h, 0); val hLo = long(h, 8)
        var yHi = 0L; var yLo = 0L
        var i = 0
        while (i < cipher.size) {
            val block = ByteArray(16)
            cipher.copyInto(block, 0, i, minOf(cipher.size, i + 16))
            yHi = yHi xor long(block, 0); yLo = yLo xor long(block, 8)
            val m = mul(yHi, yLo, hHi, hLo); yHi = m.first; yLo = m.second
            i += 16
        }
        // Lengths block: no additional data, then the ciphertext length in bits.
        yLo = yLo xor (cipher.size.toLong() * 8)
        val m = mul(yHi, yLo, hHi, hLo)
        val s = ByteArray(16); put(s, 0, m.first); put(s, 8, m.second)
        val ek = aesEcb(key, j0)
        return ByteArray(16) { (s[it].toInt() xor ek[it].toInt()).toByte() }
    }

    /** Multiplication in GF(2^128) as GCM defines it (bit 0 is the top bit), without branches on secrets. */
    private fun mul(xHi: Long, xLo: Long, yHi: Long, yLo: Long): Pair<Long, Long> {
        var zHi = 0L; var zLo = 0L
        var vHi = yHi; var vLo = yLo
        for (i in 0 until 128) {
            val bit = if (i < 64) (xHi ushr (63 - i)) and 1L else (xLo ushr (127 - i)) and 1L
            val mask = -bit
            zHi = zHi xor (vHi and mask); zLo = zLo xor (vLo and mask)
            val carry = -(vLo and 1L)
            vLo = (vLo ushr 1) or (vHi shl 63)
            vHi = (vHi ushr 1) xor (carry and -0x1f00000000000000L)
        }
        return zHi to zLo
    }

    private fun long(b: ByteArray, at: Int): Long {
        var v = 0L
        for (k in 0 until 8) v = (v shl 8) or (b[at + k].toLong() and 0xFF)
        return v
    }

    private fun put(b: ByteArray, at: Int, v: Long) {
        for (k in 0 until 8) b[at + k] = (v ushr (56 - 8 * k)).toByte()
    }
}
