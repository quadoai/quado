package com.quadrant.core.data

/**
 * How to use Quadrant, in one place for both machines.
 *
 * The guide used to live inside the phone's settings screen, which meant the desktop either
 * went without it or slowly grew a different one. Both read from here now: [phone] is the
 * text as written, [desktop] is the same item with the words a computer needs, and an item
 * whose desktop line is null (the home-screen widgets) is simply not shown there.
 */
object Guide {
    data class Item(val title: String, val phone: String, val desktop: String? = "")

    /** The plans in one paragraph, built from the numbers so it can't go stale. */
    private val PLANS_TEXT: String
        get() {
            fun price(p: Plan) = Plan.priceWords(p)
            return "Free is the whole planner, run by you, with no limit on tasks, events or notes: the matrix, the calendar with your phone's calendars and one calendar link, notes with Search, Quado, voice notes that Quado titles and sums up, reminders, the home screen widgets, backups and the everyday PDF tools. " +
                "Nothing you have made is ever taken away or hidden. Free also syncs your phone and your computer (${Plan.FREE.devices} devices), sealed so nobody else can read it. Plus (${price(Plan.PLUS)}) is Quado helping: it finds the promises in your notes, breaks big tasks into steps, brings back what was left open at your last meeting, learns how long your tasks really take, writes up meetings, lectures and journal notes, " +
                "and adds every PDF tool and the scanner, every calendar you use, the app lock and locked notes, sync on up to ${Plan.PLUS.devices} devices, Quado's memory, Quado setting the app up around you, every typeface and encrypted backups. Ultra (${price(Plan.ULTRA)}) is Quado planning for you: plan my day (Quado fits your tasks around your events), " +
                "deadlines worked back into steps, a week check that says when a day is full, brain dump (say everything, Quado files it), the vault, lock screen widgets, sync on up to ${Plan.ULTRA.devices} devices and through your own server. Try Ultra free for ${Plan.TRIAL_DAYS} days, no card needed. A year saves about a third${if (Plan.storeCopy) "" else ", and students get ${Plan.STUDENT_PERCENT}% off a year on our website"}. ${Plan.PROMISE}"
        }

    private val all: List<Item> = listOf(
        Item(
            "The matrix",
            "Every task lives in one of four boxes. Do first: urgent and important. Schedule: important but not urgent, so give it a date. Delegate: urgent but not important, so hand it off. Eliminate: neither, so let it go. The header flips to your to do list, a plain checklist that stays out of the matrix: add to dos there, and place any of them in a box when you're ready. A task Quado makes goes on the to do list unless you say how urgent it is, and waits in To sort above the boxes: tap a box's colour to place it.",
            desktop = "Every task lives in one of four boxes. Do first: urgent and important. Schedule: important but not urgent, so give it a date. Delegate: urgent but not important, so hand it off. Eliminate: neither, so let it go. The header flips to your to do list, a plain checklist that stays out of the matrix: add to dos there, and place any of them in a box when you're ready. A task Quado makes goes on the to do list unless you say how urgent it is, and waits in To sort above the boxes: tap a box's colour to place it.",
        ),
        Item(
            "Adding tasks",
            "Type in a box's Quick add field and press Enter and it drops straight into that box. Tap the + in the middle for the full editor: a colour, a due date and time, how long it should take, a reminder, and “Add to calendar” to keep a linked event in step with it.",
            desktop = "Type in a box's Quick add field and press Enter and it drops straight into that box. Click the + in the middle for the full editor: a colour, a due date and time, how long it should take, a reminder, and “Add to calendar” to keep a linked event in step with it.",
        ),
        Item(
            "Gestures",
            "Tap the circle to complete a task. Swipe a task right (or tap it) to edit, swipe it left to delete, and press and hold to carry it into another box. Swipe anywhere else to move between the tabs.",
            desktop = "Click a task's circle to finish it. Click the task itself to open it, and the ⋯ beside it moves it to another box, puts it off, or deletes it. Notes are dragged into the order you want.",
        ),
        Item(
            "Asking Quado",
            "Say it the way you would out loud, like “dentist Thursday at 4 for an hour”, “note: gift ideas”, “gym Monday and Thursday at 7am”. Quado adds it straight away and every row it adds has an Undo. It follows the conversation too: after it makes something you can say “put that on the calendar as well”, “actually make it 8pm”, or “scrap that”, and it knows what you mean. Press and hold any task, event or note and pick Ask Quado to talk about just that one: “pin it”, “rename it”, “move it to Friday”, “add eggs to it”, “what's in it?”. A request with several things in it becomes several things. It runs on this phone; nothing you type reaches the network.",
            desktop = "Say it the way you would out loud, like “dentist Thursday at 4 for an hour”, “note: gift ideas”, “gym Monday and Thursday at 7am”. Quado adds it straight away and every row it adds has an Undo. It follows the conversation too: after it makes something you can say “put that on the calendar as well”, “actually make it 8pm”, or “scrap that”, and it knows what you mean. Right click any task, event or note and pick Ask Quado to talk about just that one: “pin it”, “rename it”, “move it to Friday”, “add eggs to it”, “what's in it?”. A request with several things in it becomes several things. It runs on this computer; nothing you type reaches the network.",
        ),
        Item(
            "Schedule it",
            "Coming from another app, or starting a new term? Tap Schedule it over Quado's box and type or paste everything you have coming up, one thing per line, or tap Speak it and just say it all: Quado sorts what you said into the list under Events, Tasks and Notes. Days can be headings (“Monday:”, “Every Tuesday”) and the lines under one take its day; a “Notes:” heading makes the lines under it notes. Quado reads it all and shows what it made: untick anything wrong, or tap it to change the words. Import brings in tasks, calendar files and notes from other apps right there, and Export saves the list. Nothing goes in until you add it, and each thing then has its own Undo. A long list typed in Quado's box, sent from Make a list or pasted into quick capture goes the same way.",
            desktop = "Coming from another app, or starting a new term? Click Schedule it over Quado's box and type or paste everything you have coming up, one thing per line. Pasted a paragraph instead? Sort into a list puts it in lines under Events, Tasks and Notes. Days can be headings (“Monday:”, “Every Tuesday”) and the lines under one take its day; a “Notes:” heading makes the lines under it notes. Quado reads it all and shows what it made: untick anything wrong, or click it to change the words. Import brings in tasks, calendar files and notes from other apps right there, and Export saves the list. Nothing goes in until you add it, and each thing then has its own Undo. A long list typed in Quado's box or sent from Make a list goes the same way.",
        ),
        Item("Quado's memory", "Chats, over Quado's box, keeps every conversation and everything you have asked, ready to send again or edit. Editing a request replaces what the first one added. Under each of your messages are Copy and Edit. Settings → Content → Quado holds what it knows about you, which it reads before answering, and the button that clears its cache."),
        Item("Calendar views", "Agenda is the scrolling day list. Stacked shows a month with event bars in each day. Compact is a month of dots with the chosen day underneath. Detailed is a week on a time grid. Tap an empty hour to add there. All of them go 50 years either way; tap “Select a date” to leap. Import or export .ics from the header, repeating series included."),
        Item("Repeats and putting things off", "An event can repeat every few weeks, on chosen days, until a date or for a number of times. Deleting one occurrence asks whether you mean just that one, this and everything after, some of them, or the whole series. Anything overdue can be delayed to a day and time without losing its place in a series."),
        Item(
            "Holiday calendars",
            "Settings → Content → Holiday calendars carries about 35, grouped by faith and by country: the Christian and Orthodox years, the Islamic year from the Hijri calendar, the Jewish year from the Hebrew one, Hindu, Sikh and Buddhist festivals, and the public holidays of thirty countries. All of it is worked out on this phone, and nothing is downloaded.",
            desktop = "Settings → Content → Holiday calendars carries about 35, grouped by faith and by country: the Christian and Orthodox years, the Islamic year from the Hijri calendar, the Jewish year from the Hebrew one, Hindu, Sikh and Buddhist festivals, and the public holidays of thirty countries. All of it is worked out on this computer, and nothing is downloaded.",
        ),
        Item(
            "Notes",
            "Tap a note to open it; press and hold to drag it into the order you want, or hold and release for pin, colour and delete. The editor's Add button takes images, PDFs, a scan or a drawing you make with your finger. Checklist lines tick off in read mode. Change the layout from the view menu: List, Compact, Detailed, Stacked or Boxes.",
            desktop = "Click a note to open it; press and hold to drag it into the order you want, or hold and release for pin, colour and delete. The editor's Add button takes images, PDFs, a scan or a drawing you make with your finger. Checklist lines tick off in read mode. Change the layout from the view menu: List, Compact, Detailed, Stacked or Boxes.",
        ),
        Item(
            "Pictures in a note",
            "A picture carries its own size (‹ and › on the picture make it a corner thumbnail, a band, or the full width of the page) and a line underneath in your words: tap the caption to write it. Tap the picture itself to see it full size. While you are writing, the pictures sit in a band of their own so the text always has room; the note's own words scroll inside the page.",
            desktop = "A picture carries its own size (‹ and › on the picture make it a corner thumbnail, a band, or the full width of the page) and a line underneath in your words: click the caption to write it. Click the picture itself to see it full size. While you are writing, the pictures sit in a band of their own so the text always has room; the note's own words scroll inside the page.",
        ),
        Item(
            "Folders",
            "The Folders chip opens onto every folder you have, with how many notes and files are in each; make one there and it exists straight away, empty, and stays until you delete it. The ⋯ beside a folder renames or deletes it. Renaming takes everything inside along; deleting keeps what was inside, just outside any folder. A folder holds files as well as notes. “Add a file” puts a PDF, a photograph or a spreadsheet in the folder itself, with nothing written around it. Select notes with the tick button to file several at once.",
            desktop = "The sidebar lists every folder with how much is in each; “New folder” makes one that exists straight away, empty, and stays. The ⋯ beside a folder renames or deletes it. Renaming takes everything inside along; deleting keeps what was inside, just outside any folder. A folder holds files as well as notes. “Add a file” puts a PDF, a picture or a spreadsheet in the folder itself, with nothing written around it.",
        ),
        Item(
            "Writing typeface",
            "Settings → Look sets the face for the whole app (including OG, the plain one the phone came with) and Settings → Notes can give notes a different one, Mono and Serif included, for when writing and reading want something other than the chips and buttons.",
            desktop = "Settings → Look sets the face for the whole app (including OG, the plain one the computer came with) and Settings → Notes can give notes a different one, Mono and Serif included, for when writing and reading want something other than the chips and buttons.",
        ),
        Item("Locking the app", "Settings → Privacy → Biometric unlock (Plus) asks for your fingerprint, face or the phone's PIN before Quado shows anything, and again after it has been in the background a while. To lock a single note instead, see Locked notes.", desktop = "Settings → Locking it (Plus) asks for a password when Quado opens. The password is never stored. To lock a single note instead, see Locked notes."),
        Item("Locked notes", "Open a note, then ⋮ → Lock this note (Plus). Your fingerprint or screen lock, or a passcode of its own, opens it; its words and files are encrypted until then. A passcode lock also opens on your computer. Nobody can reset a forgotten passcode.", desktop = "Open a note, then ⋮ → Lock this note (Plus). A passcode of its own, or this computer's Quado password, opens it; its words and files are encrypted until then. A passcode lock also opens on your phone. Nobody can reset a forgotten passcode."),
        Item("Finding things", "The Search bar at the top of Notes searches every note at once and filters by #tag, folder, attachments or checklists, sorts them, and keeps a search you come back to as a chip. Notes you delete wait in the trash for as long as Settings says before they go for good."),
        Item(
            "Focus timer",
            "The timer in the Matrix header starts a focus session on a task or on nothing in particular. Pick a length, or Custom for any number of minutes from 1 to 240. It keeps running if you leave the app, chimes when it is done, and counts towards the figures in Settings → Performance.",
            desktop = "Focus in the Matrix header runs a session on a task or on nothing in particular. Pick a length, or Custom for any number of minutes from 1 to 240. It keeps going while you work elsewhere, chimes when it is done, and counts towards the figures in Settings → Performance.",
        ),
        Item(
            "Sounds",
            "Short tones mark what you do: adding, finishing, deleting, undoing, the timer. Settings → Alerts → Sounds turns them off. They play on the media volume, so that is the one to turn up.",
            desktop = "Short tones mark what you do: adding, finishing, deleting, undoing, the timer. Settings → Quado → Sounds turns them off.",
        ),
        Item(
            "Auto Brief",
            "One quiet notification with your day in rows: each event at its time, what's late, what's due, deadlines close by and today's habits, each with its box's colour. Settings → Notifications & sounds → Auto Brief picks the time and the days (every day, weekdays, weekends or your own), adds the week ahead to the first one, shows today's and sends it with Show me now. Open it out for Open today and Brief me.",
            desktop = "One notification with your day in rows: each event at its time, what's late, what's due and today's habits. Settings → Notifications & sounds → Auto Brief picks the time and the days and adds the week ahead to the first one; Show me now sends today's. It comes while Quado is open on this computer.",
        ),
        Item(
            "Making it yours",
            "Settings → Look sets the theme, the accent, the size of everything and how much it moves. Black and white and Black and silver are true black and draw in their own ink, so the accent rests while they're on. The bottom bar is yours to arrange: choose which tabs are in it and what order they come in. Settings is one swipe past either end of the bar, so you can swipe straight between the rest.",
            desktop = "Settings → Look sets the theme, the accent, the typeface, the size of everything and how much it moves. Black and white and Black and silver are true black and draw in their own ink, so the accent rests while they're on. The sidebar is the same order as the phone's bottom bar, so one head holds both.",
        ),
        Item("Widgets", "Widgets are on every plan. Long press your home screen → Widgets → Quado. Matrix: tick, edit or remove tasks and add to any box. Calendar: switch between all four views, step months, tap a day, add events. Notes: read, open or jot a new one. Quado: ask it something without opening the app. To do list, Today, Capture (one line, typed or spoken) and Scan (the camera straight to a PDF) are there too. Each widget says what your last request from it did, with the time, so you know it worked. They wear the app's font and the Quado outline.", desktop = null),
        Item(
            "Invitations and calendar files",
            "Open a calendar file (an .ics, like the one a dentist or a colleague emails) and choose Quado, or share it to Quado. Quado opens on your calendar, shows what's in it, and adds it with Undo. Opening the same invitation again changes nothing, and a new one for the same appointment moves it. Who sent it goes in the event's notes; the guest list stays in the email. Settings → Calendar → Explain invitations before adding them turns the question off.",
            desktop = "Open a calendar file (an .ics from an email) with Quado, or double click one once Quado is the app for them. Quado comes forward, shows what's in it, and adds it with Undo. Opening the same invitation again changes nothing, and a new one for the same appointment moves it. Who sent it goes in the event's notes; the guest list stays in the email. Settings → Calendar → Explain invitations before adding them turns the question off.",
        ),
        Item("Quick Settings tiles", "Quado has four tiles for the pull down shade: Ask Quado, Quado listens, Quick capture and Quick scan. Each opens a small sheet over whatever is on screen, straight away: Quado listens opens Quado's sheet with the microphone on, Quick capture takes a task, an event or a note, Quick scan opens the camera. Pull the shade all the way down, tap the pencil to edit your tiles, and drag in the ones you want. Settings → Appearance switches between the Quado Tile Look and the Simple Tile Look. On a locked phone a tile asks you to unlock first.", desktop = null),
        Item("Recordings in and out", "Notes → ⋯ → Import or export. Import a recording takes an audio file from anywhere (MP3, M4A, WAV, OGG and more); Quado listens to it on this phone and writes it up as a voice note, titled from what was said, with the recording kept. Export recordings saves every voice note's recording into one zip file. In a note, the ⋯ beside a recording shares it or saves a copy.", desktop = null),
        Item(
            "On your computer",
            "Quado runs on Windows, Mac and Linux too, from the Quado page, and one key covers both, so nothing is paid twice. To link them: " + SyncSteps.phone.joinToString(" ") { "${it.first}. ${it.second}" },
            desktop = "Quado runs on your phone too (Android, from Google Play) and one key covers both, so nothing is paid twice. To link them: " + SyncSteps.desktop.joinToString(" ") { "${it.first}. ${it.second}" },
        ),
        Item(
            "Plans and keys",
            PLANS_TEXT + (if (Plan.storeCopy) " Plans are bought in Settings → Plan through Google Play, and a key you already have is pasted there too." else " Keys are bought on a web page and pasted into Settings → Plan, or opened from a file if one arrived by email.") + " Type it in once and your plan follows every device you link, with no sign up and no password.",
            desktop = PLANS_TEXT + " Keys are bought on a web page and typed into Settings → Plan. Type it in once and your plan follows every device you link, with no sign up and no password.",
        ),
        Item(
            "Privacy",
            "Nothing leaves this phone unless you set up sync yourself, and then it goes between your own devices. (The one exception is yours to choose: if you let the phone's speech service turn your speech into words, that service may send the sound away. It is off unless you switch it on in Settings → Quado.) There is no sign up, no analytics and no advertising; Quado and whoever makes it never see your notes or your name. Used on one device with no plan, Quado never contacts us; with a plan or linked devices our server sees only a scrambled account code and what was paid for. Quado answers here, on this hardware, with no connection at all.",
            desktop = "Nothing leaves this computer unless you set up sync yourself, and then it goes between your own devices. There is no sign up, no analytics and no advertising; Quado and whoever makes it never see your notes or your name. Used on one device with no plan, Quado never contacts us; with a plan or linked devices our server sees only a scrambled account code and what was paid for. Quado answers here, on this hardware, with no connection at all.",
        ),
        Item(
            "Your data",
            "Everything is on this phone. Settings → Data backs it up to a file (with a password if you want one) and restores it, keeping a copy of what was there first. Delete everything clears tasks, events, notes and your chats with Quado while leaving your settings alone. There is a desktop version that reads the same backups.",
            desktop = "Everything is on this computer. Settings → Data backs it up to a file (with a password if you want one) and restores it, keeping a copy of what was there first. Delete everything clears tasks, events, notes and your chats with Quado while leaving your settings alone. The phone reads the same backups.",
        ),
    )

    /** The guide as this machine should read it. */
    fun forPhone(): List<Pair<String, String>> = all.map { it.title to it.phone }

    fun forDesktop(): List<Pair<String, String>> = all.mapNotNull { item ->
        val text = if (item.desktop.isNullOrBlank()) (if (item.desktop == null) null else item.phone) else item.desktop
        text?.let { item.title to it }
    }
}

/**
 * Linking a phone and a computer, as numbered steps — the walkthrough on the Sync page of both
 * apps and in the guide. Devices join by the User ID and the sync passcode the app made up
 * (`core.sync.Identity`). Each side is written from where the person is.
 */
object SyncSteps {
    // 2026-11-28: linking is a QR code, and linking switches sync on for both (WiFi sync retired).
    val phone: List<Pair<Int, String>> = listOf(
        1 to "Install Quado on your computer or your other phone.",
        2 to "On this phone, open Settings, Sync and tap Link a device.",
        3 to "Scan the code the other device shows, or show one for it to scan.",
        4 to "Confirm on both. Sync switches on by itself and your things move across.",
    )
    val desktop: List<Pair<Int, String>> = listOf(
        1 to "Install Quado on your phone or your other computer.",
        2 to "On this computer, open Settings, Sync and click Show a code.",
        3 to "On the phone, open Settings, Sync, Link a device and scan it.",
        4 to "Allow it here. Sync switches on by itself and your things move across.",
    )
}

