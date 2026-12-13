package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.time.Now
import com.quadrant.core.time.now
import com.quadrant.core.time.plusDays
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The 2026-12-06 review of Quado's reading (Q1 to Q34): each case once wrong, now right. */
class AssistFixesTest {
    private fun ask(text: String, tasks: List<Task> = emptyList(), events: List<Event> = emptyList(), turns: List<Quado.Turn> = emptyList(), plan: Plan = Plan.ULTRA, settings: Settings? = Settings()) = runBlocking {
        Quado.asPlan(plan) { Quado.plan(null, text, emptyList(), 15, tasks = tasks, events = events, turns = turns, settings = settings) }
    }
    private fun setting(text: String, s: Settings = Settings(), desktop: Boolean = false) = (AppControl.read(text, s, desktop) as? AppControl.Request.Set)?.change
    private fun key(text: String, desktop: Boolean = false) = setting(text, desktop = desktop)?.key
    private val sunday = LocalDate(2026, 12, 6)

    @Test fun deleteAllButOneIsStillBulk() {
        val dentist = Event(title = "Dentist", date = LocalDate.now().plusDays(2).toString(), time = "09:00")
        val a = ask("delete everything except the dentist", events = listOf(dentist))
        assertTrue(a.items.isEmpty()); assertEquals(Quado.BULK_DELETE_LINE, a.reply)
        assertTrue(ask("remove all my tasks apart from the essay").items.isEmpty())
    }

    @Test fun tonightIsEvening() {
        assertEquals(LocalTime(20, 0), Slots.read("call mom tonight at 8", sunday, LocalTime(9, 0)).start)
        assertEquals(LocalTime(21, 30), Slots.read("email the report this evening at 9:30", sunday, LocalTime(9, 0)).start)
    }

    @Test fun reminderWithItsOwnNameIsNew() {
        val milk = Task(text = "Buy milk", quadrant = com.quadrant.core.data.TODO_LIST)
        val turn = Quado.Turn("buy milk", "Added", false, made = listOf(Quado.Made("task", milk.id, milk.text)))
        val a = ask("remind me in 2 hours to check the oven", tasks = listOf(milk), turns = listOf(turn))
        assertTrue(a.items.none { it.suggestion is Suggestion.UpdateTask }, a.reply)
        assertTrue(a.items.any { it.suggestion.title.contains("oven", true) }, a.reply)
    }

    @Test fun everydayWordsAreNotSettings() {
        for (t in listOf("Put the trash out in 3 days", "Disable the fraud alerts on my card by Friday", "Change the light bulb", "Make a dark chocolate cake",
            "Use the black pen", "Set up the black and white printer", "Plant the rose bush", "Put sage in the soup", "Make lavender lemonade",
            "Check my shoe size", "Start the animation project", "Print the month calendar as a poster", "Make time for a break at 3pm for 15 minutes",
            "Set a timer for 10 minutes", "Set a reminder for Dad to call me back", "Set up the wind chimes on the porch", "Call me back tomorrow"))
            assertNull(key(t), t)
        assertFalse(AppControl.read("Start the marketing plan", Settings(), false) is AppControl.Request.Open)
    }

    @Test fun settingsStillChange() {
        assertEquals("trashKeepDays", key("keep the trash for 30 days"))
        assertEquals("notificationsEnabled", key("turn off notifications"))
        assertEquals("themeMode", key("switch to dark mode"))
        assertEquals("themeMode", key("go dark"))
        assertEquals("themeMode", key("black and white mode"))
        assertEquals("palette", key("make the accent blue"))
        assertEquals("palette", key("switch to lavender"))
        assertEquals("uiScale", key("make the text bigger"))
        assertEquals("animations", key("turn off animations"))
        assertEquals("calendarView", key("switch the calendar to agenda view"))
        assertEquals("focusLengthMin", key("set focus length to 30 minutes"))
        assertEquals("soundEnabled", key("turn the sounds off"))
        assertEquals("Sam", setting("call me Sam")?.value)
        assertEquals(AppControl.Request.Open(AppControl.Place.SETTINGS), AppControl.read("open settings", Settings(), false))
        assertEquals(AppControl.Request.Open(AppControl.Place.COMPLETED), AppControl.read("show me completed tasks", Settings(), false))
        assertEquals("90", setting("Default reminder 1.5 hours")?.value)
        assertEquals("00:00", setting("Auto Brief at 12am")?.value)
        assertTrue(setting("Auto Brief at 7:99")?.key != "morningSummaryTime")
    }

    @Test fun sizeFollowsThePlatform() {
        assertTrue(AppControl.read("make the text bigger", Settings(uiScale = 2f), true) is AppControl.Request.Refused)
        assertEquals("0.80", setting("make the text smaller", Settings(uiScale = 0.9f), true)?.value)
        assertTrue(AppControl.read("make the text bigger", Settings(uiScale = 1.5f), false) is AppControl.Request.Refused)
    }

    @Test fun settingAndThingTogether() {
        val a = ask("Switch to dark mode and add milk")
        assertTrue(a.items.any { it.suggestion is Suggestion.ChangeSetting }, a.reply)
        assertTrue(a.items.any { it.suggestion is Suggestion.NewTask && it.suggestion.title.contains("milk", true) }, a.reply)
    }

    @Test fun autoBriefIsASetting() {
        val a = ask("Auto Brief at 7am on weekdays")
        assertTrue(a.items.isNotEmpty() && a.items.all { it.suggestion is Suggestion.ChangeSetting }, a.reply)
    }

    @Test fun daysOfTheMonth() {
        assertEquals(LocalDate(2026, 12, 31), Slots.read("pay the bill on the 31st", LocalDate(2026, 11, 10)).date)
        assertEquals(LocalDate(2027, 3, 30), Slots.read("pay the bill on the 30th", LocalDate(2027, 1, 31)).date)
        val r = Slots.read("pay rent on the 31st of next month", sunday)
        assertEquals(LocalDate(2027, 1, 31), r.date); assertEquals("Pay rent", r.title)
    }

    @Test fun weekendsWeeksAndFrom() {
        assertEquals(sunday, Slots.read("clean the garage this weekend", sunday).date)
        assertEquals(LocalDate(2026, 12, 12), Slots.read("clean the garage next weekend", sunday).date)
        assertEquals(LocalDate(2026, 12, 11), Slots.read("report due end of next week", sunday).date)
        assertEquals(LocalDate(2026, 12, 14), Slots.read("dentist a week from Monday", sunday).date)
    }

    @Test fun eventWhoseTimeHasGoneIsTomorrow() {
        val today = LocalDate.now()
        Now.fixed = LocalDateTime(today, LocalTime(21, 0)).toInstant(TimeZone.currentSystemDefault())
        try {
            val later = ask("dinner with Ana at 7pm").items.firstNotNullOf { it.suggestion as? Suggestion.NewEvent }
            assertEquals(today.plusDays(1).toString(), later.event.date)
            val said = ask("dinner with Ana today at 7pm").items.firstNotNullOf { it.suggestion as? Suggestion.NewEvent }
            assertEquals(today.toString(), said.event.date)
        } finally { Now.fixed = null }
    }

    @Test fun hugeRepeatsNeverCrash() {
        val long = "buy milk ".repeat(1500)
        Naming.repeats(long)
        assertTrue(ask(long).reply != null || ask(long).items.isNotEmpty())
    }

    @Test fun impossibleClockTimes() {
        for (t in listOf("dinner at 9:60", "dinner at 7:99", "meet Sam at 25")) assertNull(Slots.read(t, sunday, LocalTime(9, 0)).start, t)
    }

    @Test fun inTwoHoursAcrossTheClockChange() {
        val was = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
        try {
            // 1 Nov 2026, 00:30: clocks go back at 2am, so two hours on is 1:30 on the wall.
            assertEquals(LocalTime(1, 30), Slots.read("call the bank in 2 hours", LocalDate(2026, 11, 1), LocalTime(0, 30)).start)
        } finally { java.util.TimeZone.setDefault(was) }
    }

    @Test fun helpAndAbilities() {
        assertEquals(AppControl.ABILITIES, AppHelp.consult("what can you change?", false)?.best)
        for (w in listOf("bottom bar", "app lock", "purpose")) assertFalse(AppControl.ABILITIES.contains(w, true), w)
        val vault = AppControl.read("open the vault", Settings(), false) as AppControl.Request.Refused
        assertTrue(vault.reply.contains("Settings → Account"), vault.reply)
    }

    @Test fun planOutOnFreeIsTheUpsell() {
        val a = ask("plan out the taxes", plan = Plan.FREE)
        assertTrue(a.items.isEmpty() && a.reply.orEmpty().contains("comes with Ultra"), a.reply)
    }

    @Test fun emptyNoteIsAsked() {
        val a = ask("note:")
        assertTrue(a.items.isEmpty() && a.reply.orEmpty().endsWith("?"), a.reply)
    }
}
