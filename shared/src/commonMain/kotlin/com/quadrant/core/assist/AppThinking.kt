package com.quadrant.core.assist

import kotlinx.coroutines.withTimeout

/**
 * Questions about the app that the guide doesn't answer outright ("why didn't my reminder go
 * off?", "is my stuff backed up?", "what's the fastest way to plan my week?"). The model is
 * handed the guide's closest entries and a few facts about this person's app, and asked to
 * answer from those alone, so it reasons over what is true here instead of inventing features.
 */
object AppThinking {

    /** Names that must never reach the person (see CLAUDE.md 37 and 129). */
    private val ECHO = Regex("""(?i)you're not sure|name the part of the app|never mention|you only help|first decide|reply with the one word|what's below|two to four short sentences""")
    private val UNSAID = Regex("""\b(?:google|gemma|gemini|mediapipe|lm ?studio|ollama|openai|chatgpt|llama|meta|anthropic|claude|hugging ?face)\b""", RegexOption.IGNORE_CASE)

    /** The model's words made fit to show: no dashes, no hyphenated words, no stray markup. */
    fun tidy(s: String): String = s
        .replace(Regex("""\s+[—–]\s+|\s*[—–]\s*"""), ", ")
        .replace(Regex("""(?<=\p{L})-(?=\p{L})"""), " ")
        .replace(Regex("""\s+-\s+"""), ", ")
        .replace("**", "").replace("__", "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()

    /**
     * The model's answer, or null when it isn't there, takes too long, wanders off the app,
     * or names a supplier: then the guide's own words are used instead.
     */
    suspend fun answer(brain: Brain, question: String, sources: List<Pair<String, String>>, facts: String, desktop: Boolean): String? = runCatching {
        val guide = sources.take(4).joinToString("\n") { (t, b) -> "- $t: ${b.replace('\n', ' ').take(700)}" }
        val prompt = buildString {
            appendLine("You are Quado, the assistant inside the Quado app on this ${if (desktop) "computer" else "phone"}. Answer the person's question about the app.")
            appendLine("Think it through using only the guide and the facts below. If they don't cover it, say you're not sure and name the part of the app most likely to help.")
            appendLine("Answer in two to four short sentences, in plain words, as \"I\" when you mean Quado. Never mention any company, model or other app.")
            appendLine()
            appendLine("Guide:")
            appendLine(guide)
            appendLine()
            appendLine("Facts about this person's app: $facts")
            appendLine()
            appendLine("Question: $question")
            append("Answer:")
        }
        val raw = withTimeout(90_000) { brain.answer(prompt) }
        val text = tidy(raw.substringAfter("Answer:").lines().filter { it.isNotBlank() }.joinToString(" ").trim().trim('"'))
        when {
            text.length < 12 -> null
            UNSAID.containsMatchIn(text) || ECHO.containsMatchIn(text) -> null
            text.trimStart().startsWith("{") -> null
            else -> text.take(700)
        }
    }.getOrNull()

    /**
     * The last word before the refusal. A message the words alone couldn't place may still be
     * about the app ("how do I make it less bright?", "can it read my handwriting?"): the model is
     * shown what the app is made of and asked to either answer from that or say OUTSIDE. Only an
     * answer that talks about the app is kept; anything else, or no model, is the refusal.
     */
    suspend fun beforeRefusing(brain: Brain, question: String, map: String, guide: String, facts: String, desktop: Boolean): String? = runCatching {
        val prompt = buildString {
            appendLine("You are Quado, the assistant inside the Quado planner app on this ${if (desktop) "computer" else "phone"}. You only help with the app itself and the person's own tasks, events, notes and schedule.")
            appendLine("First decide: is the message about the app, how to use it, or the person's own planning? If it is about anything else (the world, facts, maths, other apps, writing for them), reply with the one word OUTSIDE and nothing more.")
            appendLine("If it is about the app, answer it using only what is below, in two to four short sentences, as \"I\" when you mean Quado. If what's below doesn't cover it, say you're not sure and name the part of the app most likely to help. Never mention any company, model or other app.")
            appendLine()
            appendLine("What the app has:")
            appendLine(map)
            appendLine("Guide topics: $guide")
            appendLine("This person's app: $facts")
            appendLine()
            appendLine("Message: $question")
            append("Reply:")
        }
        val raw = withTimeout(90_000) { brain.answer(prompt) }
        val text = tidy(raw.substringAfter("Reply:").lines().filter { it.isNotBlank() }.joinToString(" ").trim().trim('"'))
        when {
            text.isBlank() || Regex("""\bOUTSIDE\b""").containsMatchIn(text) -> null
            text.length < 12 || UNSAID.containsMatchIn(text) || text.trimStart().startsWith("{") -> null
            // Stage D (29 Nov): its own instructions read back, or a refusal in other words, is no answer;
            // the refusal sentence is ours.
            ECHO.containsMatchIn(text) || Regex("""(?i)\b(?:sorry|can't help|cannot help|can't assist|cannot assist|not able to)\b""").containsMatchIn(text) -> null
            // An answer about the app talks about the app.
            !AppHelp.mentionsApp(text) && !Regex("""\b(?:Quado|Settings)\b""").containsMatchIn(text) -> null
            else -> text.take(700)
        }
    }.getOrNull()
}
