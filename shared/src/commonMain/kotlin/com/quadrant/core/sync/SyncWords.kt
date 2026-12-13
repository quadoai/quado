package com.quadrant.core.sync

import com.quadrant.core.data.Settings

/**
 * The Sync page's words, the same on the phone and the computer (2026-11-28, the user: the sync
 * settings looked cluttered; make them easy to follow). The page follows the settings research
 * (Android's settings guidelines, Material's list detail pattern): the one switch first with its
 * state beneath it, then devices, then security, and the rarely used rest folded under More options
 * with a line naming what is inside.
 */
object SyncWords {
    /** The line under the Sync switch. [here] is "phone" or "computer". */
    fun status(s: Settings, last: Triple<Boolean, String, Long>?, here: String, ago: (Long) -> String): String = when {
        !s.syncEnabled -> "Off. Everything stays on this $here."
        !s.syncCloud && s.syncUrl.isBlank() -> "On, but your own server needs an address. It's under More options."
        last == null -> "On. The first round runs in a moment."
        last.first -> "On. Last synced ${ago(last.third)}."
        else -> "On. Last try: ${last.second}"
    }

    /** The short line on the list of categories. */
    fun summary(s: Settings, last: Triple<Boolean, String, Long>?, ago: (Long) -> String): String = when {
        !s.syncEnabled -> "Off"
        last?.first == true -> "On · synced ${ago(last.third)}"
        else -> "On"
    }

    const val DEVICES_TITLE = "Linked devices"
    const val DEVICES_LINE = "Every phone and computer on your account"
    const val LINK = "Link a device"
    const val LINK_TITLE = "Link a device"
    const val SCAN = "Scan a code"
    const val SCAN_LINE = "Your other device shows a code. Point this phone at it."
    const val SHOW = "Show a code"
    const val SHOW_LINE = "For a new phone or computer joining this account."
    const val JOIN = "Join my other device"
    const val JOIN_LINE = "Shows a code that brings this device onto the account you already use elsewhere."

    // ---- the sync PIN (Signal's PIN): digits by default, letters if the person wants ----
    const val PIN_TITLE = "Sync PIN"
    fun pinLine(s: Settings): String =
        if (s.lanPin.isBlank()) "Off. Add one so your codes alone can't open your account."
        else "On. A new device asks for it when you type your codes; a QR code brings it along."
    fun pinKind(pin: String): String = if (pin.isNotEmpty() && pin.all { it.isDigit() }) "digits" else "letters"
    fun pinRule(letters: Boolean): String =
        if (letters) "At least ${Identity.PIN_MIN} letters or numbers." else "At least ${Identity.PIN_MIN} digits."
    fun pinOk(pin: String, letters: Boolean): Boolean =
        Identity.pinOk(pin) && (letters || pin.trim().all { it.isDigit() })
    const val PIN_ABOUT = "Your other devices link again afterwards, and a QR code brings the PIN along. Nobody can reset it for you, so keep it somewhere safe."
    const val PIN_LETTERS = "Use letters too"
    const val PIN_DIGITS = "Use digits only"
    const val PIN_REMOVE = "Remove the sync PIN"
    fun pinSaved(pin: String): String =
        if (pin.isBlank()) "Sync PIN removed. Link your other devices again with a QR code."
        else "Sync PIN set. Link your other devices again with a QR code."

    const val MORE = "More options"
    const val MORE_LINE = "Your codes, typing them in, a new passcode, mobile data, your own server, deleting the account"
    const val CODES_ABOUT = "Your User ID and sync passcode are the account. A QR code is easier, but you can type both on another device instead."
    const val TYPE_CODES = "Type codes instead"
    const val TYPE_CODES_LINE = "Join another device's account by typing its codes."
    const val NEW_PASSCODE_LINE = "Your other devices link again afterwards."

    // ---- deleting the account (7.20.1): the app's half of Play's account deletion rule; quadoai.com/delete is the other ----
    const val DELETE = "Delete Quado account"
    const val DELETE_LINE = "Removes your account from our server. Everything on this device stays."
    const val DELETE_ASK = "Delete your Quado account?"
    const val DELETE_BODY = "Our server forgets this account: its devices, its plan and the sealed sync copy. Your tasks, events and notes stay on every device, and this one gets fresh codes with sync off. Paying for a plan? Cancel it first where you bought it, because deleting doesn't stop billing. This can't be undone."
    const val DELETE_YES = "Delete account"
    const val DELETE_DONE = "Account deleted. Everything on this device stays, with sync off."
    const val DELETE_FAILED = "The account wasn't deleted. Check the internet and try again."
}
