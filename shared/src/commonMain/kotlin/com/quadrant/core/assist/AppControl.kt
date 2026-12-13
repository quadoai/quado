package com.quadrant.core.assist

import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import com.quadrant.core.time.pad2
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppFont
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.DesktopNav
import com.quadrant.core.data.Feature
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Settings
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.time.fixed

/**
 * Quado working the app itself: changing a setting ("dark mode", "make the text bigger",
 * "turn the sounds off", "default reminder 30 minutes") or opening a place in it ("open
 * settings", "show me the completed tasks"). Every change says what it was before, so it has
 * an Undo like everything else Quado does.
 *
 * Settings are named by [key]s that both apps understand; [apply] writes one onto a
 * [Settings], which is how the desktop stores them. The phone keeps each in its own
 * preference and maps the same keys onto its setters.
 */
object AppControl {

    /** One setting Quado can change, as a person would say it and as the app stores it. */
    data class Change(val key: String, val value: String, val previous: String, val said: String)

    /** Places Quado can open. The apps map each onto their own screens. */
    enum class Place(val key: String, val label: String) {
        MATRIX("matrix", "the matrix"),
        CALENDAR("calendar", "the calendar"),
        NOTES("notes", "Notes"),
        QUADO("quado", "Quado"),
        SETTINGS("settings", "Settings"),
        COMPLETED("completed", "Completed"),
        PERFORMANCE("performance", "Performance"),
        PDF_TOOLS("pdf", "PDF tools"),
        PLAN("plan", "Plan"),
        SYNC("sync", "Sync"),
        BACKUP("backup", "Backups"),
        GUIDE("guide", "the guide"),
        TUTORIAL("tutorial", "the tutorial"),
        FOCUS("focus", "the focus timer"),
        LIST("list", "the list builder"),
        /** Schedule it (7.7.0): a whole schedule as a list, checked over before it goes in. */
        SCHEDULE("schedule", "Schedule it"),
        /** Every chat with Quado, kept to reopen or search (Plus). */
        CHATS("chats", "your chats"),
        LISTEN("listen", "listening mode"),
        HABITS("habits", "Habits"),
        TEMPLATES("templates", "Templates"),
        VAULT("vault", "the vault"),
        REVIEW("review", "the weekly review"),
        TOMORROW("tomorrow", "Plan tomorrow"),
        /** Quick scan (7.5.0): the camera on the phone, photos of pages on the computer. */
        SCAN("scan", "Quick scan"),
        ;

        companion object {
            fun fromKey(key: String?): Place? = entries.firstOrNull { it.key == key }
        }
    }

    /** What the person asked for: a setting changed, a place opened, or a reason it can't be. */
    sealed interface Request {
        data class Set(val change: Change) : Request
        data class Open(val place: Place) : Request
        data class Refused(val reply: String) : Request
    }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val EASY_ON = Regex("""^(?:(?:hey|ok|okay)\s*,?\s*)?(?:quado\s*,?\s*)?(?:(?:i'?m|i am|im)\s+(?:having|on)\s+(?:a|an)\s+|(?:it'?s|its|today is|today's)\s+(?:a|an)\s+|(?:make|let'?s make)\s+(?:today|it)\s+(?:a|an)\s+|(?:a|an)\s+)?(?:low|rough|bad|hard|tough|low energy|low battery|easy|slow|off|sick|bad brain|lazy)\s+day(?:\s+today)?(?:\s+please)?|(?:(?:i\s+(?:want|need)\s+to|let'?s|let me)\s+)?(?:take it easy|go easy)(?:\s+on me)?\s+today(?:\s+please)?|easy mode(?:\s+today)?(?:\s+please)?|(?:i'?m|i am|im)\s+(?:exhausted|burnt out|burned out|wiped out|running on empty)\s+today$""")
    private val EASY_OFF = Regex("""^(?:(?:hey|ok|okay)\s*,?\s*)?(?:quado\s*,?\s*)?(?:back to normal|(?:it'?s\s+)?(?:a\s+)?normal day(?:\s+again)?|i'?m feeling better(?:\s+now)?|end (?:the\s+)?easy day|(?:turn\s+)?(?:off\s+)?easy (?:day|mode) off|(?:turn|switch)\s+off\s+easy (?:day|mode))$""")

    /** Where Settings is on the phone, said the same by the guide, the facts and here. */
    const val NAV_SETTINGS = "Settings is one swipe past either end of the bottom bar, so the bar keeps to Matrix, Calendar, Notes and Quado and you can swipe straight between them. You can also say “open settings”."

    /** Sounds like an instruction to the app rather than a thing to add. */
    private val COMMAND = r("""^\s*(?:(?:hey|ok|okay)\s+)?(?:quado[,:]?\s+)?(?:please\s+)?(?:(?:can|could|would|will) you\s+(?:please\s+)?)?(?:switch|change|set|turn|make|use|put|enable|disable|mute|unmute|silence|go|show|open|take me|bring up|launch|start|stop|i (?:want|'d like|would like|prefer)|let'?s|give me|swap|reset)\b""")
    private val ON = r("""\b(?:on|enable|enabled|start|unmute|back on|yes)\b""")
    private val OFF = r("""\b(?:off|disable|disabled|stop|mute|silence|no more|without|quiet)\b""")

    /** Words any instruction to the app may carry around the setting's own words. */
    private val FILLER = setOf(
        "the", "my", "a", "an", "to", "as", "in", "into", "it", "its", "please", "switch", "change", "set", "make", "use", "put", "show",
        "display", "turn", "go", "back", "i", "i'd", "id", "want", "like", "prefer", "would", "can", "could", "you", "will", "for", "me",
        "on", "off", "enable", "enabled", "disable", "disabled", "start", "stop", "mute", "unmute", "silence", "quiet", "no", "more",
        "without", "all", "app", "app's", "everything", "quado", "again", "now", "just", "also", "and", "of", "be", "is", "with", "let's",
        "lets", "hey", "ok", "okay", "view", "layout", "look", "style", "mode", "theme",
    )
    /** Nothing but [words] and filler ("turn the sounds off"), so "set up the wind chimes on the porch" is a task, not a setting. */
    private fun only(l: String, words: Set<String>) = Regex("""[\p{L}']+""").findAll(l).all { it.value in FILLER || it.value in words }
    private val ACCENT_WORDS = setOf("accent", "accents", "colour", "color", "colours", "colors", "palette", "highlight", "scheme", "blue", "navy", "spruce", "evergreen", "brand", "default", "teal", "turquoise", "cyan", "aqua", "green", "olive", "mint", "red", "pink", "coral", "orange", "yellow", "gold", "golden", "purple", "violet", "lilac", "indigo", "grey", "gray", "silver", "neutral")
    private val ANIMATION_WORDS = setOf("animations", "animation", "motion", "transitions", "transition", "minimal", "less", "fewer", "reduce", "reduced", "calmer", "subtle", "none", "full")
    private val SOUND_WORDS = setOf("sounds", "sound", "tones", "tone", "chimes", "chime", "sfx", "clicks", "click", "effects", "effect")
    private val NOT_NAMES = setOf("back", "later", "tomorrow", "tonight", "today", "when", "if", "after", "before", "soon", "again", "now", "anytime", "sometime", "please", "maybe", "at", "in", "on", "about", "first", "asap")
    private val THEME_WORDS = setOf("dark", "light", "black", "system", "night", "day", "oled", "amoled", "true", "pitch", "automatic", "auto", "device", "phone", "phone's", "match", "white", "silver", "n", "b", "w", "monochrome", "greyscale", "grayscale")

    /**
     * Reads [text] as an instruction to the app, or returns null when it is something else
     * (a task, a question, a note). [settings] gives the values to undo back to.
     */
    fun read(text: String, settings: Settings, desktop: Boolean): Request? {
        val t = text.trim().trimEnd('.', '!', '?')
        val l = t.lowercase()
        val commanding = COMMAND.containsMatchIn(t) || r("""\b(?:mode|setting|settings|theme|accent|font|typeface|text size|sounds?|notifications?|default reminder|by default|morning (?:summary|briefing)|auto ?brief(?:ing)?|animations?|bottom bar|focus (?:length|timer|sessions?)|break length)\b|^\s*(?:call me|my name is|my name's)\b|^\s*(?:empty|clear|purge|keep)\s+(?:the\s+)?(?:trash|bin|deleted (?:things|items|notes))\b.*\b\d{1,3}\s*days?\b""").containsMatchIn(t) && t.split(' ').size <= 10
        // "Quick scan", "scan a document": nothing else said, so it's the scanner, not a chore (7.5.0).
        if (r("""^\s*(?:(?:can|could) you\s+)?(?:please\s+)?(?:quick scan|scan (?:a |my |this )?(?:document|page|paper)s?)\s*$""").containsMatchIn(l)) {
            return if (com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(Feature.SCAN)) Request.Open(Place.SCAN) else Request.Refused("Scanning comes with Plus. Settings → Account has the details.")
        }
        // "Bring my schedule over from another app" (7.7.0): Schedule it, whatever the opening words.
        if (r("""^\s*(?:(?:can|could) you\s+)?(?:please\s+)?(?:(?:i (?:want|need|'d like|would like) to|help me|let me|how do i|how can i)\s+)?(?:bring|move|import|copy|transfer|migrate|put|add)\s+(?:over\s+)?(?:all of\s+|everything (?:in|on|from)\s+)?(?:my|the)\s+(?:whole\s+|entire\s+|old\s+)?(?:schedule|calendar and tasks|planner)\b(?:\s+(?:over|in|across|into (?:the app|quado)))?(?:\s+from\s+(?:another|an?other|my old|a different)\s+app)?\s*$""").containsMatchIn(l)) {
            return Request.Open(Place.SCHEDULE)
        }
        // A helper on or off (7.9.0): "turn off rhythm", "stop the week check", "turn on stuck rescue".
        (r("""^\s*(?:please\s+)?(?:turn|switch|set)?\s*(on|off|enable|disable|stop|start)\s+(?:the\s+|my\s+)?(.+?)(?:\s+(on|off))?\s*$""").matchEntire(l)
            ?: r("""^\s*(?:please\s+)?(?:turn|switch|set)()\s+(?:the\s+|my\s+)?(.+?)\s+(?:back\s+)?(on|off)(?:\s+again)?\s*$""").matchEntire(l))?.let { m ->
            val what = m.groupValues[2].removeSuffix(" helper").trim()
            com.quadrant.core.data.Helper.entries.firstOrNull { h -> Regex("^(?:" + h.words + ")$").containsMatchIn(what) }?.let { h ->
                val on = (m.groupValues[3].ifBlank { m.groupValues[1] }) in setOf("on", "enable", "start")
                val v = settings.withHelper(h, on)
                return Request.Set(Change("helpersOff", v, settings.helpersOff, h.title + (if (on) " is on" else " is off")))
            }
        }
        // An easy day (7.21.0, kind accounting): "I'm having a rough day", "take it easy today", "low battery day".
        // Today keeps to three things and habit streaks pause. "Back to normal" ends it.
        if (EASY_ON.matches(l)) {
            val today = com.quadrant.core.time.Dates.today()
            if (com.quadrant.core.data.Gentle.isEasy(settings, today)) return Request.Set(Change("restDays", settings.restDays, settings.restDays, "It's already an easy day. Habit streaks are paused, and Brief me keeps to three things"))
            return Request.Set(Change("restDays", com.quadrant.core.data.Gentle.withEasy(settings, today, true), settings.restDays, "Easy day. Habit streaks are paused, and Brief me keeps to three things"))
        }
        if (EASY_OFF.matches(l) && com.quadrant.core.data.Gentle.isEasy(settings)) {
            return Request.Set(Change("restDays", com.quadrant.core.data.Gentle.withEasy(settings, com.quadrant.core.time.Dates.today(), false), settings.restDays, "Back to a normal day"))
        }
        if (!commanding) return null
        // "Start a habit to read every day" makes the habit; it isn't a request to open Habits (7.6.10).
        if (r("""\b(?:add|make|create|start|new|begin|set up|track)\s+(?:me\s+)?(?:a\s+)?(?:new\s+)?(?:daily\s+)?habit\s+(?:(?:to|of|for|called|named)\s+|:\s*)?\w""").containsMatchIn(l)) return null
        val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)

        fun set(key: String, value: String, previous: String, said: String) = Request.Set(Change(key, value, previous, said))

        // ---- places ----
        val opener = r("""^\s*(?:(?:can|could) you\s+)?(?:please\s+)?(?:open|go to|show(?: me)?|take me to|bring up|launch|start|switch to|jump to)\b""").find(l)
        if (opener != null) {
            // The place is the whole of what's opened: "start the marketing plan" is a task, not Plan (7.20).
            val obj = l.substring(opener.range.last + 1).trim()
            fun has(p: String) = r("""^(?:(?:the|my|me|up|a|an|your|our|all|of|quado'?s|quick)\s+)*(?:$p)(?:\s+(?:page|screen|tab|section|view|list|tools?|mode|timer|tasks|ones|things|items|options|please|now|for me|in settings|settings))*$""").containsMatchIn(obj)
            val place = when {
                has("""\bscan(?:ner|ning)?\b""") -> Place.SCAN
                has("""\bcompleted?\b|\bfinished\b|\bdone tasks\b""") -> Place.COMPLETED
                has("""\bperformance\b|\bstats\b|\bstatistics\b|\bprogress\b""") -> Place.PERFORMANCE
                has("""\bpdf\b""") -> Place.PDF_TOOLS
                has("""\bplan tomorrow\b|\bevening (?:review|ritual)\b|\bshutdown\b""") -> Place.TOMORROW
                has("""\b(?:plan|plans|key|upgrade|subscription|pricing)\b""") -> Place.PLAN
                has("""\bsync\b""") -> Place.SYNC
                has("""\bbackups?\b""") -> Place.BACKUP
                has("""\btutorial\b|\btour\b""") -> Place.TUTORIAL
                has("""\bguide\b|\bhelp\b""") -> Place.GUIDE
                has("""\bfocus\b|\btimer\b|\bpomodoro\b""") -> Place.FOCUS
                has("""\bschedule it\b""") -> Place.SCHEDULE
                has("""\b(?:my |the |old |past |earlier )?(?:chats|conversations)\b|\bpast (?:asks|requests)\b|\bchat history\b""") -> Place.CHATS
                has("""\blist builder\b|\bmake a list\b|\blist maker\b""") -> Place.LIST
                has("""\blisten(?:ing)?\b|\blecture mode\b|\bmeeting mode\b|\brecord(?:ing)? (?:a )?(?:lecture|meeting)\b""") -> Place.LISTEN
                has("""\bhabits?\b|\bstreaks?\b""") -> Place.HABITS
                has("""\btemplates?\b""") -> Place.TEMPLATES
                has("""\bvault\b|\blocked folder\b""") -> Place.VAULT
                has("""\bweekly review\b|\breview (?:my|the) week\b""") -> Place.REVIEW
                has("""\bsettings?\b|\bpreferences\b""") -> Place.SETTINGS
                has("""\bcalendar\b|\bschedule\b|\bagenda\b""") -> Place.CALENDAR
                has("""\bnotes?\b""") -> Place.NOTES
                has("""\bmatrix\b|\bmy tasks\b|\bto-?dos?\b""") -> Place.MATRIX
                else -> null
            }
            // "Show me my tasks for tomorrow" is a question about their day, not a place.
            if (place != null && (place == Place.TOMORROW || !r("""\b(?:today|tomorrow|this week|next week|monday|tuesday|wednesday|thursday|friday|saturday|sunday|overdue|due)\b""").containsMatchIn(l))) {
                if (place == Place.VAULT && !plan.has(Feature.VAULT)) return Request.Refused("The vault comes with Ultra. Settings → Account has the details.")
                if (place == Place.SCAN && !plan.has(Feature.SCAN)) return Request.Refused("Scanning comes with Plus. Settings → Account has the details.")
                if (place == Place.CHATS && !plan.has(Feature.QUADO_HISTORY)) return Request.Refused("Chats are kept with Plus. Settings → Account has the details.")
                if (place == Place.LISTEN && !plan.has(Feature.LECTURE)) return Request.Refused("Meeting, lecture and journal notes come with Plus. A voice note is yours on every plan. Settings → Account has the details.")
                return Request.Open(place)
            }
        }

        // ---- the look ----
        // Black and silver (7.7.6), before black and white and Black: "black and silver mode".
        if (r("""\b(?:black (?:and|&|n) silver|silver)\b""").containsMatchIn(l) &&
            r("""\b(?:mode|theme|switch|change|set|turn|make|use|put|go|look)\b""").containsMatchIn(l) && only(l, THEME_WORDS)) {
            return set("themeMode", ThemeMode.SILVER.key, settings.themeMode, "Black and silver theme")
        }
        // Black and white first (7.0.0): "black and white mode" must not read as Black.
        if (r("""\b(?:black (?:and|&|n) white|b ?& ?w|monochrome|gr[ae]yscale)\b""").containsMatchIn(l) &&
            r("""\b(?:mode|theme|switch|change|set|turn|make|use|put|go|look)\b""").containsMatchIn(l) && only(l, THEME_WORDS)) {
            return set("themeMode", ThemeMode.MONO.key, settings.themeMode, "Black and white theme")
        }
        val themeWord = r("""\b(?:dark|light|black|system|night|day|oled|amoled)\s*(?:mode|theme)?\b""")
        // Only the look's own words ("dark chocolate cake", "change the light bulb" are things to do, 7.20).
        if ((r("""\b(?:dark|light|black|oled|amoled|night) (?:mode|theme)\b|\btheme\b|\bgo dark\b|\bgo light\b""").containsMatchIn(l) && themeWord.containsMatchIn(l) ||
            r("""\b(?:switch|change|set|turn|make|use|put)\b.*\b(?:dark|light|black)\b""").containsMatchIn(l)) && only(l, THEME_WORDS)) {
            val mode = when {
                r("""\b(?:black|oled|amoled|true black|pitch black)\b""").containsMatchIn(l) -> ThemeMode.BLACK
                r("""\b(?:system|automatic|auto|device|phone'?s)\b""").containsMatchIn(l) -> ThemeMode.SYSTEM
                r("""\b(?:dark|night)\b""").containsMatchIn(l) && !r("""\b(?:dark|night) (?:mode|theme)? ?off\b|\bturn off (?:the )?(?:dark|night)""").containsMatchIn(l) -> ThemeMode.DARK
                r("""\b(?:light|day)\b""").containsMatchIn(l) || r("""\b(?:dark|night)\b""").containsMatchIn(l) -> ThemeMode.LIGHT
                else -> null
            }
            if (mode != null) return set("themeMode", mode.key, settings.themeMode, "${mode.label} theme")
        }
        // Plain colour words name an accent when the accent is what's being talked about (7.7.7, "make the accent blue" made a task).
        val plain = if (r("""\baccents?\b|\b(?:app|theme|highlight) colou?rs?\b|\bcolou?r scheme\b""").containsMatchIn(l)) when {
            r("""\b(?:blue|navy)\b""").containsMatchIn(l) -> AppPalette.OCEAN
            r("""\b(?:spruce|evergreen|brand|default|quado)\b""").containsMatchIn(l) -> AppPalette.EVERGREEN
            r("""\b(?:teal|turquoise|cyan|aqua)\b""").containsMatchIn(l) -> AppPalette.TEAL
            r("""\b(?:green|olive|mint)\b""").containsMatchIn(l) -> AppPalette.SAGE
            r("""\b(?:red|pink|coral)\b""").containsMatchIn(l) -> AppPalette.ROSE
            r("""\b(?:orange|yellow|gold|golden)\b""").containsMatchIn(l) -> AppPalette.AMBER
            r("""\b(?:purple|violet|lilac|indigo)\b""").containsMatchIn(l) -> AppPalette.LAVENDER
            r("""\b(?:grey|gray|silver|neutral)\b""").containsMatchIn(l) -> AppPalette.SLATE
            else -> null
        } else null
        (AppPalette.entries.firstOrNull { r("""\b${it.label}\b""").containsMatchIn(l) } ?: plain)?.let { p ->
            // "Plant the rose bush", "sage in the soup": only the accent's own words make it the accent (7.20).
            if ((r("""\b(?:accent|colou?r|palette|theme|highlight)\b""").containsMatchIn(l) || COMMAND.containsMatchIn(t)) &&
                only(l, ACCENT_WORDS + p.label.lowercase().split(' '))) {
                // No accent in the ink themes (7.7.6): said, not silently stored for later.
                ThemeMode.fromKey(settings.themeMode).accentNote?.let { return Request.Refused(it) }
                return set("palette", p.key, settings.palette, "${p.label} accent")
            }
        }
        if (r("""\b(?:font|typeface|type ?face|lettering)\b""").containsMatchIn(l)) {
            val font = when {
                r("""\bmono(?:space)?\b""").containsMatchIn(l) -> AppFont.MONO
                r("""\bserif\b""").containsMatchIn(l) && !r("""\bsans\b""").containsMatchIn(l) -> AppFont.SERIF
                r("""\bround(?:ed)?\b|\bsoft(?:er)?\b""").containsMatchIn(l) -> AppFont.ROUNDED
                r("""\bgeometric\b|\bcircular\b""").containsMatchIn(l) -> AppFont.GEOMETRIC
                r("""\b(?:og|original|plain|default system|system|phone'?s|device)\b""").containsMatchIn(l) -> AppFont.OG
                r("""\b(?:quado|default|app'?s own)\b""").containsMatchIn(l) -> AppFont.QUADRANT
                else -> null
            }
            if (font != null) {
                if (!font.allowedOn(plan)) return Request.Refused("${font.label} is one of the typefaces that come with Plus. Quado and OG are yours on Free. Settings → Account has the details.")
                return if (r("""\bnotes?\b""").containsMatchIn(l)) set("noteFont", font.key, settings.noteFont, "Notes in ${font.label}")
                else set("font", font.key, settings.font, "${font.label} typeface")
            }
        }
        if (r("""\b(?:text|font|everything|writing|words|letters|ui|app|size|scale)\b""").containsMatchIn(l) && r("""\b(?:bigger|larger|smaller|tinier|increase|decrease|bump up)\b|\d{2,3}\s*%|\b(?:reset|normal|default|regular)\b.*\b(?:size|scale)\b""").containsMatchIn(l)) {
            val now = settings.uiScale
            val pct = Regex("""(\d{2,3})\s*%""").find(l)?.groupValues?.get(1)?.toFloatOrNull()?.div(100f)
            val next = when {
                pct != null -> pct
                r("""\b(?:reset|normal|default|regular)\b""").containsMatchIn(l) -> 1f
                r("""\b(?:smaller|tinier|decrease|shrink|less)\b""").containsMatchIn(l) -> now - 0.1f
                else -> now + 0.1f
            // The computer draws 0.8 to 2, the phone 1 to 1.5 (ui Theme scaleRange).
            }.coerceIn(if (desktop) 0.8f else 1f, if (desktop) 2f else 1.5f)
            if (next == now) return Request.Refused(if (next >= (if (desktop) 2f else 1.5f)) "That's already the largest size." else "That's already the smallest size.")
            return set("uiScale", next.toDouble().fixed(2), now.toDouble().fixed(2), "Size ${kotlin.math.floor(next * 100.0 + 0.5).toLong()}%")
        }
        if (r("""\banimations?\b|\bmotion\b|\btransitions?\b""").containsMatchIn(l) && only(l, ANIMATION_WORDS)) {
            val level = when {
                r("""\b(?:minimal|less|fewer|reduce|reduced|calmer|subtle)\b""").containsMatchIn(l) -> AnimationLevel.MINIMAL
                OFF.containsMatchIn(l) || r("""\bnone\b|\bno\b""").containsMatchIn(l) -> AnimationLevel.NONE
                ON.containsMatchIn(l) || r("""\b(?:full|all|more)\b""").containsMatchIn(l) -> AnimationLevel.FULL
                else -> null
            }
            if (level != null) return set("animations", level.key, settings.animations, "Animations: ${level.label}")
        }

        // ---- sounds and alerts ----
        if ((r("""\bsounds?\b|\btones?\b|\bchimes?\b|\bsfx\b|\bclicks?\b""").containsMatchIn(l) || r("""^\s*(?:mute|unmute|silence)\b""").containsMatchIn(l)) && only(l, SOUND_WORDS)) {
            val on = when {
                r("""\bunmute\b""").containsMatchIn(l) -> true
                OFF.containsMatchIn(l) -> false
                ON.containsMatchIn(l) -> true
                else -> null
            }
            if (on != null) return set("soundEnabled", on.toString(), settings.soundEnabled.toString(), if (on) "Sounds on" else "Sounds off")
        }
        // "Disable the fraud alerts on my card by Friday" is a task: nothing but the app's notifications (7.20).
        if (r("""\bnotifications?\b|\balerts\b""").containsMatchIn(l) && only(l, setOf("notifications", "notification", "alerts", "alert", "push"))) {
            val on = when { OFF.containsMatchIn(l) -> false; ON.containsMatchIn(l) -> true; else -> null }
            if (on != null) return set("notificationsEnabled", on.toString(), settings.notificationsEnabled.toString(), if (on) "Notifications on" else "Notifications off")
        }
        // "Remind me 30 minutes before things by default" (7.6.10) as well as "default reminder 30 minutes".
        if (r("""\bdefault reminder\b|\breminders? (?:by default|default)\b|\balways remind me\b|\bremind me\b.{0,40}\bby default\b|\bdefault (?:alert|notification)\b""").containsMatchIn(l)) {
            val none = r("""\b(?:none|no reminder|off|never|don'?t)\b""").containsMatchIn(l)
            val m = Regex("""(\d+(?:\.\d+)?|an?|one|half an?)\s*(minutes?|mins?|min|hours?|hrs?|hr|days?)""", RegexOption.IGNORE_CASE).find(l)
            val minutes = when {
                none -> Reminder.NONE
                m != null -> {
                    val n = m.groupValues[1].lowercase().let { if (it.startsWith("half")) 0.5 else it.toDoubleOrNull() ?: 1.0 }
                    val u = m.groupValues[2].lowercase()
                    (n * when { u.startsWith("h") -> 60; u.startsWith("d") -> 1440; else -> 1 }).toInt()
                }
                r("""\bat the time\b|\bon time\b""").containsMatchIn(l) -> 0
                else -> null
            }
            if (minutes != null) return set("defaultReminderMin", minutes.toString(), settings.defaultReminderMin.toString(),
                if (minutes == Reminder.NONE) "No reminder by default" else "Remind ${Reminder.label(minutes)} by default")
        }

        // ---- how things are shown ----
        // A view, said with nothing else: "print the month calendar" is a task (7.20).
        if (r("""\bcalendar\b""").containsMatchIn(l) && r("""\b(?:view|layout|as|look|style|display)\b""").containsMatchIn(l) &&
            only(l, setOf("calendar", "agenda", "list", "stack", "stacked", "compact", "dots", "grid", "month", "monthly", "detailed", "week", "weekly", "time", "hours", "hour", "by"))) {
            val view = when {
                r("""\b(?:agenda|list)\b""").containsMatchIn(l) -> CalendarView.AGENDA
                r("""\bstack(?:ed)?\b""").containsMatchIn(l) -> CalendarView.STACKED
                r("""\b(?:compact|dots|grid|month)\b""").containsMatchIn(l) -> CalendarView.COMPACT
                r("""\b(?:detailed|week|weekly|time grid|hours)\b""").containsMatchIn(l) -> CalendarView.DETAILED
                else -> null
            }
            if (view != null) return set("calendarView", view.key, settings.calendarView, "Calendar: ${view.label}")
        }
        if (r("""\bnotes?\b""").containsMatchIn(l) && r("""\b(?:view|layout|show|as|display|look)\b""").containsMatchIn(l) &&
            only(l, setOf("notes", "note", "cards", "grid", "tiles", "list", "lines", "rows") + NotesView.entries.map { it.label.lowercase() })) {
            val view = NotesView.entries.firstOrNull { r("""\b${it.label}\b""").containsMatchIn(l) }
                ?: if (r("""\b(?:cards|grid|tiles)\b""").containsMatchIn(l)) NotesView.BOXES
                // List is gone (6.34.0); its nearest look is Compact.
                else if (r("""\b(?:list|lines|rows)\b""").containsMatchIn(l)) NotesView.COMPACT else null
            if (view != null) return set("notesView", view.key, settings.notesView, "Notes: ${view.label}")
        }
        if (r("""\b(?:matrix|tasks?|to-?dos?)\b""").containsMatchIn(l) && r("""\b(?:as a list|list view|list mode|plain list|as the matrix|matrix view|matrix mode|four boxes|grid)\b""").containsMatchIn(l)) {
            val mode = if (r("""\blist\b""").containsMatchIn(l)) "list" else "matrix"
            return set("matrixMode", mode, settings.matrixMode, if (mode == "list") "Tasks as a list" else "Tasks as the matrix")
        }
        // One bottom bar since 7.7.0 (the user's play testers: Settings in the middle broke the swipe
        // between Matrix, Quado, Calendar and Notes): asked for the old one, Quado says where Settings is.
        if (!desktop && r("""\b(?:bottom bar|nav(?:igation)? bar|tab bar|navbar)\b""").containsMatchIn(l) && r("""\b(?:middle|centre|center|five tabs|settings tab)\b""").containsMatchIn(l)) {
            return Request.Refused(NAV_SETTINGS)
        }
        if (desktop && r("""\b(?:sidebar|side bar|sections|nav(?:igation)?)\b""").containsMatchIn(l)) {
            // Moving the sidebar to another edge was cut on 2026-11-28 (one layout since 2026-11-27).
            DesktopNav.entries.firstOrNull { r("""\b${it.label}\b""").containsMatchIn(l) }?.let {
                return Request.Refused("The sidebar stays on the left now. The button at its top folds it away when you want the room.")
            }
        }

        // ---- focus timer ----
        // The focus timer's own lengths, nothing else: "set a timer for 10 minutes", "a break at 3pm" are not settings (7.20).
        if (r("""\b(?:focus|pomodoro|break)s?\s+(?:length|lengths|sessions?|timer)\b|\b(?:sessions|breaks)\s+(?:of|to)\b""").containsMatchIn(l) &&
            only(l, setOf("focus", "pomodoro", "timer", "break", "breaks", "length", "lengths", "session", "sessions", "minutes", "minute", "mins", "min", "m", "long", "of"))) {
            Regex("""(\d{1,3})\s*(?:minutes?|mins?|min|m)\b""", RegexOption.IGNORE_CASE).find(l)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
                return if (r("""\bbreak\b""").containsMatchIn(l)) set("breakLengthMin", n.coerceIn(1, 60).toString(), settings.breakLengthMin.toString(), "Breaks of ${n.coerceIn(1, 60)} min")
                else n.coerceIn(com.quadrant.core.data.FocusLengths.MIN, com.quadrant.core.data.FocusLengths.MAX).let { m -> set("focusLengthMin", m.toString(), settings.focusLengthMin.toString(), "Focus sessions of $m min") }
            }
        }

        // ---- behaviour ----
        if (r("""\b(?:confirm|ask (?:me )?before)\b.*\bdelet""").containsMatchIn(l)) {
            val on = !OFF.containsMatchIn(l) && !r("""\bdon'?t\b|\bstop\b""").containsMatchIn(l)
            return set("confirmDelete", on.toString(), settings.confirmDelete.toString(), if (on) "Asks before deleting" else "Deletes without asking")
        }
        if (r("""\bauto-?save\b""").containsMatchIn(l)) {
            val on = !OFF.containsMatchIn(l)
            return set("notesAutosave", on.toString(), settings.notesAutosave.toString(), if (on) "Notes save as you type" else "Notes save with the Save button")
        }
        if (r("""\btrash\b|\bbin\b""").containsMatchIn(l)) {
            // "Put the trash out in 3 days" is a chore: only keep/after/for N days is the setting (7.20).
            if (!r("""\bout\b""").containsMatchIn(l)) Regex("""\b(?:keep|keeps|kept|after|for)\b.*?\b(\d{1,3})\s*days?""").find(l)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
                return set("trashKeepDays", n.coerceIn(1, 365).toString(), settings.trashKeepDays.toString(), "Trash kept ${n.coerceIn(1, 365)} days")
            }
        }
        // Purpose themes were cut on 2026-11-28 (the user: "no one will use that"); the words get an answer, not a change.
        Purpose.entries.firstOrNull { p -> r("""\b(?:set (?:it |things |the app )?up for|purpose|mode for|i'?m using (?:this|it) for)\b.*\b${p.label.substringBefore(' ')}\b""").containsMatchIn(l) }?.let {
            return Request.Refused("Quado no longer has themes for study, work or home. Tell it about you in Settings, Quado, and it fits its answers to that.")
        }
        // The whole message, and a name: "set a reminder for Dad to call me back" is not "Back" (7.20).
        Regex("""(?i)^\s*(?:(?:hey|ok|okay)\s+)?(?:quado[,:]?\s+)?(?:please\s+)?(?:call me|my name is|my name's)\s+(\p{L}[\p{L}'-]{0,30})(?:\s+(?:please|from now on))?\s*$""").find(t)
            ?.takeIf { it.groupValues[1].lowercase() !in NOT_NAMES }?.let { m ->
            val name = m.groupValues[1].replaceFirstChar { it.uppercase() }
            return set("userName", name, settings.userName, "I'll call you $name")
        }

        // ---- locks and sync, which depend on the plan ----
        if (r("""\b(?:app lock|lock the app|fingerprint|face unlock|biometric|pin lock)\b""").containsMatchIn(l)) {
            val on = !OFF.containsMatchIn(l)
            if (!on && !settings.appLock) return Request.Refused("The app lock is already off.")
            if (on && settings.appLock) return Request.Refused("The app lock is already on.")
            if (!plan.has(Feature.APP_LOCK)) return Request.Refused("The app lock comes with Plus. Settings → Account has the details.")
            // Never from chat (7.20.0): Settings → Privacy sets it up (fingerprint check, or the computer's password)
            // and asks for you before it comes off, so someone holding the open device can't switch it.
            return Request.Refused("Settings → Privacy turns the app lock ${if (on) "on, and sets it up" else "off, after checking it's you"}.")
        }
        if (r("""\b(?:wi-?fi sync|sync over wi-?fi|lan sync|nearby sync)\b""").containsMatchIn(l)) {
            // Sync over WiFi was retired on 2026-11-28: linked devices sync through Quado.
            return Request.Refused("Sync over WiFi is gone. Link your devices in Settings, Sync, and they keep each other in step.")
        }
        if (r("""\bencrypt(?:ed)? backups?\b|\bbackups? with a password\b""").containsMatchIn(l)) {
            if (!plan.has(Feature.ENCRYPTED_BACKUP)) return Request.Refused("Encrypted backups come with Plus. Settings → Account has the details.")
            val on = !OFF.containsMatchIn(l)
            return set("backupEncrypt", on.toString(), settings.backupEncrypt.toString(), if (on) "Backups encrypted" else "Backups not encrypted")
        }
        // Auto Brief (7.7.6; the morning summary before): on or off, a time, and which days.
        if (r("""\b(?:auto ?brief(?:ing)?s?|morning (?:summary|briefing|digest|brief))\b""").containsMatchIn(l)) {
            val on = !OFF.containsMatchIn(l)
            val days = when {
                r("""\bweekdays?\b|\bmonday to friday\b|\bwork ?days?\b""").containsMatchIn(l) -> com.quadrant.core.data.AutoBrief.Days.WEEKDAYS.key
                r("""\bweekends?\b""").containsMatchIn(l) -> com.quadrant.core.data.AutoBrief.Days.WEEKENDS.key
                r("""\bevery ?day\b|\bdaily\b|\ball week\b""").containsMatchIn(l) -> com.quadrant.core.data.AutoBrief.Days.EVERY.key
                else -> null
            }
            if (on && days != null) return set("autoBriefDays", days, settings.autoBriefDays, "Auto Brief on ${com.quadrant.core.data.AutoBrief.daysLabel(days).lowercase()}")
            val time = Regex("""(?i)\bat\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""").find(l)?.let { m ->
                var h = m.groupValues[1].toInt()
                val mer = m.groupValues[3]
                if (h > (if (mer.isEmpty()) 23 else 12) || (m.groupValues[2].toIntOrNull() ?: 0) > 59) return@let null
                if (mer == "pm" && h < 12) h += 12
                if (mer == "am" && h == 12) h = 0
                "${h.pad2()}:${m.groupValues[2].ifBlank { "00" }}"
            }
            if (time != null && on) return set("morningSummaryTime", time, settings.morningSummaryTime, "Auto Brief at ${com.quadrant.core.time.Dates.timeShort(time)}")
            return set("morningSummary", on.toString(), settings.morningSummary.toString(), if (on) "Auto Brief on" else "Auto Brief off")
        }
        return null
    }

    /** Writes one change onto [s]. Unknown keys leave it as it was. */
    fun apply(s: Settings, key: String, value: String): Settings = when (key) {
        "themeMode" -> s.copy(themeMode = value)
        "palette" -> s.copy(palette = value)
        "font" -> s.copy(font = value)
        "noteFont" -> s.copy(noteFont = value)
        "uiScale" -> s.copy(uiScale = value.toFloatOrNull() ?: s.uiScale)
        "animations" -> s.copy(animations = value)
        "soundEnabled" -> s.copy(soundEnabled = value.toBoolean())
        "notificationsEnabled" -> s.copy(notificationsEnabled = value.toBoolean())
        "defaultReminderMin" -> s.copy(defaultReminderMin = value.toIntOrNull() ?: s.defaultReminderMin)
        "calendarView" -> s.copy(calendarView = value)
        "notesView" -> s.copy(notesView = value)
        "tileLook" -> s.copy(tileLook = value)
        "icsNotice" -> s.copy(icsNotice = value.toBoolean())
        "planTomorrowAt" -> s.copy(planTomorrowAt = value)
        "replanWatch" -> s.copy(replanWatch = value.toBoolean())
        "briefCard" -> s.copy(briefCard = value.toBoolean())
        "helpersOff" -> s.copy(helpersOff = value)
        "promisesSeen" -> s.copy(promisesSeen = value)
        "restDays" -> s.copy(restDays = value)
        "carryAskedOn" -> s.copy(carryAskedOn = value)
        "focusDay" -> s.copy(focusDay = value)
        "matrixMode" -> s.copy(matrixMode = value)
        "desktopNav" -> s.copy(desktopNav = value)
        "focusLengthMin" -> s.copy(focusLengthMin = value.toIntOrNull() ?: s.focusLengthMin)
        "breakLengthMin" -> s.copy(breakLengthMin = value.toIntOrNull() ?: s.breakLengthMin)
        "confirmDelete" -> s.copy(confirmDelete = value.toBoolean())
        "notesAutosave" -> s.copy(notesAutosave = value.toBoolean())
        "trashKeepDays" -> s.copy(trashKeepDays = value.toIntOrNull() ?: s.trashKeepDays)
        "purpose" -> Purpose.fromKey(value).let { p ->
            s.copy(purpose = p.key, palette = p.palette.key, calendarView = p.calendarView, notesView = p.notesView, matrixMode = p.matrixMode)
        }
        "userName" -> s.copy(userName = value)
        "appLock" -> s.copy(appLock = value.toBoolean())
        "backupEncrypt" -> s.copy(backupEncrypt = value.toBoolean())
        "morningSummary" -> s.copy(morningSummary = value.toBoolean())
        "morningSummaryTime" -> s.copy(morningSummary = true, morningSummaryTime = value)
        "autoBriefDays" -> s.copy(morningSummary = true, autoBriefDays = value)
        "autoBriefWeek" -> s.copy(autoBriefWeek = value.toBoolean())
        // On at a time, or "off": one change, so its Undo turns it off again (7.0.0 review).
        "morningSummaryPlan" -> if (value == "off") s.copy(morningSummary = false) else s.copy(morningSummary = true, morningSummaryTime = value)
        // Quado's tailoring (7.0.0).
        "quadoProfile" -> s.copy(quadoProfile = value.take(600))
        "dayStart" -> s.copy(dayStart = value)
        "dayEnd" -> s.copy(dayEnd = value)
        "tailorAllowed" -> s.copy(tailorAllowed = value.toBoolean())
        else -> s
    }

    /** Everything Quado can change and open, laid out to scan. */
    const val ABILITIES = """Here's what I can change for you. Every change has an Undo.
## Looks
- Light, dark or black theme
- The accent colour
- The typeface, for the whole app or just notes
- Text size and how much things move
## Alerts
- Sounds and notifications on or off
- The default reminder
- Auto Brief: your day in rows, at the time and on the days you pick
## Layout
- Calendar and notes views
- Tasks as the matrix or a plain list
## Other settings
- Focus and break lengths
- Asking before deleting, autosave, how long the trash keeps things
- What I call you
- Encrypted backups, on plans that include them
## Screens I can open
- Settings, Completed, Performance, PDF tools
- Habits, Templates, the weekly review
- The list builder and listening mode
Try “switch to dark mode”, “make the text bigger” or “open Completed”."""
}
