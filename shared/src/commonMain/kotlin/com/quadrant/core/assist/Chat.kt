package com.quadrant.core.assist

import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * The small talk around the work. Someone who says "hey" or "thanks" should not be told
 * their message is outside the app, and someone who asks what Quado can do deserves a real
 * answer. Everything here is decided from the words, so it costs nothing and never varies.
 */
internal object Chat {

    private val GREETING = Regex("""^\s*(?:hi|hey|hello|yo|howdy|morning|good morning|good afternoon|good evening|hiya|sup)\b[\s!,.]*(?:quado)?[\s!,.?]*$""", RegexOption.IGNORE_CASE)
    private val THANKS = Regex("""^\s*(?:thanks|thank you|ta|cheers|nice one|appreciate it|lovely|perfect|great|awesome|brilliant|cool)\b[\s!,.]*(?:quado)?[\s!,.?]*$""", RegexOption.IGNORE_CASE)
    private val BYE = Regex("""^\s*(?:bye|goodbye|good night|night|see you|later)\b[\s!,.]*$""", RegexOption.IGNORE_CASE)
    private val WHO = Regex("""\b(?:who are you|what are you|what'?s your name|are you (?:an? )?(?:ai|robot|human|bot))\b""", RegexOption.IGNORE_CASE)
    private val HELP = Regex("""\b(?:what can you do|how do(?:es)? (?:this|you) work|what do you do|help me out|^\s*help\s*$|how do i use (?:this|you)|what should i say|examples?)\b""", RegexOption.IGNORE_CASE)
    private val SORRY = Regex("""^\s*(?:sorry|my bad|oops|nevermind|never mind|forget it|ignore that)\b[\s!,.]*$""", RegexOption.IGNORE_CASE)
    private val HOW_ARE_YOU = Regex("""\b(?:how are you|how'?s it going|you (?:ok|alright|good))\b""", RegexOption.IGNORE_CASE)

    /** A reply when the message is conversation rather than an instruction, else null. */
    fun reply(text: String, name: String, dueToday: Int, overdue: Int): String? {
        val t = text.trim()
        return when {
            GREETING.containsMatchIn(t) -> greeting(name, dueToday, overdue)
            THANKS.containsMatchIn(t) -> listOf("Any time.", "You're welcome.", "Happy to help.").random()
            BYE.containsMatchIn(t) -> "See you. I'll keep everything where you left it."
            SORRY.containsMatchIn(t) -> "No harm done. Nothing was changed."
            HOW_ARE_YOU.containsMatchIn(t) -> "Ready when you are. " + workload(dueToday, overdue)
            WHO.containsMatchIn(t) -> "I'm Quado. I run on this device, so nothing you tell me goes anywhere else."
            HELP.containsMatchIn(t) -> HELP_TEXT
            else -> null
        }
    }

    private const val HELP_TEXT = """Here's what I can do.
## Add things
- Tasks, events and notes, from the way you'd say them: “gym Monday and Thursday at 7am”
- A whole list at once, each thing put where it belongs
- Your whole schedule with Schedule it, checked over by you before it goes in
- Habits, templates, and steps inside a task
## Change what's there
- Tick things off, move them, push them back or delete them
- “Actually make it 8pm” or “remind me an hour before” after I've added something
- Hand me one task, event or note (hold it, then Ask Quado) and say “pin it”, “move it to Friday” or “add eggs to it”
## Look things up
- What's on today, this week or next week
- What's overdue, and what's in each box
- How any part of the app works, and what it has: fonts, themes, views
## Run the app
- Change settings: theme, text size, sounds, reminders and more
- Open any screen, from Settings to the weekly review
## Bigger jobs
- A voice note with a title and a summary, from what you said
- Meetings, lectures and your journal written up as organised notes (Plus)
- A brain dump sorted into tasks, events and ideas (Ultra)
- Plan my day: your tasks fitted around your events (Ultra)
- Set the app up around you, if you say yes (Plus)
- Look back at your week and suggest what's next
## What I won't do
- Anything outside the app. I stay on this device and only work with your tasks, events and notes."""

    private fun greeting(name: String, dueToday: Int, overdue: Int): String {
        val hour = LocalTime.now().hour
        val hello = when {
            hour < 5 -> "You're up late"
            hour < 12 -> "Morning"
            hour < 18 -> "Afternoon"
            else -> "Evening"
        }
        val who = if (name.isBlank()) "" else ", $name"
        return "$hello$who. " + workload(dueToday, overdue)
    }

    private fun workload(dueToday: Int, overdue: Int): String = when {
        overdue > 0 -> "$overdue thing${if (overdue == 1) "" else "s"} slipped past. Want to push ${if (overdue == 1) "it" else "them"} on?"
        dueToday > 0 -> "$dueToday due today. What's next?"
        else -> "Nothing due today. What's on your mind?"
    }
}
