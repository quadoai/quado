package com.quadrant.core.data

import kotlin.math.roundToInt

/** Things a plan can unlock. */
enum class Feature(val label: String, val blurb: String) {
    RESEARCH("Search", "Search, #tags, folders and sorting across every note."),
    QUADO_HISTORY("Quado chats", "Every chat with Quado kept, to reopen, search and carry on."),
    SCAN("Document scanning", "Scan pages straight into a note as images or a PDF."),
    ENCRYPTED_BACKUP("Encrypted backups", "Lock your backup files with a password."),
    APP_LOCK("Biometric lock", "Fingerprint, face or PIN before the app opens."),
    /** A single note sealed behind the fingerprint or a passcode of its own. */
    NOTE_LOCK("Locked notes", "Lock any note with your fingerprint or a passcode of its own. Its words and files are encrypted."),
    LOCK_WIDGETS("Lock screen widgets", "Widgets on the lock screen, where the phone allows it."),
    /** Syncing through Quado's own server (7.9): one sealed file per account that only the person's devices can open. */
    SYNC_CLOUD("Sync through Quado", "Your phones and computers kept in step from anywhere. Sealed on your devices first, so the file we keep is unreadable to us."),
    /** Syncing through a folder on a server — a WebDAV host, a NAS, a rented box. */
    SYNC_REMOTE("Sync through a server", "Keep devices in step through a folder on a server, from anywhere."),
    /** The home-screen widgets. The lock screen is separate, and higher up. Free since 6.31.0. */
    WIDGETS("Widgets", "The matrix, calendar, notes and Quado on your home screen."),
    /**
     * The listening notes that do the writing up (7.0.0): a meeting (decisions, who does what,
     * open questions, the next meeting), a lecture (terms and what they mean, test yourself
     * questions, exam and homework dates) and a journal (highlights, how the day felt,
     * tomorrow's to dos). A plain voice note, titled and summed up, stays free.
     */
    LECTURE("Meeting, lecture and journal notes", "Record a meeting, a class or your day. Quado writes up the summary, decisions, who does what, terms and dates, and files the to dos."),
    /** Every PDF tool past the everyday ones: sign, fill in, protect, black out and the rest. */
    PDF_PRO("Every PDF tool", "Sign, fill in forms, add text, number pages, watermark, crop, compress, make searchable, protect and black out."),
    /** Quado reads how the app is used and offers to set it up around the person, with their yes. */
    TAILOR("Quado tailors the app", "Quado looks at how you use the app and sets it up around you: views, reminders, your day and more."),
    /** Say everything at once; Quado sorts it into tasks, events and notes. */
    BRAIN_DUMP("Brain dump", "Say everything on your mind at once. Quado sorts it into tasks in the right boxes, events at their times and notes."),
    /** Quado fits the open tasks into the day's free time, most important first. */
    PLAN_DAY("Plan my day", "Quado fits your open tasks into the free time around your events, most important first, and replans what slipped."),
    /** Every typeface past the app's own and the plain one. */
    FONTS("Every typeface", "Geometric, Rounded, Serif and Mono, for the app and for notes."),
    /** On every plan since 2026-12-05 (plans sell abilities, not room); [Quota] still counts, for a cap if one is ever needed. */
    UNLIMITED("No limit", "No ceiling on how many tasks, events and notes you make."),
    /** More than one private calendar link (7.20.0): the phone's own calendars are on every plan. */
    CALENDARS("Every calendar", "Connect as many calendar links as you use: work, school, family."),
    /** Locked documents behind the fingerprint (was part of locked notes until 7.20.0). */
    VAULT("The vault", "Keep documents locked away behind your fingerprint, encrypted on your device."),
    /** Quado finds what the person said they'd do in their own notes and offers it as tasks (7.20.0 gate). */
    PROMISES("Promises", "Quado finds what you said you'd do in your notes, like \u201cI'll send the deck by Friday\u201d, and turns it into tasks."),
    /** A task too big to start, split into steps. */
    BREAKDOWN("Break it into steps", "A task too big to start becomes a few small steps you can actually do."),
    /** Up next and Take notes carry what was left open last time the meeting or class met (7.20.0). */
    MEETING_MEMORY("Meeting memory", "Before a meeting or class, Quado brings back what was left open last time, and your new notes start with it."),
    /** A deadline worked backwards into steps on the days with room. */
    BACK_PLAN("Plan out deadlines", "Quado works a deadline backwards into steps on the days with room, and spreads them again if one slips."),
    /** Quado says when a day is already full and offers one with room. */
    WEEK_CHECK("Honest week check", "When something lands on a day that's already full, Quado says so and offers the nearest day with room."),
    /** Learned pace (7.21.0): estimates against the focus time really spent, per kind of task. */
    /** Goals in the planning (7.21.0): the Brief says when nothing this week moves a goal, Plan my day puts goal tasks first. */
    GOAL_PLAN("Goals in your plans", "Your Brief says when nothing this week moves a goal, and Plan my day puts the tasks that serve your goals first."),
    /** A private body double (7.21.0): a halfway check in and an end of session debrief during focus. */
    BUDDY("Focus buddy", "Quado keeps you company while you focus: one check in halfway, and the next small step at the end. All on your device."),
    PACE("Your real pace", "Quado learns how long your tasks really take against what you planned, and says so when you plan the next one."),
}

/**
 * The split (7.0.0, the user: paying should mean a better version, never the same thing in a different
 * format). Free is the whole planner, run by hand, with no limit. Plus is Quado helping; Ultra is Quado
 * planning for you. The sets below are the 2026-12-06 ones.
 */
// The plans of 2026-11-27 (the user approved them after the research: sync is free at Todoist,
// TickTick and Notion, so Free syncs too, on two devices; people paying and still meeting a cap feel
// cheated, so Plus has no limit; more devices is what an upgrade buys, never devices taken away).
// 2026-12-05/06, after the paywall research (Projects/reports/Quado paywall and plan design.md): a cap on
// people's own things is the gate users punish (Evernote 2016 and 2023, Notion 2020), so no plan has an
// item limit; plans sell abilities instead (the user: a moderately harder paywall, Free on 2 devices).
// Plus is Quado helping (promises, steps, meeting memory, the locks); Ultra is Quado planning for you.
private val FREE_SET: Set<Feature> = setOf(Feature.WIDGETS, Feature.RESEARCH, Feature.SYNC_CLOUD, Feature.UNLIMITED)
private val PLUS_SET: Set<Feature> = FREE_SET + setOf(
    Feature.QUADO_HISTORY, Feature.LECTURE, Feature.SCAN, Feature.PDF_PRO, Feature.FONTS,
    Feature.ENCRYPTED_BACKUP, Feature.TAILOR, Feature.NOTE_LOCK, Feature.CALENDARS, Feature.APP_LOCK,
    Feature.PROMISES, Feature.BREAKDOWN, Feature.MEETING_MEMORY, Feature.PACE,
)
private val ULTRA_SET: Set<Feature> = PLUS_SET + setOf(
    Feature.BRAIN_DUMP, Feature.PLAN_DAY, Feature.VAULT, Feature.LOCK_WIDGETS, Feature.SYNC_REMOTE,
    Feature.BACK_PLAN, Feature.WEEK_CHECK, Feature.GOAL_PLAN, Feature.BUDDY,
)

/**
 * Plans, and what they cost.
 *
 * Free is a whole app run by hand, with no limit: the matrix, the calendar with the phone's calendars
 * and one calendar link, notes with Search, Quado, voice notes (titled and summed up), reminders,
 * widgets, backups and the everyday PDF tools, on two devices.
 * Plus is Quado helping: promises found in your notes, big tasks broken into steps, meeting memory,
 * meeting, lecture and journal notes, every PDF tool and the scanner, every calendar link, the app
 * lock and locked notes, Quado's memory and tailoring, every typeface and sealed backups.
 * Ultra is Quado planning for you: plan my day, deadlines planned out, the honest week check, brain
 * dump, the vault and server sync.
 *
 * The names say nothing about who someone is — a student, a nurse, a person running a house —
 * only how much of the app they want. The stored [key]s are still "student" and "scholar":
 * every key already minted carries those words, and renaming them would void the lot.
 *
 * Prices are in US dollars. Paying by the year takes [YEARLY_DISCOUNT] off twelve months.
 * [webMonthlyCents] is the price of a key bought on Quado's own website, where no store takes a cut.
 */
enum class Plan(
    val key: String,
    val label: String,
    /** Price per month, in cents, in an app store. 0 for Free. Whole dollars, under every competitor (2026-11-27). */
    val monthlyCents: Int,
    /** A year in an app store, in cents: about a third off twelve months. */
    val yearlyCents: Int,
    /** Price per month, in cents, for a key bought on the website. 0 for Free. */
    val webMonthlyCents: Int,
    /** A year on the website, in cents. */
    val webYearlyCents: Int,
    /** How many devices may share the account (sync and the plan): Free 2, Plus 5, Ultra 10. keys-worker/src/account.ts DEVICES repeats these. */
    val devices: Int,
    val blurb: String,
    /** How much the plan holds, said the way a person would. */
    val allowanceLine: String,
    val features: Set<Feature>,
) {
    FREE("free", "Free", 0, 0, 0, 0, 2,
        "The matrix, calendar and notes with no limit, Quado, voice notes with a title and summary, your calendar connected, reminders, widgets, backups, the everyday PDF tools, and sync between your phone and your computer.",
        "No limit on tasks, events or notes",
        FREE_SET),
    PLUS("student", "Plus", 600, 4800, 500, 4000, 5,
        "Quado helps: it finds the promises in your notes, breaks big tasks into steps, remembers what was left open at your last meeting, writes up meetings and lectures, and adds every calendar, the locks, every PDF tool, the scanner and sync on up to five devices.",
        "Everything in Free, and Quado helps",
        PLUS_SET),
    ULTRA("scholar", "Ultra", 900, 7200, 700, 5600, 10,
        "Quado plans for you: plan my day, deadlines worked back into steps, a week check that says when a day is full, and brain dump. With the vault, lock screen widgets, sync on up to ten devices and through your own server.",
        "Everything in Plus, and Quado plans for you",
        ULTRA_SET);

    fun has(f: Feature): Boolean = f in features

    /** What a store year saves against twelve store months, in whole percent (33 for Plus and Ultra). */
    val yearlySavesPercent: Int get() =
        if (monthlyCents == 0) 0 else (monthlyCents * 12 - yearlyCents) * 100 / (monthlyCents * 12)

    /** What a website year saves against twelve website months, in whole percent (33 for Plus and Ultra). */
    val webYearlySavesPercent: Int get() =
        if (webMonthlyCents == 0) 0 else (webMonthlyCents * 12 - webYearlyCents) * 100 / (webMonthlyCents * 12)

    /** "$3 a month on the website". */
    val webMonthlyLabel: String get() = if (this == FREE) "" else "${dollars(webMonthlyCents)} a month"

    /** What a month comes to per day, rounded to the cent: "13¢ a day". Honest arithmetic, not a trick. */
    fun perDay(web: Boolean): String {
        val cents = ((if (web) webMonthlyCents else monthlyCents) * 12 / 365.0).roundToInt()
        return if (cents < 100) "$cents¢ a day" else "${dollars(cents)} a day"
    }

    /** "$6 a month", or "Free, for good". (Store prices: Plus $6 and Ultra $9, 2026-11-27.) */
    val monthlyLabel: String get() = if (this == FREE) "Free, for good" else "${dollars(monthlyCents)} a month"

    /** "$48 a year". */
    val yearlyLabel: String get() = if (this == FREE) "" else "${dollars(yearlyCents)} a year"

    /** The two prices on one line, for cards with room for only one. */
    val price: String get() = if (this == FREE) monthlyLabel else "$monthlyLabel · $yearlyLabel"

    /** What this tier adds that the one below it doesn't have. */
    val extras: Set<Feature> get() = when (this) {
        FREE -> features
        PLUS -> features - FREE.features
        ULTRA -> features - PLUS.features
    }

    /** The few lines that sell a tier, most telling first, for cards with little room. */
    // keys-worker/src/mail.ts HIGHLIGHTS repeats these for the key email and thanks page: keep them in step.
    val highlights: List<String> get() = when (this) {
        FREE -> listOf("The matrix, calendar and notes", "Quado and voice notes", "Your calendar connected", "Sync your phone and computer", "Reminders, widgets and PDF basics")
        // Cards show the allowance line, then these from the second on: the first stands in for that line.
        PLUS -> listOf("Everything in Free", "Promises found in your notes", "Meeting memory and meeting notes", "Big tasks broken into steps", "Every calendar, the app lock and locked notes", "Every PDF tool, the scanner, 5 devices")
        // Cards show the allowance line, then these from the second on: the first stands in for that line.
        ULTRA -> listOf("Everything in Plus", "Plan my day around your events", "Deadlines worked back into steps", "A week check that says when a day is full", "Brain dump, the vault, 10 devices")
    }

    companion object {
        /**
         * True in a copy installed from Google Play (7.20.1; the phone sets it at start). Play's payments
         * rules allow only Play's checkout there, so help text names store prices and Settings, never the
         * website's prices or a web page to buy on.
         */
        var storeCopy: Boolean = false

        /** A paid plan's price as help text says it, for this copy. */
        fun priceWords(p: Plan): String =
            if (storeCopy) "${dollars(p.monthlyCents)} a month" else "${dollars(p.webMonthlyCents)} a month on our website, ${dollars(p.monthlyCents)} in app stores"

        /** The first plan that has [f]: what a feature is marked with ("Plus", "Ultra"). */
        fun firstWith(f: Feature): Plan = entries.firstOrNull { it.has(f) } ?: ULTRA

        /**
         * The promise every price is shown with. True of keys (a key simply runs out; nothing
         * renews behind anyone's back) and of store subscriptions (cancelled in the store).
         */
        const val PROMISE = "Cancel any time. No hidden fees. The price you see is exactly what you pay."

        /** Why the website is cheaper, said once and plainly. */
        const val WEB_WHY = "Cheaper on our website because no app store takes a cut."

        /** Days of Ultra a free trial gives, once per account and device, no card and no email. */
        const val TRIAL_DAYS = 14

        /** Off a website year for a verified student (school email code, keys-worker /v1/student). */
        const val STUDENT_PERCENT = 40

        fun fromKey(key: String?): Plan = entries.firstOrNull { it.key == key } ?: FREE

        /** $4, $43.20 — whole dollars without the cents, anything else with them. */
        fun dollars(cents: Int): String =
            if (cents % 100 == 0) "$${cents / 100}" else "$${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
    }
}
