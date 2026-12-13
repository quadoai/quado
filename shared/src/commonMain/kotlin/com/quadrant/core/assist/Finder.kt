package com.quadrant.core.assist

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Quado beyond the app (2026-11-29, the user: "if the user has a mail service on their computer/phone,
 * have the ability for Quado to read it and schedule tasks, events ... with users consent"). Mail on the
 * computer and notifications on the phone come here, are read on the device with the same reader as
 * everything typed into Quado, and what holds a day, a time or a thing to do becomes a [Find]: an
 * offer in "Found for you". Nothing is added until the person says yes, and nothing leaves the device.
 *
 * The rule is narrow on purpose: a message needs both a day or time and a reason to act (an
 * appointment, a deadline, a booking, an invitation) and none of the marks of promotion or one time
 * codes. Missing a find is better than a list full of sales.
 */
object Finder {
    data class Find(
        val id: String,
        /** "mail" or "notification". */
        val source: String,
        /** The app the notification came from, or the mail account. */
        val app: String,
        val from: String,
        val subject: String,
        /** A short piece of the message, shown with the offer. */
        val snippet: String,
        val at: Long,
        /** "event" or "task". */
        val kind: String,
        val title: String,
        val date: String,
        val time: String = "",
        val endTime: String = "",
        /** "new", "added" or "dismissed". */
        val status: String = "new",
    )

    private val promo = Regex("""(?i)\b(unsubscribe|newsletter|% off|percent off|sale ends|limited time|deal of|coupon|promo code|shop now|black friday|cyber monday|free shipping|verification code|one[ -]time (?:code|password)|security code|passcode is|otp\b|sign[ -]in attempt|password reset|reset your password|confirm your email)""")
    private val act = Regex("""(?i)\b(appointment|appt|meeting|interview|call with|scheduled|reschedul\w*|reservation|reserved|booking|booked|check[ -]?in|flight|boarding|departs?|exam|test on|quiz|class|lecture|due|deadline|submit|submission|assignment|homework|rsvp|invit\w+|event|party|dinner|lunch|webinar|conference|renew\w*|expires?|payment due|bill is due|pay by|pick ?up|drop ?off|delivery|arriving|appointment reminder|reminder|don't forget|remember to|starts? at|begins? at)\b""")
    private val clean = Regex("""(?i)^\s*((re|fwd?|fw)\s*:\s*|reminder\s*:\s*|confirmed\s*:\s*|confirmation\s*:\s*|\[[^]]{1,20}]\s*)+""")

    /**
     * Reads one message. [subject] may be blank (a notification's title stands in), [body] is the text.
     * Returns a find, or null when nothing in it is worth offering.
     */
    fun look(source: String, app: String, from: String, subject: String, body: String, at: Long, today: LocalDate): Find? {
        val text = (subject.trim() + ". " + body.trim()).take(1_500)
        if (text.length < 8 || promo.containsMatchIn(text) || !act.containsMatchIn(text)) return null
        // The sentence that carries the day or time reads best on its own; then the subject with it.
        val sentences = body.split(Regex("""(?<=[.!?])\s+|\n+""")).map { it.trim() }.filter { it.length in 6..300 }
        val tries = listOfNotNull(subject.takeIf { it.isNotBlank() }) + sentences.take(8).map { s -> if (subject.isBlank()) s else "$subject. $s" }
        for (t in tries) {
            // Only a piece that says a day or a time itself: a bare subject would land on today.
            val sg = runCatching { Refine.readAll(Refine.normalise(t), today) }.getOrNull() ?: continue
            if (sg.date == null && sg.dayMention == null && sg.start == null && sg.days.isEmpty()) continue
            val kinds = if (Regex("""(?i)\b(due|deadline|submit|pay by|renew|expires?|remember to|don't forget)\b""").containsMatchIn(t)) listOf("task", "event") else listOf("event", "task")
            for (k in kinds) {
                val p = Quado.quick(t, today, k) ?: continue
                val made = when (val sg = p.suggestion) {
                    is Suggestion.NewEvent -> sg.event.takeIf { it.date.isNotBlank() && it.date >= today.toString() }?.let { e ->
                        Find(id(source, from, subject, at), source, app, from, subject, snippet(body), at, "event", title(subject, e.title), e.date, e.time, endOf(e.time, e.durationMin))
                    }
                    is Suggestion.NewTask -> sg.task.takeIf { it.dueDate.isNotBlank() && it.dueDate >= today.toString() }?.let { task ->
                        Find(id(source, from, subject, at), source, app, from, subject, snippet(body), at, "task", title(subject, task.text), task.dueDate, task.dueTime)
                    }
                    else -> null
                }
                // "Thanks for the meeting on November 3" reads as next November: a day more than six months
                // out only counts when the message writes the year.
                if (made != null && runCatching { LocalDate.parse(made.date) }.getOrNull()?.let { it > today.plus(kotlinx.datetime.DatePeriod(months = 6)) && !t.contains(it.year.toString()) } == true) continue
                if (made != null) return made
            }
        }
        return null
    }

    /** The subject, cleaned of "Re:" and "Reminder:", makes the best name; else what the reader made of it. */
    private fun title(subject: String, read: String): String {
        val s = subject.replace(clean, "").trim().trimEnd('.', '!')
        return (if (s.length in 3..70) s else tidy(read)).take(80)
    }

    /** "Your dentist appointment is on Tuesday" becomes "Dentist appointment": no "your", nothing after the verb. */
    private fun tidy(read: String): String {
        var t = read.trim().replace(Regex("""(?i)^(your|my|the|a|an|reminder:?)\s+"""), "")
        t = t.split(Regex("""(?i)\s+(is|are|was|will be|has been|on|at|for|starts?|begins?|tomorrow|today|this|next)\b""")).first().trim().trimEnd(',', '.', ':')
        if (t.split(' ').size < 1 || t.length < 3) t = read.trim()
        return t.replaceFirstChar { it.uppercase() }
    }

    private fun endOf(time: String, minutes: Int): String = runCatching {
        val t = kotlinx.datetime.LocalTime.parse(time).toSecondOfDay() + minutes * 60
        if (t >= 86_400) "" else kotlinx.datetime.LocalTime.fromSecondOfDay(t).toString().take(5)
    }.getOrDefault("")

    private fun snippet(body: String) = body.replace(Regex("""\s+"""), " ").trim().take(160)

    private fun id(source: String, from: String, subject: String, at: Long) = "find-" + (source + from + subject + at).hashCode().toUInt().toString(36)

    // ---- the list, kept on the device only (never synced, never backed up) ----

    const val MAX = 100

    fun encode(list: List<Find>): String = JSONArray().apply {
        list.takeLast(MAX).forEach { f ->
            put(JSONObject().put("id", f.id).put("source", f.source).put("app", f.app).put("from", f.from).put("subject", f.subject)
                .put("snippet", f.snippet).put("at", f.at).put("kind", f.kind).put("title", f.title).put("date", f.date)
                .put("time", f.time).put("endTime", f.endTime).put("status", f.status))
        }
    }.toString()

    fun decode(text: String?): List<Find> = runCatching {
        val a = JSONArray(text ?: return emptyList())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Find(o.optString("id"), o.optString("source"), o.optString("app"), o.optString("from"), o.optString("subject"), o.optString("snippet"),
                o.optLong("at"), o.optString("kind"), o.optString("title"), o.optString("date"), o.optString("time"), o.optString("endTime"), o.optString("status", "new"))
        }
    }.getOrDefault(emptyList())

    /** Adds [f] unless the same message is already there; the newest [MAX] are kept. */
    fun with(list: List<Find>, f: Find): List<Find> = if (list.any { it.id == f.id || (it.title == f.title && it.date == f.date) }) list else (list + f).takeLast(MAX)
}
