package com.quadrant.core.assist

/**
 * Quado shown at work (7.6.3). The same little film as the Meet Quado slide plays on Quado's page
 * with examples of what it can do, and each tip is one of these films (the user: "if the user asks
 * for tips, then the user gets to see an animation of the tip the user selected from a list of tips
 * Quado has"). Asking for tips gives the list as bars; picking one answers with a line on it and
 * its film ([Quado.Answer.demo]).
 */
object QuadoTips {
    /** Something that lands in the app: its kind (for the icon), its name and a line about it. */
    data class Result(val kind: String, val title: String, val detail: String)

    /** One request: what's typed, what Quado says, and what lands. */
    data class Scene(val ask: String, val reply: String, val results: List<Result> = emptyList(), val emblem: ReplyCard.Emblem = ReplyCard.Emblem.QUADO)

    data class Tip(val id: String, val title: String, val line: String, val scenes: List<Scene>)

    private fun event(title: String, detail: String) = Result("event", title, detail)
    private fun task(title: String, detail: String) = Result("task", title, detail)
    private fun note(title: String, detail: String) = Result("note", title, detail)

    private val ONE_LINE = Scene(
        "Dentist Friday at 3, remind me an hour before",
        "“Dentist” is on Friday from 3:00 to 4:00 PM. I'll remind you 1 hour before.",
        listOf(event("Dentist", "Fri · 3:00 PM to 4:00 PM · reminder 1 hour before")), ReplyCard.Emblem.CALENDAR,
    )
    private val SEVERAL = Scene(
        "Milk, call Sam tomorrow, gym Monday at 7am",
        "Added 3. Each one went where it belongs.",
        listOf(task("Milk", "Task · To do list"), task("Call Sam", "Task · due tomorrow"), event("Gym", "Mon · 7:00 AM")), ReplyCard.Emblem.TASKS,
    )
    private val SCHEDULE = Scene(
        "Schedule it: math Mon 9 to 10am, gym 6pm, essay by Friday",
        "Your schedule is in: 2 events and 1 task. You checked each one before it went in.",
        listOf(event("Math class", "Mon · 9:00 AM to 10:00 AM"), event("Gym", "Mon · 6:00 PM"), task("Essay", "Task · due Friday")), ReplyCard.Emblem.CALENDAR,
    )
    private val AT_MOVE = Scene(
        "@Dentist move it to 4pm",
        "Moved. “Dentist” is Friday at 4 PM.",
        listOf(event("Dentist", "Fri · 4:00 PM to 5:00 PM")), ReplyCard.Emblem.CALENDAR,
    )
    private val AT_NOTE = Scene(
        "@Groceries add eggs and butter",
        "Added “Eggs” and “Butter” to “Groceries”.",
        listOf(note("Groceries", "Note · 2 lines added")), ReplyCard.Emblem.NOTES,
    )
    private val TWO = Scene(
        "@Essay move it to Monday and remind me an hour before",
        "Moved. “Essay” is due Monday. I'll remind you 1 hour before.",
        listOf(task("Essay", "Due Mon · reminder 1 hour before")), ReplyCard.Emblem.TASKS,
    )
    private val STEPS = Scene(
        "@Essay break it into steps",
        "Here's “Essay” in 3 steps. Tick them off one at a time.",
        listOf(Result("steps", "Outline", "Step 1"), Result("steps", "Draft", "Step 2"), Result("steps", "Edit", "Step 3")), ReplyCard.Emblem.STEPS,
    )
    private val SETTINGS = Scene(
        "Switch to dark mode and make the text bigger",
        "Done. Each one has an Undo.",
        listOf(Result("settings", "Dark theme", "Changed in Settings"), Result("settings", "Text size 110%", "Changed in Settings")), ReplyCard.Emblem.SETTINGS,
    )
    private val HABIT = Scene(
        "Add a habit to read every evening",
        "New habit: “Read”, every day. Tick it off each day to build a streak.",
        listOf(Result("habit", "Read", "Every day · streak starts today")), ReplyCard.Emblem.HABITS,
    )
    private val BRIEF = Scene(
        "Brief me",
        "Here's today: 2 on the calendar, 3 tasks due, and you're free from 4 PM.",
        listOf(event("Team meeting", "10:00 AM to 10:30 AM"), task("Hand in the essay", "Due 5:00 PM")), ReplyCard.Emblem.TODAY,
    )
    private fun lecture(desktop: Boolean) = if (desktop) Scene(
        "Organise my lecture notes",
        "Here's your note: a summary, the key points and two things to do.",
        listOf(Result("listen", "Lecture: photosynthesis", "Summary · 5 key points · 2 things to do")), ReplyCard.Emblem.NOTES,
    ) else Scene(
        "Listen to my lecture",
        "When you stop, I'll turn it into a note with a summary, key points and your to do list.",
        listOf(Result("listen", "Lecture: photosynthesis", "Summary · 5 key points · 2 things to do")), ReplyCard.Emblem.NOTES,
    )

    /** The Meet Quado slide's film. */
    fun onboarding(desktop: Boolean): List<Scene> = listOf(
        Scene(
            "Calculus class Tuesday 3 to 4:30pm, remind me 30 min before",
            "“Calculus class” is on Tuesday from 3:00 to 4:30 PM. I'll remind you 30 minutes before.",
            listOf(event("Calculus class", "Tue · 3:00 PM to 4:30 PM · reminder 30 min before")), ReplyCard.Emblem.CALENDAR,
        ),
        Scene(
            "Dentist Thursday at 4, buy milk, note: gift ideas for Sam",
            "Added 3. Each one went where it belongs.",
            listOf(event("Dentist", "Thu · 4:00 PM"), task("Buy milk", "Task · Schedule"), note("Gift ideas for Sam", "Note")), ReplyCard.Emblem.TASKS,
        ),
        SETTINGS, HABIT, lecture(desktop),
    )

    /** What plays on Quado's page while nothing has been asked: a bit of everything. */
    fun showcase(desktop: Boolean): List<Scene> = listOf(ONE_LINE, SCHEDULE, SEVERAL, AT_MOVE, TWO, STEPS, BRIEF, SETTINGS, HABIT, lecture(desktop))

    fun all(desktop: Boolean): List<Tip> = listOf(
        Tip("one_line", "Say it all in one line", "Say what it is, when, and the reminder together, and I set it all at once.", listOf(ONE_LINE)),
        Tip("schedule", "Bring your whole schedule", "Use Schedule it over my box: type, paste or say everything you have coming up, and check what I made before it goes in.", listOf(SCHEDULE)),
        Tip("several", "Add several things at once", "List a few things in one message. Each one goes where it belongs: tasks, events or notes.", listOf(SEVERAL)),
        Tip("at", "Point at a thing with @", "Type @ and pick a task, event or note, then say the change. I'll change that exact one.", listOf(AT_MOVE, AT_NOTE)),
        Tip(
            "after", "Change what was just added",
            "Right after I add something, just say the change. No need to name it again.",
            listOf(
                Scene("Essay due Friday", "Down it goes. “Essay” is on your to do list, due Friday.", listOf(task("Essay", "Task · due Fri")), ReplyCard.Emblem.TASKS),
                Scene("make it 2 hours and remind me a day before", "“Essay” takes 2 hours now. I'll remind you 1 day before.", listOf(task("Essay", "Due Fri · 2 hours · reminder 1 day before")), ReplyCard.Emblem.TASKS),
            ),
        ),
        Tip("two", "Two changes in one go", "Join two changes with “and”. Both land on the same thing, with one Undo.", listOf(TWO)),
        Tip(
            "longer", "Make it longer or shorter",
            "Say how much longer or shorter, and I work out the new length.",
            listOf(
                Scene("@Gym make it 30 minutes longer", "“Gym” runs 7 AM to 8:30 AM now.", listOf(event("Gym", "Mon · 7:00 AM to 8:30 AM")), ReplyCard.Emblem.CALENDAR),
                Scene("@Essay take an hour off it", "“Essay” takes 1 hour now, 1 hour shorter.", listOf(task("Essay", "Due Fri · 1 hour")), ReplyCard.Emblem.TASKS),
            ),
        ),
        Tip(
            "off", "Take things off",
            "Say what should go: a reminder, a place, a date or a step.",
            listOf(
                Scene("@Dentist no reminder", "“Dentist” has no reminder now.", listOf(event("Dentist", "Fri · 3:00 PM · no reminder")), ReplyCard.Emblem.CALENDAR),
                Scene("@Taxes drop the print step", "Took “Print” off “Taxes”.", listOf(task("Taxes", "2 steps left")), ReplyCard.Emblem.STEPS),
            ),
        ),
        Tip(
            "fix", "Fix a mistake fast",
            "Got it wrong? Say “no” and the right thing. Every change also has an Undo.",
            listOf(
                Scene("Lunch with Ana tomorrow at 1", "“Lunch with Ana” is tomorrow from 1:00 to 2:00 PM.", listOf(event("Lunch with Ana", "Tomorrow · 1:00 PM to 2:00 PM")), ReplyCard.Emblem.CALENDAR),
                Scene("no, 1:30", "Moved. “Lunch with Ana” is tomorrow at 1:30 PM.", listOf(event("Lunch with Ana", "Tomorrow · 1:30 PM to 2:30 PM")), ReplyCard.Emblem.CALENDAR),
            ),
        ),
        Tip(
            "box", "Say how much it matters",
            "Say it's urgent, or not, and I put it in the right box of the matrix.",
            listOf(
                Scene("@Call the bank it's urgent", "Moved to Do first.", listOf(task("Call the bank", "Task · Do first")), ReplyCard.Emblem.TASKS),
                Scene("@Water the plants it's not urgent", "Moved to Schedule.", listOf(task("Water the plants", "Task · Schedule")), ReplyCard.Emblem.TASKS),
            ),
        ),
        Tip("steps", "Break a task into steps", "Ask me to break a big task down and tick the steps off one at a time.", listOf(STEPS)),
        Tip("brief", "See your day at a glance", "Say “brief me” for today in one look: what's on, what's due and when you're free.", listOf(BRIEF)),
        Tip(
            "plan", "Plan your day (Ultra)", "Say “plan my day” and I fit your tasks around your events.",
            listOf(
                Scene(
                    "Plan my day", "Here's your day, with your tasks fitted around your events.",
                    listOf(Result("plan", "Hand in the essay", "9:00 AM to 10:30 AM"), Result("plan", "Call the bank", "11:00 AM to 11:15 AM"), event("Gym", "6:00 PM to 7:00 PM")), ReplyCard.Emblem.DAY,
                ),
            ),
        ),
        Tip("settings", "Change settings by asking", "Ask for a setting in your own words. Each change has an Undo.", listOf(SETTINGS)),
        Tip("listen", "Turn talk into notes", if (desktop) "Paste or type your notes and I organise them: a summary, key points and things to do." else "Let me listen to a lecture or meeting, and I write it up as a tidy note.", listOf(lecture(desktop))),
    )

    /** The film for a tip id ([Quado.Answer.demo]); the showcase for anything else. */
    fun scenes(id: String, desktop: Boolean): List<Scene> = all(desktop).firstOrNull { it.id == id }?.scenes ?: showcase(desktop)

    /** "Tips", "help", "tips or help", "all tips" (7.6.3). */
    private val ASKS = Regex("""^\s*(?:(?:some|any|quado'?s?|give me|show me|got any|all|more|other|the|your)\s+)*(?:tips?|tricks?|help|tips? (?:and|&|or) (?:tricks|help)|tips? (?:for|on) (?:using )?(?:quado|you|this))(?:\s+please)?[\s!.?]*$""", RegexOption.IGNORE_CASE)

    /** The tips as a list to pick from, or the one picked with its film; null when it's neither. */
    fun answer(text: String, desktop: Boolean): Quado.Answer? {
        val t = text.trim().trimEnd('.', '!', '?').trim()
        val tips = all(desktop)
        tips.firstOrNull { it.title.equals(t, true) }?.let { tip ->
            return Quado.Answer(emptyList(), reply = tip.line, options = listOf(ALL), look = ReplyCard.Emblem.GUIDE, demo = tip.id)
        }
        if (ASKS.matches(text) || t.equals(ALL, true)) {
            // In groups, so they're easy to look through (7.6.6, the user: "categorize and organize the tip menu").
            val ordered = GROUPS.flatMap { (_, ids) -> ids.mapNotNull { id -> tips.firstOrNull { it.id == id } } }
            var at = 0
            val heads = GROUPS.associate { (name, ids) -> (at to name).also { at += ids.size } }
            return Quado.Answer(emptyList(), reply = "Here are my tips. Pick one and I'll show you how it works.", options = ordered.map { it.title }, look = ReplyCard.Emblem.GUIDE, optionHeads = heads)
        }
        return null
    }

    const val ALL = "All tips"

    /** The tips in groups, in the order they're listed. Every tip id is in exactly one. */
    val GROUPS: List<Pair<String, List<String>>> = listOf(
        "Adding things" to listOf("one_line", "schedule", "several", "listen"),
        "Changing things" to listOf("at", "after", "two", "longer", "off", "box", "fix"),
        "Planning" to listOf("steps", "brief", "plan"),
        "The app" to listOf("settings"),
    )
}
