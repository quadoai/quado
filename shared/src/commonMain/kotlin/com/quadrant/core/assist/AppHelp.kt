package com.quadrant.core.assist

import com.quadrant.core.data.Guide
import com.quadrant.core.data.Plan
import com.quadrant.core.time.*

/**
 * Quado answering questions about the app itself — "how do I sync with my computer?", "what
 * does Plus add?", "where are my finished tasks?", "can you change the theme?" — from the
 * same guide the Settings screen shows, plus what Quado itself can do.
 *
 * Questions about anything outside the app, and about who made it or what it runs on, get
 * the one refusal: the app's maker and its parts are not Quado's to talk about.
 */
internal object AppHelp {

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** About the makers, the model, the company: not answered. */
    private val ABOUT_MAKERS = r("""\b(?:who (?:made|created|built|developed|designed|owns|wrote|programmed|coded)|who'?s (?:the|your) (?:developer|creator|maker|owner)|(?:your|the app'?s?) (?:developer|creator|maker|owner|company)|what (?:ai|model|llm|language model)|which (?:ai|model|llm|company)|(?:are you|is this) (?:chatgpt|gpt|gemini|gemma|claude|llama|openai|google|apple|siri|alexa|bard|copilot)|made by|what are you (?:built|running|made) (?:on|with)|what powers you)\b""")

    /** A question about using the app. */
    private val ASKS_HOW = r("""^\s*(?:(?:hey|ok|so)\s+)?(?:quado[,:]?\s+)?(?:how (?:do|can|would|should) (?:i|you|we)|how (?:much|many|long|often|does|is)|how to|how do (?:the )?\w+(?:\s+\w+)? work|where (?:is|are|do|can|did)|what (?:is|are|does|do|happens|'s)|what'?s|can (?:i|you|quado)|could (?:i|you)|does (?:it|the app|quado)|do (?:i|you)|is (?:it|there|my)|are (?:my|there)|why (?:is|does|can'?t|won'?t|do)|which|tell me about|explain|is it possible)\b""")

    /** Words that mean the question is about the app, not their schedule. */
    private val APP_WORDS = r("""\b(?:app|quado|quadrant|matrix|quadrants?|box(?:es)?|setting|settings|theme|accent|font|typeface|widget|widgets|tiles?|quick settings|capture|sync|wi-?fi|backup|backups|restore|export|import|pdf|pdfs|print|printing|scan|scanning|scanner|compress\w*|watermark\w*|redact\w*|ocr|searchable|plan|plans|plus|ultra|free|key|keys|licen[cs]e|price|cost|pay|subscription|privacy|private|data|offline|notes?|tasks?|events?|finished|done|folders?|tags?|search|checklists?|calendar|views?|agenda|stacked|compact|detailed|repeats?|repeating|holidays?|focus|timer|pomodoro|sounds?|notifications?|reminders?|gestures?|swipe|undo|trash|completed|performance|stats|habits?|streaks?|subtasks?|templates?|vault|voice|dictat\w*|listen\w*|lecture|transcri\w*|list builder|lists?|schedule it|weekly review|morning summary|auto ?brief|briefs?|location|locations|places?|address(?:es)?|time ?block\w*|drag|share|sharing|desktop|computer|laptop|windows|mac|linux|phone|tutorial|guide|onboarding|limit|allowance|lock|fonts?|typefaces?|colou?rs?|accents?|palettes?|appearance|animations?|layouts?|bottom bar|tabs?|links?|linking|backlinks?|graph|palette|switcher|ink|pen|stylus|flashcards?|cards|board|propert(?:y|ies)|plugins?|connect\w*|connections?|layouts?|workspace|daily notes?|outline|split|panes?|quarters|side by side)s?\b""")

    /** True when [text] names some part of the app. */
    fun mentionsApp(text: String): Boolean = APP_WORDS.containsMatchIn(text)

    /** Extra things to know that are about Quado rather than a screen of the app. */
    private fun extra(desktop: Boolean): List<Pair<String, String>> {
        val here = if (desktop) "this computer" else "this phone"
        // The computer's workspace (7.7.7): only answered on the desktop.
        val workspace = if (!desktop) emptyList() else listOf(
            "Desktop layout" to "The computer app has one layout: a sidebar of pages and spaces, with tabs along the top and split view for two to four at once. Touch mode (Settings → Appearance → Layout) makes rows and buttons bigger for fingers.",
            "Linking notes and backlinks" to "Type [[ in a note and pick another note to link it, or keep typing a name to make a new one. Ctrl and a click follows a link while you write; in reading view a click does. The panel beside a note shows the notes that link to it, the ones that mention it without a link (with a Link button), its links out, its outline and its tags. Renaming a note keeps every link to it working.",
            "Tags" to "Write #word anywhere in a note to tag it, like #biology or #work/clients. Click a tag to see every note with it.",
            "Daily notes" to "Ctrl D (or Today's note in the sidebar) opens a note for today, named by its date and kept in the Daily folder, with places for plans and notes. The arrows beside its title go to the day before and after.",
            "Command palette" to "Ctrl P opens every action in one box: type part of what you want and press Enter. Ctrl O finds or makes a note by name. Something no action matches can be sent to me.",
            "Split view, side by side" to "Show two, three or four tabs at once: the layout button at the right of the tabs (four small squares) picks One page, Side by side, Top and bottom, One and two, or Quarters. Right click a tab for Show beside or Show below. Click in a pane to work in it; drag the line between panes to resize; each pane's header has Back, Only this pane, and Close.",
            "Ink pages, writing by hand" to "An ink page is a page of paper to write or draw on with a pen, a finger or the mouse: New ink page in the sidebar, or ⋯ → Add an ink page inside any note to write by hand under its words. Pick the pen, the highlighter or the eraser, a colour and a thickness; Paper changes the lines to blank, squares or dots. ⋯ → Turn the writing into text types out what it can read into a new note.",
            "Task board" to "The task board shows your tasks as columns: To sort, then each box of the matrix, then what you finished this week. Drag a card to another column to move it, click it to open it, and New task at the foot of a column adds one there. List and By date show the same tasks as a table and by when they're due.",
            "Properties" to "Fields at the top of a note, like status, source or due, each a name and a value. Add a property under the note's title.",
            "Plugins" to "Settings → Plugins & connections switches parts of the computer app on or off: backlinks, daily notes, the outline, tags, the command palette, the quick switcher, word count, ink pages, the task board and properties. Turning one off only hides it.",
            "Connecting Claude" to "Claude on this computer can add tasks, events and notes to Quado and read what's here. Open Connections in the sidebar, turn on Let Claude use Quado, press Add Quado to Claude Desktop, then quit Claude Desktop fully and open it again. It's off until you turn it on, only this computer can reach it, and whatever Claude reads goes to Claude under your Claude account's terms.",
            "Tabs" to "Pages open in tabs along the top. Ctrl T opens a new tab, Ctrl W closes one, Ctrl Tab moves between them, and a middle click on a note opens it in a new tab. Alt and the arrow keys go back and forward.",
        )
        return workspace + listOf(
            "Quado controlling the app" to AppControl.ABILITIES,
            "Lists for Quado" to "Make a list, in my tools at the top of my page, lets you write one item per line (tasks, events, notes, in any mix) and send the lot to me. I put each one where it belongs: tasks into the matrix, events on the calendar, notes into Notes. A long list is checked over in Schedule it first. Any note can also be handed to me with the Quado button at its top: I ask what you want done with it (tasks, its dates on the calendar, a summary or a checklist).",
            "Schedule it" to "Schedule it, over my box, takes your whole schedule at once: type or paste everything, one thing per line, with days as headings if you like (“Monday:”). On the phone you can tap Speak it and say it all instead; I sort what you said into lines under Events, Tasks and Notes. I read every line and show you what I made, and nothing goes in until you've checked it. Untick what's wrong or tap it to fix the words, and bring in files from other apps with Import at the bottom. Export saves the list as a calendar file, a spreadsheet or text.",
            "Asking Quado about one thing" to if (desktop) "Right click any task, event or note and pick Ask Quado (notes also have the Quado button at their top). I keep that one in mind until you talk about something else, so you can just say “pin it”, “rename it to Packing”, “move it to Friday at 3”, “add eggs and milk to it”, “tick off bread”, “remind me an hour before”, “what's in it?” or “does it mention the budget?”. Every change has an Undo." else "Press and hold any task, event or note and pick Ask Quado (notes also have the Quado button at their top). I keep that one in mind until you talk about something else, so you can just say “pin it”, “rename it to Packing”, “move it to Friday at 3”, “add eggs and milk to it”, “tick off bread”, “remind me an hour before”, “what's in it?” or “does it mention the budget?”. Every change has an Undo.",
            "Listening mode" to (if (desktop) "Listening on the computer works from words: choose Listen in Quado and type or paste what was said, or open a transcript, and pick what it was. " else "Tap a listening tile in Quado's tools (Voice note, Meeting, Lecture, Journal or Brain dump), put the phone down and talk. The words are written down on the phone itself, so nothing is sent anywhere. ") +
                "Each kind does its own work:\n- Voice note (every plan): the recording, the words tidied, a title I give it from what you said, and a line or two in short\n- Meeting (Plus): the decisions, who does what (someone else's jobs go to Delegate), what's still open and the next meeting on the calendar\n- Lecture (Plus): the summary and key points, terms and what they mean, test yourself questions, homework as tasks and exams as events\n- Journal (Plus): how the day felt, highlights, what's on your mind, what you're grateful for and tomorrow's to dos\n- Brain dump (Ultra): say everything at once and I sort it into tasks in the right boxes, events at their times and a note of ideas, for you to check before anything is added",
            "Asking Quado about the app" to "Ask me how any part of the app works and I'll answer from the guide. I only talk about the app itself.",
            "Completed tasks" to "A finished task leaves its box and goes to Completed, so the matrix stays clear. Open Completed from the chip in the Matrix header (or ask me to “open Completed”) to see everything you've finished, put one back, or delete them for good.",
            "Performance" to "Settings → Performance shows how much you finish, your streak of active days, focus minutes, and which boxes your work comes from.",
            "PDF tools" to "PDF tools sit in Notes, as a tile under Search. Everything happens on $here and nothing is uploaded. Making, organising, converting, repairing and unlocking are on every plan; the scanner and the rest come with Plus.\n- Make: scan pages with the camera, or turn pictures into a PDF\n- Organise: merge, split, reorder, rotate, remove or extract pages\n- Shrink and fix: compress, make scanned pages searchable, repair a damaged PDF\n- Convert: every page to a picture, or the words into a note\n- Edit: sign, fill in a form, add text, page numbers, a watermark, crop\n- Security: lock with a password, unlock one you know, black out words for good\nWhat you make is saved to Files and opens straight away. A note becomes a PDF from its ⋮ menu.",
            "Scanning a document" to if (desktop) "Scanning starts from a photo of a page: PDF tools → Scan, pick the photo, and I find the page's corners for you to adjust, straighten it and clean it up like a scanner would. Several photos make one PDF." else "Tap Scan in PDF tools, or Add → Scan in a note, and photograph the page on a darker surface in good light. I find the corners (drag them if they're off), straighten the page and clean away shadows. Add more pages, pick Clean, Grey, Black and white or Photo, and save one PDF. The words are made searchable on the phone unless you switch that off.",
            "Printing" to "Printing lives in Notes. Open a note and choose Print from its ⋮ menu, or open a PDF from Files and use the printer button. Any printer your device knows will work, and so will saving as a PDF.",
            "Importing" to "Import from other apps or files in Settings → Privacy & data → Import: a text or CSV export, a .ics calendar, or a screenshot or photo of a list. The words are read on $here and turned into tasks or notes you check before they're added.",
            "Goals" to (if (desktop) "Goals live beside Habits (Habits and goals in the sidebar). " else "Goals live beside Habits, behind the flame button at the top of the Matrix. ") +
                "Set one for the year, the quarter, the month or the week, and let smaller goals serve bigger ones. Link a task to a goal from its editor, under More options, and the goal shows how many of its tasks are done. Or tell me: \u201cmy goal this quarter is to ship my portfolio\u201d, and ask \u201cwhat are my goals?\u201d. On Ultra your Brief says when nothing this week moves a goal, and Plan my day puts goal tasks first.",
            "Easy days" to "Having a rough day? Tell me \u201cI'm having a rough day\u201d or \u201ctake it easy today\u201d, or tap Easy day in my tools. Your Brief keeps to three things and habit streaks pause instead of breaking. \u201cBack to normal\u201d ends it. Tasks from before today are never counted against you: once a day the Matrix asks whether to carry them over.",
            "Focus buddy" to "The focus buddy (Ultra) keeps you company while the focus timer runs: one gentle check in halfway, and at the end it asks for the next small step. Every minute you focus counts, even when you stop early. Turn it off in Settings → Quado → Helpers.",
            "Your real pace" to "When you focus on a task that has a length, the minutes are counted on it. After a few finished tasks I learn how long each kind really takes you compared with what you planned (Plus), and Plan my day and the week check use it (Ultra).",
            "Deleting your account" to "Settings → Sync → More options → Delete Quado account removes everything our server keeps for your account. Everything on your devices stays. You can also do it on quadoai.com/delete with your User ID and passcode. Paying for a plan? Cancel it first where you bought it.",
            "Habits" to "Habits live behind the flame button at the top of the Matrix. Make one, like “Drink water” or “Read 20 pages”, and tick it each day. It keeps a streak of the days in a row and your best ever. You can also ask me: “add a habit to stretch every morning”.",
            "Subtasks" to "Any task can hold steps. Open the task and add them under Subtasks; ticking them off fills the small ring on the task in the matrix. You can also ask me: “pack for the trip with steps passport, charger and socks”.",
            "Auto Brief" to "Auto Brief is one quiet notification with your day in rows: each event at its time, what's late, what's due, deadlines close by and today's habits. You pick the time and the days (every day, weekdays, weekends or your own), and on the first brief of the week it can add the week ahead. Open it out for Open today and Brief me. Set it in Settings → Notifications & sounds, where Show me now sends today's, or ask me: “Auto Brief at 7am on weekdays”.",
            "Places" to "A task or an event can say where it happens: type the place in its Place field, like “Library” or “12 High St”, or tell me (“return the books at the library”). Places you've used before come back as one tap choices, and Map opens the place in your maps app. I never ask where your device is.",
            "Locking a note" to if (desktop) "Any note can be locked (Plus): open it, then ⋮ → Lock this note. Pick a passcode of its own, or this computer's Quado password. Its words, captions and files are encrypted, the list shows only that it is locked, and I can't read it either. A passcode lock opens on your phone too; a lock made with this computer's password opens only here. Nobody can reset a forgotten passcode, so pick one you'll remember, and add a hint if you like. ⋮ → Remove the lock puts it back to normal." else "Any note can be locked (Plus): open it, then ⋮ → Lock this note. Pick your fingerprint or screen lock, or a passcode of its own. Its words, captions and files are encrypted, the list and the widget show only that it is locked, and I can't read it either. A fingerprint lock opens only on this phone; a passcode lock opens on your computer too. Nobody can reset a forgotten passcode, so pick one you'll remember, and add a hint if you like. ⋮ → Remove the lock puts it back to normal.",
            "Document vault" to "The vault (Ultra) is a locked folder in Notes for documents you'd rather keep behind a fingerprint, face or PIN: passports, contracts, records. Files in it are encrypted on $here.",
            "Voice notes" to if (desktop) "Voice notes are recorded on the phone. Their words come across to this computer with the rest of the note." else "In Notes, tap the Voice note tile under Search and speak. The words are written down as you go on the phone, the recording is kept in the note, and I give it a title from what you said and sum it up. Voice notes sit on their own shelf in Notes.",
            "Plan my day" to "Plan my day (Ultra): ask me “plan my day” or tap it in my tools, and I fit your open tasks into the free time around your events, most important first: anything overdue, then Do first, then what's due soon. Each task gets a block with its own Undo, and I say what didn't fit. Your day's start and end are in Settings → Calendar.",
            "Naming things with @" to "Type @ in my box and a list of your tasks, events and notes comes up; keep typing to narrow it, then pick one. I take “@Dentist” as exactly that event, so “change the colour of @Report to red” or “move @Dentist to Friday” always means the one you picked. " +
                (if (desktop) "Use the arrow keys and Enter to pick, Esc to close the list." else "Tap the top of the list to make it tall."),
            "Your day at a glance" to "The box at the top of my page has Today, Week and Month: pick one to see that stretch in a few lines, and tap the box for the whole brief. You can also ask “brief me on my week” or “how does my month look?”. Ask me “brief me” or “how does my day look?” and I go through today: what's on, what's first, what's due or late, deadlines this week, habits to tick and your longest free stretch. My page shows the short form at the top until you ask something; turn it off in Settings → Calendar.",
            "Breaking a task into steps (Plus)" to (if (desktop) "Open a task and click Add steps, or open More options in the editor: Steps has Suggest steps. " else "Open a task and tap Add steps, or open More options in the editor: Steps has Suggest steps. ") +
                "I suggest a handful of small steps and you add the ones you want, one at a time or all at once. Each step can be ticked, renamed, moved or removed, and a bar shows how far along you are. You can also ask me: “break @Essay into steps”.",
            "Deadlines" to "A task can have a deadline as well as a day: the day is when you plan to do it, the deadline is when it has to be done by. Set it in the editor under Deadline, or tell me “the deadline for @Essay is Friday”. Tasks with one show a flame and the day, and I mention deadlines coming up when you ask for a brief.",
            "Plan tomorrow" to "Plan tomorrow is an evening routine: sort what's left from today (to tomorrow, later, done or drop), see tomorrow's calendar, and pick your top three, which go to Do first, due tomorrow. Turn on its nudge in Settings → Calendar, or ask me “wrap up my day” any time. “Set tomorrow” has an Undo.",
            "When your day changes" to "With Plan my day (Ultra), if an event lands on a task you gave a time today, the top of my page says so with Plan my day again and Leave it. Plan my day again moves the task to the next free time, with an Undo. You can also ask me to “re plan my day”. Turn it off in Settings → Calendar.",
            "To dos from an email" to (if (desktop) "Pick To dos from an email in my Tools and paste the email, or paste it straight into my box. " else "Share an email to Quado from your mail app and pick The to dos, or paste it into my box. ") +
                "I find what it asks of you, like “could you send the slides by Friday?”, and add each as a task with its day. Quoted replies and signatures are left out, and nothing leaves $here.",
            "Quick capture" to if (desktop) "Quick add saves one line without leaving what you're doing: press Ctrl Shift A in Quado's window, and type it in a word or two. Everything it adds stays in a list under the box: drag rows into your own order, place a task in a box from its chip, click one to open it." else "Quick capture saves one line, typed or spoken, without opening the app: from its Quick Settings tile, the Capture widget, Notes' tools, or a long press on Quado's icon. Add keeps it open for the next thing, and everything you capture stays in a list under the box: hold a row to move it, tap a task's box to place it, tap a row to open it. On the lock screen it only saves, and the list waits until you unlock.",
            "Quick scan" to if (desktop) "Quick scan turns photos of pages into one searchable PDF in Files: Notes → Quick scan, or Quick scan in the tray menu. Inside a folder, the scan goes into that folder. It comes with Plus." else "Quick scan opens the camera straight away, finds the page, straightens and cleans it, and saves a searchable PDF in Files, without opening the app: from its Quick Settings tile, the Scan widget, a long press on Quado's icon, or Notes' tools (inside a folder, the scan goes into that folder). It comes with Plus.",
            "Voice notes on tasks" to if (desktop) "Voice notes on tasks are recorded on the phone; their summary comes across in the task's notes." else "Open a task and tap Voice note. Speak, and the recording is kept on the task, with a short summary added to its notes. Play it from the task any time.",
            "Setting the app up for you" to "With your yes (Plus), I look at what you ask me, the words in your tasks, events and notes, and when you make things, then set the app up around you: what it's for, the calendar and notes views, your usual reminder, your day, dark at night, and my picture of how you work. Say “set the app up for me”, or switch it on in Settings → Quado. It all stays on $here, and every change has an Undo.",
            "Templates" to "Templates are notes and task sets you use again and again, like a packing list, a weekly reset or a meeting note. Make one from any note's ⋮ → Save as template, or in Notes → ⋯ → Templates; use one and it's copied in fresh, with tasks on your to do list unless the template gives them a box.",
            "Time blocking" to if (desktop) "Drag a task from the matrix onto the calendar's week view to give it a time; it becomes a block that keeps step with the task." else "In the calendar's Detailed week, open the Tasks tray and drag a task onto an hour. It gets that time and a linked event that keeps step with it.",
            "Weekly review" to "The weekly review is me looking back at your week: what you finished, what slipped, what's coming, and a suggestion or two. Open it from Quado's Review chip (or ask “review my week”); it's worked out on $here from your own tasks and events.",
            "Sync" to "Sync keeps your phones and computers in step with your User ID and a sync passcode the app makes up: no sign up, and nothing anyone else can read in between.\n" +
                (if (desktop) com.quadrant.core.data.SyncSteps.desktop else com.quadrant.core.data.SyncSteps.phone).joinToString("\n") { (n, step) -> "$n. $step" } +
                "\nSync through Quado is on every plan (two devices on Free, five on Plus, ten on Ultra). Away from home, switch on Sync from anywhere (Settings → Sync): it goes through Quado, sealed with your passcode first, so we can't read it. Ultra can use a server folder of your own instead.",
            "Plans" to plans(desktop),
        )
    }

    private val STOP = setOf("how", "do", "i", "you", "can", "the", "a", "an", "to", "is", "it", "what", "where", "my", "in", "of", "on", "for", "and", "or", "does", "app", "quado", "this", "with", "are", "be", "me", "there", "that", "which", "why", "would", "should", "could", "about", "tell", "explain", "use", "using", "get", "make", "work", "works", "way", "any", "find", "much", "many", "long", "often", "each", "more", "all")

    private fun words(s: String): Set<String> = Regex("""[a-z0-9-]+""").findAll(s.lowercase()).map { stem(it.value) }.filter { it.length > 1 && it !in STOP }.toSet()

    /** "printing", "prints", "printed" → "print": enough to match a question to its answer. */
    private fun stem(w: String): String = when {
        // "scanning" → "scan", "planning" → "plan"; "filling" keeps its ll.
        w.length > 5 && w.endsWith("ing") -> w.dropLast(3).let { b -> if (b.length > 3 && b[b.length - 1] == b[b.length - 2] && b.last() !in "lsfz") b.dropLast(1) else b }
        w.length > 4 && w.endsWith("ed") -> w.dropLast(2)
        w.length > 3 && w.endsWith("es") && !w.endsWith("ses") -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /**
     * The answer to a question about the app, the refusal for a question about its makers,
     * or null when it isn't a question about the app at all.
     */
    fun answer(text: String, desktop: Boolean): String? = consult(text, desktop)?.best

    /**
     * A question about the app, weighed: the guide's best answer, whether that answer is a
     * sure match (a word of the question is in the entry's name), and the closest entries, for
     * the model to think over when it isn't. Null when it isn't a question about the app.
     */
    data class Consult(val best: String?, val strong: Boolean, val sources: List<Pair<String, String>>)

    fun consult(text: String, desktop: Boolean): Consult? {
        if (ABOUT_MAKERS.containsMatchIn(text)) return Consult(Scope.REFUSAL, true, emptyList())
        val t = text.trim()
        // "What can you change?" the whole of it, before the request and app word checks (7.20).
        if (r("""\bwhat (?:can|else can) you (?:change|control|do in (?:the )?settings|set)\b|\bcan you (?:change|control) (?:the )?settings\b""").containsMatchIn(t)) return Consult(AppControl.ABILITIES, true, emptyList())
        // "Can you please add gym tomorrow at 3" is a request, not a question about the app.
        if (r("""^\s*(?:(?:hey|hi|ok|okay|so|um|please|pls)[,\s]+)*(?:quado[,:]?\s+)?(?:can|could|would|will) you\s+(?:please\s+)?(?:add|put|schedule|make|create|set|remind|book|move|delete|cancel|change|tick|mark|note|write|jot|start|turn|switch|open|show)\b""").containsMatchIn(t)) return null
        val sl = Slots.read(t, kotlinx.datetime.LocalDate.now())
        if (!t.endsWith("?") && (sl.date != null || sl.start != null)) return null
        // "What's next on my calendar?" is about what's coming, not about the calendar screen.
        if (r("""^(?:what'?s|what is|whats)\s+(?:up\s+)?next\b|\bcoming up\b""").containsMatchIn(t)) return null
        // "What's on my calendar tomorrow?" is about their day, not about the calendar screen.
        if ((sl.date != null || sl.start != null || r("""\b(?:today|tonight|tomorrow|this week|next week|this weekend|overdue)\b""").containsMatchIn(t)) &&
            r("""\b(?:what'?s on|what is on|do i have|have i got|am i (?:free|busy)|anything (?:on|due)|what'?s (?:due|happening|left|next|coming up|up next)|what is next|coming up|my (?:day|week|schedule|calendar|agenda|tasks|events))\b""").containsMatchIn(t)) return null
        val asking = ASKS_HOW.containsMatchIn(t) || t.endsWith("?")
        if (!asking || !APP_WORDS.containsMatchIn(t)) return null
        val items = (if (desktop) Guide.forDesktop() else Guide.forPhone()) + extra(desktop)
        val q = words(t)
        if (q.isEmpty()) return null
        // "What does Ultra add?", "how much is Plus?": about the plans and nothing else.
        if (q.any { it in PLAN_WORDS } && q.all { it in PLAN_WORDS || it in PLAN_ASKS }) return Consult(plans(desktop), true, emptyList())
        // Any question about places or locations is about the Places field.
        if (q.any { it in PLACE_WORDS }) items.firstOrNull { it.first == "Places" }?.let { return Consult(layout(it.second), true, listOf(it)) }
        val scored = items.map { (title, body) ->
            val tw = words(title); val bw = words(body)
            title to (body to q.sumOf { w -> (if (w in tw) 3.0 else 0.0) + (if (w in bw) 1.0 else 0.0) })
        }.sortedByDescending { it.second.second }
        val best = scored.first()
        val sources = scored.filter { it.second.second >= 1.0 }.take(4).map { it.first to it.second.first }
        // Nothing in the guide matches: only the model may answer, and only from the map of the app.
        if (best.second.second < 1.0) return Consult(null, false, listOf("Parts of the app" to items.joinToString("; ") { it.first }))
        val body = best.second.first
        val said = if (body.contains("\n")) body else layout(trim(body, q))
        // Sure only when most of the question is in the entry's own name, and it isn't asking why
        // something went wrong: that wants thinking, not the paragraph that shares a word with it.
        val titleHits = q.count { it in words(best.first) }
        val sure = titleHits * 2 >= q.size && !TROUBLE.containsMatchIn(t)
        return Consult(said, sure, sources)
    }

    private val TROUBLE = r("""\bwhy\b|\b(?:didn'?t|doesn'?t|isn'?t|won'?t|can'?t|cannot|not working|stopped|broken|wrong|missing|disappeared|lost)\b""")

    private val PLACE_WORDS = setOf("place", "plac", "location", "address", "addresse", "map")
    private val PLAN_WORDS = setOf("plan", "plus", "plu", "ultra", "free", "tier", "price", "pric", "cost", "subscription", "upgrade", "upgrad", "pay")
    private val PLAN_ASKS = setOf("add", "include", "includ", "come", "give", "get", "difference", "differ", "between", "versu", "vs", "compare", "compar", "worth", "there", "offer", "unlock", "much", "buy", "version", "enough", "best", "choose", "which", "better", "need")

    /** The plans, one point each, and where a key goes. */
    private fun plans(desktop: Boolean): String =
        "There are three plans:\n" + Plan.entries.joinToString("\n") {
            if (it == Plan.FREE) "- Free (for good): ${it.blurb}"
            else "- ${it.label} (${Plan.priceWords(it)}): ${it.blurb}"
        } + "\n${Plan.PROMISE} " + if (Plan.storeCopy) "Plans are bought in Settings → Plan." else "Keys are bought on a web page and ${if (desktop) "typed" else "pasted"} into Settings → Plan."

    /** A short answer stays a sentence or two; a longer one becomes a lead line and points. */
    private fun layout(text: String): String {
        val sentences = text.split(Regex("""(?<=[.!?])\s+(?=[A-Z“"0-9])""")).map { it.trim() }.filter { it.isNotBlank() }
        if (sentences.size <= 2) return text
        return sentences.first() + "\n" + sentences.drop(1).joinToString("\n") { "- " + it.trimEnd('.') }
    }

    /** The sentences of [body] that answer the question, a few at most, in their order. */
    private fun trim(body: String, q: Set<String>): String {
        val sentences = body.split(Regex("""(?<=[.!?])\s+(?=[A-Z“"0-9])""")).filter { it.isNotBlank() }
        if (sentences.size <= 4) return body
        val ranked = sentences.mapIndexed { i, s -> i to words(s).count { it in q } }
        val keep = (ranked.filter { it.second > 0 }.sortedByDescending { it.second }.take(3).map { it.first } + 0).distinct().sorted()
        return keep.joinToString(" ") { sentences[it] }
    }
}
