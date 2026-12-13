package com.quadrant.core.phone

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.crypto.Crypto
import com.quadrant.core.data.BackupCrypto
import com.quadrant.core.data.NoteLock
import com.quadrant.core.data.Quadrant

/**
 * What the first iPhone build (iosCheck/, "Quado Check") calls: proof that Quado's shared engine runs
 * on a real iPhone before the real screens arrive in Phase B. Text here is shown in the app, so it
 * follows the app's rules (no dashes).
 */
object PhoneCheck {
    /** One line per check, starting with ✓ or ✗. */
    fun run(): List<String> = listOf(
        check("Secure random numbers") { Crypto.randomBytes(32).let { a -> a.size == 32 && !a.contentEquals(Crypto.randomBytes(32)) } },
        check("Fingerprints (SHA 256)") {
            hex(Crypto.sha256("abc".encodeToByteArray())) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        },
        check("Passwords to keys (PBKDF2)") {
            hex(Crypto.pbkdf2Sha256("passwd".toCharArray(), "salt".encodeToByteArray(), 1, 256)) ==
                "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc"
        },
        check("A backup made on Android opens") { BackupCrypto.decrypt(OLD_BACKUP, "correct horse ✓ battery".toCharArray()) == OLD_BACKUP_JSON },
        check("A wrong backup password is refused") { BackupCrypto.decrypt(OLD_BACKUP, "wrong".toCharArray()) == null },
        check("Locked notes seal and open") {
            val key = Crypto.randomBytes(32); val words = "The words ✓".encodeToByteArray()
            NoteLock.openBytes(key, NoteLock.sealBytes(key, words)).contentEquals(words)
        },
    )

    /** What Quado would make from one typed line, in plain words. */
    fun tell(line: String): String {
        val (made, question) = runCatching { Quado.preview(line) }.getOrElse { return "Quado couldn't read that: ${it.message}" }
        if (question != null) return "Quado asks: $question"
        val s = made?.suggestion ?: return "Nothing to make from that."
        return when (s) {
            is Suggestion.NewTask -> buildString {
                append("Task: ").append(s.task.text)
                append("\nBox: ").append(Quadrant.fromId(s.task.quadrant).title)
                if (s.task.dueDate.isNotBlank()) append("\nDue: ").append(s.task.dueDate).append(" ").append(s.task.dueTime)
            }
            is Suggestion.NewEvent -> buildString {
                append("Event: ").append(s.event.title)
                append("\nWhen: ").append(s.event.date).append(if (s.event.allDay) " (all day)" else " at ${s.event.time}")
            }
            is Suggestion.NewNote -> "Note: " + NoteLock.shownTitle(s.note)
            else -> made.details.ifBlank { "Something Quado can do." }
        }.trimEnd()
    }

    private fun check(name: String, ok: () -> Boolean): String =
        (if (runCatching(ok).getOrDefault(false)) "✓ " else "✗ ") + name

    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    // Sealed by the old Android/desktop code (JCA) with the password above; see CrossPlatformCryptoTest.
    private const val OLD_BACKUP_JSON = """{"tasks":[{"title":"Café ☕ naïve 日本語 🎉","n":1}]}"""
    private const val OLD_BACKUP = """{"app":"quadrant","encrypted":true,"kdf":"pbkdf2-sha256","iterations":120000,""" +
        """"salt":"BAsSGSAnLjU8Q0pRWF9mbQ==","iv":"Bg0UGyIpMDc+RUxT",""" +
        """"data":"SjEI82P1121BFq1e35CvOgKQWysBe+0bC7fNSGUiCyQZmiD9vg4oXyKSOnhx0P3/3ojWteQxRniBrgmZHMRIqZLK/2ch77t85xo5ADc="}"""
}
