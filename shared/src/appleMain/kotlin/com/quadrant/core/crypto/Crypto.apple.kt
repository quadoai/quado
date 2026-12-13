@file:OptIn(ExperimentalForeignApi::class)

package com.quadrant.core.crypto

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecKeyCreateWithData
import platform.Security.SecKeyVerifySignature
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPublic
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

actual object Crypto {
    actual fun randomBytes(n: Int): ByteArray {
        val out = ByteArray(n)
        if (n == 0) return out
        out.usePinned { p -> check(SecRandomCopyBytes(kSecRandomDefault, n.convert(), p.addressOf(0)) == errSecSuccess) { "No secure random bytes" } }
        return out
    }

    actual fun sha256(data: ByteArray): ByteArray {
        val out = ByteArray(CC_SHA256_DIGEST_LENGTH)
        val input = if (data.isEmpty()) ByteArray(1) else data
        input.usePinned { d -> out.usePinned { o -> CC_SHA256(d.addressOf(0), data.size.convert(), o.addressOf(0).reinterpret()) } }
        return out
    }

    actual fun pbkdf2Sha256(password: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        // CommonCrypto takes the password as a C string; Kotlin/Native hands it over as UTF 8,
        // the same bytes JCA's PBKDF2 uses, and the length is given so nothing is cut short.
        val text = password.concatToString()
        val length = text.encodeToByteArray().size
        val saltIn = if (salt.isEmpty()) ByteArray(1) else salt
        val out = ByteArray(keyBits / 8)
        run {
            saltIn.usePinned { s ->
                out.usePinned { o ->
                    val rc = CCKeyDerivationPBKDF(
                        kCCPBKDF2.convert(), text, length.convert(),
                        s.addressOf(0).reinterpret(), salt.size.convert(),
                        kCCPRFHmacAlgSHA256.convert(), iterations.convert(),
                        o.addressOf(0).reinterpret(), out.size.convert(),
                    )
                    check(rc == kCCSuccess) { "PBKDF2 failed ($rc)" }
                }
            }
        }
        return out
    }

    /** AES in ECB mode over whole 16 byte blocks: the block cipher [Gcm] is built on. */
    internal fun aesEcb(key: ByteArray, blocks: ByteArray): ByteArray {
        require(blocks.size % 16 == 0 && blocks.isNotEmpty())
        val out = ByteArray(blocks.size)
        memScoped {
            val moved = alloc<size_tVar>()
            key.usePinned { k ->
                blocks.usePinned { i ->
                    out.usePinned { o ->
                        val rc = CCCrypt(
                            kCCEncrypt.convert(), kCCAlgorithmAES.convert(), kCCOptionECBMode.convert(),
                            k.addressOf(0), key.size.convert(), null,
                            i.addressOf(0), blocks.size.convert(),
                            o.addressOf(0), out.size.convert(), moved.ptr,
                        )
                        check(rc == kCCSuccess && moved.value.toInt() == out.size) { "AES failed ($rc)" }
                    }
                }
            }
        }
        return out
    }

    actual fun aesGcmSeal(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray = Gcm.seal(key, iv, plain, ::aesEcb)

    actual fun aesGcmOpen(key: ByteArray, iv: ByteArray, sealed: ByteArray): ByteArray = Gcm.open(key, iv, sealed, ::aesEcb)

    actual fun ecdsaP256Sha256Verify(spki: ByteArray, data: ByteArray, derSignature: ByteArray): Boolean {
        // A P-256 SPKI is a fixed 26 byte header and the uncompressed point (04, X, Y), which is
        // the form SecKeyCreateWithData takes for an EC public key.
        if (spki.size != 91 || spki[26] != 4.toByte()) return false
        if (data.isEmpty() || derSignature.isEmpty()) return false
        val point = cfData(spki.copyOfRange(26, 91)) ?: return false
        val message = cfData(data) ?: run { CFRelease(point); return false }
        val signature = cfData(derSignature) ?: run { CFRelease(point); CFRelease(message); return false }
        val attrs = CFDictionaryCreateMutable(null, 2, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionarySetValue(attrs, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
        CFDictionarySetValue(attrs, kSecAttrKeyClass, kSecAttrKeyClassPublic)
        val key = SecKeyCreateWithData(point, attrs, null)
        val ok = key != null && SecKeyVerifySignature(key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, message, signature, null)
        key?.let { CFRelease(it) }
        CFRelease(attrs); CFRelease(point); CFRelease(message); CFRelease(signature)
        return ok
    }

    private fun cfData(bytes: ByteArray): CFDataRef? =
        bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret<UByteVar>(), bytes.size.convert()) }

    // Linking by QR (7.9) reaches iPhone with the iOS port: SecKeyCreateRandomKey and
    // SecKeyCopyKeyExchangeResult (kSecKeyAlgorithmECDHKeyExchangeStandard) are the calls to use.
    actual fun ecdhP256KeyPair(): Pair<ByteArray, ByteArray> = throw UnsupportedOperationException("Linking by QR isn't on iPhone yet")

    actual fun ecdhP256Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray = throw UnsupportedOperationException("Linking by QR isn't on iPhone yet")
}
