package com.quadrant.core.assist

import com.quadrant.core.data.Task

/**
 * Breaking a task that's too big to start into steps (7.2.0, from the task assistants planners
 * now ship). The model is asked when it's ready, for three to six short steps that only use what
 * the task says; without it (or when its answer isn't usable) the steps come from what kind of
 * task it is. The steps land in the task's own [Task.subtasks], each tickable, with Undo.
 */
object Breakdown {

    /** "break it down", "split this into steps", "what are the steps for the essay?" */
    private val ASKS = Regex("""(?i)\b(?:break(?:\s+\S+){0,6}?\s+(?:down|up(?! with)|into (?:smaller )?(?:steps|parts|pieces|tasks|chunks))|split(?:\s+\S+){0,6}?\s+(?:up|into (?:steps|parts))|what are the steps (?:for|to)|(?:give|make) (?:it|this|that) (?:some )?steps|make (?:it|this|that) smaller|steps for (?:it|this|that))\b""")

    fun asks(text: String): Boolean = ASKS.containsMatchIn(text)

    /** How long the model gets before the steps come from the task's kind instead. */
    private const val WAIT_MS = 12_000L

    /** The steps for [task]: the model's when it gives usable ones, else the kind's own. */
    suspend fun steps(task: Task, brain: Brain?): List<String> {
        if (brain != null && brain.ready) runCatching {
            val prompt = "List 3 to 6 short, concrete steps to get this task done. One step per line, no numbers or bullets, under 9 words each, no commentary.\nTask: ${task.text}" +
                (if (task.description.isNotBlank()) "\nDetails: ${task.description.take(300)}" else "")
            // A slow phone shouldn't keep the person waiting: past a few seconds, the kind's own steps.
            val said = kotlinx.coroutines.withTimeoutOrNull(WAIT_MS) { brain.answer(prompt) } ?: return rules(task.text)
            val lines = said.lines()
                .map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("""^\d+[.)]\s*"""), "").trim().trimEnd('.') }
                .filter { it.length in 3..70 && !it.contains('{') && !it.startsWith("Task", true) && !it.startsWith("Step", true) && !it.startsWith("Here", true) }
                .map { AppThinking.tidy(it).replaceFirstChar { c -> c.uppercase() } }
                .distinct()
            if (lines.size in 3..8) return lines.take(6)
        }
        return rules(task.text)
    }

    /**
     * Steps by kind of task, naming the thing itself where it reads naturally ("{it}" is the task's
     * subject: "Finish the essay" gives "the essay"). 7.6.0 (the user: break it into steps "isn't
     * great"): more kinds, steps that say what they're about, and a better fallback than "do the rest".
     */
    private val KINDS: List<Pair<Regex, List<String>>> = listOf(
        r("clean|tidy|declutter|organi[sz]e (?:the |my )?(?:room|house|flat|kitchen|garage|desk|closet|wardrobe|bathroom)") to listOf("Clear the surfaces in {it}", "Put things back where they live", "Wipe everything down", "Vacuum or sweep", "Take the rubbish out"),
        r("laundry|washing|ironing") to listOf("Sort lights and darks", "Run the first load", "Hang or dry it", "Fold and put it away"),
        r("essay|paper|report|assignment|thesis|dissertation|article|coursework|homework") to listOf("Read the brief for {it}", "Gather sources and notes", "Write an outline", "Write a rough draft", "Edit and check references", "Hand in {it}"),
        r("presentation|slides|deck|talk|pitch|speech") to listOf("Decide the one point {it} must land", "Outline the slides", "Make the slides", "Rehearse it twice", "Check the room or the link"),
        r("exam|test|quiz|midterm|final|revise|revision|study for") to listOf("List the topics {it} covers", "Make a summary sheet per topic", "Do past questions", "Go over the mistakes", "Rest well the night before"),
        r("trip|travel|vacation|holiday|flight|visit") to listOf("Pick the dates", "Book travel", "Book somewhere to stay", "Plan each day roughly", "Pack", "Check documents and tickets"),
        r("\\bmov(?:e|ing) (?:house|out|in|flat|apartment)") to listOf("Book the movers or a van", "Get boxes and tape", "Pack room by room", "Change your address", "Set up utilities"),
        r("party|birthday|wedding|celebration|event|gathering") to listOf("Set the date and guest list", "Send the invites", "Plan food and drink", "Do the shopping", "Set up on the day"),
        r("cook|bake|meal prep|dinner|lunch|recipe") to listOf("Pick the recipe", "Check what you already have", "Buy what's missing", "Prep the ingredients", "Cook and clean up"),
        r("groceries|grocery|food shop|supermarket") to listOf("Check the fridge and cupboards", "Write the list", "Do the shop", "Put it all away"),
        r("tax|taxes|return|accounts|bills?|budget") to listOf("Gather the documents for {it}", "Gather receipts and deductions", "Fill it in", "Check it over", "File and pay"),
        r("form|paperwork|application form|visa|passport|renew") to listOf("Find out what you need for {it}", "Gather the documents", "Fill it in", "Check every field", "Send it off and keep a copy"),
        r("interview|job|apply|application|resume|cv|cover letter") to listOf("Read the role carefully", "Update your CV", "Write the cover letter", "Prepare answers to likely questions", "Plan your outfit and route"),
        r("appointment|dentist|doctor|vet|haircut|book a") to listOf("Find a time that works", "Call or book online", "Add it to the calendar", "Note anything to bring"),
        r("\\bbuy|gift|present|shop|order") to listOf("Set a budget for {it}", "Shortlist a few options", "Compare and choose", "Order or buy it"),
        r("fix|repair|broken|replace|service the") to listOf("Work out what's wrong with {it}", "Get the parts or tools", "Do the repair", "Test that it works"),
        r("email|write to|letter|message|reply") to listOf("Note the points to make", "Write a draft", "Read it over", "Send it"),
        r("call|ring|phone") to listOf("Note what you need to ask", "Find the number", "Make the call", "Write down what was agreed"),
        r("project|launch|website|app|build") to listOf("Write down what done looks like for {it}", "List the pieces of work", "Do the first piece", "Review what's left", "Finish and ship it"),
        r("learn|course|practice|practise|lesson") to listOf("Pick what to learn first", "Find a good resource", "Set a short daily session", "Practise what you learned", "Check your progress"),
        r("read|book|chapter") to listOf("Find a quiet half hour", "Read the first chapter", "Note the key points", "Finish {it}"),
        r("workout|gym|run|exercise|train") to listOf("Pick the session", "Get your kit ready", "Warm up", "Do the session", "Stretch and note how it went"),
        r("garden|lawn|plants|weeding") to listOf("Get the tools out", "Weed and clear", "Mow or trim", "Water and tidy up"),
    )

    private fun r(p: String) = Regex("""(?i)\b(?:$p)""")

    /** What the task is about: its words less the verb in front ("Finish the essay" → "the essay"). */
    private val VERB = Regex("""(?i)^(?:finish|start|do|write|make|prepare|prep|plan|organi[sz]e|sort(?: out)?|clean|tidy|complete|work on|get|book|fix|repair|study for|revise for|revise|read|buy|order|submit|send|hand in|file|pay|call|ring|email|renew|apply for|learn|practise|practice)\s+""")

    private fun subject(title: String): String {
        val t = title.trim().trimEnd('.', '!')
        val rest = VERB.replace(t, "").trim()
        if (rest.isBlank() || rest == t && t.split(' ').size > 4) return "it"
        return if (Regex("""(?i)^(?:the|my|a|an|our|your|this|that)\b""").containsMatchIn(rest)) rest.replaceFirst(Regex("""(?i)^my\b"""), "your") else "the $rest"
    }

    /** Steps by kind of task, without the model. */
    fun rules(title: String): List<String> {
        val it = subject(title)
        val steps = KINDS.firstOrNull { k -> k.first.containsMatchIn(title) }?.second
            ?: listOf("Write down what done looks like for {it}", "List what you need", "Set aside 25 minutes to start", "Do the hardest part first", "Finish and check {it} over")
        return steps.map { s -> s.replace("{it}", it).replace(Regex("""\s{2,}"""), " ").replaceFirstChar { c -> c.uppercase() } }
    }
}
