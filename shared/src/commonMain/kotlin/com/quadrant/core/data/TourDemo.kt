package com.quadrant.core.data

import com.quadrant.core.time.Dates
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * What the tour puts on screen while it talks.
 *
 * Being told how a matrix works is not the same as watching something land in it, so each
 * step of the tour makes the thing it is describing — a task in Do first, an event on the
 * calendar, a note with a checklist — and the person sees the app fill up as Quado explains
 * it. Every one of them carries the [PREFIX] in its id, and the last thing the tour does,
 * whether it is finished or skipped, is take them all away again. Nothing of the person's is
 * touched, because nothing of theirs has that prefix.
 */
object TourDemo {

    /** The mark on everything the tour makes, and the only thing the cleanup looks at. */
    const val PREFIX = "tour-sample-"

    private fun id(name: String) = PREFIX + name

    /** The sample the tour holds down to show the long press menu (7.2.0). */
    const val HOLD_ID = PREFIX + "task-do"

    fun tasks(today: LocalDate): List<Task> = listOf(
        Task(
            id = id("task-do"),
            text = "Send the deposit",
            quadrant = Quadrant.DO.id,
            color = "coral",
            dueDate = today.plusDays(1).toString(),
            dueTime = "17:00",
        ),
        Task(
            id = id("task-schedule"),
            text = "Draft the reading list",
            quadrant = Quadrant.SCHEDULE.id,
            dueDate = today.plusDays(4).toString(),
        ),
        Task(
            id = id("task-delegate"),
            text = "Ask a neighbour to collect the parcel",
            quadrant = Quadrant.DELEGATE.id,
            color = "mint",
        ),
        Task(
            id = id("task-eliminate"),
            text = "Sort the loft out",
            quadrant = Quadrant.ELIMINATE.id,
        ),
    )

    fun quickAdd(): Task = Task(
        id = id("task-quick"),
        text = "Water the plants",
        quadrant = Quadrant.DO.id,
    )

    fun events(today: LocalDate): List<Event> = listOf(
        Event(
            id = id("event-coffee"),
            title = "Coffee with Priya",
            date = today.plusDays(1).toString(),
            time = "10:30",
            durationMin = 45,
            location = "The Fold",
            reminderMin = Reminder.NONE,
        ),
        Event(
            id = id("event-gym"),
            title = "Gym",
            date = Dates.iso(today),
            time = "07:00",
            durationMin = 60,
            color = "ocean",
            repeat = Repeat.WEEKLY.key,
            repeatDays = "1,4",
        ),
    )

    fun note(): Note = Note(
        id = id("note-shopping"),
        title = "Things to bring",
        body = "[ ] passport\n[x] charger\n[ ] the good notebook\n\n#packing",
        color = "sage",
    )

    /** Everything the tour could have made, for the sweep at the end. */
    fun ids(): Set<String> = setOf(
        id("task-do"), id("task-schedule"), id("task-delegate"), id("task-eliminate"), id("task-quick"),
        id("event-coffee"), id("event-gym"), id("note-shopping"),
    )
}

/**
 * The tour's practice step (7.0.1): the person asks Quado three things of their own before the
 * tour moves on, picking what they want ([GOALS]) to see how to say it. Unlike the examples above,
 * what they make is theirs and stays: they typed it.
 *
 * Every example here is checked against Quado's reading (tools/quado-probe.kt) and lands where
 * the label says. Tapping one puts it in the box to edit, so nobody has to invent a sentence.
 */
object TourPractice {

    /** How many asks the step takes before it moves on. */
    const val TRIES = 3

    /**
     * What someone might want, and how to say it to Quado (7.6.0, the user: the step "should be more
     * easy to follow on how to ask quado what you want based on what you want"). The card shows the
     * wants as choices; picking one shows how to say it and puts the example in Quado's box.
     * Every example is checked against Quado's reading (tools/quado-probe.kt).
     */
    data class Goal(val want: String, val how: String, val example: String, val kind: String)

    val GOALS = listOf(
        Goal("Add a task", "Say what needs doing, and the day it's due if it has one.", "Finish the essay by Friday", "task"),
        Goal("Put it on my calendar", "Say what it is, then the day and the time.", "Dentist Thursday at 4pm", "event"),
        Goal("Get a reminder", "Start with remind me to, then the thing, when, and how long before.", "Remind me to call Mum tomorrow at 6pm, 30 minutes before", "remind"),
        Goal("Make it repeat", "Say every and the days, then the time.", "Gym every Monday and Thursday 7 to 8am", "repeat"),
        Goal("Mark it urgent", "Add it's urgent or it's important, and it goes into a box.", "Pay the rent by the 1st, it's urgent", "urgent"),
        Goal("Write a note", "Start with note: and a name, then what goes in it.", "Note: gift ideas for Sam, a book and a scarf", "note"),
        Goal("Several at once", "Put a comma between each thing.", "Buy milk, pay rent by the 1st, dinner with Jo Saturday at 7", "several"),
        Goal("See what's on", "Ask what's on, and when.", "What's on this week?", "ask"),
        Goal("Change a setting", "Say what to change.", "Switch to dark mode", "setting"),
    )

    /** What the step says once the asks are in (the bars above it have counted them). */
    const val DONE = "That's three, Next is open. I put it all back when the tour ends."

    /**
     * Everything the practice asks made, ready to be taken away when the tour ends (7.0.3, the
     * user: nothing from the tutorial stays). Starts from what Quado's answers created and adds
     * the calendar or matrix copy a new task or event can bring with it, which gets an id of its
     * own. Only what is still there is listed, so [counted] is exactly what to hand back.
     */
    /**
     * The settings the practice asks changed, each put back the way it was before the first ask
     * touched it (7.0.4, the user: undo the settings changes too). A setting changed twice goes
     * back to where it started, not to the middle step.
     */
    fun settingsBack(made: List<com.quadrant.core.assist.Suggestion>): List<Pair<String, String>> =
        made.mapNotNull { (it as? com.quadrant.core.assist.Suggestion.ChangeSetting)?.change }
            .distinctBy { it.key }
            .map { it.key to it.previous }

    data class Leftovers(val tasks: Set<String>, val events: Set<String>, val notes: Set<String>, val habits: Set<String>) {
        /** What these cost of the plan's allowance: tasks, events and notes; habits are free. */
        val counted: Int get() = tasks.size + events.size + notes.size
        val isEmpty: Boolean get() = counted == 0 && habits.isEmpty()
    }

    fun leftovers(
        made: List<com.quadrant.core.assist.Suggestion>,
        tasks: List<Task>, events: List<Event>, notes: List<Note>, habits: List<Habit>,
    ): Leftovers {
        val t = made.mapNotNull { (it as? com.quadrant.core.assist.Suggestion.NewTask)?.task?.id }.toSet()
        val e = made.mapNotNull { (it as? com.quadrant.core.assist.Suggestion.NewEvent)?.event?.id }.toSet()
        val n = made.mapNotNull { (it as? com.quadrant.core.assist.Suggestion.NewNote)?.note?.id }.toSet()
        val h = made.mapNotNull { (it as? com.quadrant.core.assist.Suggestion.NewHabit)?.habit?.id }.toSet()
        val taskIds = t + events.filter { it.id in e }.map { it.linkedTaskId }
        val eventIds = e + tasks.filter { it.id in t }.map { it.linkedEventId }
        return Leftovers(
            tasks = tasks.map { it.id }.filter { it in taskIds }.toSet(),
            events = events.map { it.id }.filter { it in eventIds }.toSet(),
            notes = notes.map { it.id }.filter { it in n }.toSet(),
            habits = habits.map { it.id }.filter { it in h }.toSet(),
        )
    }
}
