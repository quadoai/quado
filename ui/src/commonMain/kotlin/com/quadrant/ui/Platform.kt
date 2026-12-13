package com.quadrant.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.time.TimeSource

/**
 * What the shared screens ask of the system they run on (Phase B). Each app hands its own
 * [PlatformActions] in through [LocalPlatform] and its sound player through [LocalSfx]; a screen
 * never reaches for Android, the desktop or the iPhone directly. Defaults do nothing, so previews
 * and tests need no setup.
 */
interface PlatformActions {
    /** Opens a typed place in the device's maps app (the phone: a geo: link). */
    fun openInMaps(place: String) {}

    /** True when a voice recording [name] of the item stored under [filesKey] is still on this device. */
    fun recordingExists(filesKey: String, name: String): Boolean = false

    /** True when the stored PDF [file] asks for a password before it opens (checked off the main thread). */
    suspend fun pdfLocked(file: com.quadrant.core.data.StoredFile): Boolean = false

    /** A small picture of the stored image [file], at most [size] pixels across, or null. */
    fun thumbnail(file: com.quadrant.core.data.StoredFile, size: Int): androidx.compose.ui.graphics.ImageBitmap? = null

    /** Puts the on screen keyboard away (the phone's IME ignores Compose's controller in places). */
    fun hideKeyboard() {}

    /** This copy's version as the system knows it ("7.7.9"), or null when it can't say. */
    fun appVersion(): String? = null

    /** A short line at the bottom of the screen that goes away by itself (the phone's Toast). */
    fun toast(text: String) {}

    /** True when this copy came from Google Play, where website prices wait for Play's programme. */
    fun installedFromPlay(): Boolean = false

    /** How much room Quado's working files take now, in bytes (counted off the main thread), or null. */
    suspend fun quadoCacheBytes(): Long? = null

    /**
     * What this device can do with speech (Settings → Quado → the speech service switch). The
     * phone reads it again whenever the person comes back, so a speech app installed meanwhile
     * shows up.
     */
    @Composable
    fun speechSupport(): SpeechSupport = SpeechSupport()

    /** What this app is built from, in the order Help & about → Third party licences lists it. */
    fun licences(): List<LicenceEntry> = emptyList()

    /** A licence text that ships with the app, by its file name ("NOTICE.txt" is the model's notice), or null. */
    fun licenceText(file: String): String? = null

    // ---- Quado accounts (7.9): each app runs these with its own account code ----

    /** Opens the checkout for [plan] by the [term] ("month" or "year"), tied to this device's account. */
    fun buyPlan(plan: com.quadrant.core.data.Plan, term: String) {}

    /** Shows a QR code a new device opens to join this account. */
    fun showLinkCode() {}

    /** Opens the way to join another device's account by its QR code. */
    fun joinByLinkCode() {}

    /** Opens Restore a purchase (the receipt's email and a six digit code). */
    fun restorePurchase() {}

    /** Opens the in-app scanner for a link code (phones; a computer shows its code instead). */
    fun scanLinkCode() {}

    /** True when this device can scan codes itself (it has a camera). */
    fun canScan(): Boolean = false

    /** Opens Linked devices: every device on the account, and Unlink. */
    fun linkedDevices() {}

    /** Deletes this account on the server after the owner check, then gives this device fresh codes with sync off (7.20.1). */
    fun deleteAccount() {}

    /**
     * Whether this copy may offer a way to buy right now. A copy from Google Play buys only through Play's
     * checkout, so it says false until Play's plans have loaded (7.20.1); everywhere else, true.
     */
    fun canBuy(): Boolean = true

    /** The store's own price for [plan] by the [term] ("month" or "year"), formatted for the person's country, or null. */
    fun storePrice(plan: com.quadrant.core.data.Plan, term: String): String? = null

    /** Starts the 14 day Ultra trial for this account (no card, no email). */
    fun startTrial() {}

    /** Opens the student check (a code to a school email, then 40% off a year). */
    fun studentDiscount() {}
}

val LocalPlatform = staticCompositionLocalOf<PlatformActions> { object : PlatformActions {} }

/** How speech becomes words on this device, for the line under Settings' speech service switch. */
class SpeechSupport(
    /** The device turns speech into words by itself. */
    val onDevice: Boolean = false,
    /** Quado's own recogniser can listen; only asked when there is none of the device's own. */
    val ownEars: Boolean = false,
    /** A speech recognition app is installed. */
    val anyService: Boolean = false,
)

/** One thing on the licences page: its name, what it does for Quado, its licence and where the terms are. */
class LicenceEntry(
    val name: String,
    val role: String,
    val licence: String,
    /** The bundled text's file name for [PlatformActions.licenceText], or null when the terms are linked. */
    val text: String?,
    val link: String = "",
)

/** The app's sounds, by meaning. Each system maps them to its own files. */
enum class Sound { TAP, ADD, DONE, DELETE, UNDO, SWIPE, OPEN, CLOSE, SEND, REPLY, TIMER_START, TIMER_END, NOPE, WELCOME }

/** Plays a [Sound] (or nothing, when sounds are off or the system has none). */
val LocalSfx = staticCompositionLocalOf<(Sound) -> Unit> { {} }

private val started = TimeSource.Monotonic.markNow()

/** Milliseconds on a clock that only moves forward (for "just now" checks, never for dates). */
fun uptimeMillis(): Long = started.elapsedNow().inWholeMilliseconds

/** Back (the phone's back gesture or button) while [enabled]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/**
 * A voice recording's row (play, scrub, remove when [editable]); each system plays audio its own
 * way. Arguments: the item's files key, the recording, editable, and what removing it does.
 */
val LocalAudioRow = staticCompositionLocalOf<@Composable (String, com.quadrant.core.data.Attachment, Boolean, (com.quadrant.core.data.Attachment) -> Unit) -> Unit> { { _, _, _, _ -> } }

/** True while the on screen keyboard is up. */
@Composable
expect fun imeVisible(): Boolean

/** A file size the way people say it: 812 B, 34 KB, 2.4 MB. */
fun sizeLabel(bytes: Long): String = when {
    bytes >= 1L shl 20 -> { val tenths = (bytes * 10 + 524288) / 1048576; "${tenths / 10}.${tenths % 10} MB" }
    bytes >= 1L shl 10 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/**
 * A note's attached files (pictures, PDFs, recordings) as the system shows them; the phone draws
 * pictures and plays audio with its own tools. Same arguments as the phone's gallery.
 */
interface AttachmentUi {
    @Composable
    fun Gallery(
        noteId: String,
        attachments: List<com.quadrant.core.data.Attachment>,
        editable: Boolean,
        onOpenPdf: (com.quadrant.core.data.Attachment) -> Unit,
        onRemove: (com.quadrant.core.data.Attachment) -> Unit,
        onCaption: (com.quadrant.core.data.Attachment, String) -> Unit,
        onSize: (com.quadrant.core.data.Attachment, Int) -> Unit,
        onView: (com.quadrant.core.data.Attachment) -> Unit,
    ) {}
}

val LocalAttachmentUi = staticCompositionLocalOf<AttachmentUi> { object : AttachmentUi {} }

/** The attachments of a note, drawn by the system's [AttachmentUi]. */
@Composable
fun AttachmentGallery(
    noteId: String,
    attachments: List<com.quadrant.core.data.Attachment>,
    editable: Boolean,
    onOpenPdf: (com.quadrant.core.data.Attachment) -> Unit,
    onRemove: (com.quadrant.core.data.Attachment) -> Unit,
    onCaption: (com.quadrant.core.data.Attachment, String) -> Unit,
    onSize: (com.quadrant.core.data.Attachment, Int) -> Unit,
    onView: (com.quadrant.core.data.Attachment) -> Unit,
) = LocalAttachmentUi.current.Gallery(noteId, attachments, editable, onOpenPdf, onRemove, onCaption, onSize, onView)
