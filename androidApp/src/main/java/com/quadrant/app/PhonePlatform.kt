package com.quadrant.app

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import com.quadrant.app.data.Attachments
import com.quadrant.app.ui.AudioRow

/** What the shared screens (:ui) ask of the phone, answered the Android way. */
class PhonePlatform(private val context: Context) : PlatformActions {
    // Quado accounts (7.9): the shared screens' buttons, run by the phone's account code.
    override fun buyPlan(plan: com.quadrant.core.data.Plan, term: String) = com.quadrant.app.account.AccountPhone.buy(context, plan, term)
    override fun showLinkCode() = com.quadrant.app.account.AccountPhone.startShow(true)
    override fun joinByLinkCode() = com.quadrant.app.account.AccountPhone.startShow(false)
    override fun restorePurchase() { com.quadrant.app.account.AccountPhone.restoring.value = true }
    override fun startTrial() = com.quadrant.app.account.AccountPhone.startTrial()
    override fun linkedDevices() { com.quadrant.app.account.AccountPhone.devicesOpen.value = true }
    override fun scanLinkCode() = com.quadrant.app.account.AccountPhone.startScan()
    override fun canScan(): Boolean = context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)
    override fun studentDiscount() { com.quadrant.app.account.AccountPhone.studenting.value = true }

    /** Hands the place's words to whichever maps app the phone has; nothing is looked up here. */
    override fun openInMaps(place: String) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place.trim())))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(geo) }
            .onFailure { Toast.makeText(context, "There's no maps app on this phone to open it in.", Toast.LENGTH_SHORT).show() }
    }

    override fun recordingExists(filesKey: String, name: String): Boolean =
        Attachments.storedDir(context, filesKey).resolve(name).exists()

    override suspend fun pdfLocked(file: com.quadrant.core.data.StoredFile): Boolean =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.quadrant.app.data.PdfOps.looksLocked(Attachments.file(context, "file-" + file.id, file.name))
        }

    override fun thumbnail(file: com.quadrant.core.data.StoredFile, size: Int): androidx.compose.ui.graphics.ImageBitmap? =
        Attachments.fileThumbnail(context, file, size)?.asImageBitmap()

    override fun hideKeyboard() = com.quadrant.app.ui.dropKeyboard(context)

    override fun appVersion(): String? =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()

    override fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    override fun installedFromPlay(): Boolean = fromPlay(context)

    // Google Play (7.20.1): a copy from Play buys only through Play's checkout, and offers nothing to tap until Play's plans load.
    override fun canBuy(): Boolean = !fromPlay(context) || com.quadrant.app.account.PlayBilling.ready()
    override fun storePrice(plan: com.quadrant.core.data.Plan, term: String): String? =
        if (fromPlay(context)) com.quadrant.app.account.PlayBilling.price(plan, term) else null
    override fun deleteAccount() = com.quadrant.app.account.AccountPhone.deleteAccount()

    companion object {
        @Volatile private var fromPlayCache: Boolean? = null

        /** True when Google Play installed this copy (asked once per process). */
        fun fromPlay(context: Context): Boolean = fromPlayCache ?: runCatching {
            val installer = if (android.os.Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
            installer == "com.android.vending"
        }.getOrDefault(false).also { fromPlayCache = it }
    }

    override suspend fun quadoCacheBytes(): Long? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.assist.LocalModel.cacheBytes(context) }

    /** Read again on every return to the app, so a speech app installed meanwhile shows up. */
    @Composable
    override fun speechSupport(): SpeechSupport {
        var onDevice by remember { mutableStateOf(com.quadrant.app.assist.SpeechAccess.onDeviceAvailable(context)) }
        var anyService by remember { mutableStateOf(com.quadrant.app.assist.SpeechAccess.serviceExists(context)) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            onDevice = com.quadrant.app.assist.SpeechAccess.onDeviceAvailable(context)
            anyService = com.quadrant.app.assist.SpeechAccess.serviceExists(context)
            onPauseOrDispose {}
        }
        // Quado's own ears are only looked for (an asset listing) when the phone has no recogniser.
        return SpeechSupport(
            onDevice = onDevice,
            ownEars = !onDevice && com.quadrant.app.assist.OwnEars.usable(context),
            anyService = anyService,
        )
    }

    override fun licences(): List<LicenceEntry> =
        com.quadrant.core.data.Licences.forPhone().map { LicenceEntry(it.name, it.role, it.licence, it.text, it.link) }

    override fun licenceText(file: String): String? = com.quadrant.core.data.Licences.text(file)
}

/** Gives the shared screens below it the phone's maps, files and voice note player. */
@Composable
fun ProvidePhonePlatform(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val platform = remember(context) { PhonePlatform(context) }
    CompositionLocalProvider(
        LocalPlatform provides platform,
        LocalAudioRow provides { id, att, editable, onRemove -> AudioRow(id, att, editable, onRemove) },
        LocalAttachmentUi provides PhoneAttachmentUi,
        content = content,
    )
}

/** The phone's attachment gallery (pictures, PDFs, MediaPlayer for recordings) for the shared notes. */
object PhoneAttachmentUi : AttachmentUi {
    @Composable
    override fun Gallery(
        noteId: String,
        attachments: List<com.quadrant.core.data.Attachment>,
        editable: Boolean,
        onOpenPdf: (com.quadrant.core.data.Attachment) -> Unit,
        onRemove: (com.quadrant.core.data.Attachment) -> Unit,
        onCaption: (com.quadrant.core.data.Attachment, String) -> Unit,
        onSize: (com.quadrant.core.data.Attachment, Int) -> Unit,
        onView: (com.quadrant.core.data.Attachment) -> Unit,
    ) = com.quadrant.app.ui.AttachmentGallery(noteId, attachments, editable, onOpenPdf, onRemove, onCaption, onSize, onView)
}
