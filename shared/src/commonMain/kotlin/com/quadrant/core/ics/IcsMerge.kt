package com.quadrant.core.ics

import com.quadrant.core.data.Event
import com.quadrant.core.data.Reminder
import com.quadrant.core.time.*

/**
 * What opening a calendar file would change (7.1.0): which events are new, which are already
 * here and need moving because the sender changed them, which are here already exactly as they
 * are, and which the file says are off. Both apps show this before (or instead of) asking, and
 * apply it the same way, so opening an invite twice never makes a second copy.
 */
object IcsMerge {

    class Plan(
        val added: List<Event>,
        /** Each pair is the event as it is here, then as the file has it now. */
        val updated: List<Pair<Event, Event>>,
        val unchanged: List<Event>,
        /** Events here that the file cancels. */
        val removed: List<Event>,
        /**
         * Events here that are the file's event already (same name, day and time) but didn't know
         * its UID: they learn it quietly, so the sender's next change finds them.
         */
        val linked: List<Event> = emptyList(),
    ) {
        val isEmpty: Boolean get() = added.isEmpty() && updated.isEmpty() && removed.isEmpty()
        /** The first thing this touches, to open the calendar on its day. */
        val firstDate: String? get() = (added.map { it.date } + updated.map { it.second.date } + unchanged.map { it.date }).minOrNull()
        val count: Int get() = added.size + updated.size + removed.size
    }

    /**
     * Lines the file up against what's here. A file without a reminder of its own gets the
     * person's usual one ([defaultReminder]), so a dentist's appointment still rings.
     */
    fun plan(invite: Ics.Invite, existing: List<Event>, defaultReminder: Int = Reminder.NONE): Plan {
        val live = existing.filter { !it.inTrash && !it.isGenerated }
        val added = mutableListOf<Event>()
        val updated = mutableListOf<Pair<Event, Event>>()
        val unchanged = mutableListOf<Event>()
        val taken = mutableSetOf<String>()
        val linked = mutableListOf<Event>()
        invite.events.forEach { raw ->
            val ev = if (raw.reminderMin == Reminder.NONE && defaultReminder != Reminder.NONE && !raw.allDay) raw.copy(reminderMin = defaultReminder) else raw
            val uid = ev.sourceUid
            // The same invite (its UID), or one of Quado's own exports coming back ("<id>@quadrant.app").
            val match = live.firstOrNull { it.id !in taken && uid.isNotBlank() && it.sourceUid == uid }
                ?: live.firstOrNull { it.id !in taken && uid.endsWith("@quadrant.app") && it.id == uid.removeSuffix("@quadrant.app") }
            if (match != null) {
                taken += match.id
                val after = match.copy(
                    title = ev.title, date = ev.date, time = ev.time, durationMin = ev.durationMin, allDay = ev.allDay,
                    location = ev.location, notes = ev.notes.ifBlank { match.notes },
                    repeat = ev.repeat, repeatEvery = ev.repeatEvery, repeatDays = ev.repeatDays, repeatUntil = ev.repeatUntil,
                    // Days taken off here (a cancelled or moved occurrence) stay off: a series update
                    // rarely repeats them, and dropping them brought the moved day back twice.
                    repeatCount = ev.repeatCount,
                    skipDates = (match.skipDates.split(',') + ev.skipDates.split(',')).map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted().joinToString(","),
                    // Their reminder if the file has one, else whatever the person had set here.
                    reminderMin = if (raw.reminderMin != Reminder.NONE) raw.reminderMin else match.reminderMin,
                    sourceUid = uid.ifBlank { match.sourceUid },
                )
                if (same(match, after)) unchanged += match else updated += match to after
                return@forEach
            }
            // No UID to go on: the same title at the same time on the same day is the same thing.
            val twin = live.firstOrNull { it.id !in taken && it.title.trim().equals(ev.title.trim(), true) && it.date == ev.date && (it.allDay && ev.allDay || it.time == ev.time) }
            if (twin != null) {
                taken += twin.id
                unchanged += twin
                if (uid.isNotBlank() && twin.sourceUid.isBlank()) linked += twin.copy(sourceUid = uid)
            } else added += ev
        }
        // A series here that loses a day (one occurrence cancelled, or moved to a day of its own).
        invite.skipped.groupBy({ it.first }, { it.second }).forEach { (uid, days) ->
            val series = live.firstOrNull { it.sourceUid == uid } ?: return@forEach
            val already = updated.indexOfFirst { it.first.id == series.id }
            val base = if (already >= 0) updated[already].second else series
            val skip = base.skipDates.split(',').filter { it.isNotBlank() }
            val more = days.filter { it !in skip }
            if (more.isEmpty()) return@forEach
            val after = base.copy(skipDates = (skip + more).distinct().joinToString(","))
            if (already >= 0) updated[already] = series to after
            else { updated += series to after; unchanged.removeAll { it.id == series.id } }
        }
        // Whole series cancelled by UID; a single cancelled day is handled as a skip above.
        val removed = live.filter { it.sourceUid.isNotBlank() && (it.sourceUid in invite.cancelled || it.sourceUid.substringBefore('#').substringBefore(Ics.SPREAD) in invite.cancelled) }
        return Plan(added, updated, unchanged, removed, linked)
    }

    private fun same(a: Event, b: Event) =
        a.title == b.title && a.date == b.date && a.time == b.time && a.durationMin == b.durationMin && a.allDay == b.allDay &&
            a.location == b.location && a.repeat == b.repeat && a.repeatDays == b.repeatDays && a.repeatUntil == b.repeatUntil &&
            a.repeatCount == b.repeatCount && a.repeatEvery == b.repeatEvery && a.skipDates == b.skipDates && a.notes == b.notes

    // ---- The words both apps show (one place, so the phone and the computer say the same) ----

    /** The question over the events: what opening the file will do. */
    fun title(plan: Plan): String = when {
        onlyMoves(plan) && plan.updated.none { moved(it.first, it.second) } -> "Update your calendar?"
        onlyMoves(plan) -> "Move it in your calendar?"
        onlyCancels(plan) -> "Take it off your calendar?"
        plan.count == 1 -> "Add this to your calendar?"
        else -> "Add these to your calendar?"
    }

    fun confirm(plan: Plan): String = when {
        onlyMoves(plan) && plan.updated.none { moved(it.first, it.second) } -> "Update"
        onlyMoves(plan) -> "Move it"
        onlyCancels(plan) -> "Remove it"
        plan.count == 1 -> "Add"
        else -> "Add all"
    }

    /** For an invitation: what Quado keeps, and what stays with the email. */
    const val KEEPS = "Quado keeps invitations as ordinary events. Who sent it goes in the notes, but the guest list stays in the email, and the sender can't update it here."
    const val MOVES = "If the time changes, open the new invitation they send and Quado will move it for you."
    const val DONT_ASK = "Don't ask again"
    const val DONT_ASK_LINE = "Calendar files go straight in. Settings → Calendar turns this back on."
    const val SETTING = "Explain invitations before adding them"
    const val SETTING_LINE = "When you open a calendar file from an email, Quado says what it keeps and asks first. Off, it adds them straight away."

    private fun moved(a: Event, b: Event) = a.date != b.date || a.time != b.time || a.allDay != b.allDay

    /** What changed, under an updated event: "Was Thu, Oct 15 at 3:00 PM", or "Off on Tue, Oct 20". */
    fun change(before: Event, after: Event): String {
        if (moved(before, after)) return "Was ${whenOf(before)}"
        val off = after.skipDates.split(',').filter { it.isNotBlank() } - before.skipDates.split(',').filter { it.isNotBlank() }.toSet()
        if (off.isNotEmpty()) return "Off on " + off.joinToString(", ") { d -> whenOf(before.copy(date = d)).substringBefore(" at ").substringBefore(", all day") }
        if (before.repeatEvery != after.repeatEvery || before.repeat != after.repeat || before.repeatDays != after.repeatDays) return "Repeats differently now"
        return "Details changed"
    }

    private fun onlyMoves(plan: Plan) = plan.added.isEmpty() && plan.removed.isEmpty() && plan.updated.isNotEmpty()
    private fun onlyCancels(plan: Plan) = plan.added.isEmpty() && plan.updated.isEmpty() && plan.removed.isNotEmpty()

    /** The banner once it's done: "Added Dentist, Thu Oct 15 at 3:00 PM", or what didn't fit. */
    fun doneLine(plan: Plan, addedNow: Int): String {
        val done = Plan(plan.added.take(addedNow), plan.updated, plan.unchanged, plan.removed)
        return when {
            addedNow < plan.added.size && addedNow == 0 && plan.updated.isEmpty() && plan.removed.isEmpty() -> "No room for more this week. Nothing was added."
            addedNow < plan.added.size -> "Added $addedNow of ${plan.added.size}. That's all the room this week has."
            done.count == 1 && plan.added.size == 1 -> "Added " + summary(done)
            done.count == 1 && plan.updated.size == 1 -> "Moved " + summary(done)
            done.count == 1 && plan.removed.size == 1 -> "Taken off: ${plan.removed[0].title}"
            else -> summary(done).replaceFirstChar { it.uppercase() }
        }
    }

    /** "Thu, Oct 15 at 3:00 PM", "Thu, Oct 15, all day". */
    fun whenOf(e: Event): String {
        val today = kotlinx.datetime.LocalDate.now()
        val d = com.quadrant.core.time.Dates.parseIso(e.date)
        val day = when {
            d == null -> e.date
            d == today || d == today.plusDays(1) || d == today.minusDays(1) -> com.quadrant.core.data.ItemView.dayWords(e.date, today)
            d.year == today.year -> d.format("EEE, MMM d")
            else -> d.format("EEE, MMM d, yyyy")
        }
        return if (e.allDay) "$day, all day" else "$day at ${com.quadrant.core.time.Dates.time12(e.time)}"
    }

    /** What the file is, said the way a person would: "Dentist, Thu Oct 15 at 3:00 PM" or "3 events". */
    fun summary(plan: Plan): String {
        val one = plan.added.singleOrNull() ?: plan.updated.singleOrNull()?.second
        if (plan.count == 1 && one != null) return one.title + ", " + whenOf(one)
        return listOfNotNull(
            plan.added.size.takeIf { it > 0 }?.let { if (it == 1) "1 new event" else "$it new events" },
            plan.updated.size.takeIf { it > 0 }?.let { if (it == 1) "1 moved" else "$it moved" },
            plan.removed.size.takeIf { it > 0 }?.let { if (it == 1) "1 cancelled" else "$it cancelled" },
        ).joinToString(", ")
    }
}
