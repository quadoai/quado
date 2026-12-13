package com.quadrant.core.assist

import com.quadrant.core.data.Importers
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * The to dos in an email (7.2.0, from the "forward an email, get tasks" features planners now
 * have). An email shared to Quado, or pasted into Quado's box, is read for what it asks of the
 * person: "Could you send the slides by Friday?" becomes "Send Sam the slides", due by Friday.
 * Quoted replies, signatures and pleasantries are left out. Nothing leaves the device.
 */
object ActionItems {

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val HEADER = r("""^(?:from|to|cc|subject|sent|date|reply to)\s*:""")
    private val GREETING = r("""^(?:hi|hello|hey|dear|good (?:morning|afternoon|evening)|morning|afternoon)\b[^\n]{0,40}[,!:]?\s*$""")
    private val SIGN_OFF = r("""^(?:thanks|thank you|many thanks|best|best wishes|kind regards|regards|warm regards|cheers|sincerely|yours|talk soon|speak soon|all the best|thx|ta)\b[^\n]{0,20}[,.!]?\s*$""")
    private val QUOTED = r("""^(?:on .{4,120}wrote:|-{2,}\s*original message\s*-{2,}|-{2,}\s*forwarded message\s*-{2,}|>)""")
    private val TAIL = r("""^(?:--\s*$|sent from my |get outlook for )""")

    /** True when [text] reads as an email: headers, or a greeting and a sign off around a few lines. */
    fun looksLikeEmail(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 3) return false
        val headers = lines.take(8).count { HEADER.containsMatchIn(it) }
        if (headers >= 2) return true
        val greets = lines.take(3).any { GREETING.matches(it) }
        val signs = lines.takeLast(5).any { SIGN_OFF.matches(it) } || lines.any { TAIL.containsMatchIn(it) }
        return greets && signs || headers >= 1 && (greets || signs)
    }

    /** Who sent it, by first name, from "From: Sam Lee <sam@…>" or the name under the sign off. */
    fun sender(text: String): String? {
        val lines = text.lines().map { it.trim() }
        lines.firstOrNull { r("""^from\s*:""").containsMatchIn(it) }?.let { l ->
            val name = l.substringAfter(':').substringBefore('<').trim().trim('"')
            if (name.isNotBlank() && '@' !in name) return name.split(Regex("""\s+""")).first().replaceFirstChar { it.uppercase() }
        }
        val body = lines.filter { it.isNotEmpty() }
        val sign = body.indexOfLast { SIGN_OFF.matches(it) }
        if (sign >= 0 && sign + 1 < body.size) {
            val n = body[sign + 1]
            if (Regex("""^[A-Z][a-z]+(?:\s+[A-Z][a-z]+)?$""").matches(n)) return n.split(' ').first()
        }
        return null
    }

    /** The subject line, when there is one. */
    fun subject(text: String): String? = text.lines().map { it.trim() }.firstOrNull { r("""^subject\s*:""").containsMatchIn(it) }
        ?.substringAfter(':')?.trim()?.replace(r("""^(?:(?:re|fwd?|fw)\s*:\s*)+"""), "")?.takeIf { it.isNotBlank() }

    private val ASKS: List<Regex> = listOf(
        r("""\b(?:can|could|would|will) you(?: please)?(?: kindly)?\s+(.+)"""),
        r("""\b(?:please|pls|kindly)\s+(?:could you\s+|can you\s+)?(.+)"""),
        r("""\b(?:i|we)(?:'d| would)? (?:need|want|would like|'d like|like) you to\s+(.+)"""),
        r("""\byou(?:'ll| will)? (?:need|have|must|should) to\s+(.+)"""),
        r("""\byou (?:must|should)\s+(.+)"""),
        r("""\b(?:don'?t forget|remember|make sure)(?: to| you)?\s+(.+)"""),
        r("""\b(?:action(?: item)?s?|to ?do|todo|next steps?)\s*:\s*(.+)"""),
        r("""\b(?:let me know|tell me|get back to me(?: on)?)\s+(.+)"""),
    )
    private val HEADING = r("""^(?:action items?|actions|next steps|to ?dos?|things to do|tasks|what we need from you)\s*:?\s*$""")
    private val BULLET = Regex("""^\s*(?:[-*•▪◦]|\d+[.)]|\[ ?\])\s+(.+)$""")
    private val NOT_ASKS = r("""^(?:let me know if you (?:have any|need anything)|let me know if (?:there(?:'s| is) anything|you have questions)|feel free|don'?t hesitate|reach out|hope|thanks|thank you|find attached|see attached|attached is)""")

    /** The to dos [text] asks for, as tasks ready to add, each noting where it came from. */
    fun find(text: String, today: LocalDate = LocalDate.now()): List<Task> {
        val from = sender(text)
        val subj = subject(text)
        val body = body(text)
        val found = mutableListOf<String>()
        // "Let Sam know if Thursday works" keeps its words: the day in it is the question, not a due date.
        val whole = mutableSetOf<String>()
        var underHeading = false
        body.forEach { line ->
            if (HEADING.matches(line)) { underHeading = true; return@forEach }
            val bullet = BULLET.find(line)?.groupValues?.get(1)
            if (underHeading && bullet != null) { found += bullet; return@forEach }
            if (bullet == null) underHeading = false
            sentences(bullet ?: line).forEach { s ->
                if (NOT_ASKS.containsMatchIn(s)) return@forEach
                val m = ASKS.firstNotNullOfOrNull { it.find(s) } ?: return@forEach
                val asked = m.groupValues[1]
                val lead = s.substring(0, m.range.first).trim()
                if (r("""^(?:let me know|tell me|get back to me)""").containsMatchIn(m.value.trim())) {
                    found += "Let ${from ?: "them"} know $asked"
                    whole += found.last()
                    return@forEach
                }
                // "By Friday, could you send it?": the day said before the ask still belongs to it.
                found += if (r("""\b(?:by|before|on|this|next|tomorrow|today|tonight)\b""").containsMatchIn(lead) && lead.length < 40) "$asked $lead" else asked
            }
        }
        val desc = listOfNotNull(from?.let { "From $it's email" } ?: "From an email", subj?.let { "“$it”" }).joinToString(": ")
        return found.asSequence()
            .map { it to tidy(it, from) }
            .filter { it.second.split(' ').size in 2..24 }
            .distinctBy { it.second.lowercase() }
            .take(12)
            .mapNotNull { (said, line) ->
                if (said in whole) Task(text = line.take(200), quadrant = com.quadrant.core.data.TODO_LIST, description = desc)
                else Importers.taskFromWords(line, today, description = desc)
            }
            .toList()
    }

    /** The lines that are the email itself: no headers, quoted replies, greeting or signature. */
    private fun body(text: String): List<String> {
        val out = mutableListOf<String>()
        for (raw in text.lines()) {
            val l = raw.trim()
            if (QUOTED.containsMatchIn(l) || TAIL.containsMatchIn(l)) break
            if (l.isEmpty() || HEADER.containsMatchIn(l) || GREETING.matches(l)) continue
            if (SIGN_OFF.matches(l)) break
            out += l
        }
        return out
    }

    private fun sentences(line: String): List<String> =
        line.split(Regex("""(?<=[.!?])\s+(?=[A-Z])""")).map { it.trim() }.filter { it.isNotEmpty() }

    /** An ask made into a task's name, in the person's own voice. */
    private fun tidy(s: String, from: String?): String {
        var t = s.trim().trimEnd('.', '?', '!', ',', ';', ':').trim()
        t = t.replace(r("""^(?:also|and|then|just|maybe|perhaps)\s+"""), "")
        t = t.replace(r("""\s+(?:for me|for us|if you can|if possible|when you (?:can|get a chance)|at your earliest convenience|asap please)$"""), "")
        // "send me your notes" → "send Sam my notes".
        val who = from ?: "them"
        t = t.replace(r("""\b(?:me|us)\b"""), who)
        t = t.replace(r("""\byour\b"""), "my").replace(r("""\byours\b"""), "mine").replace(r("""\byou're\b"""), "I'm")
        t = t.replace(r("""\byou\b"""), "I")
        return AppThinking.tidy(t).replaceFirstChar { it.uppercase() }
    }
}
