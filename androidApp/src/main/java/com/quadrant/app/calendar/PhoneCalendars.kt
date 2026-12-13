package com.quadrant.app.calendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.quadrant.core.data.CalendarLinks
import com.quadrant.core.data.Event
import com.quadrant.core.data.LinkedCalendars
import com.quadrant.core.data.Reminder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Connected calendars on the phone (7.19.0): the calendars Android already holds (Google, Outlook,
 * Samsung, anything a calendar app syncs) read through CalendarContract, plus private calendar links.
 * Read only, on the phone; nothing is written back and nothing is kept in Quado's data.
 */
object PhoneCalendars {
    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun links(context: Context) = CalendarLinks(context.filesDir)

    /** Everything linked for this phone: its calendars when switched on and allowed, and the links. */
    fun events(
        context: Context, phoneOn: Boolean,
        from: LocalDate = LocalDate.now().minusDays(60), to: LocalDate = LocalDate.now().plusDays(366),
    ): List<Event> =
        (if (phoneOn && allowed(context)) read(context, from, to) else emptyList()) + runCatching { links(context).events() }.getOrDefault(emptyList())

    /** Occurrences between [day0] and [day1], already expanded by Android. */
    private fun read(context: Context, day0: LocalDate, day1: LocalDate): List<Event> = runCatching {
        val zone = ZoneId.systemDefault()
        val from = day0.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day1.atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, from); android.content.ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME, CalendarContract.Instances.STATUS,
            CalendarContract.Instances.VISIBLE,
        )
        val out = mutableListOf<Event>()
        context.contentResolver.query(uri, cols, null, null, CalendarContract.Instances.BEGIN)?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(9) == 0 || c.getInt(8) == CalendarContract.Instances.STATUS_CANCELED) continue
                val begin = c.getLong(1); val end = c.getLong(2); val allDay = c.getInt(6) == 1
                // All day instances are stored at UTC midnight; timed ones are real moments.
                val start = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneId.of("UTC") else zone)
                // shortcut: a timed event longer than a day shows on its first day only; spread it like all day ones if people ask.
                out += LinkedCalendars.spread(Event(
                    id = "ph:${c.getLong(0)}:$begin",
                    title = c.getString(3)?.takeIf { it.isNotBlank() } ?: "Untitled event",
                    date = start.toLocalDate().toString(),
                    time = if (allDay) "00:00" else "%02d:%02d".format(java.util.Locale.ROOT, start.hour, start.minute),
                    durationMin = if (allDay) 24 * 60 else ((end - begin) / 60_000L).toInt().coerceIn(5, 24 * 60),
                    location = c.getString(4).orEmpty(),
                    notes = c.getString(5).orEmpty().take(2000),
                    reminderMin = Reminder.NONE,
                    allDay = allDay,
                    category = LinkedCalendars.PREFIX + (c.getString(7)?.takeIf { it.isNotBlank() } ?: "Phone"),
                ), if (allDay) ((end - begin) / 86_400_000L).toInt() else 1)
            }
        }
        out
    }.getOrDefault(emptyList())
}

/**
 * Wakes when anything in the phone's calendars changes, even with Quado closed, and arms Up next
 * again (7.19.0). A content trigger job fires once, so it asks for the next change each time.
 */
class CalendarChangeJob : android.app.job.JobService() {
    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val repo = com.quadrant.app.data.Repository(applicationContext)
            val on = runCatching { repo.settingsNow().phoneCalendars }.getOrDefault(false)
            if (on) runCatching { com.quadrant.app.notify.Reminders.reschedule(applicationContext, repo) }
            watch(applicationContext, on)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: android.app.job.JobParameters): Boolean = false

    companion object {
        private const val ID = 0x51ca1
        /** Watches the phone's calendars while [on] (the setting) and allowed; otherwise stops watching. */
        fun watch(context: Context, on: Boolean) {
            val js = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            if (!on || !PhoneCalendars.allowed(context)) { js.cancel(ID); return }
            val job = android.app.job.JobInfo.Builder(ID, android.content.ComponentName(context, CalendarChangeJob::class.java))
                .addTriggerContentUri(android.app.job.JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI, android.app.job.JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(5_000).setTriggerContentMaxDelay(60_000)
                .build()
            runCatching { js.schedule(job) }
        }
    }
}
