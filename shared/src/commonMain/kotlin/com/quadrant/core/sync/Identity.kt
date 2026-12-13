package com.quadrant.core.sync

import com.quadrant.core.data.Settings
import com.quadrant.core.crypto.Crypto
import com.quadrant.core.crypto.randomInt

/**
 * Who a set of devices belongs to, and the passcode that proves it (7.0.0).
 *
 * The user asked for sync to work the way people expect from an account without there being
 * one: the profile shows a **User ID**, the Sync page shows a **sync passcode** the app made up,
 * and another phone or computer joins by typing both. Nothing is registered anywhere; the two
 * strings together are the secret every device on the account shares:
 *
 * - The User ID is not a secret. It says whose devices these are, so two people on one Wi-Fi
 *   never even hear each other ([Lan.room] is a hash of the secret, which includes it).
 * - The passcode is the secret part: twelve characters from a 31 symbol alphabet (about 59 bits),
 *   generated with [SecureRandom], never typed by the person unless they join a device.
 * - [secret] is what seals everything that leaves a device: Wi-Fi sync and the server file are
 *   both AES-GCM under a key stretched from it with PBKDF2 ([com.quadrant.core.data.BackupCrypto]),
 *   so the network and the server only ever see ciphertext.
 * - Holding the secret is still not enough on Wi-Fi: a new device is approved once on the other
 *   side (`lanTrusted`), so a passcode read over someone's shoulder can't pour a stranger's
 *   lists into yours.
 * - Making a new passcode locks out every device that knew the old one until it joins again.
 *
 * The passcode and the trusted devices never go into a backup ([com.quadrant.core.data.Content.PRIVATE_KEYS]);
 * the User ID does, so a phone restored from a backup is still yours.
 */
object Identity {

    /** No 0/O, 1/I/L: nothing that reads two ways when someone types it from another screen. */
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 12


    private fun fresh(): String = (1..LENGTH).map { ALPHABET[Crypto.randomInt(ALPHABET.length)] }.joinToString("")

    /** A new User ID, as stored: twelve characters, no spaces. */
    fun newUserId(): String = fresh()

    /** A new sync passcode, as stored. */
    fun newPasscode(): String = fresh()

    /** What was typed, the way it is compared: capitals, letters and digits only, spaces ignored. */
    fun normalise(code: String): String = code.uppercase().filter { it.isLetterOrDigit() }

    /** "7KXM2QPA9RTE" → "7KXM 2QPA 9RTE": easy to read out and type, and no dashes. */
    fun pretty(code: String): String = normalise(code).chunked(4).joinToString(" ")

    /** A well formed User ID or passcode: twelve of the alphabet's symbols. */
    fun valid(code: String): Boolean = normalise(code).let { n -> n.length == LENGTH && n.all { it in ALPHABET } }

    /**
     * The shared secret of an account: User ID and passcode together. Blank until both exist,
     * which turns sync off rather than falling back to anything weaker.
     */
    fun secret(settings: Settings): String {
        val user = normalise(settings.userId)
        val pass = normalise(settings.lanCode)
        if (user.isBlank() || pass.isBlank()) return ""
        // A sync password, when set, is part of the secret: without it the codes open nothing.
        val pin = settings.lanPin.trim()
        return if (pin.isBlank()) "quado-sync|$user|$pass" else "quado-sync|$user|$pass|pin:$pin"
    }

    /**
     * The account a device that already synced before 7.0.0 starts on (the review: every
     * pairing broke on upgrade). Devices linked by the same licence key, or the same phrase of
     * their own, worked out the same secret before; they now work out the same User ID and
     * passcode from it, so they keep finding each other. Null for a device that never synced,
     * which gets a fresh random account.
     */
    fun carriedOver(settings: Settings): Pair<String, String>? {
        if (!settings.lanEnabled && !settings.syncEnabled) return null
        val old = settings.lanCode.trim().lowercase().ifBlank { settings.licenceKey.trim() }
        if (old.isBlank()) return null
        fun derive(salt: String): String {
            val bytes = Crypto.sha256("$salt|$old".encodeToByteArray())
            return (0 until LENGTH).map { ALPHABET[(bytes[it].toInt() and 0xFF) % ALPHABET.length] }.joinToString("")
        }
        return derive("quado-user-v7") to derive("quado-pass-v7")
    }

    /** A sync password people can type and remember: at least six characters. */
    const val PIN_MIN = 6

    fun pinOk(pin: String): Boolean = pin.trim().length >= PIN_MIN

    /** A device ID for this install: never shown as an account, only to tell devices apart. */
    fun newDeviceId(): String = fresh().chunked(4).joinToString("-")
}
