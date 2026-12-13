package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * The two kinds of context a conversation has, both of which Quado used to lose.
 *
 * The first is **what was just done**: "add that to the calendar as well" is about the thing
 * from the last answer, not a new item called "calendar". [followUp] resolves those.
 *
 * The second is **a request carrying more than one thing**: "45 push-ups tomorrow and a
 * dentist appointment the day after — the dentist is at 4pm and lasts an hour, the push-ups
 * at 10am" is three sentences about two items, one of which is described later than it is
 * named. [pieces] pulls those apart and gives each piece the details that belong to it.
 */
internal object Context {

    // ---- what was just done ----

    private val PRONOUN = Regex("""\b(that|it|this|those|them|the same)\b""", RegexOption.IGNORE_CASE)
    private val CALENDAR = Regex("""\b(?:on|onto|in|into|to)\s+(?:the\s+|my\s+)?calendar\b""", RegexOption.IGNORE_CASE)
    private val MATRIX = Regex("""\b(?:on|onto|in|into|to)\s+(?:the\s+|my\s+)?(?:matrix|quadrant|board)\b""", RegexOption.IGNORE_CASE)
    private val SCRAP = Regex("""^\s*(?:actually\s+)?(?:no,?\s+)?(?:delete|remove|cancel|scrap|bin|forget|undo|take\s+that\s+back)\b""", RegexOption.IGNORE_CASE)
    private val CHANGE = Regex("""\b(?:make it|change it to|move it to|shift it to|push it to|actually|instead|rather)\b""", RegexOption.IGNORE_CASE)
    private val ALSO = Regex("""\b(?:too|as well|also|aswell|and that)\b""", RegexOption.IGNORE_CASE)

    /**
     * An answer to a request that is about the last thing Quado made, or null when the request
     * stands on its own. [made] is what the previous answer created, newest last.
     */
    fun followUp(
        text: String,
        made: List<Quado.Made>,
        tasks: List<Task>,
        events: List<Event>,
        notes: List<Note>,
        today: LocalDate,
    ): Quado.Answer? {
        if (made.isEmpty()) return null
        val t = text.trim()
        // "Remind me an hour before" straight after something was made is about those things
        // — all of them, if the last answer made several.
        if (Batch.isModifier(t)) return modify(t, made, tasks, events, today)
        // A follow-up is short and refers back. A fresh sentence with its own subject is not one.
        val refers = refersBack(t)
        if (!refers) return null

        // The thing being talked about: the one named, else the last one made.
        val target = made.lastOrNull { m -> m.title.isNotBlank() && t.contains(m.title.take(18), ignoreCase = true) } ?: made.last()
        val task = tasks.firstOrNull { it.id == target.id }
        val event = events.firstOrNull { it.id == target.id }
        val note = notes.firstOrNull { it.id == target.id }
        val name = task?.text ?: event?.title ?: note?.title ?: target.title

        // "Scrap that."
        if (SCRAP.containsMatchIn(t)) {
            val suggestion = when {
                task != null -> Suggestion.DeleteTask(task, "Taking it back")
                event != null -> Suggestion.DeleteEvent(event, "Taking it back")
                note != null -> Suggestion.DeleteNote(note, "Taking it back")
                else -> return null
            }
            return Quado.Answer(listOf(Quado.Proposal(suggestion, name)), reply = "Right. “$name” goes.")
        }

        // "Put that on the calendar as well."
        if (CALENDAR.containsMatchIn(t)) {
            if (event != null) return Quado.Answer(emptyList(), reply = "“$name” is already on the calendar.")
            if (task != null) {
                if (task.dueDate.isBlank()) {
                    return Quado.Answer(emptyList(), reply = "What day should “$name” be on the calendar?", options = listOf("Today", "Tomorrow", "This weekend"))
                }
                return Quado.Answer(
                    listOf(Quado.Proposal(Suggestion.LinkTaskToCalendar(task, "On the calendar too"), "${com.quadrant.core.time.Dates.prettyIso(task.dueDate)} · ${task.effectiveTime}")),
                    reply = "“$name” is on the calendar too, ${com.quadrant.core.time.Dates.prettyIso(task.dueDate)}, ${com.quadrant.core.time.Dates.timeShort(task.effectiveTime)}.",
                )
            }
        }

        // "And put it in the matrix."
        if (MATRIX.containsMatchIn(t)) {
            if (task != null) return Quado.Answer(emptyList(), reply = "“$name” is already ${com.quadrant.core.data.inBoxPhrase(task.quadrant)}.")
            if (event != null) {
                val quadrant = Refine.quadrantMention(t) ?: Quadrant.SCHEDULE
                return Quado.Answer(
                    listOf(Quado.Proposal(Suggestion.LinkEventToMatrix(event, quadrant, "In ${quadrant.title}"), quadrant.title)),
                    reply = "“$name” is in ${quadrant.title} as well now.",
                )
            }
        }

        // "Actually, make it 3pm." / "Move it to Friday."
        val signals = Refine.read(t, today)
        if (CHANGE.containsMatchIn(t) && (signals.date != null || signals.start != null)) {
            val date = signals.date ?: com.quadrant.core.time.Dates.parseIso(task?.dueDate ?: event?.date.orEmpty()) ?: today
            val time = signals.start
            val suggestion = when {
                task != null -> Suggestion.RescheduleTask(task, date, time, "Moved")
                event != null -> Suggestion.RescheduleEvent(event, date, time, "Moved")
                else -> return null
            }
            val when_ = com.quadrant.core.time.Dates.prettyIsoLong(date.toString()) + (time?.let { ", ${com.quadrant.core.time.Dates.timeShort(it.toString().take(5))}" } ?: "")
            return Quado.Answer(listOf(Quado.Proposal(suggestion, when_)), reply = "“$name” moves to $when_.")
        }
        return null
    }

    /** "On the calendar", "into my calendar". */
    fun mentionsCalendar(text: String): Boolean = CALENDAR.containsMatchIn(text)

    /** Does this message point back at the last answer ("that", "it", "too")? */
    fun refersBack(text: String): Boolean = PRONOUN.containsMatchIn(text) || ALSO.containsMatchIn(text)

    /** A reminder or a length for what the last answer made. */
    private fun modify(text: String, made: List<Quado.Made>, tasks: List<Task>, events: List<Event>, today: LocalDate): Quado.Answer? {
        val signals = Refine.read(text, today)
        val reminder = signals.reminderMin
        val length = signals.durationMin
        if (reminder == null && length == null) return null
        val change = listOfNotNull(
            reminder?.let { if (it == 0) "no reminder" else "remind ${com.quadrant.core.data.Reminder.label(it).lowercase()}" },
            length?.let { "${com.quadrant.core.time.Dates.durationLabel(it)} long" },
        ).joinToString(", ")
        val proposals = made.mapNotNull { m ->
            tasks.firstOrNull { it.id == m.id }?.let { t ->
                val after = t.copy(reminderMin = reminder ?: t.reminderMin, durationMin = length ?: t.durationMin)
                Quado.Proposal(Suggestion.UpdateTask(t, after, "Updated"), change)
            } ?: events.firstOrNull { it.id == m.id }?.let { e ->
                val after = e.copy(reminderMin = reminder ?: e.reminderMin, durationMin = length ?: e.durationMin)
                Quado.Proposal(Suggestion.UpdateEvent(e, after, "Updated"), change)
            }
        }
        if (proposals.isEmpty()) return null
        val names = proposals.joinToString(" and ") { "“${it.suggestion.title}”" }
        return Quado.Answer(proposals, reply = "Done. $names: $change.")
    }
}
