package com.quadrant.core.assist
import com.quadrant.core.time.*

/**
 * What Quado can and can't do, for requests that aren't a task, an event or a note.
 *
 * Quado works inside the app: everything the person has in it, and the app itself (settings,
 * screens, how things work). It can't reach outside: no sending emails or texts, no calls, no
 * ordering, no web searches, no payments, no rides. When it is asked to do one of those things
 * ("can you email Sam for me?", "text Jo that I'm running late"), it says so in one line and
 * offers the nearest thing it can do, a reminder to do it, as a single tap. Said without asking
 * Quado to do it ("Email Sam", "Text Jo tomorrow") it is a task, as it always was.
 */
object Abilities {

    /** Something asked of Quado that happens outside the app: what it is, and the task it would be. */
    data class Outside(val doing: String, val task: String)

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** Asking Quado itself: "can you", "please", "for me", or a message to pass on. */
    private val ASKED = r("""^(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:can|could|would|will) you\b|^(?:please|pls)\b|\bfor me\b""")

    private val SEND = r("""^(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:send\s+(?:an?\s+)?(email|e-?mail|text|message|whatsapp|dm)\s+to|(email|e-?mail|text|message|whatsapp|dm|call|ring|phone|facetime))\s+(.+?)[?.!]*$""")

    /** A message to pass on: "text Jo that…", "email Sam saying…", "call mom and tell her…". */
    private val PASS_ON = r("""\b(?:that|saying|to say|and (?:tell|say|let)|letting (?:him|her|them) know)\b""")

    private val OTHERS = listOf(
        r("""^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?order\s+(?:me\s+)?(.+?)[?.!]*$""") to "order things",
        r("""^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:search|look)\s+(?:the web|the internet|online|google)\s+(?:for\s+)?(.+?)[?.!]*$|^(?:(?:can|could|would|will) you\s+)?google\s+(.+?)[?.!]*$|^(?:(?:can|could|would|will) you\s+)?(?:look|search)\s+(?:up\s+)?(.+?)\s+online[?.!]*$""") to "search the web",
        r("""^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:pay|transfer|venmo|send money to)\s+(.+?)[?.!]*$""") to "make payments",
        r("""^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:call|get|book|order)\s+(?:me\s+)?(?:an?\s+)?(uber|lyft|taxi|cab|ride)\b.*$""") to "book rides",
        r("""^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:navigate|give me directions|get me directions|take me)\s+to\s+(.+?)[?.!]*$""") to "give directions",
    )

    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    private val ALARM = r("""^(?:(?:hey|hi|ok|okay)[,\s]+)?(?:quado[,:]?\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:set|make|create|add|put)\s+(?:me\s+)?(?:an?\s+)?alarm\b(.*)$|^(?:(?:can|could|would|will) you\s+)?(?:please\s+)?wake me(?:\s+up)?\b(.*)$""")

    /**
     * "Set an alarm for 6am", "wake me up at 6 tomorrow" (brain file G9): the phone's clock is
     * outside the app. Said plainly, and the reminder Quado can make is offered as a tap.
     */
    fun alarm(text: String): Quado.Answer? {
        val m = ALARM.matchEntire(text.trim().trimEnd('?', '.', '!')) ?: return null
        val rest = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim()
        val s = Slots.read(rest, kotlinx.datetime.LocalDate.now())
        val whenWords = rest.replace(r("""^(?:for|at)\s+"""), "").trim()
        val offer = if (s.start != null) "Wake up " + (if (r("""^\d""").containsMatchIn(whenWords)) "at " else "") + whenWords else null
        return if (offer == null) Quado.Answer(emptyList(), reply = "I can't set alarms on your phone's clock. I can remind you at a time instead: say “remind me at 6am”.")
        else Quado.Answer(emptyList(), reply = "I can't set alarms on your phone's clock, but I can remind you. Want a reminder “$offer”?", options = listOf(offer, NO_THANKS))
    }

    /** The request, when it asks Quado to act outside the app; null for everything else. */
    fun outside(text: String): Outside? {
        val t = text.trim()
        SEND.matchEntire(t)?.let { m ->
            val kind = (m.groupValues[1].ifBlank { m.groupValues[2] }).lowercase()
            val rest = m.groupValues[3].replace(r("""\s+for me\b"""), "").trim()
            // "Email Sam" alone is a chore to remember; asking Quado, or a message to pass on, is not.
            if (!ASKED.containsMatchIn(t) && !PASS_ON.containsMatchIn(rest)) return null
            // "Call the dentist tomorrow at 9": a when makes it something to plan.
            if (!ASKED.containsMatchIn(t) && Slots.read(t, kotlinx.datetime.LocalDate.now()).let { it.date != null || it.start != null }) return null
            val doing = when (kind) {
                "call", "ring", "phone", "facetime" -> "make calls"
                "text", "message", "whatsapp", "dm" -> "send messages"
                else -> "send emails"
            }
            val verb = when (kind) { "e-mail", "email" -> "Email"; "ring", "phone" -> "Call"; "dm" -> "Message"; else -> cap(kind) }
            return Outside(doing, "$verb ${rest.trimEnd('?', '.', '!')}")
        }
        // Unasked, only the plainly outside ones: a web search, directions, "order me" / "get me".
        // "Pay rent on the 1st" and "order the new passport" are chores.
        if (!ASKED.containsMatchIn(t) && !r("""^(?:search (?:the web|the internet|online|google)|google|navigate|give me directions|get me directions|order me|get me an? (?:uber|lyft|taxi|cab|ride)|call me an? (?:uber|lyft|taxi|cab|ride))\b""").containsMatchIn(t)) return null
        for ((re, doing) in OTHERS) {
            val m = re.matchEntire(t) ?: continue
            val what = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty().replace(r("""\s+for me\b"""), "").trim()
            val task = when (doing) {
                "order things" -> "Order $what"
                "search the web" -> "Look up $what"
                "make payments" -> "Pay $what"
                "book rides" -> "Book a $what"
                else -> "Get directions to $what"
            }
            return Outside(doing, cap(task))
        }
        return null
    }

    /** What Quado says: plainly what it can't do, and the reminder it can make instead. */
    fun reply(o: Outside): String =
        "I can't ${o.doing} from here. I only work inside Quado, with your tasks, events and notes. I can remind you to do it, though: “${o.task}”."

    const val NO_THANKS = "No thanks"
}
