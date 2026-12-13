package com.quadrant.app.notify

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.quadrant.app.data.Repository
import com.quadrant.core.assist.Finder
import com.quadrant.core.data.Content
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Found for you on the phone (2026-11-29, the user: Quado should read mail and more "with users consent
 * and permissions"). Android only runs this after the person turns on notification access for Quado
 * in the system's own settings, and can turn it off there any time. Each notification's title and text
 * go through [Finder] on the phone; only offers are kept, in "Found for you", and only until the person
 * adds or dismisses them. Nothing is sent anywhere, and the notification itself is left untouched.
 */
class FoundListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName || sbn.isOngoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (n.category in setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM, Notification.CATEGORY_CALL)) return
        val x = n.extras ?: return
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (text.isBlank()) return
        val app = appName(this, sbn.packageName)
        scope.launch {
            val repo = Repository(applicationContext)
            if (!repo.settingsNow().readNotifications) return@launch
            val today = java.time.LocalDate.now().let { kotlinx.datetime.LocalDate(it.year, it.monthValue, it.dayOfMonth) }
            // A mail app puts the sender in the title and the subject first in the text.
            val f = Finder.look("notification", app, title, "", text.take(2_000), sbn.postTime, today) ?: return@launch
            Content(repo.asStore()).addFind(f)
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        fun appName(context: Context, pkg: String): String = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        /** True when the person has given Quado notification access in the system's settings. */
        fun allowed(context: Context): Boolean =
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
