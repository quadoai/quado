package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Task
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * What listening is for, and what each kind makes of the words (7.0.0).
 *
 * The user: "Right now the 3 types of voice notes we have… all do the same thing, why would
 * someone pay for something that is already free but in a different format." So each kind now
 * does its own work, and the paid ones do more of it:
 *
 * - [ListenMode.VOICE_NOTE] (Free): the recording, the words tidied, a title Quado gives it from
 *   what was said, and a line or two "In short".
 * - [ListenMode.MEETING] (Plus): decisions, who does what (someone else's jobs go to Delegate),
 *   open questions, the next meeting as an event, the people in it.
 * - [ListenMode.LECTURE] (Plus): the summary and key points, terms and what they mean, test
 *   yourself questions made from them, homework as tasks and exams as events.
 * - [ListenMode.JOURNAL] (Plus): how the day felt, highlights, what's on your mind, what you're
 *   grateful for, and tomorrow's to dos.
 * - [ListenMode.BRAIN_DUMP] (Ultra): everything said at once, sorted into tasks in the right
 *   boxes, events at their times and a note of ideas, each read the way Quado reads a request.
 *
 * Every kind keeps the recording. All of it is worked out from the words, on the device.
 */
enum class ListenMode(val key: String, val label: String, val blurb: String, val feature: Feature?) {
    VOICE_NOTE("voice", "Voice note", "Speak it. Quado titles it, sums it up and keeps the recording.", null),
    MEETING("meeting", "Meeting", "Decisions, who does what, open questions and the next meeting.", Feature.LECTURE),
    LECTURE("lecture", "Lecture", "Summary, terms and what they mean, test yourself questions, homework and exam dates.", Feature.LECTURE),
    JOURNAL("journal", "Journal", "Talk about your day: how it felt, highlights, and tomorrow's to dos.", Feature.LECTURE),
    BRAIN_DUMP("dump", "Brain dump", "Say everything on your mind. Quado sorts it into tasks, events and notes.", Feature.BRAIN_DUMP),
    ;

    /** What the screen asks of the person before they start. */
    val prompt: String get() = when (this) {
        VOICE_NOTE -> "Speak, and your words appear here. Quado gives the note a title and sums it up, and the recording is kept with it."
        MEETING -> "Lay the phone in the middle of the table. When you stop, Quado writes up the decisions, who does what and the next meeting."
        LECTURE -> "Lay the phone near the speaker. When you stop, Quado writes up the summary, the terms and what they mean, and the dates to remember."
        JOURNAL -> "Talk about your day the way you'd tell a friend. Quado writes it up with how it felt and what's for tomorrow."
        BRAIN_DUMP -> "Say everything on your mind, in any order. Quado sorts it into tasks, events and notes for you to check before anything is added."
    }

    companion object {
        fun fromKey(key: String?): ListenMode = entries.firstOrNull { it.key == key } ?: VOICE_NOTE
    }
}

object Listen {

    /** A finished listen: the note, and the things it found to add (tasks, events, notes). */
    data class Result(val note: Note?, val adds: List<Suggestion>) {
        /** Words for the "also add" switch: "2 tasks and 1 event". */
        val addsLine: String get() {
            val t = adds.count { it is Suggestion.NewTask }
            val e = adds.count { it is Suggestion.NewEvent }
            val n = adds.count { it is Suggestion.NewNote }
            return listOfNotNull(
                t.takeIf { it > 0 }?.let { if (it == 1) "1 task" else "$it tasks" },
                e.takeIf { it > 0 }?.let { if (it == 1) "1 event" else "$it events" },
                n.takeIf { it > 0 }?.let { if (it == 1) "1 note" else "$it notes" },
            ).let { parts -> if (parts.size <= 1) parts.joinToString("") else parts.dropLast(1).joinToString(", ") + " and " + parts.last() }
        }
    }

    fun organise(mode: ListenMode, transcript: String, today: LocalDate = LocalDate.now(), minutes: Int? = null, defaultReminder: Int = Reminder.NONE): Result {
        val words = Naming.spoken(transcript.replace(Regex("""\s+"""), " ").trim())
        if (words.isBlank()) return Result(Note(title = mode.label, body = "> ${mode.label} · ${Dates.prettyIsoLong(today.toString())}\n\nNothing was heard."), emptyList())
        return when (mode) {
            ListenMode.VOICE_NOTE -> voiceNote(words, today, minutes)
            ListenMode.MEETING -> meeting(words, today, minutes, defaultReminder)
            ListenMode.LECTURE -> lecture(words, today, minutes, defaultReminder)
            ListenMode.JOURNAL -> journal(words, today, minutes)
            ListenMode.BRAIN_DUMP -> brainDump(words, today, defaultReminder)
        }
    }

    // ---- the title ----

    /**
     * A name for what was said: the first thing in it that reads like something to do or
     * somewhere to be, named the way Quado names a request ("Meeting about the annual report");
     * otherwise what it keeps coming back to ("Thoughts on the garden and the budget").
     */
    fun title(transcript: String, today: LocalDate = LocalDate.now(), plans: Boolean = true): String {
        val clean = Naming.spoken(transcript.replace(Regex("""\s+"""), " ").trim())
        val sentences = mend(LectureNotes.sentences(clean))
        if (plans) plan(sentences, today)?.let { return it.title }
        // What it keeps coming back to is the most generic honest name for it.
        val recurring = recurring(sentences)
        if (recurring.isNotEmpty()) return "Thoughts on " + recurring.joinToString(" and ") { "the $it" }
        for (s in sentences.take(3)) {
            val read = runCatching { Slots.read(s.trimEnd('.', '!', '?'), today) }.getOrNull() ?: continue
            // A long name is cut to its first few words rather than given up on.
            val name = read.title.split(Regex("""\s+""")).let { w -> if (w.size <= 8) read.title else Naming.polish(w.take(6).joinToString(" ")) }
            // Only a sentence that names a real day or time is the note's name ("Dentist on Thursday").
            if (read.date == null && read.start == null && read.repeat == null) continue
            val thing = Regex("""(?i)^(?:the |my |a |an )?(.+?)\s+(?:is|are|was|were)\b.*$""").find(name)?.groupValues?.get(1) ?: name
            val named = thing.replaceFirstChar { it.uppercase() }.let { t ->
                val d = read.date
                if (d != null && t.split(' ').size <= 3 && !Regex("""(?i)\b(?:today|tomorrow|on|at)\b""").containsMatchIn(t)) "$t on ${dayWord(d, today).let { w -> if (w == "Today" || w == "Tomorrow") w.lowercase() else w }}".replace(" on today", " today").replace(" on tomorrow", " tomorrow") else t
            }
            if (thing.split(Regex("""\s+""")).size in 1..4 && meaningful(thing)) return named
        }
        val terms = topTerms(sentences, 3)
        if (terms.size >= 2) return "Thoughts on the " + terms.take(2).joinToString(" and the ")
        if (terms.size == 1) return "Thoughts on the " + terms[0]
        val first = sentences.firstOrNull()?.let { Naming.polish(it.trimEnd('.', '!', '?')) }.orEmpty()
        return first.split(Regex("""\s+""")).take(6).joinToString(" ").trimEnd(',', '.').ifBlank { "Voice note" }
    }

    /** Words said in two sentences or more, at most two of them, the most said first. */
    private fun recurring(sentences: List<String>): List<String> {
        val freq = HashMap<String, Int>()
        sentences.forEach { s -> tokens(s).toSet().forEach { freq[it] = (freq[it] ?: 0) + 1 } }
        return freq.entries.filter { it.value >= 2 && it.key.length > 3 && !it.key.endsWith("ing") && !it.key.endsWith("ly") && !it.key.endsWith("ed") && !NAMED_DAYS.matches(it.key) }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }).map { it.key }.take(2)
    }

    /** What a meeting or a class says it is about: "today we're talking about cell biology". */
    private val TOPIC = Regex("""(?i)\b(?:talk(?:ing)? about|discuss(?:ing)?|look(?:ing)? at|go(?:ing)? over|going through|cover(?:ing)?|learn(?:ing)? about|focus(?:ing)? on|work(?:ing)? on|is about|are about|the plan for|an update on)\s+(?<t>.{3,70}?)(?=\s+(?:and specifically|and how|and why|and what|and then|so|because|which|that|we|i|you|they|is|are|was|were|the design)\b|[.,;!?]|$)""")

    /** The subject a talk announces about itself, or null. */
    fun topic(sentences: List<String>): String? {
        for (s in sentences.take(4)) {
            val m = TOPIC.find(s) ?: continue
            var t = m.groups["t"]!!.value.trim()
            t = t.replace(Regex("""(?i)^(?:the|our|my|a|an|some)\s+"""), "").replace(Regex("""(?i)\s+(?:and|or|of|to|for|with|the|a|in|on)$"""), "").trim()
            if (t.split(' ').size in 1..7 && tokens(t).isNotEmpty()) return t.replaceFirstChar { it.uppercase() }
        }
        return null
    }

    private val EVENTISH = Regex("""(?i)\b(?:meeting|call|appointment|class|lecture|exam|interview|party|dinner|lunch|flight|trip|practice|session)\b""")

    private fun meaningful(name: String): Boolean =
        tokens(name).isNotEmpty() && !Regex("""(?i)^(?:it|this|that|something|stuff|things?)$""").matches(name.trim())

    /** One or two sentences that carry the most of what was said. */
    fun gist(transcript: String): String {
        val sentences = LectureNotes.sentences(Naming.spoken(transcript))
        if (sentences.isEmpty()) return ""
        if (sentences.size <= 2) return sentences.joinToString(" ") { tidy(it) }
        val picked = ranked(sentences).take(2).sorted()
        return picked.joinToString(" ") { tidy(sentences[it]) }.let { if (it.length > 260) it.take(257).substringBeforeLast(' ') + "…" else it }
    }

    // ---- the kinds ----

    private fun meta(kind: String, today: LocalDate, minutes: Int?, extra: String? = null) = buildString {
        append("> ").append(kind).append(" · ").append(Dates.prettyIsoLong(today.toString()))
        minutes?.let { append(" · ").append(if (it < 1) "under a minute" else "$it min") }
        extra?.let { append(" · ").append(it) }
    }

    private fun voiceNote(words: String, today: LocalDate, minutes: Int?): Result {
        val sentences = mend(LectureNotes.sentences(words))
        val plan = plan(sentences, today)
        val title = plan?.title ?: title(words, today)
        val body = buildString {
            append(meta("Voice note", today, minutes)).append("\n\n")
            when {
                // Things to do: they are the gist, one point each with its day.
                plan != null -> append("## In short\n").append(plan.points.joinToString("\n") { "- $it" }).append("\n\n").append("## What you said\n")
                sentences.size >= 3 -> append("## In short\n").append(gist(words)).append("\n\n").append("## What you said\n")
            }
            append(paragraphs(sentences))
        }.trim()
        return Result(Note(title = title, body = body), emptyList())
    }

    /**
     * A voice note on a task (7.2.0), summed up for the task's notes: the things said to do, one a
     * line, or the gist when it's longer, or the words themselves when it's a sentence or two.
     */
    fun summary(words: String, today: LocalDate = LocalDate.now()): String {
        val sentences = mend(LectureNotes.sentences(words))
        if (sentences.isEmpty()) return ""
        plan(sentences, today)?.let { p -> return p.points.joinToString("\n") { "- $it" } }
        return if (sentences.size >= 3) gist(words) else sentences.joinToString(" ")
    }

    // ---- a voice note that lists things to do ----

    /**
     * What a voice note full of things to do comes down to (7.0.7, the user: "the titles should be
     * something generic taken from the transcript"; the old title was the first sentence as heard,
     * "Sure that i have. My class work done"). A generic frame from the days they fall on ("This
     * week", "Tomorrow", "To do") and the things themselves by name: "This week: class work,
     * client estimate and study guide". [points] are the things in full, with their day.
     */
    class Plan(val title: String, val points: List<String>)

    /** "I need to / have to / got to / must / should …": where each thing to do starts. */
    private val NEED = Regex("""(?i)\b(?:i|we)(?:'ve| have)?\s+(?:really\s+|also\s+|still\s+|definitely\s+|just\s+)?(?:need to|needs to|have to|has to|got to|gotta|must|should|want to|wanna|'m going to|am going to|are going to|'re going to|'ll|will|plan to|'ve got to)\s+""")
    /** Where a thing to do ends: the next step, or a reason that isn't a thing of its own. */
    private val THING_END = Regex("""(?i)\s+(?:and then|then|and also|also|so that way|so that|so i\b|so we\b|so i'm|in order to|because|cause|that way)\b.*$""")
    private val LEAD = Regex("""(?i)^(?:also\s+|really\s+|definitely\s+)?(?:make sure\s+(?:that\s+)?(?:i|we)\s+(?:can\s+|will\s+|do\s+)?)?(?:also\s+)?""")
    /** Verbs that only say something gets done, so the thing itself is what follows. */
    private val DOING = Regex("""(?i)^(?:have|get|got|finish|finishing|do|complete|prepare(?:\s+for)?|start(?:\s+on)?|work\s+on|study\s+for|review|write|send|submit|hand\s+in|turn\s+in|sort(?:\s+out)?|deal\s+with|look\s+(?:at|into)|go\s+over|work\s+out|fix|clean|book|pay|call|email|buy|read|practi[cs]e(?:\s+for)?|revise(?:\s+for)?|plan|organi[sz]e|update|check|pick\s+up|drop\s+off)\s+""")
    private val DETERMINER = Regex("""(?i)\b(?:my|our|your|his|her|their|the|that|this|those|these|a|an|some)\s+""")

    fun plan(sentences: List<String>, today: LocalDate = LocalDate.now()): Plan? {
        val flat = sentences.joinToString(" ") { it.trim().trimEnd('.', '!', '?', ',') }.replace(Regex("""\s+"""), " ")
        val starts = NEED.findAll(flat).toList()
        if (starts.isEmpty()) return null
        data class Thing(val text: String, val subject: String, val date: LocalDate?)
        // A day said up front ("Tomorrow I have to…") holds for every thing that names none of its own.
        val upFront = flat.substring(0, starts[0].range.first).takeIf { it.isNotBlank() }
            ?.let { runCatching { Slots.read(it, today).date }.getOrNull() }
        val things = starts.mapIndexedNotNull { i, m ->
            val end = starts.getOrNull(i + 1)?.range?.first ?: flat.length
            var clause = flat.substring(m.range.last + 1, end).replace(THING_END, "").trim().trimEnd(',', '.')
            clause = clause.replace(LEAD, "").replace(Regex("""(?i)\s+(?:and|or|but|so)$"""), "").trim()
            if (clause.split(' ').size < 2) return@mapIndexedNotNull null
            val read = runCatching { Slots.read(clause, today) }.getOrNull()
            val named = read?.title?.takeIf { it.isNotBlank() } ?: clause
            val subject = subjectOf(named) ?: return@mapIndexedNotNull null
            val text = named.replace(Regex("""(?i)^have\s+(.+\s+done)$"""), "Get $1").replace(Regex("""(?i)\b(for|finish|send|call|email|on|to|with|do|get|review|prepare|have) that (?=[a-z])"""), "$1 the ")
                .replace(Regex("""(?<![\w'])i(?![\w'])"""), "I").replaceFirstChar { it.uppercase() }
            Thing(text, subject, read?.date ?: upFront)
        }.distinctBy { it.subject.lowercase() }
        // One thing in a long ramble isn't a plan; the note is about something else.
        if (things.isEmpty() || (things.size == 1 && sentences.size > 3)) return null

        val days = things.mapNotNull { it.date }.distinct()
        val scope = when {
            days.isEmpty() -> "To do"
            days.size == 1 && things.all { it.date == days[0] } -> dayWord(days[0], today)
            days.all { !it.isBefore(today) && it.isBefore(today.plusDays(8)) } -> "This week"
            else -> "Coming up"
        }
        val names = things.map { it.subject }
        fun join(list: List<String>): String = if (list.size <= 1) list.joinToString("") else list.dropLast(1).joinToString(", ") + " and " + list.last()
        fun more(list: List<String>, all: Int) = if (all > list.size) list.joinToString(", ") + " and more" else join(list)
        var title = "$scope: " + more(names.take(3), names.size)
        if (title.length > 60) title = "$scope: " + more(names.take(2), names.size)
        if (title.length > 60) title = "$scope: " + more(names.take(1), names.size)
        val points = things.map { t ->
            val day = t.date?.let { d -> dayWord(d, today).let { w -> if (w == "Today" || w == "Tomorrow") w.lowercase() else w } }
            // The title already says the day when it is the same for all of them.
            if (day == null || scope == dayWord(t.date, today)) t.text else "${t.text}, $day"
        }
        return Plan(title, points)
    }

    /** "Finish that estimate for that client" → "client estimate"; "prepare for my study guide" → "study guide". */
    private fun subjectOf(named: String): String? {
        var t = named.trim().replace(DOING, "")
        t = t.replace(Regex("""(?i)\s+(?:done|finished|ready|sorted|out of the way|in)$"""), "")
        val cut = Regex("""(?i)\s+(for|with|to|by|from|about|at|on)\s+""").find(t)
        var head = (cut?.let { t.substring(0, it.range.first) } ?: t).replace(DETERMINER, "").trim()
        val owner = cut?.takeIf { it.groupValues[1].lowercase() == "for" }?.let { t.substring(it.range.last + 1) }?.replace(DETERMINER, "")?.trim()
        // "estimate for the client" → "client estimate": a one word owner reads well in front.
        if (owner != null && owner.split(' ').size == 1 && owner.lowercase() !in setOf("him", "her", "them", "me", "us", "it", "you", "everyone", "today", "tomorrow", "tonight") &&
            head.split(' ').size == 1 && Regex("""[a-z]{3,}""").matches(owner.lowercase())) head = "${owner.lowercase()} $head"
        head = head.lowercase().trim()
        if (head.isBlank() || tokens(head).isEmpty() || head.split(' ').size > 4) return null
        if (head in setOf("job", "it", "this", "that", "things", "stuff", "something", "work")) return null
        // What is left must be a thing, not something that happens ("hear back", "figure it out").
        if (head.substringBefore(' ') in setOf("hear", "see", "think", "know", "figure", "find", "go", "come", "talk", "wait", "let", "keep", "try", "make",
                "be", "feel", "remember", "decide", "sleep", "rest", "relax", "start", "stop", "get", "move", "stay", "leave", "say", "tell", "ask")) return null
        return head
    }

    private fun dayWord(d: LocalDate, today: LocalDate): String = when {
        d == today -> "Today"
        d == today.plusDays(1) -> "Tomorrow"
        !d.isBefore(today) && d.isBefore(today.plusDays(7)) -> d.dayOfWeek.fullName()
        else -> Dates.prettyIso(d.toString())
    }

    /**
     * Sentences as heard, put back together where the recogniser cut a thought in half: "I need to
     * make sure that I have." + "My class work done on monday and." A sentence can't end on "have",
     * "the" or "and", so one that does runs on into the next, and a last one loses its dangling "and".
     */
    fun mend(sentences: List<String>): List<String> {
        val dangling = Regex("""(?i)\b(?:and|but|or|so|then|because|that|to|the|a|an|my|your|our|their|his|her|for|with|of|on|in|at|from|have|has|had|is|are|was|were|be|been|i|we|you|they|if|when|which|who|way|also|of the)\s*[.,!?]*$""")
        val out = mutableListOf<String>()
        var carry = ""
        sentences.map { it.trim() }.filter { it.isNotEmpty() }.forEach { s ->
            val joined = if (carry.isEmpty()) s else carry.trimEnd('.', ',', '!', '?', ' ') + " " + s.replaceFirstChar { c -> if (Regex("""^(?:I\b|I'|[A-Z][a-z]+day\b)""").containsMatchIn(s)) c else c.lowercaseChar() }
            if (dangling.containsMatchIn(joined)) carry = joined else { out += joined; carry = "" }
        }
        if (carry.isNotEmpty()) out += carry.replace(Regex("""(?i)(?:\s+(?:and|but|or|so|then|also|so that way|that way))+\s*[.,!?]*$"""), "").trimEnd(',', ' ') + "."
        return out.map { it.replace(Regex("""(?i)\s+(?:and|so|but)\s*\.$"""), ".").replace(Regex("""(?i)\s+so that way\s*\.$"""), ".") }
    }

    private val DECIDED = Regex("""(?i)\b(?:we(?:'ve| have)? (?:decided|agreed)|(?:decided|agreed) (?:to|that|on)|we(?:'re| are) going (?:to go )?with|let'?s go with|we'll go with|settled on|the (?:plan|decision) is|final decision|we chose|approved|signed off)\b""")
    private val OWNED = Regex("""(?i)^(?:(?:so|and|okay|ok|then|also|alright)[, ]+)?(?<who>[A-Z][a-z]+|I|we|you)(?:'ll| will| is going to| are going to| needs? to| has to| have to| should| can| could)\s+(?<what>(?!be\b|have\b|see\b|know\b|think\b)[a-z].{4,})""")
    private val ASKED_OF = Regex("""(?i)\b(?:can|could|would) you\s+(?<what>[a-z].{4,}?)(?:\?|$)""")
    private val OPEN_Q = Regex("""(?i)(?:\?\s*$|\b(?:not sure (?:if|whether|how|what|when)|need to figure out|still (?:need to decide|don't know)|open question|to be decided|tbd|we'll see|no idea (?:how|what|when|whether)|unclear)\b)""")
    /** What a meeting does while it meets: not a job for afterwards. */
    private val MEETING_TALK = Regex("""(?i)^(?:look (?:at|for)|talk about|discuss|get started|go over|go through|see (?:what|how|if)|think about|start the|hear from|wrap up|kick off)\b""")
    private val NEXT_MEETING = Regex("""(?i)\b(?:next (?:meeting|catch ?up|check ?in|sync|session)|meet again|follow ?up (?:meeting|call)|reconvene|catch up again)\b""")
    /** Words that can start "… will …" without being a person. */
    private val NOT_PEOPLE = setOf("it", "this", "that", "there", "which", "what", "everyone", "everybody", "nobody", "someone", "something", "he", "she", "they", "these", "those", "who", "page", "launch", "budget", "design", "plan", "date")
    private val NOT_NAMES = setOf(
        "I", "We", "You", "They", "He", "She", "It", "So", "And", "But", "Okay", "Ok", "Yes", "No", "Then", "Also", "The", "This", "That",
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday", "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December", "Quado", "Alright", "Right", "Well", "Now", "Let's", "What", "When",
        "Where", "Why", "How", "Can", "Could", "Would", "Will", "Thanks", "Hi", "Hey", "Good", "Great", "First", "Next", "Last", "Finally",
    )

    private fun meeting(words: String, today: LocalDate, minutes: Int?, defaultReminder: Int): Result {
        val sentences = LectureNotes.sentences(words)
        // Names said in the middle of sentences (sentence starts are capitalised anyway).
        val people = sentences.flatMap { s -> Regex("""(?<=\s)([A-Z][a-z]{1,15})\b""").findAll(s).map { it.groupValues[1] }.toList() }
            .filter { it !in NOT_NAMES }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(6)
        val decisions = sentences.filter { DECIDED.containsMatchIn(it) }.map { tidy(it) }.distinct()
        data class Job(val who: String?, val what: String, val date: LocalDate?)
        val jobs = sentences.mapNotNull { s ->
            val body = s.trimEnd('.', '!')
            OWNED.find(body)?.let { m ->
                val who = m.groups["who"]!!.value
                val what = m.groups["what"]!!.value
                val read = runCatching { Slots.read(what, today) }.getOrNull()
                val name = read?.title?.takeIf { it.isNotBlank() } ?: Naming.polish(what)
                val w = who.lowercase()
                if (w in NOT_PEOPLE) null
                else Job(when (w) { "i", "we" -> null; "you" -> "You"; else -> who.replaceFirstChar { it.uppercase() } }, name, read?.date)
            } ?: ASKED_OF.find(body)?.let { m ->
                val read = runCatching { Slots.read(m.groups["what"]!!.value, today) }.getOrNull()
                Job("Someone", read?.title?.ifBlank { null } ?: Naming.polish(m.groups["what"]!!.value), read?.date)
            }
        }.filter { tokens(it.what).isNotEmpty() && !MEETING_TALK.containsMatchIn(it.what) }.distinctBy { it.what.lowercase() }
        val questions = sentences.filter { OPEN_Q.containsMatchIn(it) && it !in decisions }.map { tidy(it) }.distinct().take(6)
        val next = sentences.firstOrNull { NEXT_MEETING.containsMatchIn(it) }?.let { s ->
            val read = runCatching { Slots.read(s, today) }.getOrNull()
            read?.date?.let { d -> s to read }
        }
        val head = topic(sentences)?.let { "Meeting: $it" }
            ?: title(words, today, plans = false).replace(Regex("""^Thoughts on the meeting(?: and)?\s*"""), "Thoughts on ").let { t -> if (t == "Thoughts on") "Meeting" else if (t.startsWith("Thoughts on ")) "Meeting about " + t.removePrefix("Thoughts on ") else if (EVENTISH.containsMatchIn(t)) t else "Meeting: $t" }
        val summary = ranked(sentences).take(3).sorted()

        val adds = mutableListOf<Suggestion>()
        jobs.forEach { j ->
            val mine = j.who == null || j.who == "You"
            val box = when { !mine -> Quadrant.DELEGATE.id; j.date != null && !j.date.isAfter(today.plusDays(1)) -> Quadrant.DO.id; else -> com.quadrant.core.data.TODO_LIST }
            val text = if (mine) j.what else "${j.who}: ${j.what.replaceFirstChar { it.lowercase() }}"
            adds += Suggestion.NewTask(Task(text = text, quadrant = box, dueDate = j.date?.toString().orEmpty(), description = "From the meeting “$head”"), "From the meeting")
        }
        next?.let { (s, read) ->
            val time = read.start?.toString() ?: "09:00"
            adds += Suggestion.NewEvent(
                Event(title = head.removePrefix("Meeting: ").let { if (EVENTISH.containsMatchIn(it)) it else "Meeting: $it" }, date = read.date.toString(), time = time,
                    durationMin = read.durationMin ?: 60, allDay = read.start == null, reminderMin = defaultReminder, notes = tidy(s)),
                "The next meeting",
            )
        }

        val body = buildString {
            append(meta("Meeting", today, minutes, people.takeIf { it.isNotEmpty() }?.let { "With " + it.joinToString(", ") })).append("\n\n")
            if (summary.isNotEmpty()) append("## Summary\n").append(summary.joinToString(" ") { tidy(sentences[it]) }).append("\n\n")
            if (decisions.isNotEmpty()) { append("## Decisions\n"); decisions.forEach { append("- ").append(it).append('\n') }; append('\n') }
            if (jobs.isNotEmpty()) {
                append("## Who does what\n")
                jobs.forEach { j ->
                    append("[ ] ").append(j.who?.let { "$it: " } ?: "").append(j.what)
                    j.date?.let { append(" (").append(Dates.prettyIso(it.toString())).append(")") }
                    append('\n')
                }
                append('\n')
            }
            if (questions.isNotEmpty()) { append("## Still open\n"); questions.forEach { append("- ").append(it).append('\n') }; append('\n') }
            next?.let { (_, read) -> append("## Next meeting\n").append(Dates.prettyIsoLong(read.date.toString())).append(read.start?.let { " at " + Dates.time12(it.toString()) } ?: "").append("\n\n") }
            append("## Full transcript\n").append(paragraphs(sentences))
        }.trim()
        return Result(Note(title = head, body = body), adds)
    }

    /** "Osmosis is the movement of water…", "this is called the Krebs cycle". */
    private val DEFINES = Regex("""(?i)^(?:(?:so|and|now|okay|remember)[, ]+)?(?:an?\s+|the\s+)?(?<term>[a-z][\w' ]{2,40}?)\s+(?:is|are|refers to|means|is called|is defined as|is known as|is basically|is just)\s+(?<def>(?:a|an|the|when|how|what|where|any|something|one|two)\b.{8,200})$""")
    private val CALLED = Regex("""(?i)\b(?<def>.{10,160}?)\s+(?:is|are)\s+called\s+(?:an?\s+|the\s+)?(?<term>[\w' ]{3,40})$""")
    private val ASSESSED = Regex("""(?i)\b(?:exam|midterm|final|quiz|test|presentation|viva)\b""")
    private val SET_WORK = Regex("""(?i)\b(?:homework|assignment|essay|problem set|worksheet|reading|read chapter|read pages|lab report|due|hand in|turn in|submit|review|revise|study|practi[cs]e|memori[sz]e)\b""")

    private fun lecture(words: String, today: LocalDate, minutes: Int?, defaultReminder: Int): Result {
        val sentences = LectureNotes.sentences(words)
        val base = LectureNotes.organise(words, today, minutes, "Lecture", title = topic(sentences)?.let { "Lecture: $it" })
        data class Def(val term: String, val meaning: String)
        val defs = sentences.mapNotNull { s ->
            val body = s.trimEnd('.', '!', '?')
            (CALLED.find(body)?.let { m -> Def(m.groups["term"]!!.value.trim(), m.groups["def"]!!.value.trim()) }
                ?: DEFINES.find(body)?.let { m -> Def(m.groups["term"]!!.value.trim(), m.groups["def"]!!.value.trim()) })
                // A capital only because the sentence started there: "Diffusion" is "diffusion".
                ?.let { d -> if (d.term.drop(1).none { it.isUpperCase() }) d.copy(term = d.term.replaceFirstChar { it.lowercase() }) else d }
        }.filter { d -> tokens(d.term).isNotEmpty() && d.term.split(' ').size <= 5 && d.term.lowercase() !in setOf("this", "that", "it", "there", "here", "which", "what") }
            .distinctBy { it.term.lowercase() }.take(10)
        val adds = mutableListOf<Suggestion>()
        val seen = mutableSetOf<String>()
        sentences.forEach { s ->
            val read = runCatching { Slots.read(s.trimEnd('.'), today) }.getOrNull() ?: return@forEach
            val date = read.date ?: return@forEach
            val name = read.title.ifBlank { return@forEach }
            if (!seen.add(name.lowercase())) return@forEach
            when {
                ASSESSED.containsMatchIn(s) -> adds += Suggestion.NewEvent(
                    Event(title = name, date = date.toString(), time = read.start?.toString() ?: "09:00", durationMin = read.durationMin ?: 60,
                        allDay = read.start == null, reminderMin = defaultReminder, notes = "Heard in the lecture “${base.note.title}”"),
                    "Heard in the lecture",
                )
                SET_WORK.containsMatchIn(s) -> adds += Suggestion.NewTask(
                    Task(text = name, quadrant = if (!date.isAfter(today.plusDays(2))) Quadrant.DO.id else com.quadrant.core.data.TODO_LIST, dueDate = date.toString(),
                        description = "Set in the lecture “${base.note.title}”"),
                    "Set in the lecture",
                )
            }
        }
        // Work set with no day still belongs on the list.
        base.actions.forEachIndexed { i, a ->
            if (base.actionDates[i] == null && seen.add(a.lowercase()) && SET_WORK.containsMatchIn(a))
                adds += Suggestion.NewTask(Task(text = a, quadrant = com.quadrant.core.data.TODO_LIST, description = "Set in the lecture “${base.note.title}”"), "Set in the lecture")
        }
        val extra = buildString {
            if (defs.isNotEmpty()) {
                append("## Terms and what they mean\n")
                defs.forEach { append("- ").append(it.term.replaceFirstChar { c -> c.uppercase() }).append(": ").append(it.meaning.trimEnd('.')).append('\n') }
                append('\n')
                append("## Test yourself\n")
                defs.forEach { d ->
                    val plural = d.term.endsWith("s") && !Regex("""(?i)(?:ss|is|us|os|as)$""").containsMatchIn(d.term)
                    append("### What ").append(if (plural) "are " else "is ").append(d.term).append("?\n")
                    append("> ").append(d.meaning.trimEnd('.').replaceFirstChar { it.uppercase() }).append(".\n")
                }
                append('\n')
            }
            val dated = adds.mapNotNull { a ->
                when (a) {
                    is Suggestion.NewEvent -> "${a.event.title} (${Dates.prettyIso(a.event.date)})"
                    is Suggestion.NewTask -> a.task.dueDate.takeIf { it.isNotBlank() }?.let { "${a.task.text} (due ${Dates.prettyIso(it)})" }
                    else -> null
                }
            }
            if (dated.isNotEmpty()) { append("## Dates to remember\n"); dated.forEach { append("- ").append(it).append('\n') }; append('\n') }
        }
        // The lecture's own write up without its plain to do list and word counts (the dated
        // and set work above say it better), and the new sections before the transcript.
        val homework = adds.filterIsInstance<Suggestion.NewTask>()
        val work = buildString {
            if (homework.isNotEmpty()) {
                append("## Homework\n")
                homework.forEach { t -> append("[ ] ").append(t.task.text); t.task.dueDate.takeIf { it.isNotBlank() }?.let { append(" (").append(Dates.prettyIso(it)).append(")") }; append('\n') }
                append('\n')
            }
        }
        val body = base.note.body
            .let { b -> dropSection(b, "## To do") }
            .let { b -> dropSection(b, "## Terms") }
            .let { b ->
                val at = b.indexOf("## Full transcript")
                if (extra.isBlank() && work.isBlank() || at < 0) b else b.substring(0, at) + work + extra + b.substring(at)
            }
        return Result(base.note.copy(body = body), adds)
    }

    private val GOOD = listOf("great", "good", "happy", "excited", "proud", "grateful", "calm", "relaxed", "fun", "amazing", "lovely", "productive", "rested", "glad", "awesome", "nice", "peaceful", "loved")
    private val HARD = listOf("tired", "exhausted", "stressed", "anxious", "worried", "sad", "frustrated", "angry", "sick", "bored", "overwhelmed", "lonely", "annoyed", "upset", "rough", "awful", "terrible", "hard", "drained", "nervous")
    private val GRATEFUL = Regex("""(?i)\b(?:grateful|thankful|glad that|appreciate|lucky|thank god)\b""")
    private val ON_MIND = Regex("""(?i)\b(?:worried|keep thinking|can't stop thinking|on my mind|not sure (?:if|whether|what|how)|wonder(?:ing)? (?:if|whether)|anxious about|stressed about|nervous about)\b""")
    private val TOMORROW = Regex("""(?i)\b(?:tomorrow|need to|have to|got to|gotta|should|want to|plan to|going to|remember to|must)\b""")

    private fun journal(words: String, today: LocalDate, minutes: Int?): Result {
        val sentences = LectureNotes.sentences(words)
        val lower = words.lowercase()
        val good = GOOD.filter { Regex("""\b$it\b""").containsMatchIn(lower) }
        val hard = HARD.filter { Regex("""\b$it\b""").containsMatchIn(lower) && !Regex("""\bnot $it\b""").containsMatchIn(lower) }
        val feeling = when {
            good.isEmpty() && hard.isEmpty() -> null
            good.size >= hard.size * 2 -> "A good day: " + good.take(3).joinToString(", ")
            hard.size >= good.size * 2 -> "A hard day: " + hard.take(3).joinToString(", ")
            else -> "Mixed: " + (good.take(2) + hard.take(2)).joinToString(", ")
        }
        val grateful = sentences.filter { GRATEFUL.containsMatchIn(it) }.map { tidy(it) }
        val onMind = sentences.filter { ON_MIND.containsMatchIn(it) && it !in grateful }.map { tidy(it) }
        val highlights = ranked(sentences).filter { tidy(sentences[it]) !in grateful && tidy(sentences[it]) !in onMind }.take(3).sorted().map { tidy(sentences[it]) }
        val tomorrow = today.plusDays(1)
        val todos = sentences.filter { TOMORROW.containsMatchIn(it) && !GRATEFUL.containsMatchIn(it) && !Regex("""(?i)\b(?:yesterday|today i|this morning i|called|was|were|felt)\b""").containsMatchIn(it) }.mapNotNull { s ->
            val read = runCatching { Slots.read(s.trimEnd('.'), today) }.getOrNull() ?: return@mapNotNull null
            val name = read.title.takeIf { it.isNotBlank() && tokens(it).isNotEmpty() && it.split(' ').size <= 9 } ?: return@mapNotNull null
            if (!Refine.choreVerb(name) && read.date == null) return@mapNotNull null
            name to (read.date ?: if (Regex("""(?i)\btomorrow\b""").containsMatchIn(s)) tomorrow else null)
        }.distinctBy { it.first.lowercase() }
        val adds = todos.map { (name, date) ->
            Suggestion.NewTask(Task(text = name, quadrant = if (date != null && !date.isAfter(tomorrow)) Quadrant.DO.id else com.quadrant.core.data.TODO_LIST, dueDate = date?.toString().orEmpty()), "From your journal")
        }
        val dayName = today.dayOfWeek.fullName()
        val head = "Journal, $dayName ${Dates.prettyIso(today.toString())}"
        val body = buildString {
            append(meta("Journal", today, minutes)).append("\n\n")
            feeling?.let { append("## How it felt\n").append(it.replaceFirstChar { c -> c.uppercase() }).append("\n\n") }
            if (highlights.isNotEmpty()) { append("## Highlights\n"); highlights.forEach { append("- ").append(it).append('\n') }; append('\n') }
            if (onMind.isNotEmpty()) { append("## On my mind\n"); onMind.forEach { append("- ").append(it).append('\n') }; append('\n') }
            if (grateful.isNotEmpty()) { append("## Grateful for\n"); grateful.forEach { append("- ").append(it).append('\n') }; append('\n') }
            if (todos.isNotEmpty()) {
                append("## For tomorrow\n")
                todos.forEach { (name, date) -> append("[ ] ").append(name); date?.let { append(" (").append(Dates.prettyIso(it.toString())).append(")") }; append('\n') }
                append('\n')
            }
            append("## The whole entry\n").append(paragraphs(sentences))
        }.trim()
        return Result(Note(title = head, body = body), adds)
    }

    private val IDEA = Regex("""(?i)\b(?:idea|thinking about|been thinking|what if|maybe we could|maybe i could|it would be (?:nice|cool|good)|i wonder|note to self|remember that|thought)\b""")

    /**
     * Everything at once: each thing said is read the way Quado reads a request on its own,
     * so the dump is understood exactly as well as typing each line would be. What isn't a task
     * or an event ("I've been thinking we could repaint the hall") is kept as an idea.
     */
    private fun brainDump(words: String, today: LocalDate, defaultReminder: Int): Result {
        val pieces = LectureNotes.sentences(words).flatMap { s ->
            val one = s.trimEnd('.', '!')
            Batch.split(one, today)?.map { it.text } ?: listOf(one)
        }.map { it.trim().trimEnd('.', ',', '!') }.filter { it.split(' ').size >= 2 }
        val adds = mutableListOf<Suggestion>()
        val ideas = mutableListOf<String>()
        pieces.forEach { p ->
            if (IDEA.containsMatchIn(p) && !Refine.choreVerb(Refine.stripLead(p)) && Slots.read(p, today).date == null) { ideas += tidy(p); return@forEach }
            val (made, question) = Quado.preview(p, defaultReminder)
            // "Start running again every Monday, Wednesday and Friday at 7am": a task can't
            // repeat, so a repeating thing with a time goes on the calendar as a series.
            val read = Slots.read(p, today)
            val s = if (made?.suggestion is Suggestion.NewTask && read.repeat != null && read.start != null)
                Quado.quick(p, read.date ?: today, "event", defaultReminder = defaultReminder)?.suggestion ?: made.suggestion
            else made?.suggestion
            when {
                s is Suggestion.NewTask || s is Suggestion.NewEvent -> adds += s
                // An event with no time yet: on its day all day, so nothing said is lost.
                question != null -> Quado.quick(p, Slots.read(p, today).date ?: today, "task", defaultReminder = defaultReminder)?.suggestion?.let { adds += it }
                s is Suggestion.NewNote -> ideas += s.note.body.ifBlank { s.note.title }
                tokens(p).size >= 2 -> ideas += tidy(p)
            }
        }
        if (ideas.isNotEmpty()) {
            adds += Suggestion.NewNote(
                Note(title = "Ideas, ${Dates.prettyIso(today.toString())}", body = ideas.joinToString("\n") { "- $it" }),
                "The ideas in it",
            )
        }
        return Result(null, adds.distinctBy { key(it) })
    }

    /** A "## " section of a write up, heading and all, up to the next one. */
    private fun dropSection(body: String, heading: String): String {
        val at = body.indexOf("$heading\n").takeIf { it >= 0 } ?: return body
        val next = body.indexOf("\n## ", at + heading.length).takeIf { it >= 0 } ?: return body.substring(0, at).trimEnd()
        return body.substring(0, at) + body.substring(next + 1)
    }

    private fun key(s: Suggestion): String = when (s) {
        is Suggestion.NewTask -> "t:" + s.task.text.lowercase()
        is Suggestion.NewEvent -> "e:" + s.event.title.lowercase() + s.event.date
        is Suggestion.NewNote -> "n:" + s.note.title.lowercase()
        else -> s.toString()
    }

    // ---- words ----

    private val STOP = setOf(
        "the", "a", "an", "and", "or", "but", "so", "of", "to", "in", "on", "at", "for", "with", "is", "are", "was", "were", "be", "been",
        "it", "its", "it's", "this", "that", "these", "those", "there", "here", "we", "you", "i", "they", "he", "she", "them", "our", "your",
        "my", "me", "us", "as", "by", "from", "if", "then", "than", "not", "no", "yes", "do", "does", "did", "have", "has", "had", "will",
        "would", "can", "could", "should", "just", "like", "really", "very", "okay", "ok", "um", "uh", "yeah", "right", "know", "think",
        "going", "gonna", "get", "got", "one", "two", "also", "about", "what", "which", "who", "when", "where", "how", "all", "some", "more",
        "most", "other", "into", "out", "up", "down", "over", "because", "let", "let's", "kind", "sort", "thing", "things", "way", "well",
        "now", "today", "see", "look", "mean", "say", "said", "make", "want", "need", "lot", "bit", "actually", "basically", "pretty",
        "much", "maybe", "probably", "something", "anything", "everything", "stuff", "guess", "feel", "felt", "time", "day", "good", "great",
        "doing", "done", "went", "go", "come", "came", "back", "still", "even", "only", "again", "too", "any", "every", "first", "last", "next",
        "everyone", "everybody", "thanks", "thank", "joining", "started", "guys", "folks", "alright", "we're", "you're", "they're", "i'm", "i've",
        "i'll", "we'll", "that's", "there's", "it's", "let's", "don't", "can't", "won't", "isn't",
    )

    private fun tokens(s: String): List<String> =
        Regex("""[a-z][a-z']+""").findAll(s.lowercase()).map { it.value.trim('\'') }.filter { it.length > 2 && it !in STOP }.toList()

    private fun topTerms(sentences: List<String>, n: Int): List<String> {
        val freq = HashMap<String, Int>()
        sentences.forEach { s -> tokens(s).toSet().forEach { freq[it] = (freq[it] ?: 0) + 1 } }
        return freq.entries.filter { it.value >= 2 && it.key.length > 3 && !it.key.endsWith("ing") && !it.key.endsWith("ly") }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }).map { it.key }.take(n)
            .ifEmpty { sentences.flatMap { tokens(it) }.filter { it.length > 4 && !it.endsWith("ed") && !it.endsWith("ly") && it !in setOf("looks", "still", "seems", "since", "while", "until", "could", "would", "should", "might", "their", "there", "where", "these", "those", "which", "whose") }.distinct().take(n) }
    }

    /** Sentence indices, the ones carrying most of the talk's own words first. */
    private fun ranked(sentences: List<String>): List<Int> {
        val words = sentences.map { tokens(it) }
        val freq = HashMap<String, Int>()
        words.forEach { ws -> ws.toSet().forEach { freq[it] = (freq[it] ?: 0) + 1 } }
        fun score(i: Int): Double = words[i].let { ws -> if (ws.size < 3) 0.0 else ws.sumOf { (freq[it] ?: 0).toDouble() } / kotlin.math.sqrt(ws.size.toDouble()) }
        return sentences.indices.sortedByDescending { score(it) }
    }

    private val NAMED_DAYS = Regex("""(?i)\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|march|april|june|july|august|september|october|november|december)\b""")

    private fun tidy(s: String): String = s.trim()
        .replace(Regex("""(?<![\w'])i(?=(?:'m|'ve|'ll|'d)?(?![\w']))"""), "I")
        .replace(NAMED_DAYS) { m -> m.value.lowercase().replaceFirstChar { it.uppercase() } }
        .replace(Regex("""^(?:so|and|okay|ok|now|also|alright|well|yeah)[, ]+""", RegexOption.IGNORE_CASE), "")
        .trim().replaceFirstChar { it.uppercase() }.let { if (it.isNotEmpty() && it.last() !in ".!?") "$it." else it }

    /** The words as paragraphs of about four sentences, easier to read than one block. */
    private fun paragraphs(sentences: List<String>): String =
        sentences.map { tidy(it) }.chunked(4).joinToString("\n\n") { it.joinToString(" ") }
}
