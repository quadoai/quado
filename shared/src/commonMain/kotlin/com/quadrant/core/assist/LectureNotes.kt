package com.quadrant.core.assist

import com.quadrant.core.data.Note
import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Listening mode's second half: a transcript of a lecture or a meeting, turned into a note
 * someone would actually read — a heading, a short summary, sections with what each was
 * about, the key points, the things to do (with their dates), terms worth knowing, and the
 * full transcript underneath for anything the summary left out.
 *
 * All of it is worked out from the words, here, with no model and no connection: sentences
 * are scored by how much of the talk's own vocabulary they carry, sections are cut where the
 * vocabulary changes, and action items are sentences that ask for something to be done.
 *
 * The note uses the light marks the app's reader draws: "# " a heading, "## " a section,
 * "- " a point, "> " an annotation, "[ ] " something to do.
 */
object LectureNotes {

    data class Organised(val note: Note, val actions: List<String>, val actionDates: List<LocalDate?>)

    private val STOP = setOf(
        "the", "a", "an", "and", "or", "but", "so", "of", "to", "in", "on", "at", "for", "with", "is", "are", "was", "were", "be", "been",
        "it", "its", "it's", "this", "that", "these", "those", "there", "here", "we", "you", "i", "they", "he", "she", "them", "our", "your",
        "my", "me", "us", "as", "by", "from", "if", "then", "than", "not", "no", "yes", "do", "does", "did", "have", "has", "had", "will",
        "would", "can", "could", "should", "just", "like", "really", "very", "okay", "ok", "um", "uh", "yeah", "right", "know", "think",
        "going", "gonna", "get", "got", "one", "two", "also", "about", "what", "which", "who", "when", "where", "how", "all", "some", "more",
        "most", "other", "into", "out", "up", "down", "over", "because", "let", "let's", "kind", "sort", "thing", "things", "way", "well",
        "now", "today", "see", "look", "mean", "say", "said", "make", "want", "need", "lot", "bit", "actually", "basically",
        // Verbs carry the talk along but never name what it's about.
        "happen", "happens", "happened", "use", "used", "uses", "using", "needs", "needed", "produce", "produces", "break", "breaks",
        "release", "releases", "move", "talk", "turn", "turns", "remember", "attach", "attaches", "grab", "grabs", "fix", "fixes",
        "absorb", "absorbs", "called", "means", "gets", "goes", "come", "comes", "take", "takes", "give", "gives", "show", "shows",
        "start", "starts", "work", "works", "find", "found", "keep", "put", "try", "call", "tell", "ask", "doesn't", "don't", "isn't",
        "we're", "you're", "they're", "that's", "there's", "here's", "let's", "i'm", "first", "second", "next", "last", "main", "important",
    )
    /** Words a long unpunctuated run can be cut before. */
    private val STARTERS = setOf("so", "now", "and", "but", "then", "because", "also", "which", "there", "this", "we", "you", "okay", "next", "first", "finally", "remember")

    /** Sentences that ask for something to be done. */
    private val ACTION = Regex(
        """\b(?:homework|assignment|due|deadline|submit|hand in|turn in|read (?:chapter|pages?|section)|for next (?:week|time|class)|""" +
            """before (?:next|the)|by (?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|next week)|""" +
            """(?:you|we|i) (?:need|have|must|should|will need) to|make sure (?:you|to|we)|don'?t forget|remember to|""" +
            """action item|follow up|follow-up|send (?:out|over|round)|set up|schedule|book|prepare|review|quiz|exam|test on)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Words that start a new thought in speech, where a writer would have put a full stop. */
    private val CUE = Regex(
        """(?i)(?<![.!?])(?<!\b(?:before|after|for|on|until|by|in|of|about|from|with|to|and|or|at))\s+(?=(?:okay|ok|so|now|alright|right so|finally|also|remember|make sure|don'?t forget|for homework|for next (?:week|time|class)|your homework|the homework|the (?:lab report|assignment|essay|quiz|exam|test|reading|project|deadline)|there are|there is|this is|that is why|the (?:main|key) (?:thing|idea|point))\b)""",
    )

    private val FILLER = Regex("""\b(?:um+|uh+|erm+|you know|i mean|like,|sort of|kind of)\b[,]?\s*""", RegexOption.IGNORE_CASE)

    fun organise(transcript: String, today: LocalDate = LocalDate.now(), minutes: Int? = null, kind: String = "Lecture", title: String? = null): Organised {
        val clean = transcript.replace(FILLER, "").replace(Regex("""\s+"""), " ").trim()
        val sentences = sentences(clean)
        val words = sentences.map { s -> tokens(s) }
        val freq = HashMap<String, Int>()
        words.forEach { ws -> ws.toSet().forEach { freq[it] = (freq[it] ?: 0) + 1 } }
        // Plurals count with their singular: "cycle" and "cycles" are one term.
        freq.keys.filter { it.endsWith("s") && freq.containsKey(it.dropLast(1)) }.forEach { pl -> freq[pl.dropLast(1)] = freq[pl.dropLast(1)]!! + freq.remove(pl)!! }
        val topTerms = freq.entries.filter { it.value >= 2 && it.key.length > 3 && !it.key.endsWith("ing") && !it.key.endsWith("ed") }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }).map { it.key }.take(12)

        fun score(i: Int): Double {
            val ws = words[i]
            if (ws.size < 4) return 0.0
            return ws.sumOf { (freq[it] ?: 0).toDouble() } / kotlin.math.sqrt(ws.size.toDouble())
        }

        // Sections: cut where the vocabulary of the next few sentences stops overlapping.
        val sections = mutableListOf<IntRange>()
        var start = 0
        val minLen = 4
        for (i in minLen until sentences.size) {
            if (i - start < minLen) continue
            val before = words.subList(maxOf(start, i - 3), i).flatten().toSet()
            val after = words.subList(i, minOf(sentences.size, i + 3)).flatten().toSet()
            val overlap = if (before.isEmpty() || after.isEmpty()) 1.0 else before.intersect(after).size.toDouble() / minOf(before.size, after.size)
            if (overlap < 0.12 || i - start >= 14) { sections += start until i; start = i }
        }
        if (start < sentences.size) sections += start until sentences.size

        val head = title?.takeIf { it.isNotBlank() } ?: topTerms.take(3).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }.let {
            if (it.isBlank()) "$kind notes" else "$kind: $it"
        }
        val summaryIdx = sentences.indices.sortedByDescending { score(it) }.take(minOf(3, sentences.size)).sorted()
        val keyIdx = sentences.indices.sortedByDescending { score(it) }.take(minOf(7, sentences.size)).filter { it !in summaryIdx }.sorted()
        val actionIdx = sentences.indices.filter { ACTION.containsMatchIn(sentences[it]) }
        val actions = actionIdx.map { tidyAction(sentences[it]) }.distinct()
        val actionDates = actions.map { Slots.read(it, today).date }

        val body = buildString {
            append("# ").append(head).append('\n')
            append("> ").append(kind).append(" · ").append(Dates.prettyIsoLong(today.toString()))
            minutes?.let { append(" · ").append(if (it < 1) "under a minute" else "$it min") }
            append(" · ").append(sentences.size).append(" sentences\n\n")
            if (summaryIdx.isNotEmpty()) {
                append("## Summary\n")
                append(summaryIdx.joinToString(" ") { sentences[it] }).append("\n\n")
            }
            if (keyIdx.isNotEmpty()) {
                append("## Key points\n")
                keyIdx.forEach { append("- ").append(shorten(sentences[it])).append('\n') }
                append('\n')
            }
            if (actions.isNotEmpty()) {
                append("## To do\n")
                actions.forEachIndexed { i, a ->
                    append("[ ] ").append(a)
                    actionDates[i]?.let { d -> append(" (").append(Dates.prettyIso(d.toString())).append(")") }
                    append('\n')
                }
                append('\n')
            }
            if (sections.size > 1) {
                append("## Sections\n")
                sections.forEachIndexed { n, range ->
                    val sw = range.flatMap { words[it] }
                    val local = sw.groupingBy { it }.eachCount().entries.filter { it.key.length > 3 }.sortedByDescending { it.value }.take(3).map { it.key }
                    append("### ").append(n + 1).append(". ").append(local.joinToString(", ").replaceFirstChar { it.uppercase() }.ifBlank { "Part ${n + 1}" }).append('\n')
                    val best = range.sortedByDescending { score(it) }.take(2).sorted()
                    best.forEach { append("- ").append(shorten(sentences[it])).append('\n') }
                    append('\n')
                }
            }
            if (topTerms.isNotEmpty()) {
                append("## Terms\n")
                topTerms.take(8).forEach { term ->
                    val first = sentences.indexOfFirst { term in tokens(it) }
                    val where = sections.indexOfFirst { first in it }.takeIf { it >= 0 && sections.size > 1 }?.let { ", first heard in section ${it + 1}" }.orEmpty()
                    append("> ").append(term).append(": said ").append(freq[term]).append(" times").append(where).append('\n')
                }
                append('\n')
            }
            append("## Full transcript\n")
            sections.forEach { range -> append(range.joinToString(" ") { sentences[it] }).append("\n\n") }
        }.trim()
        return Organised(Note(title = head, body = body), actions, actionDates)
    }

    /** Sentences, from punctuation where the recogniser gave some and from length where it didn't. */
    fun sentences(text: String): List<String> {
        // A recogniser that gives no punctuation (the phone's own often doesn't): cut where a
        // new thought starts, the way a listener hears it (7.0.0).
        val words = text.split(Regex("""\s+""")).count { it.isNotBlank() }
        val marks = Regex("""[.!?](?=\s|$)""").findAll(text).count()
        if (words >= 12 && marks * 25 < words) return clauses(text).flatMap { long(it) }.map { it.cap() }
        return punctuated(text)
    }

    private fun punctuated(text: String): List<String> {
        // Spoken without full stops: a new thought usually starts on one of these.
        val cued = CUE.replace(text) { m -> if (m.range.first == 0) m.value else ". " + m.value.trimStart() }
        val byMark = cued.split(Regex("""(?<=[.!?])\s+""")).map { it.trim().trimStart('.', ' ') }.filter { it.split(' ').size >= 2 }
        return byMark.flatMap { s ->
            val ws = s.split(' ').filter { it.isNotBlank() }
            if (ws.size <= 30) return@flatMap listOf(s.cap())
            // A recogniser that gives no full stops: cut near every twenty words, at a word
            // that usually starts a thought, so a sentence doesn't end on "in".
            val out = mutableListOf<String>()
            var from = 0
            while (from < ws.size) {
                if (ws.size - from <= 28) { out += ws.subList(from, ws.size).joinToString(" "); break }
                val window = (from + 12..minOf(ws.size - 1, from + 28))
                val cut = window.firstOrNull { ws[it].lowercase().trim(',') in STARTERS && it >= from + 16 }
                    ?: window.firstOrNull { ws[it - 1].endsWith(",") } ?: (from + 22)
                out += ws.subList(from, cut).joinToString(" ")
                from = cut
            }
            out.map { it.trim().trimEnd(',').cap() }
        }
    }

    /** A clause still too long to read: cut near every twenty words at a word that starts a thought. */
    private fun long(s: String): List<String> {
        val ws = s.split(' ').filter { it.isNotBlank() }
        if (ws.size <= 40) return listOf(s)
        val out = mutableListOf<String>()
        var from = 0
        while (from < ws.size) {
            if (ws.size - from <= 28) { out += ws.subList(from, ws.size).joinToString(" "); break }
            val window = (from + 12..minOf(ws.size - 1, from + 28))
            val cut = window.firstOrNull { ws[it].lowercase().trim(',') in STARTERS && it >= from + 16 } ?: (from + 22)
            out += ws.subList(from, cut).joinToString(" ")
            from = cut
        }
        return out
    }

    private val SUB = setOf(
        "that", "if", "when", "because", "cause", "so", "as", "what", "where", "how", "why", "which", "who", "whom", "whose", "than",
        "whether", "though", "although", "while", "before", "after", "until", "till", "since", "unless", "once", "think", "know", "guess",
        "hope", "said", "says", "wish", "feel", "mean", "believe", "suppose", "sure", "or", "like", "tell", "told", "ask", "asked",
        "thinking", "hoping", "knew", "realised", "realized", "realise", "realize", "wondering", "noticed", "glad", "worried", "afraid",
        "thank", "let", "see", "help", "make", "made", "remind", "show", "showed", "give", "gave", "for", "with", "to", "about", "of",
    )
    private val AUX = setOf(
        "can", "could", "will", "would", "should", "shall", "may", "might", "must", "do", "does", "did", "is", "are", "was", "were",
        "am", "have", "has", "had", "be", "been", "being", "not", "don't", "didn't", "won't", "can't", "isn't", "aren't", "wasn't",
    )
    private val DET = setOf("the", "a", "an", "my", "our", "your", "his", "her", "their", "this", "these", "those", "some", "any", "no", "every", "each", "very", "really", "too", "just", "quite", "all", "in", "on", "at", "from", "by", "into")
    private val SUBJECTS = setOf("i", "we", "they", "he", "she", "i'm", "i've", "i'll", "i'd", "we're", "we've", "we'll", "we'd", "they're", "they'll", "they've", "he's", "she's", "it's")
    private val OPENING = setOf("also", "so", "and", "but", "then", "oh", "okay", "ok", "alright", "anyway", "plus", "now", "well")
    private val FRESH = setOf("okay", "ok", "alright", "anyway", "anyways", "oh", "plus", "finally", "secondly", "lastly")
    private val COPULA = setOf("is", "are", "was", "were", "will", "'s", "has", "have", "needs", "starts", "begins", "ends")
    private val TIME_END = Regex("""(?i)^(?:today|tomorrow|tonight|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday|week|month|year|morning|afternoon|evening|night|weekend|am|pm|\d.*|january|february|march|april|may|june|july|august|september|october|november|december|though|too|again|now|anyway|well|enough|done|later|soon|first|it|them|website|page|plan|report|project|class|lecture|meeting)$""")
    private val PREP = setOf("of", "to", "in", "on", "at", "for", "with", "from", "by", "about", "into", "onto", "over", "under", "through", "during", "between", "and", "or", "but", "if", "than", "as")
    private val VERB_OBJ = setOf(
        "send", "book", "buy", "pay", "call", "email", "read", "review", "update", "finish", "fix", "clean", "see", "meet", "visit", "check",
        "take", "bring", "need", "want", "like", "love", "use", "make", "get", "do", "have", "go", "watch", "play", "write", "plan", "discuss",
        "cover", "learn", "study", "know", "find", "show", "tell", "ask", "give", "put", "keep", "start", "stop", "move", "open", "close",
        "print", "sign", "submit", "pick", "drop", "water", "feed", "wash", "cook", "order", "prepare", "look", "join", "lead", "run", "hold",
    )
    private val NAME_VERBS = setOf("will", "said", "says", "showed", "shows", "thinks", "thought", "has", "had", "can", "should", "needs", "wants", "mentioned", "agreed", "suggested", "is", "was", "asked", "presented", "explained")

    /**
     * Speech with no punctuation, cut into the clauses a listener hears. A cut goes before a
     * word that starts a new thought ("I", "we", "so we", "there's", "can you", "oh", "let's",
     * "make sure", "for homework", "the X is" after a time) unless the word before it ties it to
     * what came first ("that I", "if we", "can you", "with the"). "And" before such a word
     * goes with the new clause. Pieces of one or two words rejoin the clause before them.
     */
    fun clauses(text: String): List<String> {
        val toks = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (toks.size < 6) return listOf(text.trim())
        val low = toks.map { it.lowercase().trim(',', '.', '!', '?', ';', ':') }
        val cuts = mutableSetOf<Int>()
        fun word(i: Int) = low.getOrNull(i).orEmpty()
        fun copulaSoon(i: Int) = (i + 1..minOf(low.size - 1, i + 4)).any { word(it) in COPULA || word(it).endsWith("'s") && it > i }
        for (i in 1 until toks.size) {
            // Never two cuts in a row: a one word clause is never what was meant.
            if ((i - 1) in cuts) continue
            val w = word(i); val p = word(i - 1); val n = word(i + 1)
            val freeBefore = p !in SUB && p !in AUX && p !in DET && p !in SUBJECTS && p != "i" && word(i - 2) !in setOf("how", "what", "where", "when", "why", "which", "who")
            val raw = toks[i]
            fun objectVerb(x: String) = x in VERB_OBJ || x.removeSuffix("s") in VERB_OBJ || x.removeSuffix("ed") in VERB_OBJ || x.removeSuffix("d") in VERB_OBJ
            val start = when {
                w in FRESH -> p !in AUX && p !in setOf("it's", "that's", "very", "not") && p !in SUBJECTS && p != "i"
                w == "also" -> p !in AUX && p != "is" && p !in SUBJECTS && p != "i"
                w == "so" -> (n in setOf("i", "we", "you", "they", "it's", "that's", "the", "my", "make", "remember", "let's", "now", "if", "basically", "anyway", "next") || word(i + 2) in setOf("is", "are")) &&
                    p !in AUX && p !in setOf("not", "very", "really", "just", "is", "and", "or")
                w in setOf("tomorrow", "today", "tonight", "yesterday") -> (n in SUBJECTS || n == "i") && p !in PREP && p !in AUX
                w == "next" && n in setOf("meeting", "session", "class", "call", "time", "lecture") -> word(i + 2) in COPULA && p !in PREP && p !in DET
                w == "next" && n in setOf("week", "month", "year", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday") -> (word(i + 2) in SUBJECTS || word(i + 2) == "i") && p !in PREP && p !in AUX
                // "…molecules diffusion is the movement…": a new term being defined.
                n in setOf("is", "are") && word(i + 2) in setOf("the", "a", "an", "when", "how", "what", "called", "defined", "known", "basically") && p !in DET && p !in AUX && p !in SUB && p !in PREP && !objectVerb(p) && w !in DET && w !in SUBJECTS && w != "it" && w != "this" && w != "that" && w != "there" && (i - 2) !in cuts -> true
                // A name followed by what they did: "Marcus will update the page".
                raw.first().isUpperCase() && w != "i" && raw.trim(',', '.').lowercase() !in setOf("i", "i'm", "i'll", "i've") && (n in NAME_VERBS || low.getOrNull(i)?.endsWith("'ll") == true) && p !in DET && p !in PREP.minus(setOf("and", "but", "or")) && p != "with" -> true
                w == "now" -> p !in setOf("right", "just", "for", "until", "by", "from", "is", "and", "know", "up") && n !in setOf("on", "and", "that")
                w in SUBJECTS -> (freeBefore || p in setOf("and", "but", "then")) && p !in setOf("than", "where", "because")
                w == "you" -> n in setOf("need", "have", "should", "must", "will", "guys", "can", "might", "gotta") && freeBefore
                (w == "can" || w == "could" || w == "would") && n == "you" -> p !in AUX && p !in setOf("what", "how", "when", "where", "who", "if", "so", "that")
                w == "let's" -> p !in SUB
                w == "there's" || (w == "there" && n in setOf("is", "are", "was", "were", "will")) -> freeBefore && p !in setOf("over", "out", "here", "get", "go", "be", "been", "in", "up")
                w == "remember" && (n == "that" || n == "to") -> freeBefore && p !in setOf("i", "we", "you", "please", "just", "can't", "don't")
                w == "make" && n == "sure" -> freeBefore && p !in setOf("i", "we", "you", "please", "just", "to")
                w == "for" && n in setOf("homework", "next") -> true
                w in setOf("the", "my", "our", "your", "his", "her", "their") -> (TIME_END.matches(p) || p == "and" || p !in DET && p !in AUX && p !in SUB && p !in PREP && !objectVerb(p) && p !in SUBJECTS) && copulaSoon(i)
                else -> false
            }
            if (!start) continue
            // "…and I want": the "and" opens the new clause.
            if (p in setOf("and", "but", "then") && i >= 2) cuts += i - 1 else cuts += i
        }
        val out = mutableListOf<String>()
        var from = 0
        var carry = ""
        (cuts.sorted() + toks.size).forEach { c ->
            if (c <= from) return@forEach
            val piece = (carry + " " + toks.subList(from, c).joinToString(" ")).trim()
            val words = piece.split(' ')
            carry = ""
            when {
                // "also", "oh and": a word that opens what follows, not the end of what came before.
                c < toks.size && words.size < 3 && words.all { it.lowercase().trim(',') in OPENING } -> carry = piece
                out.isNotEmpty() && words.size < 3 -> out[out.lastIndex] = out.last() + " " + piece
                else -> out += piece
            }
            from = c
        }
        if (carry.isNotBlank()) { if (out.isEmpty()) out += carry else out[out.lastIndex] = out.last() + " " + carry }
        // A first clause of one or two words joins the next.
        if (out.size > 1 && out[0].split(' ').size < 3) { out[1] = out[0] + " " + out[1]; out.removeAt(0) }
        return out.map { it.trim().trimEnd(',') }
    }

    private fun String.cap(): String = replaceFirstChar { it.uppercase() }.let { if (it.last() in ".!?") it else "$it." }

    private fun tokens(s: String): List<String> =
        Regex("""[a-z][a-z'-]+""").findAll(s.lowercase()).map { it.value.trim('\'', '-') }.filter { it.length > 2 && it !in STOP }.toList()

    private fun shorten(s: String): String = if (s.length <= 160) s else s.take(157).substringBeforeLast(' ') + "…"

    private fun tidyAction(s: String): String = s
        .replace(Regex("""^(?:so|and|okay|ok|now|also|alright)[, ]+""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""^(?:for (?:homework|next (?:week|time|class))|your homework is|the homework is)[,:]?\s+""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""^(?:you|we|i) (?:need|have|must|should|will need) to\s+""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""^(?:make sure (?:you|to|we)|don'?t forget to|remember to)\s+""", RegexOption.IGNORE_CASE), "")
        .trim().trimEnd('.').replaceFirstChar { it.uppercase() }.let(::shorten)
}
