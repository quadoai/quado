package com.quadrant.core.licence

import com.quadrant.core.data.Plan
import com.quadrant.core.crypto.Crypto
import kotlinx.datetime.LocalDate
import kotlin.io.encoding.Base64
import com.quadrant.core.time.*

/**
 * What a key says, once it has been proved.
 *
 * Quadrant's keys are checked on the device, with no account and no call home: a key is a
 * short signed sentence, and the app carries the public half of the signing pair, so the
 * app can tell a real key from a made-up one while knowing nothing about who is using it.
 * That matters practically as well as politically: keys bought on the website are pasted in
 * here, and the same key works on the phone and the computer.
 *
 * The trade this makes is deliberate: a key can be shared. So can a paperback. Punishing the
 * honest majority to inconvenience the dishonest few costs more than it saves, so a key holds
 * the buyer's own name and nothing else enforces it.
 */
data class Licence(
    val tier: Plan,
    /** Who bought it, in their words — shown back to them so a key feels like theirs. */
    val holder: String,
    /** Day the key was issued, as an epoch day. */
    val issued: Long,
    /** Epoch day it stops working, or 0 for a key that never expires. */
    val expires: Long,
    /** Short public id, for support and for telling two keys apart. */
    val id: String,
) {
    val perpetual: Boolean get() = expires <= 0L

    fun expired(today: LocalDate = LocalDate.now()): Boolean = !perpetual && today.toEpochDay() > expires

    /** Days until the key stops working; null for a key that never does. */
    fun daysLeft(today: LocalDate = LocalDate.now()): Long? = if (perpetual) null else (expires - today.toEpochDay()).coerceAtLeast(0)

    /**
     * True in the last week of a key's term. Keys are passes for a month or a year, checked
     * offline, so a renewal is a new key — worth saying before the old one lapses rather than
     * after the widgets have gone quiet.
     */
    fun endingSoon(today: LocalDate = LocalDate.now()): Boolean = daysLeft(today)?.let { it <= 7 } ?: false

    /** "Yours, for good" or "Runs until 3 April 2027". */
    fun validity(today: LocalDate = LocalDate.now()): String = when {
        perpetual -> "Yours, for good"
        expired(today) -> "Ran out on " + LocalDate.ofEpochDay(expires).let { "${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar { c -> c.uppercase() }} ${it.year}" }
        else -> "Runs until " + LocalDate.ofEpochDay(expires).let { "${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar { c -> c.uppercase() }} ${it.year}" }
    }
}

/** Why a key was turned away, in words that belong on screen. */
sealed interface KeyResult {
    data class Good(val licence: Licence) : KeyResult
    data class Bad(val reason: String) : KeyResult
    data object Empty : KeyResult
}

object Keys {
    /**
     * The public half of Quadrant's signing pair. The private half lives on one machine and
     * never enters this repository; `tools/mint-licence.sh` is what uses it.
     */
    const val PUBLIC_SPKI_BASE64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEmxp5cbn6DK3bBZFTo7mCzu/SBUlQ" +
        "kPsirN9m4iwkyYgHsQbIB4lJt4S0Z8KasvUBG96IDUMoDsbliO/CS3KjoQ=="

    /** Where keys are sold: the plans on the Quadrant page. Blank until that page exists. */
    const val WHERE_TO_BUY = Links.PLANS

    /** The one line of maths: prefix, payload, signature. */
    const val PREFIX = "QD1"

    /** java.util.Base64.getUrlDecoder(): the URL alphabet, padding optional. */
    private val url64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

    /**
     * Proves a pasted key and says what it grants.
     *
     * Everything is done locally with the bundled public key: a forged key fails the
     * signature, an edited key fails the signature, and an honest key works on a phone that
     * has never been online.
     */
    fun check(raw: String, today: LocalDate = LocalDate.now()): KeyResult {
        val text = raw.filterNot { it.isWhitespace() }
        if (text.isEmpty()) return KeyResult.Empty
        val parts = text.split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return KeyResult.Bad("That doesn't look like a Quado key.")
        val payload = runCatching { url64.decode(parts[1]) }.getOrNull()
            ?: return KeyResult.Bad("That key is damaged. Try copying it again.")
        val signature = runCatching { url64.decode(parts[2]) }.getOrNull()
            ?: return KeyResult.Bad("That key is damaged. Try copying it again.")

        val ok = runCatching {
            Crypto.ecdsaP256Sha256Verify(Base64.Default.decode(PUBLIC_SPKI_BASE64), payload, signature)
        }.getOrElse { false }
        if (!ok) return KeyResult.Bad("That key isn't signed by Quado.")

        val fields = payload.decodeToString().split(';')
        if (fields.size < 6 || fields[0] != PREFIX) return KeyResult.Bad("That key was made for a newer version of Quado.")
        val tier = Plan.fromKey(fields[1])
        if (tier == Plan.FREE) return KeyResult.Bad("That key doesn't carry a plan.")
        val licence = Licence(
            tier = tier,
            holder = fields[5].ifBlank { "You" },
            issued = fields[2].toLongOrNull() ?: 0L,
            expires = fields[3].toLongOrNull() ?: 0L,
            id = fields[4],
        )
        if (licence.expired(today)) return KeyResult.Bad("That key ran out on ${LocalDate.ofEpochDay(licence.expires).let { "${it.dayOfMonth} ${it.month.fullName()} ${it.year}" }}.")
        return KeyResult.Good(licence)
    }

    /** The licence a stored key grants, or null while there is no working key. */
    fun licenceOf(stored: String, today: LocalDate = LocalDate.now()): Licence? =
        (check(stored, today) as? KeyResult.Good)?.licence

    /** What the app should unlock. No key means Free, which is a whole app in itself. */
    fun planOf(stored: String, today: LocalDate = LocalDate.now()): Plan =
        licenceOf(stored, today)?.tier ?: Plan.FREE

    /** The exact bytes a minting tool signs. Kept here so the two can never drift apart. */
    fun payloadOf(tier: Plan, issued: Long, expires: Long, id: String, holder: String): String =
        listOf(PREFIX, tier.key, issued.toString(), expires.toString(), id, holder.replace(';', ' ')).joinToString(";")
}

/**
 * The places outside the app that the app points at — one page for keys and for the desktop
 * downloads, so everything someone might want from Quadrant is in the same spot.
 *
 * Every link is blank until the page it names exists. A blank link is never opened: the app
 * says what is coming instead, because a link to nowhere is worse than no link. Setting one
 * constant here is all it takes for both apps to start pointing at it.
 */
object Links {
    /** The Quadrant page itself — the site in `site/` once it is published. */
    const val HOME = "https://quadoai.com"

    /** The plans and the checkout, on that page. */
    const val PLANS = ""

    /** Windows, Mac and Linux installers, on that page. */
    const val DOWNLOADS = ""

    /** The Google Play listing, once there is one. */
    const val PLAY = ""

    /**
     * Whether a copy installed from Google Play may show the website's lower prices. Play's
     * payments policy only allows pointing people at a cheaper web checkout inside its
     * external offers programme (the US, UK and EEA since 30 June 2026, with Play still taking
     * its service fee on those sales). Leave this false until Quado is enrolled; the direct
     * download and the desktop app always show the website price.
     */
    const val WEB_PRICES_IN_PLAY = false
}
