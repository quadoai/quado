package com.quadrant.core.assist

import com.quadrant.core.data.Note
import com.quadrant.core.data.Task

/**
 * Promises (7.9.0, the Playbook's headline): things the person said they'd do, found in their own
 * notes (meeting and lecture notes and voice notes are notes too) and offered as tasks. "I'll send
 * Sam the deck by Friday" becomes the task "Send Sam the deck", due by Friday, read by the same
 * reading as everything else ([Quado.taskFrom]). Nothing leaves the device; locked notes are never
 * read; a promise already on the list, or one the person said wasn't a promise, isn't offered again.
 */
object Promises {
    data class Found(val key: String, val said: String, val phrase: String, val note: Note)

    /** Where a promise starts: the person committing to something. */
    private val LEAD = Regex(
        """(?i)\b(?:i'?ll|i will|i'?m going to|i am going to|i'?m gonna|i promised(?:\s+\w+)?\s+(?:to|i'?d|i would)|i said i'?d|i told (?:\w+\s+){1,3}i'?d|i owe (?:\w+\s+){1,3}(?=a |an |the |my )|i need to get back to|i have to get back to|let me (?=check|get back|send|follow up|find out|look into|ask|email|call)|i can (?=send|share|get you|forward)|will do:?)\s*"""
    )
    /** Not a promise: a refusal, a wish, a question or a promise kept already. */
    private val NOT = Regex("""(?i)\b(?:never|not|won'?t|maybe|might|probably not|if i|unless|try to)\b""")
    /** What only sounds like a promise: feelings and plain futures with no job in them. */
    private val EMPTY = Regex("""(?i)^(?:be (?:there|back|late|fine|ok|okay|home)|see|think about it|let you know|miss|love|wait)\b""")

    /** Each commitment in [text], as the sentence and the job that would be the task. */
    fun inText(text: String): List<Pair<String, String>> =
        text.split(Regex("""(?<=[.!?])\s+|\n+""")).map { it.trim().trimStart('-', '*', '•', ' ').removePrefix("[ ] ") }
            .filter { it.length in 8..240 && !it.trim().endsWith("?") && !it.startsWith("[x]") }
            .mapNotNull { sentence ->
                val m = LEAD.find(sentence) ?: return@mapNotNull null
                if (NOT.containsMatchIn(sentence.substring(0, minOf(sentence.length, m.range.last + 12)))) return@mapNotNull null
                var job = sentence.substring(m.range.last + 1).trim().trimEnd('.', '!', ',', ';')
                // "I'll get back to you on the budget" is a job about the budget.
                if (Regex("""(?i)^get back to\b""").containsMatchIn(job) || Regex("""(?i)get back to\s*$""").containsMatchIn(sentence.substring(0, m.range.last + 1))) job = "get back to " + job.removePrefix("get back to ").trim()
                job = job.replace(Regex("""(?i)\s+(?:for you|to you|asap|as soon as i can|no problem)\b.*$"""), "").trim()
                if (job.split(' ').size < 2 || EMPTY.containsMatchIn(job)) null else sentence to job
            }

    private fun key(note: Note, sentence: String): String =
        (note.id + "|" + sentence.lowercase().filter { it.isLetterOrDigit() }).hashCode().toUInt().toString(36)

    /** Promises in [notes] not yet on the list and not set aside ([seen] keys). Newest notes first. */
    fun find(notes: List<Note>, tasks: List<Task>, seen: Set<String>): List<Found> {
        val open = tasks.filter { !it.inTrash }.map { words(it.text) }
        return notes.filter { !it.inTrash && it.lock.isBlank() && !it.archived }.sortedByDescending { it.updatedAt }.flatMap { n ->
            // At most the first 20,000 characters of a note are read: a megabyte import must not stall the page (#143).
            inText((n.title + "\n" + n.body).take(MAX_CHARS)).map { (s, job) -> Found(key(n, s), s, job, n) }
        }.filter { f ->
            f.key !in seen && open.none { t -> words(f.phrase).let { w -> w.isNotEmpty() && w.count { it in t } * 3 >= w.size * 2 } }
        }.distinctBy { it.key }
    }

    private const val MAX_CHARS = 20_000

    private val STOP = setOf("the", "a", "an", "to", "my", "your", "for", "by", "on", "at", "it", "this", "that", "and", "of", "him", "her", "them")
    private fun words(s: String) = s.lowercase().split(Regex("""\W+""")).filter { it.length > 2 && it !in STOP }.toSet()

    /** "what did I promise?", "find my promises", "any promises in my notes?" */
    private val ASKS = Regex("""(?i)\b(?:what (?:did|have) i (?:promise|promised|commit(?:ted)? to|say i'?d do)|(?:find|show|list|check)(?: me)? (?:my |any )?(?:promises|commitments)|any promises|promises (?:i made|in my notes)|what do i owe (?:people|anyone)|who do i owe)\b""")
    fun asks(text: String): Boolean = ASKS.containsMatchIn(text)

    const val ADD_ALL = "Add them as tasks"

    fun line(f: Found): String = "You wrote “${f.said.take(120)}” in “${f.note.title.ifBlank { "a note" }}”. Make it a task?"
}
