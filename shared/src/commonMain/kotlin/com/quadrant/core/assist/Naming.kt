package com.quadrant.core.assist

/**
 * How Quado names a thing (7.0.0; the user: "terrible at naming things… not great at actually
 * grabbing what it is that needs to be scheduled or be done").
 *
 * [Slots] takes every fact out of a sentence and the title is what is left. That left the way
 * people talk in the name: "Basically so basically we have to go to a meeting… any any thoughts
 * on that", "Go to the dentist because my tooth hurts", "The for the project proposal". Two
 * passes fix it, both made only of rules, so the same words always give the same name:
 *
 * - [spoken] runs before anything reads the request (from `Refine.normalise`): it drops the
 *   sounds and fillers of speech, words said twice, and the talk at the end that asks for an
 *   opinion, and turns a few roundabout ways of saying a thing into plain ones ("the deadline for
 *   X is Friday" → "X is due Friday"), so the facts and the kind are read from what was meant.
 * - [polish] runs on the leftover name: it takes off who is speaking and what they must do ("we
 *   have to go to a…"), the reasons and asides after the thing ("because…", "so I need to…",
 *   "which is due…"), keeps one purpose ("Meeting about the annual report"), and keeps the
 *   name short.
 */
object Naming {

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // ---- before reading ----

    /** Sounds and filler that carry nothing, anywhere in a sentence. */
    private val SOUNDS = r("""(?<![\w'])(?:u+m+|u+h+m*|e+r+m+|hmm+|mm+)(?![\w'])[,.]?\s*""")
    private val FILLER_ANYWHERE = r("""(?<![\w'])(?:basically|you know|i mean|kind of like|sort of like|like i said)(?![\w'])[,]?\s*""")
    /** "Like," with its comma is filler; "like milk and eggs" is not. */
    private val LIKE_COMMA = r("""(?<![\w'])like,\s*""")
    /** How a spoken sentence starts before the thing itself. */
    private val OPENERS = r("""^\s*(?:(?:yeah|yes|yep|yup|so|well|okay|ok|alright|all right|right|anyway|anyways|honestly|actually|like|oh|hey|hmm)\b[,.!]*\s+)+""")
    /** In a name, the joining words that open a spoken clause go too ("also there's a team lunch"). */
    private val NAME_OPENERS = r("""^\s*(?:(?:yeah|yes|yep|yup|so|well|okay|ok|alright|all right|right|anyway|anyways|honestly|actually|like|oh|hey|hmm|also|plus|and also|oh and|and)\b[,.!]*\s+)+""")
    /** The talk at the end that asks for an opinion or softens the thing. */
    private val TAIL_TALK = r("""[,.\s]*\b(?:any (?:thoughts|ideas|suggestions)(?: on (?:that|this|it))?|what do you think|if that makes sense|does that make sense|or something(?: like that)?|and stuff(?: like that)?|and all that|you know what i mean|if (?:that's|that is) (?:ok|okay|alright|fine)|if you can|if possible|lol|haha)\s*[?.!]*\s*$""")
    /** "the deadline for X is Friday", "the due date for X is". */
    private val DEADLINE_FOR = r("""^(?<lead>.*?)\b(?:the\s+)?(?:deadline|due date|cut ?off)\s+(?:for|of|on)\s+(?<x>.+?)\s+is\s+""")
    private val REMIND_TYPO = r("""\b(?:remind|remond|remidn|rmind|remine|remimd|reminf)\s+(?:be|ne|mw|m|mee)\b(?!\s+(?:a|an|the)\s+(?:part|member)\b)|\b(?:remond|remidn|rmind|remine|remimd|reminf)\s+me\b""")
    private val REMIND_A_NUMBER = r("""\b(remind(?:er)?(?:\s+me)?)\s+an?\s+(?=\d)""")

    /** "I'm meeting with my advisor" is a meeting with them. */
    private val MEETING_WITH = r("""^(?<lead>\s*)(?:i'?m|i am|we'?re|we are)\s+meeting\s+(?:up\s+)?(?:with\s+)?""")

    /** The words of a request as they were meant: speech's fillers and repeats gone. */
    fun spoken(text: String): String {
        // Several lines are several things; each is tidied on its own.
        if (text.contains('\n')) return text.lines().joinToString("\n") { if (it.isBlank()) it else spoken(it) }
        var t = text
        // "Every single day", "each and every Monday" (7.7.2): the emphasis isn't part of the repeat.
        t = t.replace(Regex("""\b(?:every|each)\s+(?:single|and every|blessed|last)\s+""", RegexOption.IGNORE_CASE), "every ")
        t = SOUNDS.replace(t, "")
        t = FILLER_ANYWHERE.replace(t, "")
        t = LIKE_COMMA.replace(t, "")
        t = repeats(t)
        // Thumbs slip: "remind be", "remond me", "remind me a 3 hours" (7.6.0, the user's screenshot).
        t = REMIND_TYPO.replace(t, "remind me")
        t = REMIND_A_NUMBER.replace(t, "$1 ")
        repeat(3) { t = OPENERS.replace(t, "") }
        // A sentence of filler on its own before the request ("Yeah. Basically so…") goes too.
        t = t.replace(r("""^\s*(?:yeah|yes|yep|so|ok|okay|well|right|alright)\s*[.!,]+\s*"""), "")
        repeat(2) { t = TAIL_TALK.replace(t, "") }
        DEADLINE_FOR.find(t)?.let { m -> t = m.groups["lead"]!!.value + m.groups["x"]!!.value + " is due " + t.substring(m.range.last + 1) }
        MEETING_WITH.find(t)?.let { m -> t = m.groups["lead"]!!.value + "meeting with " + t.substring(m.range.last + 1) }
        return t.replace(Regex("""\s{2,}"""), " ").trim().ifBlank { text.trim() }
    }

    /** "any any", "so basically so basically", "the the": a stretch said twice in a row, once. */
    fun repeats(text: String): String {
        // shortcut: the backreference regex recurses once per repeat (13k chars overflowed the stack), so long text is left as it is; a word loop if long titles ever need it.
        if (text.length > 1000) return text
        var t = text
        for (n in 3 downTo 1) {
            val words = """[\w']+"""
            val group = (1..n).joinToString("""\s+""") { words }
            t = Regex("""(?i)\b($group)(?:[,\s]+\1\b)+""").replace(t) { it.groupValues[1] }
        }
        return t
    }

    // ---- the name ----

    /** Who is speaking and what they have to do: none of it is the thing. */
    private val SUBJECT = r(
        """^(?:(?:i|we|you)\s+(?:guess|think|suppose|reckon)\s+)?""" +
            """(?:(?:i|we|you)(?:'ve|'d| have| had| would)?\s+(?:(?:really|probably|definitely|also|still|just|actually|seriously|totally)\s+)*""" +
            """(?:got to|gotta|got|have to|has to|need to|needs to|should|must|want to|wanna|would like to|like to|plan to|ought to|have got to|better|'ll|will|can|could|might|may)\s+""" +
            """|(?:i|we)\s+(?:have|'ve got|got|had)\s+(?=(?:an?|the|my|our|some|two|three|a couple of)\s)""" +
            // "I work out every Friday" (7.7.2): the person, before what they do, isn't the name.
            """|(?:i|we)\s+do\s+(?=(?!it\b|that\b|this\b|not\b|need\b|have\b|want\b)\w)""" +
            """|(?:i|we)\s+(?=(?:work out|study|train|run|swim|walk|practice|practise|read|write|meditate|stretch|clean|cook|shop|volunteer|tutor|teach|lift|cycle|bike|jog|pray|journal|revise|work)\b)""" +
            // "Every Tuesday I have chemistry lab" (7.7.1): a lead that came after the days still goes.
            """|(?:i|we)\s+(?:have|'ve got|have got)\s+(?=(?!to\b|been\b|no\b|not\b|done\b|finished\b|had\b|it\b|that\b|this\b)\w)""" +
            """|(?:i'?m|i am|we'?re|we are)\s+(?:(?:really|probably|also|just)\s+)*(?:having|going to|gonna|attending|planning to|planning on|about to|supposed to)\s+""" +
            """|(?:i|we)\s+(?:really\s+|probably\s+|also\s+)*(?:need|want|have)\s+(?=(?:an?|the|my|our|some)\s)""" +
            """|(?:there'?s|there is|there are|there will be)\s+(?:an?\s+|the\s+|my\s+|our\s+)?""" +
            """|that\s+(?=(?:i|we)\b)|(?:probably|maybe|really|just|also|then|and)\s+)""",
    )
    /** What comes after the thing to explain it, not name it. */
    private val ASIDE = r(
        """\s*[,;]?\s+(?:because|cause|'cause|cos|since|as i|as we|so that|so i|so we|so i'll|so we'll|so i can|so we can|which is|which are|which was|which means|that is due|that's due|in order to|to see (?:how|if|what|whether)|to make sure|to find out|just in case|in case|as soon as possible|if (?:i|we) can|when (?:i|we) (?:get|have) (?:a )?(?:chance|time)|at some point|sometime|some time)\b.*$""",
    )
    /** A list of examples after the thing: "groceries like milk, eggs and bread". */
    private val EXAMPLES = r("""\s+(?:like|such as|e\.g\.?|including)\s+.+$""")
    /** Nouns a purpose reads as "about": "meeting to discuss the report" → "meeting about the report". */
    private val TALK_HEAD = r("""\b(?:meeting|call|chat|catch ?up|sync|session|standup|stand up|check ?in|one on one|1:1|conference|lunch|coffee|dinner|breakfast|brunch|appointment|interview)\b""")
    private val PURPOSE_TALK = r("""\s+to\s+(?:discuss|talk about|talk through|go over|go through|chat about|catch up on|review|look at|look over|plan|figure out|sort out|decide on|work on)\s+""")
    /** Events where "go to the X" is just X: "go to the gym" is "Gym". */
    private val GO_TO_EVENT = r(
        """^(?:go|going|head|heading|get|getting|be)\s+(?:to|at)\s+(?:the\s+|a\s+|an\s+|my\s+|our\s+)?""" +
            """(?=(?:\w+\s+){0,2}(?:meeting|class|lecture|seminar|appointment|party|gym|practice|rehearsal|dentist|doctor|doctor's|concert|game|match|service|session|workshop|conference|interview|wedding|funeral|dinner|lunch|breakfast|brunch|church|mosque|temple|show|gig|recital|tutorial|lab|school|work|office|training)\b)""",
    )
    /** Nouns that come after what they are for: "exam for biology" is a "Biology exam". */
    private val FOR_AFTER = r("""^(?:my\s+|our\s+|the\s+|an?\s+)?(?<n>exam|test|quiz|final|midterm|class|lecture|lesson|practice|rehearsal|tutoring|tutorial|lab|seminar|presentation|essay|assignment|homework|project|paper|report|appointment|meeting)\s+(?:is\s+|are\s+)?for\s+(?:my\s+|the\s+|our\s+)?(?<w>[\w'& ]{2,30})$""")

    /** The leftover words of a request, made into a name. */
    fun polish(raw: String): String {
        var t = raw.trim()
        if (t.isBlank()) return t
        t = repeats(t)
        // "Add coffee with Lena to my calendar Wednesday": where it goes is not its name (found
        // building the training set, 23 Nov 2026).
        t = t.replace(r("""\s+(?:to|on|onto|in|into)\s+(?:my|the)\s+(?:calendar|schedule|agenda|planner)\b"""), "").trim()
        var prev: String
        do {
            prev = t
            t = NAME_OPENERS.replace(t, "").trim()
            t = SUBJECT.replace(t, "").trim()
            // "We have | to go to a meeting": the lead was taken and left its "to".
            t = t.replace(r("""^to\s+(?=\w)"""), "").trim()
        } while (t != prev && t.isNotBlank())
        if (t.isBlank()) return raw.trim().replaceFirstChar { it.uppercase() }
        t = ASIDE.replace(t, "").trim()
        t = TAIL_TALK.replace(t, "").trim()
        // "Buy groceries like milk, eggs and bread": the examples are not the name.
        EXAMPLES.find(t)?.let { m -> if (m.range.first > 6) t = t.substring(0, m.range.first).trim() }
        GO_TO_EVENT.find(t)?.let { m -> t = t.substring(m.range.last + 1) }
        // "Book club meets", "the team meets": the verb after a name.
        t = t.replace(r("""^(.{3,40}?)\s+(?:meets|is meeting|gets together|happens|takes place)\b\s*"""), "$1 ").trim()
        // One purpose, said as "about": "Meeting with the team to review the results and plan next steps".
        PURPOSE_TALK.find(t)?.let { m ->
            if (TALK_HEAD.containsMatchIn(t.substring(0, m.range.first))) {
                val head = t.substring(0, m.range.first)
                var what = t.substring(m.range.last + 1)
                // Only the first thing it is about: "and plan next steps", "to see how…" go.
                what = what.replace(r("""\s+(?:and|then|to)\s+(?:also\s+)?(?:plan|decide|see|make|figure|work|discuss|talk|go|look|set|sort|agree|prepare|get)\b.*$"""), "")
                // What it's about is a thing, not the rest of the sentence: "our annual report them see how…".
                what = what.replace(r("""\s+(?:them|they|we|i|you|he|she|so|but|which|that|see|because|how|if)\b.*$"""), "")
                if (head.isNotBlank() && what.isNotBlank()) t = "$head about $what"
            }
        }
        // A second purpose after the first adds nothing to the name.
        t = t.replace(r("""^(.{8,}?\bto\s+\w+.*?)\s+to\s+(?:see|check|make|find|figure|get|help)\b.*$"""), "$1")
        FOR_AFTER.find(t)?.let { m ->
            val what = m.groups["w"]!!.value.trim()
            if (what.split(' ').size <= 3) t = what.replaceFirstChar { it.uppercase() } + " " + m.groups["n"]!!.value.lowercase()
        }
        // "My exam is", "the report is": the word "is" left at the end of a name.
        t = t.replace(r("""\s+(?:is|are|was|will be|'s)\s*$"""), "")
        // Joiners left at either end.
        do {
            prev = t
            t = t.replace(r("""(?:^|\s)(?:from|on|at|by|for|to|until|till|of|and|or|with|the|in|that|which|so|but|is|are|it's|its|this|my|our|your|a|an|before|after|around|about)\s*$"""), "").trim()
            t = t.replace(r("""^(?:and|or|so|but|that|then|also|to)\s+"""), "").trim()
        } while (t != prev)
        // "A team meeting", "an essay": a name doesn't start with "a".
        if (t.split(' ').size > 1) t = t.replace(r("""^(?:a|an)\s+"""), "")
        // An article in front of a short name: "The gym" is "Gym", "a party" is "Party".
        if (Regex("""(?i)^(?:the|a|an)\s+\S+(?:\s+\S+){0,2}$""").matches(t)) t = t.replace(r("""^(?:the|a|an)\s+"""), "")
        t = shorten(t)
        t = t.trim().trimEnd(',', ';', ':', '.', '!', '?').trim()
        return (t.ifBlank { raw.trim() }).replaceFirstChar { it.uppercase() }
    }

    /** A name is a handful of words: a long one is cut where a second thought starts. */
    private fun shorten(t: String): String {
        val words = t.split(Regex("""\s+"""))
        if (words.size <= 8) return t
        val cut = r("""\s*(?:,|;|\s-\s|\s+and\s+then\s+|\s+and\s+also\s+|\s+then\s+|\s+but\s+|\s+while\s+|\s+after\s+that\s+)""")
        cut.findAll(t).firstOrNull { t.substring(0, it.range.first).split(Regex("""\s+""")).size >= 3 }?.let { return t.substring(0, it.range.first) }
        // Still long: the thing and what it is about, without the reason after it ("so", "to"), or a second job after
        // "and" ("text Hana about the trip and find a babysitter"). An "and" between two words of the name stays:
        // "finish the extremely long and complicated report" (7.18.3 play test).
        r("""\s+and\s+""").findAll(t).firstOrNull { t.substring(0, it.range.first).split(Regex("""\s+""")).size >= 4 && Refine.TASK_VERB_BARE.containsMatchIn(t.substring(it.range.last + 1).replace(r("""^(?:(?:maybe|also|then|probably|possibly|perhaps|i(?:'ll| will| should| need to| have to| must)|to)\s+)+"""), "")) }
            ?.let { return t.substring(0, it.range.first) }
        r("""\s+(?:so|to)\s+""").findAll(t).firstOrNull { t.substring(0, it.range.first).split(Regex("""\s+""")).size >= 4 }?.let { return t.substring(0, it.range.first) }
        return t
    }
}
