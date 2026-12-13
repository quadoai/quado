package com.quadrant.core.assist

import com.quadrant.core.time.pad2
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * How Quado works out what a message is for, before anything is made of it.
 *
 * Every message is read for four things, in this order:
 *
 * 1. **The need**: change something, remove it, finish it, ask about it, or something new.
 * 2. **The target**: a thing named in the message ("the trip ideas note", "the dentist"), or the
 *    thing the conversation is about: what the last answer made, changed or talked about, even
 *    when the message never says "it" ("actually make it 11", "no, Wednesday", "never mind").
 * 3. **The change**: what is added to it or altered (a time, a day, a reminder, a place, a box,
 *    steps, lines in a note), with a bare hour read against the time it already has ("move it
 *    to 8" after a 7pm dinner is 8pm).
 * 4. **The how**: handed to [Focus.act], which knows every change a task, an event or a note can
 *    take, with the message rewritten to point at the target ("pin the trip ideas note" becomes
 *    "pin it" about Trip ideas).
 *
 * Anything that isn't about an existing thing returns null, and the message is read as a new
 * request the usual way. The user's complaint this answers: Quado lost the thread ("no wait,
 * Wednesday" became a task called "No wait") and didn't know the things it was told about by name.
 */
object Understand {

    /** What was worked out: the target, why it was chosen, and the message pointed at it. */
    data class Reading(val target: Quado.Made, val via: String, val text: String, val need: Need)

    enum class Need { CHANGE, REMOVE, FINISH, ASK }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // ---- the conversation's subject ----

    /**
     * What the conversation is about now: the last answer's focus, else the one thing it made,
     * looking back past turns that made nothing and were about nothing (small talk, a setting,
     * a refusal), up to four turns.
     */
    fun subject(turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? {
        for (turn in turns.reversed().take(4)) {
            turn.focus?.let { f -> return alive(f, tasks, events, notes) }
            turn.made.singleOrNull()?.let { m -> return alive(m, tasks, events, notes) }
            // Several made at once: no single subject, unless named.
            if (turn.made.size > 1) return null
            // A turn that made nothing and was about nothing (small talk, a setting, a refusal, a
            // look at the week) leaves the subject where it was.
        }
        return null
    }

    private fun alive(f: Quado.Made, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? = when (f.kind) {
        "note" -> notes.firstOrNull { it.id == f.id && !it.inTrash && !it.isLocked }?.let { Focus.of(it) }
        "task" -> tasks.firstOrNull { it.id == f.id && !it.inTrash }?.let { Focus.of(it) }
        "event" -> events.firstOrNull { it.id == f.id && !it.inTrash }?.let { Focus.of(it) }
        else -> null
    }

    /**
     * True when the message names a thing that isn't the conversation's subject ("and the dentist
     * to 4pm" while the gym is in focus): then the named thing is the target, never the subject.
     */
    fun namesAnother(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>): Boolean {
        val subject = subject(turns, tasks, events, notes) ?: return false
        // A new name isn't a reference: "rename it to Plan the trip" is about the subject, not "Trip ideas".
        val probe = NEW_NAME.replace(text, "")
        val n = named(probe, tasks, events, notes, emptyList()) ?: return false
        // A stray word of a title ("add steps outline, draft…" isn't "Essay outline") only counts said as "the …".
        if (n.score < 0.5 && !r("""\b(?:the|my|our)\s+(?:\S+\s+)?$""").containsMatchIn(probe.substring(0, n.start).lowercase())) return false
        return n.made.id != subject.id && !r("""\b(?:at|in)\s+(?:the\s+)?$""").containsMatchIn(text.substring(0, n.start).lowercase())
    }

    private val POLITE_LEAD = r("""^(?:(?:please|pls|can you|could you|would you|will you|ok|okay|so|just|go ahead and)\s*,?\s+)+""")

    // ---- a new name, said any way ----

    /**
     * A correction of a name (7.7.6, the user: Quado named an event "School Hand", and "the event
     * name is called school not school hand" was then read as a new thing to make). Every way of
     * saying it is turned into "rename it to X", pointed at the thing: the one named by the old
     * name when "not Y" names one, else the conversation's subject. A day or a time is never a name
     * ("Thursday, not Wednesday" stays a move).
     */
    fun rename(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>, today: LocalDate): Reading? {
        val raw = CORRECTING.replace(text.trim().replace(POLITE_LEAD, "").replace(r("""[,\s]+(?:please|pls|thanks|thank you|thx|ty|cheers)[.!]*$"""), "").trim(), "").trim().trimEnd('.', '!')
        var strong = true
        val found = NAMED_AS.firstNotNullOfOrNull { it.matchEntire(raw) }
            ?: run { strong = false; NOT_THAT.matchEntire(raw) }
            ?: return null
        var said = found.groups["new"]?.value?.trim().orEmpty()
        var old = found.groups["old"]?.value?.trim()
        // "call it School not School Hand": the old name rides at the end.
        if (old == null) OLD_TAIL.find(said)?.let { m -> old = m.groupValues[1].trim(); said = said.substring(0, m.range.first).trim() }
        said = said.trim('"', '“', '”', '\'', '‘', '’', ',', ' ')
        if (said.isBlank() || said.length > 120 || said.split(Regex("""\s+""")).size > 12) return null
        val subject = subject(turns, tasks, events, notes)
        // A when is a move, never a name: "Thursday, not Friday" moves the subject (it used to make a task called "Not").
        Slots.read(said, today).let { s ->
            if ((s.date != null || s.start != null || s.days.isNotEmpty()) && s.title.isBlank())
                return subject?.let { Reading(it, "subject", "move it to $said", Need.CHANGE) }
        }
        val byOld = old?.let { o -> titled(o, tasks, events, notes) }
        // What the last answer made: with two made at once there is no single subject, so the one
        // the words point at ("the event", a word of its name) is meant.
        val kind = r("""\b(event|task|note)\b""").find(raw)?.groupValues?.get(1)?.lowercase()
        val recent = (listOfNotNull(subject) + turns.lastOrNull()?.made.orEmpty())
            .mapNotNull { alive(it, tasks, events, notes) }.distinctBy { it.id }
        fun overlaps(m: Quado.Made): Boolean {
            val mine = words(m.title).map { stem(it) }.filter { it !in STOP }.toSet()
            return (words(said) + words(old.orEmpty())).map { stem(it) }.any { it in mine }
        }
        val pointed = recent.filter { kind == null || it.kind == kind }.let { c -> c.singleOrNull() ?: c.filter(::overlaps).singleOrNull() }
        val target = when {
            byOld != null -> byOld
            // Said without a name word ("School, not School Hand"), it needs the old name or a recent thing it plainly fits.
            !strong -> pointed?.takeIf { overlaps(it) } ?: return null
            else -> pointed ?: subject ?: return null
        }
        // Already called that: still an answer about it, never a new thing made from the name.
        return Reading(target, if (byOld != null) "old name" else "subject", "rename it to $said", Need.CHANGE)
    }

    /** The thing whose title is exactly [title] (case and spacing aside), newest kept first. */
    private fun titled(title: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? {
        fun same(a: String) = a.trim().lowercase().replace(Regex("""\s+"""), " ") == title.trim().trim('"', '“', '”').lowercase().replace(Regex("""\s+"""), " ")
        events.lastOrNull { !it.inTrash && !it.isGenerated && same(it.title) }?.let { return Focus.of(it) }
        tasks.lastOrNull { !it.inTrash && same(it.text) }?.let { return Focus.of(it) }
        notes.lastOrNull { !it.inTrash && !it.isLocked && same(it.title) }?.let { return Focus.of(it) }
        return null
    }

    private const val THING = """(?:(?:the|this|that|my|its|it'?s)\s+)?(?:(?:event|task|note|item|thing|reminder|class|appointment)(?:'s)?\s+)?"""
    /** Name words said outright: "it's called X", "the event name is X", "name it X", "it should say X". */
    private val NAMED_AS = listOf(
        r("""^${THING}(?:name|title)\s+(?:is|was|should be|should have been|needs to be|has to be|must be|ought to be|is supposed to be)\s+(?:called\s+|named\s+|titled\s+)?(?<new>.+?)(?:,?\s+(?:not|instead of|rather than)\s+(?<old>.+))?$"""),
        r("""^(?:it|this|that|the event|the task|the note|${THING}(?:event|task|note))\s*(?:'s|s|\s+is|\s+was|\s+should be|\s+should have been|\s+needs to be|\s+is supposed to be|\s+was supposed to be|\s+is meant to be)\s+(?:called|named|titled)\s+(?<new>.+?)(?:,?\s+(?:not|instead of|rather than)\s+(?<old>.+))?$"""),
        r("""^(?:its|it'?s|it is)\s+(?:called|named|titled)\s+(?<new>.+?)(?:,?\s+(?:not|instead of|rather than)\s+(?<old>.+))?$"""),
        r("""^(?:the\s+)?(?:event|task|note)\s+(?:is\s+)?(?:called|named|titled)\s+(?<new>.+?)(?:,?\s+(?:not|instead of|rather than)\s+(?<old>.+))?$"""),
        r("""^(?:(?:re ?name|re ?title|call|name|title)\s+(?:it|this|that)\s+(?:to\s+|as\s+)?|(?:change|set|make|update|fix)\s+(?:the|its)\s+(?:name|title)\s+(?:to|as)\s+|(?:it|this|that)\s+should\s+(?:say|read|be called|be named)\s+)(?<new>.+?)(?:,?\s+(?:not|instead of|rather than)\s+(?<old>.+))?$"""),
        r("""^(?:i\s+)?(?:meant|said|typed|wrote|asked for)\s+(?<new>.+?),?\s+(?:not|instead of|rather than)\s+(?<old>.+)$"""),
    )
    /** "School, not School Hand": only when the second is a name that exists. */
    private val NOT_THAT = r("""^(?<new>[^,]+?),?\s+not\s+(?<old>.+)$""")
    private val OLD_TAIL = r(""",?\s+(?:not|instead of|rather than)\s+(.+)$""")

    /** "rename it to …", "call it …", "change the title to …": what follows is a name, not a thing named. */
    private val NEW_NAME = r("""\b(?:re ?name|re ?title|call|name|title)\s+(?:it|this|that)\s+(?:to\s+|as\s+)?.+$|\b(?:the|its)\s+(?:name|title)\s+(?:to|as|should be|is)\s+.+$|\brename\s+.+?\s+to\s+.+$""")

    // ---- reading a change to the subject ----

    /** A correction up front: "no", "no wait", "actually", "sorry, I meant". */
    // "Wait", "oh" and the like only count with a comma or a stop after them: "wait for the plumber
    // at 3" is a new thing, "wait, 10:30" is a correction.
    private val CORRECTING = r("""^(?:(?:(?:no+|nope|nah|oops|sorry|actually|scratch that|correction)[,.!\s]+)|(?:(?:wait|hmm|hm|um|oh|err|ah)[,.!]+\s*))+(?:i meant\s+|i mean\s+|make that\s+|rather\s+|it'?s\s+|should be\s+)?""")

    /** Taking the last thing back: "never mind", "delete it", "scrap that". */
    private val UNDO_IT = r("""^(?:(?:no+|nah|actually|oh)[,\s]+)?(?:never ?mind|forget (?:it|that|about it)|scrap (?:it|that)|cancel (?:it|that)|delete (?:it|that)|remove (?:it|that)|get rid of (?:it|that)|bin (?:it|that)|don'?t bother)(?:[,.\s]+(?:delete|remove|cancel|scrap) (?:it|that))?[\s.!]*$""")

    /** Finished: "done", "I did it", "finished it", "I just finished it". */
    private val DONE_IT = r("""^(?:i\s+)?(?:just\s+|already\s+|finally\s+)?(?:have\s+)?(?:done|did|finished|completed|sorted)(?:\s+(?:it|that|this))?(?:\s+(?:already|now|just now))?[\s.!]*$|^(?:it'?s|that'?s|this is|it is) (?:all )?(?:done|finished|sorted)(?:\s+(?:already|now))?[\s.!]*$|^(?:mark (?:it|that) )?(?:as )?done[\s.!]*$""")

    /** Plainly about the subject: a when, a reminder, a length, a place, a box, a name. */
    private val EDITS = r("""^(?:make|move|change|set|put|push|pull|shift|bump|switch|have|reschedule|postpone|delay|bring)\s+(?:it|that|this|the time|the day|the date|the reminder|its reminder|the length|the place|the location|the title|the name|the colou?r|the duration|the due date|the due time|the start time|the deadline|the estimate|the venue|the address|its \w+)\b|^(?:the\s+)?(?:duration|length|place|location|venue|address|estimate)\s+(?:is|should be|will be|of)?\s*\S|^due\s+\S|^(?:set|give me|add|send me)\s+(?:a\s+|an\s+|the\s+)?(?:reminder|alert)\b|^(?:make|mark)\s+(?:it|this)\s+(?:as\s+)?(?:urgent|a priority)\b|^(?:replace|swap)\s+\S|^(?:it'?s|it is|that'?s)\s+(?:at|on|in|due|for|from)\b|^(?:remind me(?!\s+(?:to\b|that\b|about\s+(?!it\b|this\b|that\b|them\b)))|reminder|no reminder|don'?t remind me)\b|^(?:it'?s|it is|that'?s|make it|have it)\s+(?:every|weekly|daily|monthly|yearly|fortnightly|on repeat|recurring|repeating)\b|^(?:for|it takes|takes|it'?ll take|lasts?)\s+(?:an?|one|two|three|four|half|\d)|^(?:at|on|to|by)\s+\S|^(?:call it|rename it|name it)\b|^(?:it'?s\s+)?(?:not urgent|urgent|important|not important)\b|^(?:schedule|delegate|eliminate)\s+(?:it|that|this)\b|^(?:also\s+)?(?:add|put|write|note)\s+(?:that\s+)?\S|^(?:and|also|plus)\s+\S|^(?:colou?r it|make it (?:red|orange|yellow|green|blue|purple|pink|grey|gray))\b""")

    /** A task's box in so many words, and nothing else. */
    private val BOX_EDIT = r("""^(?:(?:it'?s|that'?s|this is|it is)\s+)?(?:not\s+|really\s+|very\s+|super\s+)?(?:urgent|important|a priority)(?:\s+(?:at all|anymore|any more))?(?:[,.\s]+(?:(?:so|just|please)\s+)?(?:schedule|delegate|eliminate|do)\s+(?:it|that|this)(?:\s+first)?)?$|^(?:schedule|delegate|eliminate)\s+(?:it|that|this)$|^(?:do (?:it|that|this) first|put (?:it|that|this) in (?:do first|schedule|delegate|eliminate))$""")

    /** "11", "at 8", "to 4:30", "8pm": a time with nothing else. */
    private val BARE_HOUR = r("""^(?:(?:at|to|for|by|around)\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?$""")

    /**
     * A bare hour said about something that already has a time: the half of the day nearest it.
     * "8" for a 7pm dinner is 8pm; "11" for a 10am coffee is 11am; "4" for a 3pm dentist is 4pm.
     */
    fun nearHour(hour: Int, minute: Int, current: String?): String {
        val now = current?.takeIf { it.length >= 5 }?.let { it.take(2).toIntOrNull()?.times(60)?.plus(it.substring(3, 5).toIntOrNull() ?: 0) }
        val am = (hour % 12) * 60 + minute
        val pm = am + 12 * 60
        val pick = when {
            hour > 12 || hour == 0 -> hour * 60 + minute
            now == null -> if (hour in 7..11) am else pm
            else -> if (kotlin.math.abs(am - now) <= kotlin.math.abs(pm - now)) am else pm
        }
        return "${((pick / 60) % 24).pad2()}:${(pick % 60).pad2()}"
    }

    /** "move it to 8" with an event at 19:00: the same words, the hour made plain ("20:00"). */
    private fun plainHours(t: String, currentTime: String?): String {
        val whole = BARE_HOUR.find(t.trim())
        if (whole != null && whole.groupValues[3].isBlank()) {
            val h = whole.groupValues[1].toInt(); val m = whole.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && m in 0..59) return "at " + nearHour(h, m, currentTime)
        }
        // "to 8", "at 11", "make it 4" at the end, with no am/pm and no day word after it.
        return r("""\b(to|at|make it|make that|change it to|move it to|around)\s+(\d{1,2})(?::(\d{2}))?$""").replace(t.trim()) { m ->
            val h = m.groupValues[2].toInt(); val min = m.groupValues[3].toIntOrNull() ?: 0
            if (h !in 0..23 || min !in 0..59) m.value
            else "${m.groupValues[1].replace(r("""^make (?:it|that)$"""), "make it at")} ${nearHour(h, min, currentTime)}"
        }
    }

    /** "Make it an hour later" is a move, not a length: said the way the move reader knows. */
    private fun laterEarlier(t: String): String =
        r("""^(?:make|have|set)\s+(it|that|this)\s+((?:an?|one|two|three|half an?|\d+)\s+(?:minutes?|mins?|hours?|hrs?|days?|weeks?))\s+(later|earlier|sooner)\b""").replace(t) { m ->
            "push ${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}"
        }

    /**
     * Ways of saying a change that the handlers know under another wording:
     * "change the reminder to 3 hours" → "remind me 3 hours before",
     * "it's only an hour" → "make it an hour long", "do it this weekend" → "move it to this weekend",
     * "replace eggs with free range eggs in it" → "replace eggs with free range eggs".
     */
    private fun reword(t: String): String {
        var x = t
        x = r("""^(?:change|set|make|move|switch)\s+(?:the|its|my)\s+reminder\s+(?:to|for)\s+(.+?)(?:\s+before)?$""").replace(x) { "remind me ${it.groupValues[1]} before" }
        x = r("""^(?:it'?s|it is|that'?s|it'?ll be|it will be)\s+(?:only\s+|just\s+|actually\s+)?((?:an?|one|two|three|four|five|half an?|\d+(?:\.\d+)?)\s*(?:hours?|hrs?|minutes?|mins?)(?:\s+and a half)?)(?:\s+long)?$""").replace(x) { "make it ${it.groupValues[1]} long" }
        x = r("""^(?:do|have|get|finish)\s+(it|that|this)\s+(?:done\s+)?((?:on|by|this|next|tomorrow|today|at|in|before)\b.*)$""").replace(x) { "move ${it.groupValues[1]} to ${it.groupValues[2].replace(r("^(?:on|by|before)\\s+"), "")}" }
        x = r("""^((?:replace|swap)\s+.+?\s+(?:with|for)\s+.+?)\s+(?:in|on)\s+it$""").replace(x) { it.groupValues[1] }
        return x
    }

    /** The time the target has now, for reading a bare hour. */
    private fun timeOf(f: Quado.Made, tasks: List<Task>, events: List<Event>): String? = when (f.kind) {
        "event" -> events.firstOrNull { it.id == f.id }?.takeIf { !it.allDay }?.time
        "task" -> tasks.firstOrNull { it.id == f.id }?.dueTime?.takeIf { it.isNotBlank() }
        else -> null
    }

    /**
     * A message that changes the conversation's subject without naming it. Null when the message
     * reads as its own request (it has a thing of its own to make).
     */
    fun followUp(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>, today: LocalDate): Reading? {
        val last = turns.lastOrNull() ?: return null
        // Quado's own question is answered the usual way (the pending piece, the chips).
        if (last.wasQuestion) return null
        val subject = subject(turns, tasks, events, notes) ?: return null
        // "Please", "could you" and a closing "thanks" say nothing about what's meant.
        val polite = POLITE_LEAD.containsMatchIn(text.trim())
        var raw = text.trim().replace(POLITE_LEAD, "").replace(r("""[,\s]+(?:please|pls|thanks|thank you|thx|ty|cheers)[.!?]*$"""), "").trim().ifBlank { text.trim() }
        // "Can you move it to Friday?" is an instruction: the "?" belonged to the polite wrapper
        // (brain file G1). Only a wrapper with an action after it loses the "?".
        if (polite && r("""^(?:move|make|change|push|set|put|rename|call|add|delete|remove|mark|tick|pin|schedule|shift|bump)\b""").containsMatchIn(raw)) raw = raw.trimEnd('?', ' ')
        if (UNDO_IT.matches(raw)) return Reading(subject, "subject", "delete it", Need.REMOVE)
        if (DONE_IT.matches(raw) && subject.kind == "task") return Reading(subject, "subject", "done", Need.FINISH)
        // "No due date", "no location": taking it off, not a correction of what came before.
        if (r("""^no\s+(?:more\s+)?(?:due date|date|day|deadline|location|place|venue|reminders?|colou?r|time|repeat|steps)$""").matches(raw.trimEnd('.', '!'))) return Reading(subject, "subject", raw.trimEnd('.', '!'), Need.CHANGE)
        val correcting = CORRECTING.containsMatchIn(raw)
        val t = reword(laterEarlier(CORRECTING.replace(raw, "").trim().trimEnd('.', '!')))
        if (t.isBlank()) return null
        val current = timeOf(subject, tasks, events)
        // Another thing named as what's changed ("actually move dinner to 8", "and the dentist to
        // 4pm"): that thing, not the subject. A name after "at" or "in" is a place, not a target.
        named(t, tasks, events, notes, emptyList())?.let { n ->
            val before = t.substring(0, n.start).lowercase()
            if (n.made.id != subject.id && !r("""\b(?:at|in)\s+(?:the\s+)?$""").containsMatchIn(before)) return null
        }
        // Only a when ("Wednesday", "10am", "at 8", "next week"): a new time for the subject.
        val plain = plainHours(t, current)
        val s = Slots.read(plain, today)
        val onlyWhen = (s.date != null || s.start != null) && s.title.isBlank()
        if (onlyWhen) return Reading(subject, "subject", if (r("""^(?:move|make|change|push|set)\b""").containsMatchIn(plain)) plain else "move it to $plain", Need.CHANGE)
        // A step of it: "done with the cake", "finished the guest list", "got the music sorted".
        if (subject.kind == "task") tasks.firstOrNull { it.id == subject.id }?.let { k ->
            r("""^(?:i'?m\s+)?(?:done with|finished|did|got|sorted|ticked off|tick off|tick|check off)\s+(?:the\s+|my\s+)?(.+?)(?:\s+(?:sorted|done|off))?$""").matchEntire(t)?.let { m ->
                val said = words(m.groupValues[1]).map { stem(it) }.filter { it !in STOP }.toSet()
                k.subtasks.firstOrNull { st -> !st.done && words(st.text).map { stem(it) }.filter { it !in STOP }.let { w -> w.isNotEmpty() && w.all { it in said } } }
                    ?.let { st -> return Reading(subject, "step", "tick ${st.text}", Need.CHANGE) }
            }
        }
        // Its box, said any way: "that's not urgent, schedule it", "it's urgent", "delegate it".
        if (subject.kind == "task" && BOX_EDIT.matches(t)) {
            val box = when {
                r("""\bdelegate\b""").containsMatchIn(t) -> "Delegate"
                r("""\beliminate\b""").containsMatchIn(t) -> "Eliminate"
                r("""\bdo (?:it|that|this) first\b""").containsMatchIn(t) -> "Do first"
                r("""\bschedule\b""").containsMatchIn(t) -> "Schedule"
                r("""\bnot urgent\b""").containsMatchIn(t) && r("""\bnot important\b""").containsMatchIn(t) -> "Eliminate"
                r("""\bnot (?:urgent|a priority)\b""").containsMatchIn(t) -> "Schedule"
                r("""\bnot important\b""").containsMatchIn(t) -> "Delegate"
                else -> "Do first"
            }
            return Reading(subject, "subject", "move it to $box", Need.CHANGE)
        }
        // "What's the address again?", "what time was it?": about the subject.
        r("""^(?:what'?s|what is|what was)\s+(?:the\s+|its\s+)?(address|place|location|venue|time|date|day)(?:\s+again)?\??$|^what time (?:was|is) it(?:\s+again)?\??$""").matchEntire(t)?.let { m ->
            val where = m.groupValues[1].lowercase() in setOf("address", "place", "location", "venue")
            return Reading(subject, "subject", if (where) "where is it?" else "when is it?", Need.ASK)
        }
        // A question about it in a few words: "what's left?", "when is it?", "is it pinned?".
        if (r("""^(?:what'?s|what is)\s+(?:left|in it|on it|on the list|still to do|still left)\??$|^how many\b.*\b(?:left|done|ticked|items|steps|to go)\b|^(?:is|does|when is|where is|what time is|how long is)\s+it\b|^(?:is it|is that) (?:done|pinned|archived|on the calendar)\b""").containsMatchIn(t))
            return Reading(subject, "subject", t, Need.ASK)
        // A line for a note: "also add that the router is in the hallway", "and bread".
        if (subject.kind == "note") {
            // Ticking and taking off: "tick passport", "cross off the charger", "remove socks".
            if (r("""^(?:tick|check|cross|untick|uncheck|unmark)\s+(?:off\s+)?\S|^(?:remove|delete|take off|take out|drop|strike)\s+(?!it\b|that\b|this\b)\S""").containsMatchIn(t)) {
                val off = r("""^(remove|delete|take off|take out|drop|strike)\s+(.+?)(?:\s+(?:from|off)\s+(?:it|the list|the note))?$""").matchEntire(t)
                return Reading(subject, "subject", if (off != null) "${off.groupValues[1]} ${off.groupValues[2]} from it" else t, Need.CHANGE)
            }
            r("""^(?:also\s+|and\s+|plus\s+)?(?:add|put|write|note|jot)\s+(?:down\s+)?(?:that\s+)?(.+?)(?:\s+(?:to|on|in)\s+(?:it|that|the note|the list))?$""").matchEntire(t)?.let { m ->
                return Reading(subject, "subject", "add ${m.groupValues[1]} to it", Need.CHANGE)
            }
            // "And bread", "plus butter": one more line, when it has no day or time of its own.
            r("""^(?:also|and|plus|oh and)\s+(.+)$""").matchEntire(t)?.let { m ->
                val more = Slots.read(m.groupValues[1], today)
                if (more.date == null && more.start == null && m.groupValues[1].split(" ").size <= 6)
                    return Reading(subject, "subject", "add ${m.groupValues[1]} to it", Need.CHANGE)
            }
        }
        if (EDITS.containsMatchIn(t) || correcting && EDITS.containsMatchIn(plain)) {
            // "And dentist Friday at 3": a new thing, not a change.
            if (r("""^(?:and|also|plus)\s+""").containsMatchIn(t) && subject.kind != "note" && Slots.read(t.replace(r("""^(?:and|also|plus)\s+"""), ""), today).title.split(" ").size >= 1 &&
                !r("""^(?:and|also|plus)\s+(?:remind|make|move|change|set|put|it|for|at|on)\b""").containsMatchIn(t)) return null
            return Reading(subject, "subject", plainHours(t, current), Need.CHANGE)
        }
        if (correcting) return Reading(subject, "subject", plainHours(t, current), Need.CHANGE)
        return null
    }

    /**
     * "Am I free on Sunday?" then "add brunch with Kim at 11": the day asked about is the day
     * meant. Only straight after a question about a day, only when the new message has a time
     * and no day of its own, and only for something new (not a change).
     */
    fun carryDay(text: String, turns: List<Quado.Turn>, today: LocalDate): String {
        val last = turns.lastOrNull() ?: return text
        if (last.made.isNotEmpty() || last.focus != null) return text
        val asked = last.user.trim()
        if (!(asked.endsWith("?") || r("""^(?:am|are|is|do|does|what|what's|whats|anything|how)\b""").containsMatchIn(asked))) return text
        val day = Slots.read(asked, today).date ?: return text
        val now = Slots.read(text, today)
        if (now.date != null || now.start == null || now.title.isBlank()) return text
        if (r("""^(?:move|push|change|make|set|cancel|delete|remove)\b""").containsMatchIn(text.trim())) return text
        val month = day.month.fullName()
        return "${text.trim().trimEnd('.', '!')} on $month ${day.dayOfMonth}"
    }

    /**
     * One verb for several named things: "delete the gym and the dentist", "move the gym and the
     * dentist to Monday". Each part is read on its own with the verb (and anything said after the
     * last name) carried over; null unless every part names a different thing.
     */
    fun aboutSeveral(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>): List<Reading>? {
        val raw = text.trim().trimEnd('.', '!')
        val m = r("""^((?:please\s+)?(?:delete|remove|cancel|trash|bin|finish|complete|tick off|mark|pin|unpin|archive|move|push|reschedule|postpone))\s+(.+)$""").matchEntire(raw) ?: return null
        val verb = m.groupValues[1]
        val parts = m.groupValues[2].split(r("""\s*,\s*(?:and\s+)?|\s+and\s+""")).map { it.trim() }.filter { it.isNotBlank() }
        if (parts.size < 2) return null
        // "…to Monday" / "…as done" after the last name belongs to every part.
        val lastHit = named(parts.last(), tasks, events, notes) ?: return null
        val tail = parts.last().substring(lastHit.end).trim()
        val readings = parts.mapIndexed { i, p ->
            val said = if (i == parts.lastIndex || tail.isBlank()) "$verb $p" else "$verb $p $tail"
            aboutNamed(said, turns, tasks, events, notes) ?: return null
        }
        return readings.takeIf { rs -> rs.map { it.target.id }.distinct().size == rs.size }
    }

    // ---- reading a thing named in the message ----

    private val STOP = setOf("the", "a", "an", "my", "our", "your", "to", "of", "for", "with", "and", "in", "on", "at", "it", "is", "i", "me")
    /** Words too ordinary to say which thing is meant on their own. */
    private val COMMON = setOf("with", "about", "from", "into", "call", "make", "take", "time", "work", "home", "week", "today", "tomorrow", "next",
        "this", "that", "them", "list", "note", "notes", "task", "event", "thing", "stuff", "some", "more", "back", "done", "move", "book", "buy", "send",
        "check", "find", "fill", "form", "hand", "file", "idea", "plan", "good", "day", "night", "morning", "evening", "after", "before")
    private val KIND_WORDS = r("""\s+(?:note|list|checklist|task|event|appointment|meeting|one|reminder|thing|item|entry|session|class|booking)s?\b""")

    /** Words with their endings off, so "groceries" finds "Groceries list" and "flights" finds "flight". */
    private fun stem(w: String): String {
        val x = w.lowercase().trim('\'', '"', '“', '”', '’', '.', ',', '?', '!', ':')
        return when {
            x.length > 4 && x.endsWith("ies") -> x.dropLast(3) + "y"
            x.length > 3 && x.endsWith("es") && (x.endsWith("shes") || x.endsWith("ches") || x.endsWith("xes")) -> x.dropLast(2)
            x.length > 3 && x.endsWith("s") && !x.endsWith("ss") -> x.dropLast(1)
            else -> x
        }
    }

    private fun words(s: String): List<String> = s.split(Regex("""[^\p{L}\p{N}']+""")).filter { it.isNotBlank() }

    /** A thing named in [text], the matched span, and how well. */
    data class Named(val made: Quado.Made, val start: Int, val end: Int, val score: Double)

    /**
     * The task, event or note [text] names: every word of its title (but "the", "my" and the like)
     * in the message, in order, close together. Ties go to what the conversation made most
     * recently, then to the soonest. Locked notes are never found.
     */
    fun named(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>, recent: List<String> = emptyList(), verbs: Map<String, String> = emptyMap()): Named? {
        val lower = text.lowercase()
        // Word positions in the message.
        val spans = Regex("""[\p{L}\p{N}']+""").findAll(lower).map { it.range to stem(verbs[it.value] ?: it.value) }.toList()
        fun locate(title: String): Pair<Int, Int>? {
            val tw = words(title).map { stem(it) }.filter { it !in STOP }
            if (tw.isEmpty()) return null
            var from = 0; var first = -1; var lastEnd = -1
            for (w in tw) {
                val i = (from until spans.size).firstOrNull { spans[it].second == w } ?: return null
                if (first < 0) first = i
                lastEnd = i
                from = i + 1
            }
            // Close together: no more than two words in between each.
            if (lastEnd - first + 1 > tw.size * 3) return null
            return spans[first].first.first to spans[lastEnd].first.last + 1
        }
        /**
         * A task is often called by what it's about, not by its verb: "the essay" for "Hand in the
         * essay", "the flights" for "Book flights to Denver". The title less its first word, said
         * after "the", "my" or "that".
         */
        fun locateObject(title: String): Pair<Int, Int>? {
            val tw = words(title)
            if (tw.size < 2) return null
            val rest = tw.drop(1).filterNot { stem(it) in STOP }
            if (rest.isEmpty()) return null
            // Every word, or the first two that say what it is ("flights" in "Book flights to Denver").
            for (take in listOf(rest.size, 2, 1).distinct().filter { it in 1..rest.size }) {
                val hit = locate(rest.take(take).joinToString(" ")) ?: continue
                if (r("""\b(?:the|my|our|that|this)\s+$""").containsMatchIn(lower.substring(0, hit.first))) return hit
            }
            return null
        }
        val found = mutableListOf<Named>()
        tasks.filter { !it.inTrash }.forEach { t ->
            val full = locate(t.text)
            if (full != null) found += Named(Focus.of(t), full.first, full.second, words(t.text).size.toDouble() + if (t.done) -0.5 else 0.0)
            else locateObject(t.text)?.let { (a, b) -> found += Named(Focus.of(t), a, b, 0.6 + if (t.done) -0.5 else 0.0) }
        }
        events.filter { !it.inTrash && !it.isGenerated }.forEach { e -> locate(e.title)?.let { (a, b) -> found += Named(Focus.of(e), a, b, words(e.title).size.toDouble()) } }
        notes.filter { !it.inTrash && !it.isLocked && it.title.isNotBlank() }.forEach { n -> locate(n.title)?.let { (a, b) -> found += Named(Focus.of(n), a, b, words(n.title).size.toDouble() + if (r("""\b(?:note|list|checklist)\b""").containsMatchIn(text)) 0.5 else 0.0) } }
        // Last, one word that belongs to only one thing's title ("dinner" for "Dinner with Alex",
        // "meeting" for "Team meeting"), as long as it isn't one of the everyday little words.
        if (found.isEmpty()) {
            val all = tasks.filter { !it.inTrash && !it.done }.map { Focus.of(it) } + events.filter { !it.inTrash && !it.isGenerated }.map { Focus.of(it) } +
                notes.filter { !it.inTrash && !it.isLocked && it.title.isNotBlank() }.map { Focus.of(it) }
            val owners = mutableMapOf<String, MutableSet<String>>()
            all.forEach { m -> words(m.title).map { stem(it) }.filter { it.length >= 4 && it !in STOP && it !in COMMON }.toSet().forEach { owners.getOrPut(it) { mutableSetOf() } += m.id } }
            for ((range, w) in spans) {
                val ids = owners[w] ?: continue
                if (ids.size != 1) continue
                val m = all.first { it.id == ids.first() }
                found += Named(m, range.first, range.last + 1, 0.4)
            }
            if (found.size > 1 && found.map { it.made.id }.distinct().size > 1) return null
        }
        if (found.isEmpty()) return null
        // The kind the message says wins a tie ("the groceries note", "the dentist appointment").
        val saysNote = r("""\b(?:note|list|checklist)\b""").containsMatchIn(text)
        val saysEvent = r("""\b(?:appointment|meeting|event|class|session|booking|on (?:my|the) calendar)\b""").containsMatchIn(text)
        val saysTask = r("""\b(?:task|to ?do)\b""").containsMatchIn(text)
        fun bonus(n: Named) = n.score +
            (if (saysNote && n.made.kind == "note" || saysEvent && n.made.kind == "event" || saysTask && n.made.kind == "task") 1.0 else 0.0) +
            (recent.indexOf(n.made.id).let { if (it < 0) 0.0 else 0.5 + 0.01 * it })
        return found.maxByOrNull { bonus(it) }
    }

    private val STRIKE = listOf(
        r("""^(?:get rid of|bin|ditch)\s+(.+)$""") to "delete $1",
        r("""^take\s+(.+?)\s+off\s+(?:of\s+)?(?:my|the)\s+(?:calendar|list|to ?do list|schedule|matrix)$""") to "delete $1",
    )

    /** What a thing is said to be, with no verb in front: the change Focus reads for it. */
    private val STATES: List<Pair<Regex, String>> = listOf(
        r("""^(?:is|are|was|were|has been|have been|got)?\s*(?:all\s+|now\s+|finally\s+)?(?:done|finished|complete|completed|sorted|bought|booked|handed in|submitted|filed|paid|sent|ticked off)(?:\s+(?:now|already|today|this morning|yesterday|tonight))?$""") to "done",
        r("""^(?:is|are)?\s*(?:now\s+)?(?:really\s+|very\s+|super\s+)?(?:urgent|a priority|top priority|high priority)(?:\s+(?:now|today))?$""") to "move it to do first",
        r("""^(?:is|are)?\s*(?:isn'?t|aren'?t|is not|are not|not)\s+(?:that\s+|very\s+|really\s+)?important(?:\s+(?:anymore|any more|now|at all))?$""") to "move it to delegate",
        r("""^(?:is|are)?\s*(?:isn'?t|aren'?t|is not|are not|not)\s+(?:that\s+|very\s+|really\s+)?urgent(?:\s+(?:anymore|any more|now|at all))?$|^(?:can wait|is no rush)$""") to "move it to schedule",
        r("""^(?:goes|go|can go|should go|belongs?)\s+(?:in|into|to)\s+(?:the\s+)?(do first|schedule|delegate|eliminate)$""") to "move it to $1",
    )
    private val MOVED = r("""^(?:is|are|has|have)?\s*(?:now|moved|moving|been moved|being moved)\s+(?:to\s+|at\s+|on\s+)?(.+?)(?:\s+now)?$|^(?:due\s+)?by\s+(.+?)\s+now$""")

    /**
     * "Call mom is urgent", "the flights are booked", "milk's bought", "dentist moved to Monday at 9"
     * (golden set, 29 Nov): the whole message is a thing it has and what that thing now is. Before,
     * these made new things ("File taxes isn't", a second "Hand in the essay").
     */
    private fun stated(raw: String, tasks: List<Task>, events: List<Event>, notes: List<Note>, recent: List<String>): Reading? {
        val said = raw.replace(Regex("""(?<=\p{L})'s\b"""), " is")
        val hit = named(said, tasks.filter { !it.done }, events, emptyList(), recent) ?: return null
        if (!r("""^(?:(?:the|my|our)\s+)?$""").matches(said.substring(0, hit.start))) return null
        val after = said.substring(hit.end).lowercase().trim().replace(r("""^(?:task|event|one|thing|appointment|meeting)\b\s*"""), "")
        if (after.isEmpty()) return null
        STATES.firstOrNull { it.first.matches(after) }?.let { (re, to) ->
            if (hit.made.kind != "task") return null
            return if (to == "done") Reading(hit.made, "named", "done", Need.FINISH) else Reading(hit.made, "named", re.replace(after, to), Need.CHANGE)
        }
        MOVED.matchEntire(after)?.let { m ->
            val whenSaid = m.groupValues[1].ifBlank { m.groupValues[2] }
            val read = Slots.read(whenSaid, LocalDate.now())
            if ((read.date != null || read.start != null) && read.title.isBlank()) return Reading(hit.made, "named", "move it to $whenSaid", Need.CHANGE)
        }
        return null
    }

    /** Verbs that act on a thing that already exists. */
    private val ACTS = r("""^(?:(?:please|can you|could you|would you|will you|quado,?)\s+)*(?:pin|unpin|tick|untick|check|uncheck|cross|mark|add|append|put|write|remove|delete|cancel|drop|scrap|trash|rename|retitle|call|move|push|pull|shift|bump|reschedule|postpone|delay|bring|remind me|set|change|make|colou?r|archive|unarchive|file|sort|clear|empty|duplicate|copy|finish|complete|reopen|undo|un ?do|turn|give|link|schedule|delegate|eliminate|replace|swap|stop|end|start|begin|do|repeat)\b""")

    /** Questions about one thing: "where is lunch?", "what's on my groceries list?", "when is the essay due?" */
    private val ASKS = r("""^(?:what|what's|whats|when|when's|where|where's|wheres|how|is|are|does|did|has|have|which|tell me|show me|read me|read)\b""")

    /** Past tense to present, for "I bought the milk" and "I found my W2". */
    private val PAST = mapOf(
        "bought" to "buy", "called" to "call", "rang" to "ring", "found" to "find", "sent" to "send", "paid" to "pay", "wrote" to "write",
        "read" to "read", "made" to "make", "got" to "get", "took" to "take", "went" to "go", "did" to "do", "gave" to "give", "met" to "meet",
        "booked" to "book", "filed" to "file", "handed" to "hand", "emailed" to "email", "texted" to "text", "cleaned" to "clean", "picked" to "pick",
        "fixed" to "fix", "submitted" to "submit", "returned" to "return", "renewed" to "renew", "ordered" to "order", "replied" to "reply",
        "mailed" to "mail", "posted" to "post", "washed" to "wash", "cooked" to "cook", "packed" to "pack", "studied" to "study", "practiced" to "practice",
        "practised" to "practise", "walked" to "walk", "fed" to "feed", "brought" to "bring", "sold" to "sell", "told" to "tell", "asked" to "ask",
        "checked" to "check", "finished" to "finish", "printed" to "print", "signed" to "sign", "scheduled" to "schedule", "cancelled" to "cancel",
        "canceled" to "cancel", "returned" to "return", "dropped" to "drop", "collected" to "collect", "watched" to "watch", "listened" to "listen",
        "visited" to "visit", "updated" to "update", "uploaded" to "upload", "downloaded" to "download", "backed" to "back", "charged" to "charge",
        "changed" to "change", "replaced" to "replace", "repaired" to "repair", "planned" to "plan", "prepared" to "prepare", "reviewed" to "review",
        "applied" to "apply", "registered" to "register", "shipped" to "ship", "packed" to "pack", "tidied" to "tidy", "hoovered" to "hoover",
        "vacuumed" to "vacuum", "ironed" to "iron", "mowed" to "mow", "watered" to "water", "baked" to "bake", "emptied" to "empty", "folded" to "fold",
    )

    /** "I bought the milk", "just called mom", "finished the essay", "I've found my W2". */
    private val DID = r("""^(?:i\s+(?:have\s+|'ve\s+)?|i've\s+|we\s+|just\s+|already\s+|finally\s+)*(?:just\s+|already\s+|finally\s+)?(\p{L}+ed|${PAST.keys.joinToString("|")})\b(.*)$""")

    /** Generic finishing verbs: what follows is the whole thing, not part of its name. */
    private val GENERIC_DONE = setOf("finished", "did", "completed", "sorted", "handled", "dealt")

    /**
     * A message about a thing it names: an action on it, a question about it, or saying it's
     * done. The message comes back pointed at "it" for [Focus.act].
     */
    fun aboutNamed(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>): Reading? {
        var raw = CORRECTING.replace(text.trim().replace(POLITE_LEAD, "").replace(r("""[,\s]+(?:please|pls|thanks|thank you|thx|ty|cheers)[.!]*$"""), ""), "").trim().trimEnd('.', '!').ifBlank { text.trim() }
        // "And the dentist to 4pm" right after "move the gym to 8am": the same verb, carried over.
        val lastUser = turns.lastOrNull()?.user?.trim().orEmpty()
        r("""^(?:and|also|then|plus|same (?:for|with))\s+(.+)$""").matchEntire(raw)?.let { m ->
            val verb = r("""^(?:(?:please|can you|could you)\s+)*((?:remind me(?: about)?)|move|push|pull|shift|bump|reschedule|postpone|delay|delete|remove|cancel|pin|archive|rename|tick|mark|finish|complete|change|make|put)\b""").find(lastUser.lowercase())?.groupValues?.get(1)
            if (verb != null && !ASKS.containsMatchIn(m.groupValues[1])) raw = "$verb ${m.groupValues[1]}"
        }
        val recent = turns.reversed().flatMap { t -> t.made.map { it.id } + listOfNotNull(t.focus?.id) }
        // "Could you order flowers for my mom?" is a request, whatever its question mark says.
        val request = r("""^(?:(?:please|ok|okay|so)\s+)*(?:can|could|would|will) you\b""").containsMatchIn(text.trim())
        val asking = ASKS.containsMatchIn(raw) || raw.endsWith("?") && !request
        // Said to be done ("I bought the milk"): the task, or a step of one. Never a question:
        // "did I finish the essay?" asks, it doesn't tick.
        if (!asking) DID.find(raw.lowercase())?.let { m ->
            val verb = m.groupValues[1]
            val base = PAST[verb] ?: if (verb.endsWith("ed") && verb.length > 4) verb.dropLast(2) else null
            if (base != null) {
                val open = tasks.filter { !it.done && !it.inTrash }
                // As said, with the verb back in its plain form.
                val plainText = base + m.groupValues[2]
                val generic = verb in GENERIC_DONE
                // A step first: "I found my W2" ticks "Find W2", and "I filled the form for the
                // taxes" is the form, not the whole of "File taxes".
                open.forEach { t ->
                    t.subtasks.filter { !it.done }.forEach { st ->
                        val stepWords = words(st.text).map { stem(it) }.filter { it !in STOP }
                        val said = words(plainText).map { stem(it) }.toSet()
                        if (stepWords.isNotEmpty() && stepWords.all { it in said }) return Reading(Focus.of(t), "step", "tick ${st.text}", Need.CHANGE)
                    }
                }
                val hit = named(if (generic) m.groupValues[2] else plainText, open, emptyList(), emptyList(), recent)
                if (hit != null) return Reading(hit.made, "named", "done", Need.FINISH)
                // "I finished the dentist": an event, said to be over. Never a new task named after the sentence (7.18.3 play test).
                named(if (generic) m.groupValues[2] else plainText, emptyList(), events.filter { !it.inTrash }, emptyList(), recent)
                    ?.takeIf { it.score >= 0.6 }?.let { return Reading(it.made, "named", "done", Need.FINISH) }
            }
        }
        if (!asking) stated(raw, tasks, events, notes, recent)?.let { return it }
        // "Get rid of the gym", "bin the groceries note", "take lunch off my calendar" (golden set, 29 Nov):
        // a delete, but only of a thing named by its title, never by one word it shares.
        STRIKE.firstNotNullOfOrNull { (re, to) -> re.matchEntire(raw)?.let { re.replace(raw, to) } }?.let { del ->
            named(del, tasks, events, notes, recent)?.takeIf { it.score >= 0.6 }?.let { return Reading(it.made, "named", "delete it", Need.REMOVE) }
        }
        // "The essay takes 3 hours", "my dentist starts at 4": a named thing said to be some way (7.6.3).
        val describes = r("""^(?:(?:please|can you|could you|ok|okay|so|and)\s+)*(?:the|my|our)\s+.+?\s+(?:takes|lasts|needs|will take|should take|is due|starts|runs|is at|happens)\b""").containsMatchIn(raw)
        if (!asking && !describes && !ACTS.containsMatchIn(raw)) return null
        val hit = named(raw, tasks, events, notes, recent) ?: return null
        // A verb that can also make something new ("add", "put", "call", "make") only acts on a
        // thing named as where it goes ("add bananas TO my groceries") or with "the"/"my" in front
        // of it ("make the gym two hours"). "Add dentist Friday at 3" and "Call mom tomorrow" are
        // new things, even with a dentist and a "Call mom" already there.
        if (!asking) {
            val verb = r("""^(?:(?:please|can you|could you|would you|will you|quado,?)\s+)*(\p{L}+)""").find(raw)?.groupValues?.get(1)?.lowercase().orEmpty()
            val before = raw.substring(0, hit.start).lowercase()
            // What comes after, past a kind word: "the call mom TASK to the calendar".
            val after = raw.substring(hit.end).lowercase().replace(r("""^\s*(?:task|event|note|list|checklist|one|thing|appointment|meeting|reminder)\b"""), "")
            val pointedAt = r("""\b(?:the|my|our|that|this)\s+$""").containsMatchIn(before)
            // Where something goes: "to my groceries", "to the essay". To a task or an event that
            // needs "the"/"my", or what's added is a step or a note ("add a step to file taxes"):
            // "a list of things to buy" is not about "Buy milk".
            val destination = r("""\b(?:to|onto|into|in|on|from|off|of)\s+(?:the\s+|my\s+|our\s+)?$""").containsMatchIn(before) &&
                (hit.made.kind == "note" || pointedAt || r("""\b(?:steps?|subtasks?|sub tasks?|notes?|reminders?|descriptions?|comments?|details)\s+(?:to|on|for)\s+$""").containsMatchIn(before))
            // Where it should go: "put file taxes on my calendar", "put the essay in do first".
            val placed = r("""^\s*(?:on|in|into|onto|to)\s+(?:my\s+|the\s+)?(?:calendar|matrix|do first|schedule|delegate|eliminate|to ?do list|today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|next)\b""").containsMatchIn(after)
            // "Give the essay 2 hours": giving a named thing a length is a change to it.
            val lengthAfter = r("""^\s*(?:about\s+|around\s+)?(?:\d+(?:\.\d+)?|a|an|one|two|three|four|five|half an?)\s*(?:minutes?|mins?|hours?|hrs?)\b""").containsMatchIn(after)
            when (verb) {
                "give" -> if (!destination && !(pointedAt && lengthAfter)) return null
                "add" -> if (!destination && !(pointedAt && placed)) return null
                "append", "write", "call", "link", "schedule" -> if (!destination) return null
                // "Set the essay for 3pm": a new when for it. "Set up the party" is something new.
                "set" -> if (!destination && !(pointedAt && Slots.read(after, LocalDate.now()).let { (it.date != null || it.start != null) && it.title.isBlank() })) return null
                "repeat" -> if (!pointedAt) return null
                // "Remind me to order a birthday cake" is not about "Order printer ink": one shared word isn't its name (7.18.3).
                // Nor "read chapter 4" about "Read chapter 6": a number in the name has to be said.
                // "The" only points at it after "remind me about": in "remind me to book the meeting room" it belongs to the new job.
                "remind" -> if (!r("""\bremind me (?:about|of|for)\s+(?:the|my|our|that|this)\s+$""").containsMatchIn(before) && (hit.score < 0.8 || Regex("""\d+""").findAll(hit.made.title).any { n -> !Regex("""\b${n.value}\b""").containsMatchIn(raw) })) return null
                "put" -> if (!destination && !pointedAt && !placed) return null
                // "Make file taxes urgent", "make buy milk due tomorrow" (golden set): its box or due day, not a new task.
                "make" -> if (!pointedAt && !r("""^\s*(?:urgent|a priority|top priority|high priority|due\b.+)$""").matches(after)) return null
                "turn", "change", "check" -> if (!pointedAt) return null
                // "Start the gym at noon" moves the gym; "start the essay at 3" may be a new task, so events only.
                "start", "begin" -> if (!pointedAt || hit.made.kind != "event") return null
                // "Do the essay Wednesday instead": a move, said with "the" and a new when.
                "do" -> if (!pointedAt || !r("""\binstead\b""").containsMatchIn(after) && Slots.read(after, LocalDate.now()).let { it.date == null && it.start == null }) return null
            }
        }
        // Point the message at "it": the name and the words around it that say what kind it is.
        var start = hit.start; var end = hit.end
        val before = raw.substring(0, start)
        r("""(?:\b(?:the|my|our|your|that|this)\s+)$""").find(before)?.let { start = it.range.first }
        KIND_WORDS.find(raw, end)?.takeIf { it.range.first == end }?.let { end = it.range.last + 1 }
        var pointed = (raw.substring(0, start) + "it" + raw.substring(end)).replace(Regex("""\s+"""), " ").trim()
        pointed = pointed
            // "add a step to it: mail it" → "add a step: mail it"
            .replace(r("""\b(steps?|subtasks?)\s+(?:to|for|on|in)\s+it\b"""), "$1")
            // "tick eggs off it" → "tick eggs off"
            .replace(r("""^((?:tick|check|cross|untick|uncheck)\b.*?)\s+(?:off|from|on|in)\s+it(\s+off)?$"""), "$1 off")
            // "what's on it list" leftovers
            .replace(r("""\bit\s+(?:list|note)\b"""), "it")
            // "move the dentist one to 4pm" → "move it to 4pm"
            .replace(r("""\bit\s+one\b"""), "it")
            .let(::laterEarlier).let(::reword)
            // "when is it due" stays; "where is it with Sam" can't happen: the span took the title.
            .trim()
        pointed = plainHours(pointed, timeOf(hit.made, tasks, events))
        if (pointed.equals("it", true)) return null
        val need = when {
            asking -> Need.ASK
            r("""^(?:delete|remove|cancel|drop|scrap|trash)\s+it\b""").containsMatchIn(pointed) -> Need.REMOVE
            else -> Need.CHANGE
        }
        // "Remind me about the essay" with nothing about when: a question would be better than a guess; Focus asks.
        return Reading(hit.made, "named", if (request) "could you $pointed" else pointed, need)
    }
}
