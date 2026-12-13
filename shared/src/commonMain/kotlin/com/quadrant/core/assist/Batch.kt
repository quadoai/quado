package com.quadrant.core.assist

import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * One message, several things: "I have class on Tuesday for an hour and the doctor on Thursday
 * for 2 hours, remind me 30 minutes before" is two events sharing one reminder, not one event
 * with a strange name.
 *
 * The message is cut where a new thing starts — a new line or bullet, a new sentence, a
 * comma or "and" / "then" / "also" — but a cut only stands if the piece after it could be a
 * thing on its own (it has a head: an appointment word, a chore verb, a "note:", "I have",
 * "need to"…). "Buy eggs, milk and bread" therefore stays one task, and "lunch with Sam and Jo
 * at 1" stays one lunch. Pieces that only *describe* — "remind me 30 minutes before", "both for
 * an hour" — are not things at all: they are handed to the things they describe.
 *
 * Each item then goes through exactly the same reading as a request on its own, so a batch
 * can never understand an item worse than a single request would.
 */
internal object Batch {

    /** One thing out of a batch, with the day it inherits when it names none. */
    data class Item(val text: String, val inheritedDate: LocalDate?)

    /** Splits [text] into its items, or null when it is a single thing. */
    fun split(text: String, today: LocalDate): List<Item>? {
        val clean = protect(text)
        val lines = clean.lines().map { it.replace(BULLET, "").trim() }.filter { it.isNotBlank() }
        // A written list: every line is its own item, however short.
        val listed = lines.size > 1
        val raw = mutableListOf<Fragment>()
        if (listed) {
            // Every line starts a new thing; a line that holds several ("Gym at 7, then call
            // mom") is cut the same way a sentence would be. A note keeps its whole line.
            lines.forEach { line ->
                if (Refine.wantsNote(line)) { raw += Fragment(line, sequence = false, newLine = true); return@forEach }
                val pieces = line.split(SENTENCE).map { it.trim().trimEnd('.', '!', ';') }.filter { it.isNotBlank() }.flatMap { clauses(it) }
                pieces.forEachIndexed { k, f ->
                    raw += if (k == 0) Fragment(f.text, f.sequence, newLine = true, joiner = f.joiner, leadDate = f.leadDate, lead = f.lead) else f
                }
            }
        } else {
            lines.firstOrNull()?.let { only ->
                only.split(SENTENCE).map { it.trim().trimEnd('.', '!', ';') }.filter { it.isNotBlank() }.forEach { sentence ->
                    raw += clauses(sentence)
                }
            }
        }

        // Fold back anything that cannot stand on its own, and set modifiers aside.
        val items = mutableListOf<Building>()
        val forAll = mutableListOf<String>()
        raw.forEachIndexed { index, f ->
            var body = stripFillers(f.text)
            // "…and to water the plants": the lead of the sentence carries over.
            if (TO_VERB.containsMatchIn(body) && f.lead != null) body = f.lead + " " + body.replace(TO_VERB, "")
            // "Call the vet and buy dog food": two jobs, cut even though "buy dog food" has no "the".
            val twoJobs = items.isNotEmpty() && BARE_AND.matches(f.joiner) && twoChores(items.last().text.toString(), body)
            // "A meeting at 2 to review the results and plan next steps": the plan is what the
            // meeting is for, not a second thing (7.0.0).
            val purposeGoesOn = items.isNotEmpty() && BARE_AND.matches(f.joiner) && EVENT_PURPOSE.containsMatchIn(items.last().text.toString()) &&
                !hasWhen(body) && !Refine.saysTask(body) && !HEAD.containsMatchIn(body)
            // "Every Tuesday and Thursday I have lab from 2 to 4" (7.7.1): what came before was only the
            // days, so it is this thing's days, not a thing of its own.
            val daysFirst = items.isNotEmpty() && onlyDays(items.last().text.toString(), today)
            val joinsOnto = !f.newLine && items.isNotEmpty() && (purposeGoesOn || daysFirst || !twoJobs && (
                !standsAlone(body) ||
                    // "Pick up the kids and drop them at school": "them" is the kids — one thing.
                    POINTS_BACK.containsMatchIn(body) ||
                    // "Lunch with Sam and Jo at 1": a bare "and" splits only when both sides carry
                    // their own "when", or the new side opens like a thing of its own.
                    (BARE_AND.matches(f.joiner) && !HEAD.containsMatchIn(body) && !(hasWhen(items.last().text.toString()) && hasWhen(body)) && !opensWithThing(body))
                ))
            when {
                body.isBlank() -> {}
                isModifier(body) && (items.isNotEmpty() || listed) -> {
                    // "Remind me 30 minutes before" after several things means all of them;
                    // "for 2 hours" means the one just named, unless it says each / both / all.
                    if (REMINDER.containsMatchIn(body) || EACH.containsMatchIn(body)) forAll += body
                    else items.lastOrNull()?.text?.append(", ")?.append(body) ?: forAll.add(body)
                }
                // In a written list every line counts; in prose a piece needs a head.
                joinsOnto -> items.last().text.append(f.joiner).append(f.text.trim())
                else -> items += Building(StringBuilder(body), f.sequence, f.leadDate)
            }
        }
        if (items.size < 2) return null

        // Days carry forward through a sequence ("…tomorrow. Then lunch at 1."), and a piece
        // with a time but no day inherits the day of the one before it.
        var previous: LocalDate? = null
        return items.map { b ->
            val body = (listOf(b.text.toString()) + forAll).joinToString(", ")
            val signals = Refine.read(body, today)
            val own = signals.date ?: signals.dayMention?.let { Refine.firstOf(listOf(it), today, signals.start) }
                ?: if (signals.recurring || signals.daily || signals.weekdays) today else null
            val lead = b.leadDate?.let { Refine.read(it, today).let { r -> r.date ?: r.dayMention?.let { d -> Refine.firstOf(listOf(d), today, null) } } }
            val inherited = when {
                own != null -> null
                lead != null -> lead
                b.sequence || signals.start != null -> previous
                else -> null
            }
            previous = own ?: inherited ?: previous
            Item(body, inherited)
        }
    }

    /** Nothing but when words: "every Tuesday", "Monday and Wednesday", "this Friday". */
    private fun onlyDays(said: String, today: LocalDate): Boolean {
        // "Put every Monday" / "add Tuesday": the asking words go first, the days are what's left.
        val text = said.replace(Regex("""^\s*(?:(?:can|could) you\s+)?(?:please\s+)?(?:put|add|schedule|book|set up|pencil in|i have|i've got|i got|we have)\s+""", RegexOption.IGNORE_CASE), "")
        val sg = Refine.readAll(text, today)
        val days = sg.days.isNotEmpty() || sg.dayMention != null || sg.date != null || sg.daily || sg.weekdays
        return days && sg.start == null && Refine.slotTitle(text, today).isBlank()
    }

    /** True when [text] reads like several things rather than one. */
    fun isSeveral(text: String): Boolean = split(text, LocalDate.now()) != null

    /** Text that only describes something already said: a reminder, a length, "both". */
    fun isModifier(text: String): Boolean {
        val rest = text
            .replace(REMINDER, " ").replace(DURATION_ONLY, " ").replace(EACH, " ")
            .replace(Regex("""\b(?:please|thanks|thank you|and|also|too|as well|them|it|of it|of them|about it|about them|me)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        return rest.isEmpty() && (REMINDER.containsMatchIn(text) || DURATION_ONLY.containsMatchIn(text))
    }

    /** Could this piece be a thing of its own? */
    fun standsAlone(text: String): Boolean {
        val t = text.trim()
        if (t.split(Regex("""\s+""")).size < 2 && !EVENT_NOUN.containsMatchIn(t)) return false
        if (Refine.wantsNote(t) || Refine.isActionRequest(t) || Refine.saysTask(t)) return true
        if (HEAD.containsMatchIn(t) || EVENT_NOUN.containsMatchIn(t) || OPENS_EVENT.containsMatchIn(t)) return true
        val s = Refine.read(t, LocalDate.now())
        // "Buy dog food" is a job without a "the" in it.
        return s.eventWords || s.choreVerb || Refine.choreVerb(t)
    }

    // ---- pieces ----

    private class Fragment(
        val text: String,
        val sequence: Boolean,
        val newLine: Boolean = false,
        val joiner: String = " ",
        /** "Tomorrow I need to …, … and …": the day said once, up front, for the whole sentence. */
        val leadDate: String? = null,
        /** "Remind me to …, and to …": the lead the later pieces share. */
        val lead: String? = null,
    )
    private class Building(val text: StringBuilder, val sequence: Boolean, val leadDate: String?)

    /** A sentence cut at every place a new thing could start, remembering how it was joined. */
    private fun clauses(sentence: String): List<Fragment> {
        val out = mutableListOf<Fragment>()
        var at = 0
        var joiner = " "
        var sequence = false
        val leadDate = LEAD_DATE.find(sentence)?.value?.trim()
        val lead = LEAD_ASK.find(sentence)?.value?.trim()
        // A note keeps its whole sentence — "Note: eggs, milk, bread" is one note.
        val noteStart = Refine.wantsNote(sentence)
        if (!noteStart) {
            CUT.findAll(sentence).forEach { m ->
                out += Fragment(sentence.substring(at, m.range.first), sequence, joiner = joiner, leadDate = leadDate, lead = lead)
                joiner = m.value
                sequence = SEQUENCE.containsMatchIn(m.value)
                at = m.range.last + 1
            }
        }
        out += Fragment(sentence.substring(at), sequence, joiner = joiner, leadDate = leadDate, lead = lead)
        // A run on with no joining word (7.7.6, the user's "school monday to thursday 8 am to 3 pm hand in
        // homework friday" was one event called "School hand in homework friday"): a clear chore said
        // straight after a clock time or a weekday starts a thing of its own, but only when a name came
        // before that time ("On Monday pick up the dry cleaning" is one thing).
        if (!noteStart) for (i in out.indices.reversed()) {
            val f = out[i]
            val m = RUN_ON.find(f.text) ?: continue
            val left = f.text.substring(0, m.range.first)
            // "Then this Sunday", "ok so on Monday": joining and asking words are no name.
            if (Refine.slotTitle(stripFillers(left).replace(LEAD_WORDS, ""), LocalDate.now()).isBlank()) continue
            out[i] = Fragment(left, f.sequence, f.newLine, f.joiner, f.leadDate, f.lead)
            out.add(i + 1, Fragment(f.text.substring(m.range.last + 1), false, joiner = " ", leadDate = leadDate, lead = lead))
        }
        // The first piece of a sentence that starts "Then …" is a sequence too.
        if (out.isNotEmpty() && LEAD_SEQUENCE.containsMatchIn(out.first().text)) {
            out[0] = Fragment(out[0].text, true, joiner = out[0].joiner, leadDate = leadDate, lead = lead)
        }
        return out
    }

    private fun hasWhen(text: String): Boolean {
        val s = Refine.read(text, LocalDate.now())
        return s.start != null || s.date != null || s.dayMention != null || s.days.isNotEmpty()
    }

    /** "a retro at 4pm", "dentist wednesday": opens with a thing, not a name or a time. */
    /**
     * "Call the vet and buy dog food": two jobs, each with its own verb and its own thing. Not
     * "pick up and drop off the kids" (the first has no thing of its own) or "buy eggs and milk".
     */
    private fun twoChores(left: String, right: String): Boolean =
        Refine.choreVerb(left) && Refine.choreVerb(right) && right.trim().split(Regex("""\s+""")).size >= 2 &&
            left.trim().split(Regex("""\s+""")).size >= 2 && !Regex("""\b(?:up|off|out|in|over|down|back)$""", RegexOption.IGNORE_CASE).containsMatchIn(left.trim())

    private fun opensWithThing(text: String): Boolean =
        Refine.isActionRequest(text) || Refine.saysTask(text) || Refine.read(text, LocalDate.now()).choreVerb ||
            OPENS_EVENT.containsMatchIn(text)

    private fun stripFillers(text: String): String {
        var t = text.trim().trimEnd(',', ';')
        repeat(3) { t = t.replace(FILLER, "").trim() }
        return t.replaceFirstChar { it.uppercase() }
    }

    /** Full stops that aren't the end of a sentence. */
    private fun protect(text: String): String = ABBREVIATIONS.fold(text) { acc, (from, to) -> acc.replace(from, to, ignoreCase = true) }
        // "between 2 and 3pm" is one span of time, not two things.
        .replace(BETWEEN_AND, "$1 to ")
        // "…at 5pm. Oh and I have to clean the kitchen" (7.7.2): the "oh" opening a sentence is a
        // sound; left in, it was cut off alone and the "and I have" after it glued the two together.
        .replace(OH_OPENING, "$1")

    private val OH_OPENING = Regex("""(?i)(^|[.!?]\s+|,\s*)(?:oh|ah|oh yeah|oh and also)[,!]?\s+(?=(?:and|also|plus|i|i've|i'm|we|then|don't|remember)\b)""")
    private val BETWEEN_AND = Regex("""(?i)(\bbetween\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?)\s+and\s+(?=\d)""")

    private val ABBREVIATIONS = listOf("a.m." to "am", "p.m." to "pm", "dr." to "Dr", "mr." to "Mr", "mrs." to "Mrs", "ms." to "Ms", "st." to "St", "e.g." to "eg", "i.e." to "ie", "vs." to "vs", "approx." to "approx")
    private val BULLET = Regex("""^\s*(?:[-*•·–—>]+|\d{1,2}[.)]|\[[ xX✓✔]?\]|[☐☑✓✔□■▪◦○●])\s*""")
    private val SENTENCE = Regex("""(?<=[.!?])\s+|(?<=[.!?])(?=[A-Z])|\s*;\s*""")
    private val CUT = Regex(
        """\s*,\s*(?:and\s+then|and\s+also|and|then|also|plus|but)\s+|\s+(?:and\s+then|and\s+also|after\s+that|afterwards|then|plus|as\s+well\s+as)\s+|\s*,\s+|\s+and\s+(?:i\s+(?:also\s+)?(?:have|need|want|must|should|gotta|got)\b|i'(?:ve|m|ll)\b)?""",
        RegexOption.IGNORE_CASE,
    )
    private val LEAD_WORDS = Regex("""(?i)^(?:(?:ok|okay|so|um|uh|hey|quado|please|can you|could you|add|put|schedule|i have|i've got|then|and|also)[,\s]+)+""")
    private val RUN_ON = Regex("""(?<=\d\s?(?:am|pm)|(?:mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|tonight)\s+(?=(?:hand\s+in|turn\s+in|submit|finish|buy|pay|clean|pick\s+up|drop\s+off|email|text|return|renew|wash|fix|cook|order|print|send|book|call|bring|take\s+out)\b)""", RegexOption.IGNORE_CASE)
    private val BARE_AND = Regex("""\s+and\s+""", RegexOption.IGNORE_CASE)
    private val POINTS_BACK = Regex("""^\s*(?:to\s+)?[a-z]+(?:\s+[a-z]+)?\s+(?:them|it|him|her|those|these)\b""", RegexOption.IGNORE_CASE)
    private val TO_VERB = Regex("""^\s*to\s+(?=[a-z])""", RegexOption.IGNORE_CASE)
    private val LEAD_ASK = Regex("""^\s*(?:please\s+)?(?:remind\s+me\s+to|i\s+(?:need|have|want)\s+to|don'?t\s+let\s+me\s+forget\s+to|remember\s+to)\b""", RegexOption.IGNORE_CASE)
    private val LEAD_DATE = Regex("""^\s*(?:today|tonight|tomorrow(?:\s+(?:morning|afternoon|evening|night))?|this\s+weekend|next\s+week|on\s+(?:mon|tues|wednes|thurs|fri|satur|sun)day|(?:mon|tues|wednes|thurs|fri|satur|sun)day)\b(?=\s*,?\s*(?:i\b|i'|we\b|remind|need|have|got|gotta|must|there))""", RegexOption.IGNORE_CASE)
    private val OPENS_EVENT = Regex("""^\s*(?:(?:on|this|next)\s+\S+\s+)?(?:a|an|the|my)?\s*(?:retro|review|sync|standup|stand-up|1:1|one[- ]on[- ]one|catch[- ]?up|appointment|meeting|class|lecture|seminar|lesson|dentist|doctor|interview|exam|test|quiz|gym|workout|practice|training|shift|flight|party|dinner|lunch|breakfast|brunch|coffee|drinks|date|game|match|concert|movie|haircut|therapy|checkup|call|session|rehearsal|yoga|run|webinar|workshop)\b""", RegexOption.IGNORE_CASE)
    private val SEQUENCE = Regex("""\b(?:then|after\s+that|afterwards)\b""", RegexOption.IGNORE_CASE)
    private val LEAD_SEQUENCE = Regex("""^\s*(?:and\s+)?(?:then|after\s+that|afterwards|later)\b""", RegexOption.IGNORE_CASE)
    private val EVENT_PURPOSE = Regex("""(?i)\b(?:meeting|call|session|chat|catch ?up|sync|standup|appointment|interview|lunch|coffee|dinner|breakfast|workshop|one on one|1:1)\b.*?\bto\s+(?:discuss|review|go over|go through|talk about|talk through|plan|look at|look over|decide|figure out|work on|present|catch up|prepare|finalise|finalize|agree|sort out|check in)\b""")
    private val FILLER = Regex("""^(?:and|also|then|after\s+that|afterwards|later|plus|oh|so|but|i\s+also|also\s+i)\b[,\s]*""", RegexOption.IGNORE_CASE)
    /** Words that start a thing of its own. */
    private val HEAD = Regex(
        """^\s*(?:i\s+(?:also\s+)?(?:have|need|want|must|should|gotta|got|am|'m)|i'(?:ve|m|ll)|(?:i\s+)?(?:need|have|want)\s+to|must|gotta|remember\s+to|don'?t\s+forget|remind\s+me\s+to|there'?s|my\b|note\b|add\b|schedule\b|put\b|book\b|set\s+up)""",
        RegexOption.IGNORE_CASE,
    )
    private val EVENT_NOUN = Regex(
        """\b(?:appointment|meeting|class|lecture|seminar|lesson|dentist|doctor|gp|vet|interview|exam|test|quiz|gym|workout|practice|training|shift|flight|train|bus|retro|retrospective|standup|stand-up|review|sync|1:1|party|birthday|wedding|dinner|lunch|breakfast|brunch|coffee|drinks|date|game|match|concert|show|movie|haircut|therapy|physio|checkup|check-up|call|standup|session|rehearsal|church|yoga|pilates|swim|run|football|soccer|basketball|tennis|church|service|conference|workshop|webinar)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val REMINDER = Regex(
        """\b(?:remind(?:er|ers)?(?:\s+me)?(?:\s+(?:of|about)\s+(?:it|them|both|each|all))?\s+)?(?:\d+|an?|one|five|ten|fifteen|twenty|thirty|forty[- ]five|half\s+an?)\s*(?:minutes?|mins?|min|hours?|hrs?|hr|h|m|days?)\s+(?:before(?:hand)?|prior|earlier|ahead)\b|\b(?:\d+|an?|one|five|ten|fifteen|thirty)\s*(?:minutes?|mins?|min|hours?|hrs?|hr|days?)\s+reminders?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val DURATION_ONLY = Regex("""\b(?:(?:each|both|all)\s+)?(?:for\s+)?(?:about\s+)?(?:\d+(?:\.\d+)?|an?|one|two|three|half\s+an?)\s*(?:hours?|hrs?|minutes?|mins?)(?:\s+and\s+a\s+half)?(?:\s+(?:each|long))?\b""", RegexOption.IGNORE_CASE)
    private val EACH = Regex("""\b(?:each|both|all\s+of\s+them|for\s+all|for\s+both|for\s+each)\b""", RegexOption.IGNORE_CASE)
}
