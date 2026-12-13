package com.quadrant.core.data

/**
 * What changed, in the person's words (7.5.7, the user's screenshot of another app's "What's New"
 * sheet: "Add this feature in"). After an update both apps show the releases since the one the
 * person last saw ([Settings.seenVersion]) in a sheet with Got it and View changelog; the full list
 * is also in Settings → Help & about. Newest first. **Add the release here every time one ships**:
 * [current] is the first entry, and that is what the apps compare against.
 *
 * Points are short and plain, written for someone using the app, never about the code. No dashes.
 */
object WhatsNew {
    class Release(val version: String, val name: String, val points: List<String>)

    val releases: List<Release> = listOf(
        Release(
            "7.21.3", "Easy moves",
            listOf(
                "Step by step guides for moving in from Todoist, TickTick, Google Tasks, Microsoft To Do, Apple Reminders, Notion, Evernote, Google Keep, Obsidian, Google Calendar, Outlook, Apple Calendar or a paper planner. Find them on the Moving in slide and in Settings, Bring things in.",
            ),
        ),
        Release(
            "7.21.2", "Moving in",
            listOf(
                "Coming from another app? Right after your name, Quado offers to bring in your tasks, notes and calendar, or to take your week as you explain it.",
                "Every reply from Quado has a Report button, if one ever seems wrong.",
                "A plan key now belongs to the account that first uses it, so it keeps working only on your own linked devices.",
            ),
        ),
        Release(
            "7.21.1", "Clearer boxes",
            listOf(
                "Tell Quado \u201cimportant but not urgent\u201d, \u201curgent but not important\u201d or \u201cneither\u201d and the task lands in the right box, with those words kept out of its name.",
                "\u201cAdd a habit to read every day\u201d always makes a habit, even right after you add an event.",
            ),
        ),
        Release(
            "7.21.0", "Kind by design",
            listOf(
                "Goals, from the year down to the week. Link tasks to them and see how far along each is. Find them next to Habits, or tell Quado \u201cmy goal this quarter is to ship my portfolio\u201d.",
                "No more red overdue counts. Once a day the Matrix asks whether to carry what's still open over to today.",
                "Rough day? Say \u201ctake it easy today\u201d or tap Easy day: your Brief keeps to three things and habit streaks pause instead of breaking.",
                "Focus counts every minute, even when you stop early. Ultra adds a focus buddy that checks in halfway and asks for the next small step.",
                "Plus learns your real pace: how long your tasks take against what you planned. Ultra's Brief notices a goal nothing this week moves, and Plan my day puts goal tasks first.",
                "Quado's tools are grouped by what they're for, and you can delete your Quado account from Settings, Sync, or on quadoai.com/delete.",
            ),
        ),
        Release(
            "7.20.0", "Quado remembers",
            listOf(
                "Meeting memory: before a meeting or class, Up next brings back what was left open last time, and your new notes start with it. With Plus.",
                "No limit on any plan: Free holds as many tasks, events and notes as you like.",
                "Plus is Quado helping: promises found in your notes, big tasks broken into steps, meeting memory, the app lock and locked notes, every calendar. Ultra is Quado planning for you: plan my day, deadlines worked back into steps, and a week check that says when a day is full.",
                "Turning the app lock on or off always checks it's you first.",
                "Over a hundred fixes from a full check of the app: sync, calendars, reminders, notes, widgets and Quado's reading.",
            ),
        ),
        Release(
            "7.19.0", "Your calendars, connected",
            listOf(
                "Connect your calendars: on your phone, the Google, Outlook or Samsung calendars it already has; on any device, a private calendar link. Their events show beside yours. Settings, Calendar, Connected calendars.",
                "Up next: five minutes before each meeting or class, Quado taps you with what it is, where, and a Take notes button. It knows when your calendar changes, even while Quado is closed.",
                "Tap a connected event for Take notes, which starts a note named after it, or Join when it has a video call.",
                "An event reminder on your phone now has Take notes too, straight into lecture and meeting notes.",
                "Connected calendars are read on your device, straight from your calendar to you, never through us, and Quado never changes them.",
            ),
        ),
        Release(
            "7.18.3", "Smoother everywhere",
            listOf(
                "Auto Brief's picture is redrawn in Quado's own colours: your four boxes with what to do first in each, the date, and your events, with the whole brief written out underneath.",
                "Back on any tab takes you to your first tab, and only leaves Quado from there.",
                "Remind me to do something in 10 minutes now reminds you in 10 minutes, and a reminder for something new never changes something else.",
                "Long names keep their words, a brief about tomorrow opens tomorrow, and every brief arrives even when two share a time.",
                "Notes keeps its tools in one row once you have notes, and Settings, onboarding and the matrix are tidier.",
            ),
        ),
        Release(
            "7.18.2", "Briefs on your schedule",
            listOf(
                "Add more briefs beside the morning one, each at its own time and on its own days: an evening look at tomorrow, the week ahead on Sundays, or a second check in at lunch. Settings, Auto Brief, More briefs.",
            ),
        ),
        Release(
            "7.18.1", "Find anything, see your day",
            listOf(
                "Search now finds tasks, events and files too, PDFs included, and the whole page scrolls from anywhere on it.",
                "Auto Brief names the things that matter: what to start with, when you're free, and what's due by name. The day comes as a picture of your schedule.",
                "Take a photo in Scan works again: Quado asks for the camera the first time.",
                "Quado's splash builds the gem piece by piece as it opens.",
            ),
        ),
        Release(
            "7.18.0", "Quado in motion",
            listOf(
                "A new Stone theme: ink on warm stone with a clay accent, by day and by night. Pick it in Settings, Look.",
                "Checking something off feels like ticking it with a pen: the tick writes itself in, and the phone gives a soft tap.",
                "In the matrix, flick a task toward a box and it flies there and settles.",
                "Quado opens straight from its splash, with no blank page in between.",
                "The welcome pages have a few of Quado's own things drifting in around the title.",
            ),
        ),
        Release(
            "7.17.0", "Quado's own model",
            listOf(
                "Quado now thinks with its own model, trained on how people talk to a planner, the same one on every phone and computer.",
                "On computers it comes with the app, so nothing else needs installing for Quado to understand loose wording.",
                "Saying how something is now changes it: “call mom is urgent”, “the flights are booked”, “dentist moved to Monday at 9”.",
                "“Get rid of”, “bin” and “take it off my calendar” remove the thing you name, never something else.",
                "“New note Recipes to try” and lists like “make a shopping list: oats, coffee” become one note.",
            ),
        ),
        Release(
            "7.16.1", "Sync that never waits",
            listOf(
                "Something added from Add to Quado, over another app, now syncs within seconds instead of waiting for Quado to be opened.",
                "Sync keeps its 5 second pace on battery saver too.",
            ),
        ),
        Release(
            "7.16.0", "Found for you",
            listOf(
                "Found for you: let Quado read your notifications on the phone, or your mail on the computer, and it offers the appointments, bookings and deadlines it finds. Nothing is added without your yes, and nothing leaves the device.",
                "Linked devices now keep up within about 5 seconds while Quado is open.",
                "Split view has its own button on the computer, with shortcuts: Ctrl Alt 1 to 4, and Ctrl Alt Down for top and bottom.",
                "The task board fills the window, each column as tall as its tasks, with a + on every column and Done folded away.",
                "Quado reopens the tabs and split you left, and the sidebar shows when it last synced.",
                "Lighter on modest computers and phones: less motion to start with and no model loaded unasked.",
            ),
        ),
        Release(
            "7.15.0", "Sync you can watch, endless ink",
            listOf(
                "Linked devices keep up within about 30 seconds while Quado is open, and the phone checks the moment you open it.",
                "A device that was unlinked can link again with a QR code. Before, it stayed refused however often it linked.",
                "An edit made while a sync is on its way is kept, and two syncs never run at once.",
                "Ink pages and drawings go on forever: move anywhere, zoom from 10% to 400%, and pick a paper: blank, lined, wide lined, squares, graph, dots, isometric, Cornell or music.",
                "The computer starts at a size that suits its screen, and the matrix is calmer: one quiet Add a task line per box.",
                "Fewer settings: \"Using Quado for\" and \"Where the sections sit\" are gone.",
            ),
        ),
        Release(
            "7.14.1", "Settings on the computer, simpler too",
            listOf(
                "The computer's Settings pages now match the phone: what you change most up top, the rest folded under a line that says what's inside.",
                "Account opens on your plan. Look keeps theme, accent, typeface and size up front; the holiday calendars and helpers fold away.",
            ),
        ),
        Release(
            "7.14.0", "Settings, simpler",
            listOf(
                "Sync is one switch now, with your devices and a sync PIN right under it. Everything else waits under More options.",
                "Add a sync PIN: digits by default, letters if you like. A new device asks for it when you type your codes.",
                "Every Settings page puts what you change most at the top and folds the rest away, named so you know what's inside.",
                "Sync over WiFi is gone. Linked devices keep each other in step through Quado, sealed so only they can read it.",
                "Restore a purchase now sits on Account, next to your plan.",
            ),
        ),
        Release(
            "7.13.1", "Linking now syncs",
            listOf(
                "Linking a device switches sync on for both, and your things move across at once.",
                "Linked devices check for each other's changes every couple of minutes while Quado is open.",
            ),
        ),
        Release(
            "7.13.0", "Link your devices, safely",
            listOf(
                "Scan a code right inside Quado to link a phone. Your fingerprint, face or PIN confirms it's you first.",
                "Pick what a new device brings in: everything, just some kinds, or a fresh start. What's already there can join or stay put.",
                "Set a sync password: without it, nobody can take over your account with the codes alone.",
                "Settings, Sync, Linked devices shows every device on your account, and unlinks the ones you don't use.",
            ),
        ),
        Release(
            "7.12.0", "Quado everywhere, less clutter",
            listOf(
                "Select words in any app and pick Add to Quado: it's filed straight away, with the day and time read, and an Undo.",
                "Four quick settings tiles that matter: Ask Quado, Quado listens, Quick capture and Quick scan.",
                "On the computer, one clean layout, and the graph view and flashcards are gone so the rest stays sharp.",
                "When your day changes, Plan my day again moves what clashes.",
            ),
        ),
        Release(
            "7.11.0", "Fairer plans",
            listOf(
                "Free now syncs your phone and your computer, and holds 150 tasks, events and notes to start, topped up to 75 every 14 days.",
                "Plus has no limit now, and syncs up to 5 devices. Ultra syncs up to 10.",
                "Try Ultra free for 14 days. No card, nothing to cancel.",
                "Students get 40% off a year: verify with your school email in Settings, Plan.",
                "Lower prices, in whole dollars, and a year now saves a third.",
            ),
        ),
        Release(
            "7.10.1", "Calmer and steadier",
            listOf(
                "Quado's page is plain now, without the big logo behind it.",
                "The helpers ask less: a task you handed off or broke into steps stops coming back, and a promise you added is never offered twice.",
                "\u201cDelete the list\u201d removes just that list again.",
            ),
        ),
        Release(
            "7.10.0", "Helpers",
            listOf(
                "Quado notices when a task keeps getting pushed back and offers to break it into steps, hand it off or let it go.",
                "A heads up when a day is already full, with a quick way to move the new thing to a lighter day.",
                "Say \u201cplan it out\u201d and a big task with a deadline becomes steps spread over the days before it.",
                "Promises: things you said you'd do in your notes can become tasks with one tap.",
                "Every helper can be switched off in Settings, Quado, Helpers.",
                "A calmer look: softer corners, a floating bottom bar and lighter boxes.",
            ),
        ),
        Release(
            "7.9.1", "Small fixes",
            listOf(
                "Joining another device's account now brings your plan with you.",
                "Linking by QR code only says it worked when it really did.",
            ),
        ),
        Release(
            "7.9.0", "Your devices, together",
            listOf(
                "Link a phone and a computer with a QR code: one shows the code, the other opens it, and both share your plan and your things. No email and no password.",
                "Buy Plus or Ultra inside the app and it follows you to every device you link. A key you bought on the website joins too.",
                "New phone? Restore a purchase with the email on your receipt.",
                "Plus can sync from anywhere now: Settings, Sync, Sync from anywhere. Everything is sealed on your devices first, so we can't read it.",
                "The Do first corner of the logo now sits in line with the other three.",
            ),
        ),
        Release(
            "7.8.1", "A new mark",
            listOf(
                "Quado has a new logo: a spruce emerald, cut and lit like a real stone, with the Do first corner lifted out in coral. It's on the app icon, the window and the tray.",
            ),
        ),
        Release(
            "7.8.0", "Evergreen",
            listOf(
                "Quado has its own colours now: warm white and spruce by day, a deep spruce night in dark mode. The four boxes are coloured by what they mean: warm for urgent, cool for not, strong for important. A new icon to match.",
                "Quado understands more: \u201ccan you move it to Friday?\u201d moves it, \u201cBuy milk is done\u201d ticks it off, \u201cDec 3 in the morning\u201d is the 3rd at 9, and \u201cadd coffee with Lena to my calendar\u201d keeps the name tidy.",
                "Quado never deletes everything at once, says plainly that alarms belong to your phone's clock, and tells you when the thing you want to cancel isn't there.",
                "On the computer: Settings, Connections, Your browser lets the Quado extension add to Quado from any page. It talks only to Quado on your computer.",
            ),
        ),
        Release(
            "7.7.9", "Ready for iPhone",
            listOf(
                "Quado was rebuilt on the inside so the same app can come to iPhone and Mac. Nothing should look different.",
                "Backups and locked notes made on any earlier version still open.",
            ),
        ),
        Release(
            "7.7.8", "Side by side, and ink in every note",
            listOf(
                "On the computer, show two, three or four tabs at once: side by side, top and bottom, one and two, or in quarters, from the layout button beside the tabs. Right click a tab to show it beside the one you're in.",
                "Write by hand inside any note: ⋯ → Add an ink page puts a page of paper under the typed words. Ink pages also have their own place in Notes.",
                "The sidebar is sorted into Plan, Notes, Study, Quado and Tools, each folding away, and Home groups what to start the same way. Plugins are grouped too.",
                "Everything on the computer is a little smaller and calmer.",
                "Black ink and the highlighter now show on dark paper.",
            ),
        ),
        Release(
            "7.7.7", "A desk for your notes, and Claude",
            listOf(
                "On the computer, Quado is a workspace now: a sidebar of pages and spaces, tabs along the top, a Home page, and every note a page of its own. Prefer the look of Windows? Settings → Appearance → Layout has a Windows layout, and Classic is still there.",
                "Notes link up: type [[ to link another note. Each note shows what links to it, what mentions it, its outline and its tags. There's a graph of all your notes, daily notes with Ctrl D, properties at the top of a note, and a command palette on Ctrl P.",
                "Ink pages: write and draw with a pen, a finger or the mouse on blank, lined, squared or dotted paper, then turn the writing into text.",
                "Flashcards: write Question :: Answer in any note and study them on a schedule.",
                "A task board: your boxes as columns, cards you drag from one to another.",
                "Connect Claude on your computer and ask it to put things into Quado or read your notes. Off until you turn it on.",
                "Chats are named for what they're about. They were all being called the same thing.",
                "Quado understands “in 20 minutes” and “in an hour”, “nudge me”, and plain colours like “make the accent blue”.",
                "Typing fast in Schedule it no longer puts letters on the line above.",
            ),
        ),
        Release(
            "7.7.6", "Auto Brief, two new themes, a Quado that thinks",
            listOf(
                "Auto Brief: your day as rows in one quiet notification, each event at its time and each task with its box's colour. Pick the time and the days, and get the week ahead on the first one. Settings → Notifications & sounds shows today's and sends it with Show me now.",
                "Notifications are tidier: open one out for When, Where, Steps and Note on their own lines. Habits have Done for today, and Android's settings list them under Reminders, Briefs and Focus.",
                "Two new themes: Black and white, and Black and silver. Both are true black, so there's no accent to pick while they're on.",
                "Quado puts names right when you do: “it's called School, not School Hand” or “the name should be School” renames it instead of making something new. “Thursday, not Friday” moves it.",
                "When a name looks wrong, Quado's own model thinks it over, using only your words. Schedule it does the same for every row.",
                "“School Monday to Thursday” in Schedule it is School every Monday to Thursday, and “… 3pm hand in homework Friday” is an event and a task.",
                "Chats are named in a few words, from what you asked.",
                "Share a file from its long press menu, and a renamed PDF goes out under its new name.",
                "Changing the notes or calendar view no longer makes the page jump.",
            ),
        ),
        Release(
            "7.7.5", "The sounds you know",
            listOf(
                "The sounds are back to the soft taps from before 7.7.2.",
            ),
        ),
        Release(
            "7.7.3", "Calm sounds, longer briefs",
            listOf(
                "New sounds, made from real recordings.",
                "The brief at the top of Quado's page has Today, Week and Month, all in the same box.",
                "Ask “brief me on my week” or “how does my month look?” for the whole stretch: what's on, what's due, deadlines and your free time.",
            ),
        ),
        Release(
            "7.7.2", "Monday through Thursday",
            listOf(
                "“Monday to Thursday”, “Tue through Fri” and “from Monday until Wednesday” mean every day in between. “Monday and Thursday” is still just those two.",
                "Said the same thing a different way? Quado gives the same result: checked against 45,000 wordings of 10,000 requests.",
                "“For 8 weeks” on something every day or every weekday now lasts the full 8 weeks.",
                "A day said first works for to dos too: “On Wednesday I have to book a haircut”.",
                "Lighter sounds: higher, shorter taps with no thud underneath.",
                "Speaking into Schedule it twice adds to the same Events, Tasks and Notes headings.",
            ),
        ),
        Release(
            "7.7.1", "Say your schedule",
            listOf(
                "Schedule it listens: tap Speak it, say everything in any order, and Quado sorts it into a list under Events, Tasks and Notes for you to check.",
                "The list looks like a list: a row for each line with its bullet beside it, and headings for days.",
                "Past asks is now Chats, the same name as the panel it opens. Ask Quado to “open my chats” too.",
                "Quado reads “every Tuesday and Thursday I have lab” as one repeating event, and “this week, on Wednesday” as that Wednesday.",
            ),
        ),
        Release(
            "7.7.0", "Schedule it",
            listOf(
                "Bring your whole schedule in one go: tap Schedule it over Quado's box and type or paste everything, one thing per line.",
                "Quado sorts it into tasks, events and notes, and you check every one before it goes in. Import and Export sit right there.",
                "A long list typed to Quado, sent from Make a list or pasted into quick capture is checked over the same way.",
                "Over Quado's box now: Schedule it, Chats and Voice, so the box gets the whole width.",
                "One bottom bar: Settings is a swipe past either end, so the tabs are always one swipe apart.",
            ),
        ),
        Release(
            "7.6.11", "Ready for the stores",
            listOf(
                "Built for Android 16, as Google Play now asks of every new app.",
                "The computer versions have their own icon and update in place on Windows.",
            ),
        ),
        Release(
            "7.6.10", "Lighter on your battery",
            listOf(
                "Quado rests when it's out of sight: timers, WiFi sync and animations pause until you come back.",
                "Saves only touch what changed, so the app and its widgets stay quick with long lists.",
                "Switching calendar views keeps the day you picked, and the Today button is right after midnight.",
                "Quado finds things in your notes, says what to work on first, ticks habits when you say you've done them, and puts common typos right.",
                "Syncing over WiFi from the phone works again.",
            ),
        ),
        Release(
            "7.6.9", "Everything keeps up",
            listOf(
                "The agenda's row of dates follows you as you scroll, past the end of the month and beyond, with the mark under the day you're on.",
                "Swiping to another month or week moves the picked day with you, so a new event starts on the day you're looking at.",
                "A task and its calendar event stay matched: moving, delaying or editing either one keeps the other's notes, colour, reminder and all day setting.",
                "Chats can be renamed.",
            ),
        ),
        Release(
            "7.6.8", "Always know what's picked",
            listOf(
                "A small mark sits under whatever is picked, everywhere you choose between options, and slides to your new choice.",
                "Your plan no longer shows the name a key was made out to.",
            ),
        ),
        Release(
            "7.6.7", "Passwords on PDFs, softer sounds",
            listOf(
                "Hold a PDF in Files to add a password or take it off. A PDF with a password shows nothing until it's typed.",
                "Your templates sit above Quado's box, ready to use, in place of made up examples.",
                "Sounds are softer, a quiet wooden tap instead of a bell.",
                "The morning summary is on from the start.",
                "Your usual reminder is simply none, at the time, or a custom length.",
            ),
        ),
        Release(
            "7.6.6", "Chats with Quado",
            listOf(
                "Every chat with Quado is kept on your device. Open the side panel to go back to one, or search them all.",
                "New chat sits at the top left, and starts with a wave of light rising up the screen.",
                "Try asking is now one slim row above the box, so the page is calmer.",
                "Answers start at the top of the screen, so long ones read from the beginning.",
                "Tips come in groups: adding things, changing things, planning and the app.",
            ),
        ),
        Release(
            "7.6.5", "Simpler days and times",
            listOf(
                "When is it due? Pick a date, or no date. What time? Any time, all day, or pick a time.",
                "A task can be all day, and shows as all day on the calendar too.",
                "Bars show they slide: a grip on the highlight, a little nudge the first times, and you can drag it.",
                "Bars that scroll show an arrow at the edge, and long lists open from a row instead.",
            ),
        ),
        Release(
            "7.6.4", "Quado shows you how",
            listOf(
                "Quado's page plays a short film of what it can do, the same one as in Meet Quado.",
                "Ask for “tips” and pick one from the list: a film shows that tip in action.",
            ),
        ),
        Release(
            "7.6.3", "Quado understands you better",
            listOf(
                "Hand Quado a task, event or note and change it any way you'd say it: “change the duration to 5 hours” changes it, never makes a new task.",
                "Two changes in one go, longer or shorter, and taking things off: “move it to Monday and remind me an hour before”, “make it 30 minutes longer”, “no reminder”.",
                "When Quado names a task, event or note in a reply, it shows as its @ chip.",
                "A tip at the top of Quado: type “tips” or “help” for tips and tricks.",
                "Past asks lives at the bottom left of Quado only, not in its tools as well.",
                "Settings has Copy key, so your product key is easy to back up.",
            ),
        ),
        Release(
            "7.6.2", "Small fixes",
            listOf(
                "The ready light under Quado's box no longer sticks on getting ready, in the app or its widget.",
                "With animation off, Quado ticks off what it did straight away.",
                "A bar always shows the choice you made, scrolling to it when it sits past the edge.",
                "A day you pick next year shows its year.",
            ),
        ),
        Release(
            "7.6.1", "Bars and a ready light",
            listOf(
                "Choices are bars now: one strip with a highlight that slides to what you pick, all through the app.",
                "Under Quado's box, a light says when Quado is ready, and warns if you ask before it is.",
                "Quado has a new thinking animation, and shows it for a moment as it does each thing.",
                "Pull a sheet down, choose Keep editing, and it springs back up instead of staying low.",
            ),
        ),
        Release(
            "7.6.0", "One thing at a time",
            listOf(
                "New tasks and events ask one question at a time: what, when, then the rest, with everything else under More options.",
                "Steps inside a task have a progress bar, edit where they stand, and Suggest steps offers ideas you add one by one.",
                "Things now arrive one after another when sheets, menus, dialogs and Settings pages open, like the tour's cards.",
                "Quado keeps instructions like remind me out of names, even with typos.",
                "The tour's Your turn step lets you pick what you want to do and shows how to say it.",
            ),
        ),
        Release(
            "7.5.7", "Scan in a row",
            listOf(
                "Quick scan keeps going: scan one document after another, then finish and choose one PDF each or all of them merged.",
                "Picked options now draw an outline round themselves, the way the themes do, everywhere in the app.",
                "The scanner and PDF tools have the new look, with their tools as clear buttons.",
                "After each update, a short list of what's new, like this one. Every release is in Settings → Help & about → What's new.",
                "Changing theme is instant again.",
            ),
        ),
        Release(
            "7.5.6", "Tidier themes",
            listOf(
                "You can pick the theme you started on again after trying another.",
                "Screen readers and the keyboard can change the theme.",
                "The tour mentions To sort, where tasks without an urgency wait.",
            ),
        ),
        Release(
            "7.5.5", "Themes you can see",
            listOf(
                "Each theme is a little screen of the app, so you see it before you pick it.",
                "The picked one lifts, outlines itself and gets a tick.",
            ),
        ),
        Release(
            "7.5.4", "A clearer tour",
            listOf("The tour's cards say their piece as short points that arrive one after another."),
        ),
        Release(
            "7.5.3", "Words stay put",
            listOf(
                "Typing after a picked @ mention no longer joins your words onto it.",
                "Set any focus timer length you like with Custom.",
            ),
        ),
        Release(
            "7.5.2", "Smoother everywhere",
            listOf(
                "Dragging tabs and list rows glides instead of jumping.",
                "The bottom bar's tabs wear the logo's colours.",
                "Views fade from one to the next instead of cutting.",
            ),
        ),
        Release(
            "7.5.1", "Steadier typing",
            listOf(
                "Quado's box keeps chips whole while you type and delete.",
                "Sheets and dialogs no longer darken the screen behind them.",
            ),
        ),
        Release(
            "7.5.0", "Quick scan",
            listOf(
                "Quick scan from a tile, a widget, Notes or Quado: the camera opens straight away.",
                "Quick capture keeps a list you can arrange.",
                "Tasks with no urgency wait in To sort above the boxes instead of going into Schedule.",
            ),
        ),
    )

    val current: String get() = releases.first().version

    /**
     * The releases a person hasn't seen yet: everything newer than [seen]. Blank means they updated
     * from a version before this sheet existed, so only the newest is shown. A fresh install never
     * gets here: finishing onboarding marks [current] as seen.
     */
    fun since(seen: String): List<Release> =
        if (seen.isBlank()) releases.take(1) else releases.takeWhile { newer(it.version, seen) }

    /** Whether an onboarded person should see the sheet: there is something newer than what they last saw. */
    fun shouldShow(seen: String): Boolean = seen.isBlank() || newer(current, seen)

    private fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
