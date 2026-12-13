package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Exact answers to the questions people ask their planner. The model is a poor reader of
 * lists; the data is right here, so schedule questions are answered from it and the model's
 * sentence is only used when nothing here fits.
 */
internal object Answers {

    fun answer(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>, today: LocalDate): String? {
        val t = text.lowercase().trim().trimEnd('?', '.', '!')
        val sg = Refine.read(text, today)

        // "What's next?", "what's next on my calendar?": the next thing still to come.
        if (Regex("""^(?:what(?:'s| is)|whats)\s+(?:up\s+)?next\b|^what(?:'s| is) coming up next\b|^(?:what(?:'s| is)|whats) my next (?:thing|event|appointment)\b""").containsMatchIn(t)) {
            val now = kotlinx.datetime.LocalDateTime.now()
            val next = Dates.occurrencesBetween(events.filter { !it.inTrash }, today, today.plusDays(60))
                .filter { o -> o.allDay && o.date > today.toString() || !o.allDay && kotlinx.datetime.LocalDateTime.of(LocalDate.parse(o.date), kotlinx.datetime.LocalTime.parse(o.time)) > now }
                .minByOrNull { it.date + it.time }
            val due = tasks.filter { !it.done && !it.inTrash && it.dueDate >= today.toString() }.minByOrNull { it.dueDate + it.dueTime.ifBlank { "23:59" } }
            return when {
                next == null && due == null -> "Nothing coming up. Your calendar is clear."
                next == null -> "Nothing on the calendar. Next due: “${due!!.text}”, ${day(due.dueDate, today)}."
                else -> "Next: “${next.title}”, ${day(next.date, today)}${if (next.allDay) ", all day" else " at " + Dates.time12(next.time)}." +
                    (due?.takeIf { it.dueDate <= next.date }?.let { "\nDue before then: “${it.text}”, ${day(it.dueDate, today)}." } ?: "")
            }
        }
        // "when is the dentist" / "when's my next exam"
        Regex("""\b(?:when(?:'s| is| are)|what time(?:'s| is)?)\s+(?:my\s+|the\s+|our\s+)?(?:next\s+)?(.+)$""").find(t)?.let { m ->
            val target = m.groupValues[1].trim()
            val hit = events.filter { it.title.lowercase().contains(target) || target.contains(it.title.lowercase()) }
            val nextOcc = Dates.occurrencesBetween(hit, today, today.plusDays(120)).minByOrNull { it.date + it.time }
            if (nextOcc != null) return "${nextOcc.title}: ${day(nextOcc.date, today)}${if (nextOcc.allDay) ", all day" else " at " + Dates.time12(nextOcc.time)}."
            val task = tasks.firstOrNull { !it.done && (it.text.lowercase().contains(target) || target.contains(it.text.lowercase())) }
            if (task != null) return if (task.dueDate.isBlank()) "“${task.text}” has no date yet." else "“${task.text}” is due ${day(task.dueDate, today)}${if (task.dueTime.isNotBlank()) " at " + Dates.time12(task.dueTime) else ""}."
            if (hit.isEmpty() && target.length > 2) return "I can't find “$target” in your events or tasks."
        }
        if (FIRST.containsMatchIn(t)) return firstThing(tasks, today)
        // overdue
        if (Regex("""\boverdue\b|\bbehind on\b|\bmissed\b""").containsMatchIn(t)) {
            val over = tasks.filter { !it.done && it.dueDate.isNotBlank() && it.dueDate < today.toString() }
            return when {
                over.isEmpty() -> "Nothing is overdue."
                over.size == 1 -> "One thing is overdue: “${over[0].text}”, due ${Dates.prettyIso(over[0].dueDate)}."
                else -> "${over.size} things are overdue.\n" + over.take(8).joinToString("\n") { "- ${it.text}, due ${Dates.prettyIso(it.dueDate)}" } +
                    (if (over.size > 8) "\n- and ${over.size - 8} more" else "")
            }
        }
        // "what's in do first"
        Quadrant.entries.firstOrNull { q -> t.contains(q.title.lowercase()) && Regex("""\b(what|which|show|list|anything)\b""").containsMatchIn(t) }?.let { q ->
            val inQ = tasks.filter { !it.done && it.quadrant == q.id }
            return when {
                inQ.isEmpty() -> "${q.title} is empty."
                inQ.size == 1 -> "Just one in ${q.title}: “${inQ[0].text}”."
                else -> "${inQ.size} in ${q.title}.\n" + inQ.take(10).joinToString("\n") { "- ${it.text}" + if (it.dueDate.isNotBlank()) ", due ${Dates.prettyIso(it.dueDate)}" else "" } +
                    (if (inQ.size > 10) "\n- and ${inQ.size - 10} more" else "")
            }
        }
        // notes
        if (Regex("""\bnotes?\b""").containsMatchIn(t) && Regex("""\b(show|list|what|which|my notes)\b""").containsMatchIn(t)) {
            val live = notes.filter { !it.inTrash }
            return if (live.isEmpty()) "You have no notes yet." else "You have ${live.size} note${if (live.size == 1) "" else "s"}.\n" +
                live.take(10).joinToString("\n") { "- " + it.title.ifBlank { it.body.lineSequence().firstOrNull().orEmpty().take(40) } } +
                (if (live.size > 10) "\n- and ${live.size - 10} more" else "")
        }
        // "What's due?", "what have I got coming up?": the coming week, from today.
        if (Regex("""^(?:what(?:'s| is)?|whats|anything|is anything)\s+(?:\w+\s+)?(?:due|coming up|upcoming|next)\b(?:\s+soon)?\??$|^what (?:have i got|do i have) coming up\??$""").containsMatchIn(t)) {
            val soon = tasks.filter { !it.done && !it.inTrash && it.dueDate.isNotBlank() && it.dueDate >= today.toString() && it.dueDate <= today.plusDays(7).toString() }
                .sortedBy { it.dueDate + it.dueTime }
            val late = tasks.count { !it.done && !it.inTrash && it.dueDate.isNotBlank() && it.dueDate < today.toString() }
            val tail = if (late > 0) "\nAnd $late overdue. Ask “what's overdue?” to see ${if (late == 1) "it" else "them"}." else ""
            return when {
                soon.isEmpty() -> "Nothing is due in the next week.$tail"
                soon.size == 1 -> "“${soon[0].text}” is due ${day(soon[0].dueDate, today)}${if (soon[0].dueTime.isNotBlank()) " at " + Dates.time12(soon[0].dueTime) else ""}.$tail"
                else -> "${soon.size} due in the next week:\n" + soon.take(10).joinToString("\n") { "- ${it.text}, ${day(it.dueDate, today)}${if (it.dueTime.isNotBlank()) " at " + Dates.time12(it.dueTime) else ""}" } + tail
            }
        }
        // a day or a range
        val range = when {
            // From today to the week's end; on its last day, the coming seven (7.6.10: "what's due
            // this week?" asked on a Saturday means the days ahead, not the ones gone).
            Regex("""\bthis week\b""").containsMatchIn(t) -> Dates.startOfWeek(today).plusDays(6).let { end -> if (end <= today) today to today.plusDays(6) else today to end }
            Regex("""\bnext week\b""").containsMatchIn(t) -> Dates.startOfWeek(today).plusWeeks(1) to Dates.startOfWeek(today).plusWeeks(1).plusDays(6)
            Regex("""\bweekend\b""").containsMatchIn(t) -> today.nextOrSame(DayOfWeek.SATURDAY).let { it to it.plusDays(1) }
            sg.date != null -> sg.date to sg.date
            Regex("""\b(today|tonight|on my plate|do i have|what's on|whats on|what is on|what do i have|schedule)\b""").containsMatchIn(t) -> today to today
            else -> null
        } ?: return null
        val (from, to) = range
        val evs = Dates.occurrencesBetween(events, from, to).sortedWith(compareBy({ it.date }, { it.time }))
        val due = tasks.filter { !it.done && it.dueDate.isNotBlank() && it.dueDate >= from.toString() && it.dueDate <= to.toString() }.sortedBy { it.dueDate + it.dueTime }
        val count = Regex("""\bhow many\b""").containsMatchIn(t)
        val label = if (from == to) day(from.toString(), today).replaceFirstChar { it.uppercase() } else "${Dates.prettyIso(from.toString())} to ${Dates.prettyIso(to.toString())}"
        if (count) return "$label: ${due.size} ${if (due.size == 1) "task" else "tasks"} due and ${evs.size} ${if (evs.size == 1) "event" else "events"}."
        if (Regex("""\bfree\b""").containsMatchIn(t)) {
            return if (evs.isEmpty()) "$label looks free." else "$label has ${evs.size} ${if (evs.size == 1) "event" else "events"}: " + evs.take(5).joinToString(", ") { "${it.title}${if (it.allDay) "" else " " + Dates.time12(it.time)}" } + "."
        }
        if (evs.isEmpty() && due.isEmpty()) return "$label: nothing scheduled and nothing due."
        // A short look is a sentence; anything more is laid out to scan.
        if (evs.size + due.size == 1) {
            evs.firstOrNull()?.let { return "$label: ${it.title}${if (it.allDay) ", all day" else " at " + Dates.time12(it.time)}." }
            return "$label: “${due[0].text}” is due${if (due[0].dueTime.isNotBlank()) " at " + Dates.time12(due[0].dueTime) else ""}."
        }
        return buildString {
            val lower = label.replaceFirstChar { it.lowercase() }
            append("Here's what's on ${if (lower == "today" || lower == "tomorrow" || lower == "yesterday") lower else "for $label"}.")
            if (evs.isNotEmpty()) {
                append("\n## On the calendar")
                evs.take(10).forEach { e -> append("\n- ").append(if (e.allDay) "All day" else Dates.time12(e.time)).append(if (from != to) ", ${Dates.prettyIso(e.date)}" else "").append(" · ").append(e.title) }
                if (evs.size > 10) append("\n- and ${evs.size - 10} more")
            }
            if (due.isNotEmpty()) {
                append("\n## Due")
                due.take(10).forEach { k -> append("\n- ").append(k.text).append(if (from != to) ", ${Dates.prettyIso(k.dueDate)}" else "").append(if (k.dueTime.isNotBlank()) " at ${Dates.time12(k.dueTime)}" else "") }
                if (due.size > 10) append("\n- and ${due.size - 10} more")
            }
        }
    }

    private val NOTE_SEARCH = listOf(
        Regex("""^(?:which|what)\s+(?:of my\s+)?notes?\s+(?:mentions?|says?|has|have|contains?|talks? about|(?:is|are) about|includes?|(?:has|have) the word)\s+(.+)$"""),
        Regex("""^(?:find|search(?: for)?|look for|show me|where(?:'s| is| are))\s+(?:my\s+|the\s+|a\s+)?notes?\s+(?:about|on|with|for|mentioning|that (?:mentions?|says?|has)|containing|called)\s+(.+)$"""),
        Regex("""^(?:search|look through|check)\s+(?:my\s+|the\s+)?notes\s+for\s+(.+)$"""),
        Regex("""^where did i (?:write|note|put|save|jot)(?: down)?(?: about)?\s+(.+)$"""),
        Regex("""^do i have (?:a |any )?notes?\s+(?:about|on|with|mentioning)\s+(.+)$"""),
        Regex("""^(?:is|was) (?:there )?(.+?) in (?:any of )?my notes$"""),
    )

    /**
     * "Which note mentions Red Rocks?", "search my notes for the gate code" (7.6.10): the notes that
     * have it, and the line it is on. Null when the question isn't a search of their notes.
     */
    fun notesMentioning(text: String, notes: List<Note>): String? {
        val t = text.lowercase().trim().trimEnd('?', '.', '!').replace(Regex("""^(?:(?:can|could) you\s+)?(?:please\s+)?"""), "")
        val term = NOTE_SEARCH.firstNotNullOfOrNull { it.find(t)?.groupValues?.get(1) }
            ?.trim()?.trim('"', '\'', '“', '”')?.replace(Regex("""^(?:the|a|an|my)\s+"""), "")?.takeIf { it.length >= 2 } ?: return null
        val live = notes.filter { !it.inTrash }
        val words = term.split(Regex("""\W+""")).filter { it.length > 2 }
        fun has(s: String) = s.contains(term, true) || (words.size > 1 && words.all { s.contains(it, true) })
        val hits = live.filter { has(it.title) || has(it.body) }
        fun line(n: Note): String = n.body.lineSequence().map { it.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ").trim() }.firstOrNull { has(it) }.orEmpty()
        fun name(n: Note) = n.title.ifBlank { n.body.lineSequence().firstOrNull().orEmpty().take(40) }
        return when {
            hits.isEmpty() -> "None of your notes mention “$term”."
            hits.size == 1 -> "“${name(hits[0])}” has it" + (line(hits[0]).takeIf { it.isNotBlank() }?.let { ": “$it”." } ?: ".")
            else -> "${hits.size} notes mention “$term”:\n" + hits.take(8).joinToString("\n") { n -> "- " + name(n) + (line(n).takeIf { it.isNotBlank() && !it.equals(name(n), true) }?.let { ": $it" } ?: "") } +
                (if (hits.size > 8) "\n- and ${hits.size - 8} more" else "")
        }
    }

    /** "What should I work on first?" (7.6.10): asked on every plan, so it never waits on the model. */
    val FIRST = Regex("""\bwhat should i (?:do|work on|focus on|tackle|start(?: with| on)?|get done|prioriti[sz]e|be doing)\b|\bwhere (?:should|do) i (?:start|begin)\b|\bwhat(?:'s| is) (?:my )?(?:most )?(?:important|urgent|pressing)\b|\bwhat (?:to|do i) do (?:first|next|now)\b|\bwhat(?:'s| is) my (?:top|first) (?:task|priority)\b""", RegexOption.IGNORE_CASE)

    fun firstThing(tasks: List<Task>, today: LocalDate): String {
        val open = tasks.filter { !it.done && !it.inTrash }
        fun soonest(l: List<Task>) = l.sortedWith(compareBy({ it.dueDate.ifBlank { "9999" } }, { it.dueTime.ifBlank { "23:59" } }))
        fun due(k: Task) = if (k.dueDate.isBlank()) "" else ", due ${day(k.dueDate, today)}${if (k.dueTime.isNotBlank()) " at " + Dates.time12(k.dueTime) else ""}"
        // Overdue first, then Do first, then whatever in Schedule is due soonest, then the rest.
        val late = soonest(open.filter { it.dueDate.isNotBlank() && it.dueDate < today.toString() })
        val ranked = (late + soonest(open.filter { it.quadrant == Quadrant.DO.id }) + soonest(open.filter { it.quadrant == Quadrant.SCHEDULE.id && it.dueDate.isNotBlank() }) +
            soonest(open)).distinctBy { it.id }
        val top = ranked.firstOrNull() ?: return "Nothing is waiting on you. Your list is clear."
        val why = when {
            top in late -> "it's overdue"
            top.quadrant == Quadrant.DO.id -> "it's in Do first"
            else -> "it's due soonest"
        }
        val next = ranked.drop(1).take(2)
        return "Start with “${top.text}”: $why${due(top)}." +
            (if (next.isEmpty()) "" else "\nAfter that:\n" + next.joinToString("\n") { "- ${it.text}${due(it)}" })
    }

    private fun day(iso: String, today: LocalDate): String = when (Dates.daysUntil(iso)) {
        0L -> "today"; 1L -> "tomorrow"; -1L -> "yesterday"
        else -> {
            val d = Dates.parseIso(iso)
            if (d != null && d.isAfter(today) && d.isBefore(today.plusDays(7))) d.dayOfWeek.fullName() else Dates.prettyIsoLong(iso)
        }
    }
}
