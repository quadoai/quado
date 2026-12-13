package com.quadrant.ui

import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper


import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.scale
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.assist.Quado
import kotlinx.coroutines.launch
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.*

/**
 * The Quado tab. The four cells of the mark sit in the corners of the screen, the
 * conversation lives in the middle, and the one thing to touch — the composer — is at the
 * bottom under the thumb.
 */
@Composable
fun AssistantScreen(
    calendars: List<UserCalendar>,
    defaultReminder: Int,
    userName: String,
    /** The opening line, from [com.quadrant.core.assist.Greetings]. */
    prompt: String,
    /** False only while the bundled model is still being unpacked on first launch. */
    ready: Boolean,
    /** True while this tab is the one on screen; drives the opening animation. */
    active: Boolean = true,
    /** What today looks like, so the tab says something useful before you type. */
    dueToday: Int,
    overdue: Int,
    nextUp: String?,
    tasks: List<com.quadrant.core.data.Task>,
    events: List<com.quadrant.core.data.Event>,
    notes: List<com.quadrant.core.data.Note>,
    profile: Quado.Profile = Quado.Profile(),
    history: List<com.quadrant.core.data.QuadoQuery> = emptyList(),
    onRemember: (String) -> Unit = {},
    onForget: (String) -> Unit = {},
    onUndo: (Suggestion) -> Unit = {},
    onSay: (String) -> Unit = {},
    onAccept: (Suggestion) -> Unit,
    /** What Quado needs to work the app itself and the routines. */
    settings: com.quadrant.core.data.Settings? = null,
    habits: List<com.quadrant.core.data.Habit> = emptyList(),
    templates: List<com.quadrant.core.data.Template> = emptyList(),
    stats: com.quadrant.core.data.Stats = com.quadrant.core.data.Stats(),
    /** Something to send as soon as it arrives — a list from the builder, a note sent to Quado. */
    pendingSend: String? = null,
    onPendingSent: () -> Unit = {},
    /**
     * Each answer as plain words, for the tour's practice card, which covers the chat, and what
     * it put in the app, so the tour can take it away again.
     */
    onAnswered: (String, List<Suggestion>) -> Unit = { _, _ -> },
    /** Ticks up to start a new conversation from outside (the tour clears its practice chat). */
    clearChat: Int = 0,
    /** Every request as it is sent, before it is answered (the tour counts its practice asks). */
    onAsked: (String) -> Unit = {},
    /** Words to put in the box, ready to change and send (the tour's shapes). */
    fill: String? = null,
    onFilled: () -> Unit = {},
    /** Room kept above the conversation for something laid over it (the tour's practice card). */
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** Ticks up to start listening, or to put the keyboard up (the Quado tiles). */
    listenNow: Int = 0,
    focusNow: Int = 0,
    onListenedNow: () -> Unit = {},
    onFocusedNow: () -> Unit = {},
    onOpenList: (String) -> Unit = {},
    onListen: (com.quadrant.core.assist.ListenMode) -> Unit = {},
    room: com.quadrant.core.data.Quota.State? = null,
    onRoomFull: () -> Unit = {},
    onScheduleIt: ((String, Boolean) -> Unit)? = null,
    schedule: Pair<String, Quado.Answer>? = null,
    onScheduleTaken: () -> Unit = {},
    chatsNow: Int = 0,
    onChatsNow: () -> Unit = {},
) {
    // The big mark that split to the corners behind this page is gone (2026-11-27, the user: it
    // looked out of place); the page is plain paper now, like the others.
    Box(modifier = Modifier.fillMaxSize()) {
        AssistantPanel(
            calendars = calendars,
            defaultReminder = defaultReminder,
            greeting = prompt,
            ready = ready,
            notes = notes,
            onAccept = onAccept,
            today = TodayGlance(dueToday, overdue, nextUp),
            tasks = tasks,
            events = events,
            profile = profile,
            history = history,
            onRemember = onRemember,
            onForget = onForget,
            onUndo = onUndo,
            onSay = onSay,
            settings = settings,
            habits = habits,
            templates = templates,
            stats = stats,
            pendingSend = pendingSend,
            onPendingSent = onPendingSent,
            onAnswered = onAnswered,
            clearChat = clearChat,
            onAsked = onAsked,
            fill = fill,
            onFilled = onFilled,
            topInset = topInset,
            listenNow = listenNow,
            focusNow = focusNow,
            onListenedNow = onListenedNow,
            onFocusedNow = onFocusedNow,
            onOpenList = onOpenList,
            onListen = onListen,
            room = room,
            onRoomFull = onRoomFull,
            onScheduleIt = onScheduleIt,
            schedule = schedule,
            onScheduleTaken = onScheduleTaken,
            chatsNow = chatsNow,
            onChatsNow = onChatsNow,
            modifier = Modifier.fillMaxSize().statusBarsPadding().tutorialAnchor("quado.page"),
        )
    }
}

/** A one-line read on the day, shown under the greeting when nothing has been asked yet. */
data class TodayGlance(val dueToday: Int, val overdue: Int, val nextUp: String?) {
    fun line(): String {
        val bits = buildList {
            if (overdue > 0) add("$overdue still open from before")
            if (dueToday > 0) add("$dueToday due today")
            nextUp?.let { add("next: $it") }
        }
        return if (bits.isEmpty()) "Nothing due and nothing scheduled today." else bits.joinToString(" · ").replaceFirstChar { it.uppercase() }
    }
}

/**
 * What is typed to Quado, held as a plain value that only the text box itself reads while it
 * draws. `var text by draft` keeps the rest of the screen reading and setting a plain string.
 *
 * History, so nobody walks back into either trap:
 * - 6.28.0: the String field made the whole Quado screen redraw on every key, and on a slow phone
 *   the keyboard read stale text, so a held delete moved letters onto the word before. The fix
 *   was the newer TextFieldState field.
 * - 7.0.6 (the user's video): that newer field (foundation 1.6.8) restarts the keyboard whenever
 *   the text changes by anything other than the keyboard's own text input. The stock Android
 *   keyboard (GrapheneOS) sends digits as key presses, so every digit restarted it, and a restart
 *   throws it back to letters. Gboard sends digits as text, which is why the emulator never
 *   showed it. The classic field takes key presses without a restart.
 * So: the classic field again, but only [ComposerField] reads [value] while drawing; the screen
 * reads whether there is text through `derivedStateOf`, which changes only when that flips.
 */
class QuadoDraft(initial: String) {
    var value by mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(initial.length)))
    operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String = value.text
    operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, v: String) {
        if (v != value.text) value = androidx.compose.ui.text.input.TextFieldValue(v, androidx.compose.ui.text.TextRange(v.length))
    }
}

/** One message in the thread. */
private sealed interface Msg {
    /** [picks]: what was picked from the @ list for it, so its chips are drawn as they were in the box. */
    data class User(val text: String, val picks: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList()) : Msg
    /** [saved]/[savedMade]: what a reopened chat's answer did, shown as it was and never done again. */
    data class Bot(
        val answer: Quado.Answer, val accepted: Set<Int> = emptySet(),
        val saved: List<com.quadrant.core.assist.QuadoChats.Item> = emptyList(), val savedMade: List<Quado.Made> = emptyList(),
    ) : Msg
}

/** The chat on Quado's page, kept while the app runs so leaving the tab and coming back finds it (7.6.6). */
private object LiveChat {
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class) fun newId() = kotlin.uuid.Uuid.random().toString()
    var id: String = newId()
    var createdAt: Long = nowMillis()
    var messages: List<Msg> = emptyList()
    /** The last tour clear acted on, so returning to the page doesn't clear again. */
    var clearedAt: Int = 0
}

/** Shared by the tab and the widget dialog. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AssistantPanel(
    calendars: List<UserCalendar>,
    defaultReminder: Int,
    greeting: String,
    onAccept: (Suggestion) -> Unit,
    modifier: Modifier = Modifier,
    ready: Boolean = true,
    notes: List<com.quadrant.core.data.Note> = emptyList(),
    compact: Boolean = false,
    initialText: String = "",
    today: TodayGlance? = null,
    tasks: List<com.quadrant.core.data.Task> = emptyList(),
    events: List<com.quadrant.core.data.Event> = emptyList(),
    profile: Quado.Profile = Quado.Profile(),
    history: List<com.quadrant.core.data.QuadoQuery> = emptyList(),
    onRemember: (String) -> Unit = {},
    onForget: (String) -> Unit = {},
    /** Removes something Quado added a moment ago, for the Undo under each row. */
    onUndo: (Suggestion) -> Unit = {},
    /** A line for the banner — used when speech can't start. */
    onSay: (String) -> Unit = {},
    settings: com.quadrant.core.data.Settings? = null,
    habits: List<com.quadrant.core.data.Habit> = emptyList(),
    templates: List<com.quadrant.core.data.Template> = emptyList(),
    stats: com.quadrant.core.data.Stats = com.quadrant.core.data.Stats(),
    pendingSend: String? = null,
    onPendingSent: () -> Unit = {},
    onAnswered: (String, List<Suggestion>) -> Unit = { _, _ -> },
    clearChat: Int = 0,
    onAsked: (String) -> Unit = {},
    fill: String? = null,
    onFilled: () -> Unit = {},
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** Starts listening as soon as it opens (the Quick Settings tile that speaks to Quado). */
    listenOnOpen: Boolean = false,
    listenNow: Int = 0,
    focusNow: Int = 0,
    onListenedNow: () -> Unit = {},
    onFocusedNow: () -> Unit = {},
    /** Opens the list builder, carrying whatever is typed so far. Null hides the chip (the widget). */
    onOpenList: ((String) -> Unit)? = null,
    onListen: ((com.quadrant.core.assist.ListenMode) -> Unit)? = null,
    /** The room left on the plan; null where it isn't known (the widget, which the repository guards). */
    room: com.quadrant.core.data.Quota.State? = null,
    /** Brings up the room card when an answer would make more than there is room for. */
    onRoomFull: () -> Unit = {},
    /**
     * Opens Schedule it (7.7.0) with the words given; true when they should be read and checked at
     * once (a long list sent from the box). Null hides the button (the widget's sheet).
     */
    onScheduleIt: ((String, Boolean) -> Unit)? = null,
    /** A schedule checked over and added (by the host): the list as written, and what went in. */
    schedule: Pair<String, Quado.Answer>? = null,
    onScheduleTaken: () -> Unit = {},
    /** Ticks to open the chats panel (Quado was asked to). */
    chatsNow: Int = 0,
    onChatsNow: () -> Unit = {},
) {
    val quadoHost = LocalQuadoHost.current
    val brain = quadoHost.brain
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val draft = remember { QuadoDraft(initialText) }
    var text by draft
    // Things picked from the @ list (7.2.0), handed to Quado with the message.
    val picked = remember { androidx.compose.runtime.mutableStateListOf<com.quadrant.core.assist.Mentions.Candidate>() }
    // The chip tapped to swap, while the list offers its swaps.
    var swapping by remember { mutableStateOf<com.quadrant.core.assist.Mentions.Chip?>(null) }
    val everything = remember(tasks, events, notes) { com.quadrant.core.assist.Mentions.all(tasks, events, notes) }
    // Quado's chats (7.6.6): the page keeps its chat across tabs, and every chat is saved on the phone.
    val chatsOn = !compact
    LaunchedEffect(Unit) { quadoHost.loadChats() }
    val chats by com.quadrant.core.assist.QuadoChatStore.chats.collectAsState()
    var chatId by remember { mutableStateOf(LiveChat.id) }
    var messages by remember { mutableStateOf(if (chatsOn) LiveChat.messages else emptyList()) }
    var chatsOpen by remember { mutableStateOf(false) }
    var waveTick by remember { mutableStateOf(0) }
    val waves = Motion.decorative
    var thinking by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    // Editing a request that already put things in the app: the old things go, the new ones come in.
    var editing by remember { mutableStateOf(false) }
    val gate = rememberGate()
    val sfx = com.quadrant.ui.LocalSfx.current
    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current

    val lastBot = messages.lastOrNull { it is Msg.Bot } as? Msg.Bot
    /** What an answer put in the app, so the next request can say "that". */
    fun madeBy(answer: Quado.Answer): List<Quado.Made> = answer.items.mapNotNull { p ->
        when (val s = p.suggestion) {
            is Suggestion.NewTask -> Quado.Made("task", s.task.id, s.task.text)
            is Suggestion.NewEvent -> Quado.Made("event", s.event.id, s.event.title)
            is Suggestion.NewNote -> Quado.Made("note", s.note.id, s.note.title)
            else -> null
        }
    }

    fun undoOf(p: Quado.Proposal): Suggestion? = when (val s = p.suggestion) {
        is Suggestion.NewTask -> Suggestion.DeleteTask(s.task, "Replaced")
        is Suggestion.NewEvent -> Suggestion.DeleteEvent(s.event, "Replaced")
        is Suggestion.NewNote -> Suggestion.DeleteNote(s.note, "Replaced")
        else -> null
    }
    fun turns(): List<Quado.Turn> = buildList {
        var pendingUser: String? = null
        messages.forEach { m ->
            when (m) {
                is Msg.User -> pendingUser = m.text
                is Msg.Bot -> pendingUser?.let { u ->
                    add(Quado.Turn(u, m.answer.reply.orEmpty(), m.answer.asks, m.savedMade.ifEmpty { madeBy(m.answer) }, m.answer.focus))
                    pendingUser = null
                }
            }
        }
    }
    fun setAccepted(index: Int, accepted: Set<Int>) {
        messages = messages.mapIndexed { i, m -> if (i == index && m is Msg.Bot) m.copy(accepted = accepted) else m }
    }

    fun send(request: String) {
        val t = request.trim()
        if (t.isBlank() || thinking) return
        // A whole list at once goes through Schedule it's check over first (7.7.0, the user).
        val open = onScheduleIt
        if (open != null && !editing && picked.none { m -> t.contains("@" + m.title) } && com.quadrant.core.assist.ScheduleIt.wants(t)) {
            sfx(Sound.TAP); text = ""; open(t, true); return
        }
        sfx(Sound.SEND)
        thinking = true
        startedAt = System.nanoTime()
        val replacing = if (editing) lastBot?.let { b -> b.answer.items.filterIndexed { i, _ -> i in b.accepted }.mapNotNull(::undoOf) }.orEmpty() else emptyList()
        val wasEditing = editing
        editing = false
        val priorTurns = turns()
        // A note handed over from Notes shows as the note, not as the hand-over itself.
        // A note, task or event handed over shows as the thing itself, not as the hand over.
        messages = messages + Msg.User(com.quadrant.core.assist.Focus.userLine(t, tasks, events, notes) ?: t, picked.filter { m -> t.contains("@" + m.title) })
        onAsked(t)
        if (!com.quadrant.core.assist.NoteHandoff.isToken(t) && !com.quadrant.core.assist.Focus.isToken(t)) onRemember(t)
        text = ""
        scope.launch {
            val mentions = picked.filter { m -> t.contains("@" + m.title) }.map { it.made }
            picked.clear()
            val answer = Quado.plan(
                brain, t, calendars, defaultReminder, tasks = tasks, events = events, notes = notes, profile = profile, turns = priorTurns,
                settings = settings, habits = habits, templates = templates, stats = stats, mentions = mentions,
            )
            // What was asked for goes in straight away — the row then offers Undo. Anything that
            // removes something still waits for a tap; that one is not ours to guess at.
            val wanted = answer.items.indices.filter { answer.items[it].suggestion !is Suggestion.DeleteTask &&
                answer.items[it].suggestion !is Suggestion.DeleteEvent && answer.items[it].suggestion !is Suggestion.DeleteNote }.toSet()
            // Out of room: say so, rather than "Filed" over something the repository then turns away.
            // Changes to what's already there still go through; only the new things wait.
            val auto = com.quadrant.core.data.Quota.fits(answer.items.map { it.suggestion }, wanted, room)
            val full = auto != wanted
            auto.forEach { onAccept(answer.items[it].suggestion) }
            var bot = if (full) {
                onRoomFull()
                Msg.Bot(answer.copy(reply = room!!.refusal + ".", failed = true, items = answer.items.filterIndexed { i, _ -> i in auto }), auto.indices.toSet())
            } else Msg.Bot(answer, auto)
            // The edited request replaces what the earlier one created: out with the old, in with the new.
            if (!full && wasEditing && replacing.isNotEmpty() && !answer.failed && answer.items.isNotEmpty()) {
                replacing.forEach(onAccept)
                bot = Msg.Bot(answer.copy(reply = (answer.reply?.let { "$it " } ?: "") + "Replaced what the earlier request added."), auto)
            }
            messages = messages + bot
            onAnswered(
                bot.answer.reply?.takeIf { it.isNotBlank() }?.lines()?.joinToString("\n") { it.removePrefix("## ").removePrefix("- ") }
                    ?: bot.answer.items.joinToString(", ") { it.suggestion.title },
                auto.map { answer.items[it].suggestion },
            )
            // A refusal or a miss should not sound like a success.
            sfx(if (answer.failed || answer.items.isEmpty() && answer.options.isEmpty()) Sound.NOPE else Sound.REPLY)
            thinking = false
        }
    }
    LaunchedEffect(chatsNow) { if (chatsNow > 0 && chatsOn) { onChatsNow(); kotlinx.coroutines.delay(300); chatsOpen = true } }
    // A checked schedule the host has just added (7.7.0): the chat shows the list and what went
    // in, each row with its own Undo.
    LaunchedEffect(schedule, thinking) {
        val (list, answer) = schedule ?: return@LaunchedEffect
        if (thinking) return@LaunchedEffect
        onScheduleTaken()
        if (answer.items.isEmpty()) return@LaunchedEffect
        messages = messages + Msg.User(com.quadrant.core.assist.ScheduleIt.asked(list)) + Msg.Bot(answer, answer.items.indices.toSet())
    }
    /** This chat as it is stored: each request with what came back. */
    fun entries(): List<com.quadrant.core.assist.QuadoChats.Entry> = buildList {
        var user: String? = null
        messages.forEach { m ->
            when (m) {
                is Msg.User -> user = m.text
                is Msg.Bot -> {
                    val a = m.answer
                    add(com.quadrant.core.assist.QuadoChats.Entry(
                        user = user.orEmpty(), reply = a.reply.orEmpty(), options = a.options, optionHeads = a.optionHeads,
                        look = (a.look ?: com.quadrant.core.assist.ReplyCard.of(a).emblem).name, demo = a.demo, failed = a.failed,
                        items = m.saved.ifEmpty { a.items.mapIndexed { i, p -> com.quadrant.core.assist.QuadoChats.Item(com.quadrant.core.assist.QuadoChats.kindOf(p.suggestion), p.suggestion.title, p.details, i in m.accepted) } },
                        made = m.savedMade.ifEmpty { madeBy(a) }, focus = a.focus, soft = a.soft,
                    ))
                    user = null
                }
            }
        }
    }
    /** A stored chat, shown again: its answers are read, never applied a second time. */
    fun restore(chat: com.quadrant.core.assist.QuadoChats.Chat): List<Msg> = chat.entries.flatMap { e ->
        listOfNotNull(
            e.user.takeIf { it.isNotBlank() }?.let { Msg.User(it) },
            Msg.Bot(
                Quado.Answer(
                    emptyList(), reply = e.reply, failed = e.failed, options = e.options, focus = e.focus,
                    look = e.look?.let { l -> runCatching { com.quadrant.core.assist.ReplyCard.Emblem.valueOf(l) }.getOrNull() },
                    demo = e.demo, optionHeads = e.optionHeads, soft = e.soft,
                ),
                saved = e.items, savedMade = e.made,
            ),
        )
    }
    fun keepChat() {
        if (!chatsOn || messages.none { it is Msg.Bot }) return
        val es = entries()
        val first = es.firstOrNull { it.user.isNotBlank() }?.user.orEmpty()
        val old = chats.firstOrNull { it.id == chatId }
        // Only a chat that changed is saved: reading an old one must not move it to Today.
        if (old != null && old.entries == es) return
        // A new chat is named in a few words from what it did (7.7.6), then Quado's model may name it better once.
        val firstEntry = es.firstOrNull { it.user.isNotBlank() }
        com.quadrant.core.assist.QuadoChatStore.save(com.quadrant.core.assist.QuadoChats.Chat(chatId, old?.title ?: firstEntry?.let { com.quadrant.core.assist.QuadoChats.name(it) } ?: com.quadrant.core.assist.QuadoChats.title(first), LiveChat.createdAt, nowMillis(), es, auto = old?.auto ?: true))
        if (old == null && firstEntry != null) {
            val id = chatId
            scope.launch { com.quadrant.core.assist.QuadoChats.think(brain, firstEntry)?.let { com.quadrant.core.assist.QuadoChatStore.retitle(id, it) } }
        }
    }
    /** A fresh chat. [wave]: the light rolls up the page as it clears (the user's charging wave). */
    fun fresh(wave: Boolean) {
        keepChat()
        if (wave && waves) waveTick++
        messages = emptyList(); text = ""; editing = false
        chatId = LiveChat.newId(); LiveChat.id = chatId; LiveChat.createdAt = nowMillis(); LiveChat.messages = emptyList()
    }
    fun reset() { if (!thinking) { sfx(Sound.TAP); fresh(wave = true) } }
    fun openChat(chat: com.quadrant.core.assist.QuadoChats.Chat) {
        if (thinking) return
        keepChat()
        chatId = chat.id; LiveChat.id = chat.id; LiveChat.createdAt = chat.createdAt
        messages = restore(chat); text = ""; editing = false
        chatsOpen = false
    }
    // The tour's practice chat is cleared and not kept (note 216).
    LaunchedEffect(clearChat) {
        if (clearChat > LiveChat.clearedAt) {
            LiveChat.clearedAt = clearChat
            com.quadrant.core.assist.QuadoChatStore.delete(chatId); messages = emptyList(); fresh(wave = false)
        }
    }
    LaunchedEffect(messages, thinking) {
        if (!chatsOn) return@LaunchedEffect
        LiveChat.messages = messages
        if (!thinking) keepChat()
    }
    LaunchedEffect(fill) { fill?.let { text = it; editing = false; onFilled() } }
    val inset by androidx.compose.animation.core.animateDpAsState(topInset, motionTween(260), label = "quadoInset")
    LaunchedEffect(Unit) { if (initialText.isNotBlank()) send(initialText) }
    // Keyed on thinking too: a request handed over while a reply is still coming (the tour's
    // practice step can do that) goes as soon as the reply lands, rather than being dropped.
    LaunchedEffect(pendingSend, thinking) {
        val p = pendingSend
        if (!p.isNullOrBlank() && !thinking) { onPendingSent(); send(p) }
    }
    // Where the newest request starts in the thread: an answer is read from there down, not from its
    // end (7.6.6, the user: the tips list "do not start at the bottom of the screen").
    var askTop by remember { mutableStateOf(0) }
    LaunchedEffect(messages.size, thinking) {
        if (thinking || messages.lastOrNull() !is Msg.Bot) { scroll.animateScrollTo(scroll.maxValue); return@LaunchedEffect }
        kotlinx.coroutines.delay(40)
        scroll.animateScrollTo((askTop - with(density) { 8.dp.roundToPx() }).coerceIn(0, scroll.maxValue))
    }

    val idle = messages.isEmpty() && !thinking
    val side = if (compact) 0.dp else 20.dp

    Box(modifier) {
    Column(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
        if (!compact) {
            // Quado's bigger tools live behind its name at the top: one place to look. A new chat
            // starts from the top left (7.6.6, the user), the tip sits at the right.
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
                NewChatButton(Modifier.align(Alignment.CenterStart).padding(start = side), enabled = !thinking) { reset() }
                QuadoTools(
                    hint = idle,
                    templates = templates.map { it.name },
                    canRestart = messages.isNotEmpty(),
                    onList = onOpenList?.let { open -> { open(text.trim()); text = "" } },
                    onListen = onListen,
                    onSend = { send(it) },
                    onDraft = { text = it },
                    // Chats is one of the three buttons over the box (7.7.0), so it isn't repeated here.
                    onHistory = null,
                    onRestart = { reset() },
                )
                // A tip on how to get the most out of Quado (7.6.3).
                QuadoTip(Modifier.align(Alignment.CenterEnd).padding(end = side)) { send("tips") }
            }
        }
        Column(
            modifier = Modifier
                // The widget's sheet wraps its content: a weight there measures to nothing, and
                // the reply never showed (6.25.0). There the conversation grows up to a cap instead.
                .then(if (compact) Modifier.heightIn(max = 420.dp).animateContentSize(motionTween(220)) else Modifier.weight(1f).tutorialAnchor("quado.chat"))
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = side),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (inset > 0.dp) Spacer(Modifier.height(inset))
            if (idle) {
                // Nothing asked yet: the greeting, a line on the day, and a few things worth asking.
                if (!compact) {
                    Spacer(Modifier.weight(1f))
                    Text(greeting, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    Spacer(Modifier.height(10.dp))
                    // The day changed under a plan (7.2.0, Ultra): say so, with the fix one tap away.
                    val plan = settings?.let { com.quadrant.core.licence.Keys.planOf(it.licenceKey) }
                    if (settings?.replanWatch == true && plan?.has(com.quadrant.core.data.Feature.PLAN_DAY) == true) {
                        val clashes = remember(tasks, events) { com.quadrant.core.assist.Replan.clashes(kotlinx.datetime.LocalDate.now(), kotlinx.datetime.LocalTime.now(), tasks, events) }
                        val key = com.quadrant.core.assist.Replan.key(clashes)
                        if (clashes.isNotEmpty() && key !in ReplanQuiet.keys) {
                            ReplanCard(com.quadrant.core.assist.Replan.line(clashes), onReplan = { send("Re plan my day") }, onLeave = { ReplanQuiet.keys.add(key) })
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    // A promise found in a note (7.9.0): make it a task, or set it aside.
                    if (settings?.helper(com.quadrant.core.data.Helper.PROMISES) != false && LocalPlan.current.has(com.quadrant.core.data.Feature.PROMISES)) {
                        // Read off the main thread: every note is scanned, and this page stays composed beside the open one.
                        val promise by androidx.compose.runtime.produceState<com.quadrant.core.assist.Promises.Found?>(null, notes, tasks, settings?.promisesSeen) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.quadrant.core.assist.Promises.find(notes, tasks, settings?.promisesSeen.orEmpty().split(',').toSet()).firstOrNull() }
                        }
                        promise?.let { f ->
                            HelpCard(QIcons.Note, "A promise", com.quadrant.core.data.Quadrant.SCHEDULE.color(), com.quadrant.core.assist.Promises.line(f), listOf("Not a promise", "Make it a task")) { c ->
                                send(com.quadrant.core.assist.Focus.promiseToken(f.key, c == "Make it a task"))
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    // A task stuck after three moves (7.9.0): the three honest ways out, or keep it.
                    com.quadrant.core.assist.Stuck.of(tasks).firstOrNull()?.takeIf { settings?.helper(com.quadrant.core.data.Helper.STUCK) != false }?.let { st ->
                        HelpCard(QIcons.Flame, "Stuck", com.quadrant.core.data.Quadrant.DO.color(), com.quadrant.core.assist.Stuck.line(st),
                            listOf(com.quadrant.core.assist.Stuck.KEEP, com.quadrant.core.assist.Stuck.LET_GO, com.quadrant.core.assist.Stuck.HAND_OFF, com.quadrant.core.assist.Stuck.BREAK)) { c ->
                            send(com.quadrant.core.assist.Focus.stuckToken(st, c))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    // A planned out task whose step slipped (7.9.0): spread the rest over the days left.
                    val behind = remember(tasks) { com.quadrant.core.assist.BackPlan.behind(tasks, kotlinx.datetime.LocalDate.now()) }
                    behind.firstOrNull { it.id !in ReplanQuiet.keys }?.takeIf { settings?.helper(com.quadrant.core.data.Helper.PLAN_OUT) != false }?.let { p ->
                        HelpCard(QIcons.Steps, "Behind on a plan", com.quadrant.core.data.Quadrant.SCHEDULE.color(),
                            com.quadrant.core.assist.BackPlan.behindLine(p, com.quadrant.core.assist.BackPlan.slipped(p, tasks, kotlinx.datetime.LocalDate.now())),
                            listOf("Leave it", "Spread it out")) { c ->
                            if (c == "Leave it") ReplanQuiet.keys.add(p.id) else send(com.quadrant.core.assist.Focus.spreadToken(p))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    // The day, the week or the month in one look (7.2.0; the span picked in the box, 7.7.3),
                    // or the one line on the day when the card is turned off.
                    var span by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.quadrant.core.assist.Brief.Span.TODAY) }
                    val brief = if (settings?.briefCard == true) remember(tasks, events, habits, span, settings.restDays) {
                        com.quadrant.core.assist.Brief.lines(span, kotlinx.datetime.LocalDate.now(), kotlinx.datetime.LocalTime.now(), tasks, events, habits, settings.dayStart, settings.dayEnd, com.quadrant.core.data.Gentle.isEasy(settings), com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.GOAL_PLAN))
                    } else emptyList()
                    if (brief.isNotEmpty()) {
                        BriefCard(brief, span = span, onSpan = { sfx(Sound.TAP); span = it }, onMore = { send(span.ask) })
                        Spacer(Modifier.height(16.dp))
                    } else today?.let {
                        Text(it.line(), color = TextSecondary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                        Spacer(Modifier.height(18.dp))
                    }
                    // Quado at work, always playing (7.6.3, the user: the Meet Quado box "constantly
                    // playing in Quado showing examples of what it can do").
                    val showcase = remember { com.quadrant.core.assist.QuadoTips.showcase(false) }
                    QuadoDemo(Modifier.padding(horizontal = 4.dp).height(410.dp), scenes = showcase, header = "See what ${Quado.NAME} can do")
                    Spacer(Modifier.height(16.dp))
                    Spacer(Modifier.weight(1.2f))
                } else {
                    Spacer(Modifier.height(4.dp))
                }
            } else {
                Spacer(Modifier.height(if (compact) 4.dp else 14.dp))
                messages.forEachIndexed { index, m ->
                    when (m) {
                        is Msg.User -> {
                            // What was asked, with the two things you'd want to do to it right there.
                            val isLastAsk = index == messages.indexOfLast { it is Msg.User }
                            Column(
                                modifier = Modifier.fillMaxWidth().then(if (isLastAsk) Modifier.onGloballyPositioned { askTop = it.positionInParent().y.toInt() } else Modifier),
                                horizontalAlignment = Alignment.End,
                            ) {
                                // Mentions in what was sent keep their chips.
                                val sentChips = remember(m.text, everything) { com.quadrant.core.assist.Mentions.chips(m.text, m.picks, everything) }
                                var sentLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                                Text(
                                    mentionAnnotated(m.text, sentChips, TextPrimary), color = TextPrimary, fontSize = 14.sp, lineHeight = 19.sp,
                                    onTextLayout = { sentLayout = it },
                                    modifier = Modifier
                                        .padding(start = 48.dp)
                                        .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                                        .background(Surface2)
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                        .mentionChips({ sentLayout }, sentChips),
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TinyButton(QIcons.Copy, "Copy") { clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.text)) }
                                    TinyButton(QIcons.Edit, "Edit") {
                                        text = m.text
                                        editing = isLastAsk && (lastBot?.accepted?.isNotEmpty() == true)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        is Msg.Bot -> {
                            val a = m.answer
                            val isLast = index == messages.lastIndex
                            // Every answer in its box (7.3.1): emblem, label, the gist, short bullets; and
                            // when Quado asks, the answers to pick inside the same box.
                            if (!a.reply.isNullOrBlank() || (a.options.isNotEmpty() && isLast)) {
                                val card = remember(a) { com.quadrant.core.assist.ReplyCard.of(a) }
                                ReplyBox(card, options = if (isLast) a.options else emptyList(), enabled = !thinking, fresh = isLast, everything = everything, heads = a.optionHeads) { send(it) }
                                // Google Play's AI content rule (7.21.1): any reply can be reported. It opens an email the
                                // person sends themselves, with the reply in it; nothing leaves the device otherwise.
                                if (!a.reply.isNullOrBlank()) {
                                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                                    Row(Modifier.padding(top = 2.dp)) {
                                        TinyButton(QIcons.Tip, "Report") { runCatching { uri.openUri(reportMail(a.reply.orEmpty())) } }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            // A tip picked from the list: its film, playing under the line on it (7.6.3).
                            a.demo?.let { id ->
                                val film = remember(id) { com.quadrant.core.assist.QuadoTips.scenes(id, false) }
                                QuadoDemo(Modifier.height(if (film.any { it.results.size > 2 }) 380.dp else 320.dp), scenes = film)
                                Spacer(Modifier.height(10.dp))
                            }
                            // A reopened chat: what each answer did, as it was.
                            m.saved.forEach { item -> SavedItemRow(item); Spacer(Modifier.height(8.dp)) }
                            a.items.forEachIndexed { i, p ->
                                ProposalRow(
                                    p, done = i in m.accepted, fresh = isLast,
                                    onAdd = { onAccept(p.suggestion); setAccepted(index, m.accepted + i) },
                                    onUndo = { onUndo(p.suggestion); setAccepted(index, m.accepted - i) },
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            if (a.items.size > 1 && isLast) {
                                val allDone = a.items.indices.all { it in m.accepted }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    QButton(
                                        text = if (allDone) "Done" else if (a.items.all { it.suggestion.isAction }) "Do all" else "Add all",
                                        enabled = !allDone,
                                        onClick = {
                                            var acc = m.accepted
                                            a.items.forEachIndexed { i, p -> if (i !in acc) { onAccept(p.suggestion); acc = acc + i } }
                                            setAccepted(index, acc)
                                        },
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
                if (editing) {
                    Text("Send the edited request and what it added before is replaced.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    Spacer(Modifier.height(8.dp))
                }
                if (thinking) {
                    ThinkingRow(startedAt = startedAt, modifier = Modifier.fillMaxWidth())
                } else {
                    Text(
                        "New chat",
                        color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { reset() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // ---- Composer: the only control on the page ----
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = side)) {
            // "@" (7.2.0): the person's tasks, events and notes, narrowed as they type.
            run {
                val typing by remember(everything) { androidx.compose.runtime.derivedStateOf { com.quadrant.core.assist.Mentions.typing(draft.value.text, draft.value.selection.start, everything, com.quadrant.core.assist.Mentions.chips(draft.value.text, picked.toList(), everything)) } }
                val at = typing
                // A chip tapped (7.4.0): the list offers what it can be swapped for, its namesakes first.
                val swap = swapping
                val found = remember(at, everything, swap) {
                    if (swap != null) com.quadrant.core.assist.Mentions.swapChoices(swap, everything)
                    else at?.let { com.quadrant.core.assist.Mentions.candidates(it.second, everything) }.orEmpty()
                }
                MentionList(
                    visible = (swap != null || at != null) && found.isNotEmpty(),
                    items = found,
                    current = swap?.candidate?.id,
                    onPick = { c ->
                        val (t, cursor) = if (swap != null) com.quadrant.core.assist.Mentions.swap(draft.value.text, swap, c)
                            else { val a = at ?: return@MentionList; com.quadrant.core.assist.Mentions.insert(draft.value.text, a.first, draft.value.selection.start, c.title) }
                        draft.value = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(cursor))
                        // The pick wins over anything else with its name.
                        swap?.let { old -> picked.removeAll { it.id == old.candidate.id } }
                        picked.removeAll { it.id == c.id || it.title.equals(c.title, ignoreCase = true) }
                        picked.add(c)
                        swapping = null
                        sfx(Sound.TAP)
                    },
                )
            }
            // Speaking to Quado (the system's own way of hearing, [QuadoHost.rememberVoice]). The words
            // land in the field as they are heard, so the person can correct them before sending.
            val voice = quadoHost.rememberVoice(onWords = { heard, before -> text = (before + " " + heard).trim() }, onSay = onSay)
            val listening = voice.listening
            fun toggleListening() {
                if (!voice.listening) sfx(Sound.TAP)
                voice.toggle(text.trim())
            }
            LaunchedEffect(Unit) { if (listenOnOpen && !voice.listening) toggleListening() }
            // Brought here by the Quado listens tile: listening straight away, once the page is up.
            LaunchedEffect(listenNow) { if (listenNow > 0) { kotlinx.coroutines.delay(350); onListenedNow(); if (!voice.listening) toggleListening() } }
            // Three buttons over the box and nothing else (7.7.0, the user): Schedule it, Chats and
            // Voice. The box below then has the whole width to itself.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                onScheduleIt?.let { open ->
                    ComposerPill(
                        QIcons.Calendar, com.quadrant.core.assist.ScheduleIt.TITLE,
                        modifier = Modifier.weight(1f).tutorialAnchor("quado.schedule"),
                        enabled = !thinking,
                    ) { sfx(Sound.TAP); open(text.trim(), false); text = "" }
                }
                if (!compact) {
                    // Chats (7.6.6, Plus and up): the side panel with every chat, to reopen or search.
                    ComposerPill(
                        QIcons.History, "Chats",
                        modifier = Modifier.weight(1f).tutorialAnchor("quado.history"),
                        premium = locked(com.quadrant.core.data.Feature.QUADO_HISTORY),
                    ) { if (gate(com.quadrant.core.data.Feature.QUADO_HISTORY)) chatsOpen = true }
                }
                ComposerPill(
                    QIcons.Mic, if (listening) "Listening" else "Voice",
                    modifier = Modifier.weight(1f).tutorialAnchor("quado.voice"),
                    lit = listening,
                    description = if (listening) "Stop listening" else "Speak to Quado",
                ) { toggleListening() }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.tutorialAnchor("quado.composer")) {
                ComposerField(
                    draft = draft,
                    chipsOf = { t -> com.quadrant.core.assist.Mentions.chips(t, picked.toList(), everything) },
                    chipsKey = picked.toList() to everything,
                    onSwap = { swapping = it },
                    placeholder = if (listening) "Listening\u2026" else if (editing) "Edit and send to replace" else if (lastBot?.answer?.options?.isNotEmpty() == true) "Or type an answer\u2026" else "Ask ${Quado.NAME}\u2026",
                    onSubmit = { send(text) },
                    modifier = Modifier.weight(1f),
                    autoFocus = compact && !listenOnOpen,
                    focusNow = focusNow,
                    onFocusedNow = onFocusedNow,
                )
                // Quado answers from the words alone while the model is still unpacking; it joins in when ready.
                val hasText by remember { androidx.compose.runtime.derivedStateOf { draft.value.text.isNotBlank() } }
                val canSend = hasText && !thinking
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Accent else Surface3)
                        .clickable(enabled = canSend) { send(text) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (thinking) QuadoOrbit(urgency = 0.5f, size = 26.dp)
                    else Icon(QIcons.ArrowUp, contentDescription = "Ask", tint = if (canSend) OnAccent else TextMuted, modifier = Modifier.size(20.dp))
                }
            }
            QuadoStatus(ready, typing = !ready && draft.value.text.isNotBlank())
            Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        }
    }
    if (chatsOn) {
        ChargeWave(waveTick, Modifier.matchParentSize())
        ChatsPanel(
            open = chatsOpen, chats = chats, current = chatId,
            onClose = { chatsOpen = false },
            onNew = { chatsOpen = false; reset() },
            onOpen = { openChat(it) },
            onDelete = { c ->
                // The open chat waits until Quado has answered: the answer would land in a chat of its own.
                if (c.id == chatId && thinking) { onSay("Quado is still answering. Delete it once the answer is in."); return@ChatsPanel }
                com.quadrant.core.assist.QuadoChatStore.delete(c.id)
                if (c.id == chatId) { messages = emptyList(); fresh(wave = false) }
            },
        )
    }
    }
}

/** One of the three buttons over Quado's box (7.7.0): an icon and a word, the width shared. */
@Composable
private fun ComposerPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    lit: Boolean = false,
    premium: Boolean = false,
    description: String = label,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.95f else 1f, label = "pillScale")
    // Listening breathes, so it's plain the microphone is open.
    val pulse = if (lit && Motion.decorative) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "pill")
        t.animateFloat(0.55f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(720, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "pillPulse").value
    } else 1f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(40.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (lit) Accent.copy(alpha = pulse) else Surface2)
            .then(if (premium) Modifier.premiumGlow(shape) else Modifier.border(1.dp, if (lit) Color.Transparent else BorderColor, shape))
            .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (lit) OnAccent else if (enabled) Accent else TextMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (lit) OnAccent else if (enabled) TextPrimary else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Quado's text box, as the system draws it ([QuadoHost.Composer]). */
@Composable
private fun ComposerField(
    draft: QuadoDraft,
    chipsOf: (String) -> List<com.quadrant.core.assist.Mentions.Chip> = { emptyList() },
    chipsKey: Any? = null,
    onSwap: (com.quadrant.core.assist.Mentions.Chip?) -> Unit = {},
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    focusNow: Int = 0,
    onFocusedNow: () -> Unit = {},
) = LocalQuadoHost.current.Composer(draft, chipsOf, chipsKey, onSwap, placeholder, onSubmit, modifier, autoFocus, focusNow, onFocusedNow)

/**
 * The pill at the top of the Quado page: Quado's mark and name, opening onto everything Quado
 * does beyond one line. The four cells part and turn as it opens.
 */
@Composable
private fun QuadoTools(
    hint: Boolean,
    templates: List<String>,
    canRestart: Boolean,
    onList: (() -> Unit)?,
    onListen: ((com.quadrant.core.assist.ListenMode) -> Unit)?,
    onSend: (String) -> Unit,
    onDraft: (String) -> Unit,
    onHistory: (() -> Unit)?,
    onRestart: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 45f else 0f, motionTween(260), label = "toolsTurn")
    val part by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, motionTween(260), label = "toolsPart")
    fun pick(action: () -> Unit) { open = false; action() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .tutorialAnchor("quado.tools")
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (open) Accent.copy(alpha = 0.16f) else Surface2)
                    .border(1.dp, if (open) Accent.copy(alpha = 0.5f) else BorderColor, RoundedCornerShape(999.dp))
                    .clickable { open = !open }
                    .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
            ) {
                QuadoMark(spread = part, size = 18.dp, cellScale = 0.86f, modifier = Modifier.graphicsLayer { rotationZ = turn })
                Spacer(Modifier.width(8.dp))
                Text(Quado.NAME, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Icon(if (open) QIcons.ExpandLess else QIcons.ExpandMore, contentDescription = "Quado's tools", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        // A compact panel that drops from the pill: the tools as a grid of tiles, templates as a
        // row of chips, and two small links. It covers a corner of the page, not all of it.
        val shown = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        shown.targetState = open
        if (shown.currentState || shown.targetState) {
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopCenter,
                offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.roundToPx() }),
                onDismissRequest = { open = false },
                properties = androidx.compose.ui.window.PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = shown,
                    enter = androidx.compose.animation.fadeIn(motionTween(160)) + androidx.compose.animation.scaleIn(motionTween(200), initialScale = 0.9f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)),
                    exit = androidx.compose.animation.fadeOut(motionTween(120)) + androidx.compose.animation.scaleOut(motionTween(140), targetScale = 0.94f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)),
                ) {
                    ToolPanel(
                        templates = templates, canRestart = canRestart,
                        onList = onList?.let { l -> { pick(l) } },
                        onListen = onListen?.let { l -> { k: com.quadrant.core.assist.ListenMode -> pick { l(k) } } },
                        onSend = { t -> pick { onSend(t) } }, onDraft = { t -> pick { onDraft(t) } },
                        onHistory = onHistory?.let { h -> { pick(h) } }, onRestart = { pick(onRestart) },
                    )
                }
            }
        }
        if (hint) {
            Spacer(Modifier.height(5.dp))
            Text("Tap for lists, listening and more", color = TextMuted, fontSize = 11.5.sp)
        }
    }
}

/** Quado's tools as a panel of tiles, each in one of the mark's colours. */
@Composable
private fun ToolPanel(
    templates: List<String>,
    canRestart: Boolean,
    onList: (() -> Unit)?,
    onListen: ((com.quadrant.core.assist.ListenMode) -> Unit)?,
    onSend: (String) -> Unit,
    onDraft: (String) -> Unit,
    onHistory: (() -> Unit)?,
    onRestart: () -> Unit,
) {
    val hues = com.quadrant.core.data.Quadrant.entries.map { it.color() }
    val gate = rememberGate()
    data class Tile(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val run: () -> Unit, val premium: Boolean = false)
    // Grouped by what they're for (7.21.0, the user: "organize the app so features are in their
    // appropriate places"): catching what's said, planning, and the rest. Every paid one wears the
    // outline; tapping it on a plan without it brings the card that says so.
    val capture = buildList {
        onListen?.let { l ->
            add(Tile(QIcons.Mic, "Voice note", { l(com.quadrant.core.assist.ListenMode.VOICE_NOTE) }))
            add(Tile(QIcons.Person, "Meeting", { l(com.quadrant.core.assist.ListenMode.MEETING) }, premium = locked(com.quadrant.core.data.Feature.LECTURE)))
            add(Tile(QIcons.Wave, "Lecture", { l(com.quadrant.core.assist.ListenMode.LECTURE) }, premium = locked(com.quadrant.core.data.Feature.LECTURE)))
            add(Tile(QIcons.Bookmark, "Journal", { l(com.quadrant.core.assist.ListenMode.JOURNAL) }, premium = locked(com.quadrant.core.data.Feature.LECTURE)))
            add(Tile(QIcons.Checklist, "Brain dump", { l(com.quadrant.core.assist.ListenMode.BRAIN_DUMP) }, premium = locked(com.quadrant.core.data.Feature.BRAIN_DUMP)))
        }
        onList?.let { add(Tile(QIcons.ListBullets, "Make a list", it)) }
    }
    val planning = listOf(
        Tile(QIcons.Sun, "Brief me", { onSend("Brief me") }),
        Tile(QIcons.Clock, "Plan my day", { if (gate(com.quadrant.core.data.Feature.PLAN_DAY)) onSend("Plan my day") }, premium = locked(com.quadrant.core.data.Feature.PLAN_DAY)),
        Tile(QIcons.Event, "Tomorrow", { onSend("Plan tomorrow's top three") }),
        Tile(QIcons.Review, "My week", { onSend("Review my week") }),
        Tile(QIcons.Star, "Goals", { onSend("What are my goals?") }),
        Tile(QIcons.Flame, "Habit", { onDraft("Add a habit to ") }),
        Tile(QIcons.Home, "Easy day", { onSend("Take it easy today") }),
    )
    val rest = buildList {
        add(Tile(QIcons.Palette, "Make it mine", { if (gate(com.quadrant.core.data.Feature.TAILOR)) onSend("Set the app up for me") }, premium = locked(com.quadrant.core.data.Feature.TAILOR)))
        onHistory?.let { add(Tile(QIcons.History, "Chats", it, premium = locked(com.quadrant.core.data.Feature.QUADO_HISTORY))) }
    }
    val groups = listOf("CATCH IT" to capture, "PLAN" to planning, "MORE" to rest).filter { it.second.isNotEmpty() }
    val width = (with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp() } - 32.dp).coerceAtMost(380.dp)
    Column(
        Modifier.width(width).shadow(18.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(22.dp)).padding(14.dp),
    ) {
        var n = 0
        groups.forEach { (label, tiles) ->
            Text(label, color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp, start = 2.dp))
            tiles.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { t -> ToolTile(t.icon, t.label, hues[n++ % hues.size], Modifier.weight(1f), t.run, t.premium) }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (templates.isNotEmpty()) {
            Text("TEMPLATES", color = TextMuted, fontSize = 10.5.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp, start = 2.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                templates.take(6).forEach { name ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(999.dp))
                            .clickable { onSend("Use the $name template") }.padding(horizontal = 11.dp, vertical = 7.dp),
                    ) {
                        Icon(QIcons.Template, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(name, color = TextPrimary, fontSize = 12.5.sp, maxLines = 1)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (canRestart) TinyButton(QIcons.Undo, "New conversation", onRestart) else Spacer(Modifier.width(1.dp))
            TinyButton(QIcons.Help, "What can you do?") { onSend("What can you do?") }
        }
    }
}

@Composable
private fun ToolTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, hue: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit, premium: Boolean = false) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.92f else 1f, label = "tileScale")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick).padding(vertical = 8.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(hue.copy(alpha = 0.18f)).then(if (premium) Modifier.premiumGlow(RoundedCornerShape(14.dp)) else Modifier), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = hue, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = TextPrimary, fontSize = 11.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Tappable one-liners: Quado's own answer choices, or openers when nothing has been asked. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SuggestionFlow(items: List<String>, enabled: Boolean, accent: Boolean = false, start: Boolean = false, onPick: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (accent || start) Alignment.Start else Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (accent || start) 0.dp else 8.dp),
    ) {
        items.forEach { s ->
            Text(
                s.trimEnd(),
                color = if (accent) Accent else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (accent) Accent.copy(alpha = 0.14f) else Surface2)
                    .border(1.dp, if (accent) Accent.copy(alpha = 0.3f) else BorderColor, RoundedCornerShape(999.dp))
                    .clickable(enabled = enabled) { onPick(s) }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            )
        }
    }
}

/** A small text-and-icon button, for the actions under a message. */
@Composable
private fun TinyButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = TextMuted, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = TextMuted, fontSize = 11.5.sp)
    }
}

/** A clear, tappable way into one of Quado's bigger tools. */
@Composable
private fun ActionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Surface2)
            .border(1.dp, Accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** One proposed thing: what it is, exactly what will be saved, and the one button to do it. */
@Composable
private fun ProposalRow(p: Quado.Proposal, done: Boolean, onAdd: () -> Unit, onUndo: (() -> Unit)? = null, fresh: Boolean = false) {
    val s = p.suggestion
    val (icon, tint, kind) = when (s) {
        is Suggestion.NewTask -> Triple(QIcons.Matrix, taskTint(s.task.color, s.task.quadrant), "Task")
        is Suggestion.NewEvent -> Triple(QIcons.Event, Accent, "Event")
        is Suggestion.NewNote -> Triple(QIcons.Note, Accent, "Note")
        is Suggestion.CompleteTask -> Triple(QIcons.Check, taskTint(s.task.color, s.task.quadrant), "Done")
        is Suggestion.DeleteTask, is Suggestion.DeleteEvent, is Suggestion.DeleteNote -> Triple(QIcons.Trash, Danger, "Remove")
        is Suggestion.MoveTask -> Triple(QIcons.Matrix, s.quadrant.color(), "Move")
        is Suggestion.LinkEventToMatrix -> Triple(QIcons.Matrix, s.quadrant.color(), "To the matrix")
        is Suggestion.LinkTaskToCalendar -> Triple(QIcons.Event, Accent, "To the calendar")
        is Suggestion.RescheduleTask, is Suggestion.RescheduleEvent -> Triple(QIcons.Event, Accent, "Reschedule")
        is Suggestion.BlockTask -> Triple(QIcons.Event, taskTint(s.task.color, s.task.quadrant), "Block")
        is Suggestion.UpdateTask -> Triple(QIcons.Matrix, taskTint(s.after.color, s.after.quadrant), "Task")
        is Suggestion.UpdateEvent -> Triple(QIcons.Event, Accent, "Event")
        is Suggestion.UpdateNote -> Triple(QIcons.Note, Accent, "Note")
        is Suggestion.ChangeSetting -> Triple(QIcons.Settings, Accent, "Setting")
        is Suggestion.OpenPlace -> Triple(QIcons.ChevronRight, Accent, "Open")
        is Suggestion.NewHabit, is Suggestion.TickHabit -> Triple(QIcons.Flame, Accent, "Habit")
        is Suggestion.UseTemplate -> Triple(QIcons.Template, Accent, "Template")
        is Suggestion.NewGoal -> Triple(QIcons.Star, Accent, "Goal")
    }
    val label = when (s) {
        is Suggestion.DeleteTask, is Suggestion.DeleteEvent, is Suggestion.DeleteNote -> "Remove"
        is Suggestion.CompleteTask, is Suggestion.MoveTask, is Suggestion.RescheduleTask, is Suggestion.RescheduleEvent, is Suggestion.LinkEventToMatrix, is Suggestion.UpdateTask, is Suggestion.UpdateEvent, is Suggestion.BlockTask,
        is Suggestion.UpdateNote, is Suggestion.ChangeSetting, is Suggestion.TickHabit -> "Do it"
        is Suggestion.OpenPlace -> "Open"
        is Suggestion.UseTemplate -> "Use"
        else -> "Add"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
            .animateContentSize(),
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("$kind · ${s.title}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (p.details.isNotBlank()) Text(p.details, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        // Quado doing it (7.6.1): on the newest answer, each thing it does shows Quado at work for
        // a moment, then the tick springs in. Older answers, and Off, show the tick at once.
        val moving = Motion.essential
        var working by remember(p) { mutableStateOf(false) }
        var shownDone by remember(p) { mutableStateOf(done && !(fresh && moving)) }
        LaunchedEffect(done, moving) {
            if (!done) { shownDone = false; working = false; return@LaunchedEffect }
            if (shownDone) return@LaunchedEffect
            // Only the newest answer shows Quado at work; older ones, and Off, tick at once.
            if (!fresh || !moving) { shownDone = true; return@LaunchedEffect }
            working = true
            kotlinx.coroutines.delay(650)
            working = false
            shownDone = true
        }
        val pop by androidx.compose.animation.core.animateFloatAsState(
            if (shownDone) 1f else 0f,
            if (moving) androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 420f) else androidx.compose.animation.core.snap(),
            label = "donePop",
        )
        if (working) QuadoOrbit(urgency = 0.6f, size = 22.dp)
        else if (done) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.Check, contentDescription = if (s.isAction) "Done" else "Added", tint = Accent, modifier = Modifier.size(18.dp).scale(pop))
                if (onUndo != null) {
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "Undo", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable(onClick = onUndo).padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        } else {
            Text(
                label,
                color = if (label == "Remove") Danger else OnAccent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (label == "Remove") Danger.copy(alpha = 0.14f) else Accent)
                    .clickable(onClick = onAdd)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}


/**
 * What Quado says, laid out: a lead line, then "## " headings and "- " points when the answer
 * is longer than a sentence or two, so a big answer scans instead of sitting there as a block.
 */
@Composable
fun QuadoReply(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        text.split("\n").filter { it.isNotBlank() }.forEachIndexed { i, line ->
            when {
                line.startsWith("## ") -> Text(
                    line.drop(3), color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = if (i == 0) 0.dp else 8.dp),
                )
                line.startsWith("- ") -> Row(Modifier.padding(start = 2.dp)) {
                    Box(Modifier.padding(top = 8.dp, end = 9.dp).size(5.dp).clip(CircleShape).background(Accent))
                    Text(line.drop(2), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                }
                else -> Text(line, color = TextPrimary, fontSize = 14.5.sp, lineHeight = 21.sp)
            }
        }
    }
}

/** "Leave it" on a changed day: those clashes stay quiet until the app is next started. */
internal object ReplanQuiet { val keys = androidx.compose.runtime.mutableStateListOf<String>() }

/** The day in one look at the top of Quado's page (7.2.0). Tapping it asks for the full brief. */
@Composable
private fun BriefCard(lines: List<String>, span: com.quadrant.core.assist.Brief.Span, onSpan: (com.quadrant.core.assist.Brief.Span) -> Unit, onMore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(18.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).clickable(onClick = onMore).padding(horizontal = 16.dp, vertical = 14.dp)
            .animateContentSize(motionTween(220)),
    ) {
        EmblemHeader(if (span == com.quadrant.core.assist.Brief.Span.TODAY) QIcons.Sun else QIcons.Calendar, span.label, Accent) { Text("Brief me", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))
        // Today, the week or the month, in the same box (7.7.3, the user).
        SegmentedBar(com.quadrant.core.assist.Brief.Span.entries.map { Seg(it.label) }, com.quadrant.core.assist.Brief.Span.entries.indexOf(span), { onSpan(com.quadrant.core.assist.Brief.Span.entries[it]) })
        Spacer(Modifier.height(10.dp))
        lines.forEach { l ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text("•", color = Accent, fontSize = 13.5.sp, modifier = Modifier.padding(end = 8.dp))
                Text(l, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 18.sp)
            }
        }
    }
}

/** A card on Quado's idle page that names a problem and offers its answers (7.9.0); the last answer is the main button. */
@Composable
private fun HelpCard(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, line: String, answers: List<String>, onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        EmblemHeader(icon, label, tint)
        Spacer(Modifier.height(8.dp))
        Text(line, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
        Spacer(Modifier.height(10.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            answers.forEachIndexed { i, a -> QButton(a, onClick = { onPick(a) }, primary = i == answers.lastIndex) }
        }
    }
}

/** "Your day changed": an event now sits on a task given a time, with the fix and a way to leave it. */
@Composable
private fun ReplanCard(line: String, onReplan: () -> Unit, onLeave: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(18.dp)).background(Accent.copy(alpha = 0.10f))
            .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        EmblemHeader(QIcons.Clock, "Your day changed", com.quadrant.core.data.Quadrant.SCHEDULE.color())
        Spacer(Modifier.height(8.dp))
        Text(line, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            QButton("Leave it", onClick = onLeave, primary = false)
            QButton("Plan my day again", onClick = onReplan)
        }
    }
}


/**
 * The @ list over the text box (7.2.0, the user: "a small list above the keyboard; tapping it
 * expands to a large scrollable list"). Three at first; tapping the top makes it tall.
 */
@Composable
private fun MentionList(visible: Boolean, items: List<com.quadrant.core.assist.Mentions.Candidate>, current: String? = null, onPick: (com.quadrant.core.assist.Mentions.Candidate) -> Unit) {
    var tall by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) tall = false }
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.expandVertically(motionTween(200), expandFrom = Alignment.Bottom) + androidx.compose.animation.fadeIn(motionTween(160)),
        exit = androidx.compose.animation.shrinkVertically(motionTween(160), shrinkTowards = Alignment.Bottom) + androidx.compose.animation.fadeOut(motionTween(120)),
    ) {
        // The same box as Quado's answers (7.4.0): an emblem header, then the rows.
        Column(
            Modifier.fillMaxWidth().padding(bottom = 8.dp).shadow(10.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                .background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(18.dp)).animateContentSize(motionTween(220))
                .padding(top = 12.dp, bottom = 6.dp),
        ) {
            Box(Modifier.fillMaxWidth().clickable { tall = !tall }.padding(horizontal = 16.dp, vertical = 2.dp)) {
                EmblemHeader(QIcons.Quado, if (current != null) "Swap for" else "Mention", Accent) {
                    if (items.size > 3) Text(if (tall) "Show fewer" else "Show all ${items.size}", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(max = if (tall) 360.dp else 180.dp)
                    .then(if (tall) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            ) {
                (if (tall) items else items.take(3)).forEach { c ->
                    val tint = mentionTint(c)
                    val on = c.id == current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).drawnOutline(on, RoundedCornerShape(12.dp), tint, 1.5.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) tint.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { onPick(c) }.padding(horizontal = 8.dp, vertical = 7.dp),
                    ) {
                        Box(Modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                            KindMark(c.kind, tint, 14.dp)
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(
                                listOf(when (c.kind) { "event" -> "Event"; "note" -> "Note"; else -> "Task" }, c.detail).filter { it.isNotBlank() }.joinToString(" · "),
                                color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        if (on) Icon(QIcons.Check, contentDescription = "Picked", tint = tint, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

/**
 * Whether Quado is ready (7.6.1, the user: show "that Quado is ready to use when ready and that
 * typing in a prompt when Quado is not ready may produce unexpected results"). Under the box: a dot
 * in the accent and "Quado is ready" once the assistant is set up; while it is still unpacking on a
 * first launch, Quado at work and "Getting ready", turning to a plain warning once something is typed.
 */
@Composable
fun QuadoStatus(ready: Boolean, typing: Boolean) {
    val enter = fadeIn(motionTween(220)); val exit = fadeOut(motionTween(160))
    androidx.compose.animation.AnimatedContent(
        targetState = when { ready -> 0; typing -> 2; else -> 1 },
        transitionSpec = { enter togetherWith exit }, label = "quadoStatus",
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) { state ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            if (state == 0) {
                ReadyDot()
                Spacer(Modifier.width(7.dp))
                Text("${com.quadrant.core.assist.Quado.NAME} is ready · on this phone, private", color = TextMuted, fontSize = 11.sp)
            } else {
                QuadoOrbit(urgency = 0.3f, size = 14.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    if (state == 2) "Still getting ready, so this answer may not be what you expect" else "${com.quadrant.core.assist.Quado.NAME} is getting ready on this phone",
                    color = if (state == 2) Danger else TextMuted, fontSize = 11.sp,
                )
            }
        }
    }
}

/**
 * The tip at the top right of Quado (7.6.3, the user: a tip icon saying to type “tips or help”
 * for how to use Quado's features efficiently, and tricks). A bulb; tapped, a small card with the
 * tip unfolds under it, and its bar asks for the tips straight away.
 */
@Composable
private fun QuadoTip(modifier: Modifier = Modifier, onShow: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (open) Accent.copy(alpha = 0.16f) else Surface2)
                .border(1.dp, if (open) Accent.copy(alpha = 0.5f) else BorderColor, CircleShape)
                .clickable { open = !open },
            contentAlignment = Alignment.Center,
        ) { Icon(QIcons.Tip, contentDescription = "Tip", tint = if (open) Accent else TextSecondary, modifier = Modifier.size(18.dp)) }
        val shown = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        shown.targetState = open
        if (shown.currentState || shown.targetState) {
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopEnd,
                offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.roundToPx() }),
                onDismissRequest = { open = false },
                properties = androidx.compose.ui.window.PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = shown,
                    enter = androidx.compose.animation.fadeIn(motionTween(160)) + androidx.compose.animation.scaleIn(motionTween(200), initialScale = 0.9f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)),
                    exit = androidx.compose.animation.fadeOut(motionTween(120)) + androidx.compose.animation.scaleOut(motionTween(140), targetScale = 0.94f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)),
                ) {
                    ArrivalScope(Unit) {
                        Column(
                            Modifier.widthIn(max = 280.dp).shadow(14.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Surface1)
                                .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).padding(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                                Icon(QIcons.Tip, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Tip", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Type “tips” or “help” for how to use ${Quado.NAME}'s features efficiently, plus a few tricks.",
                                color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.arrive(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(12.dp)).background(Accent.copy(alpha = 0.10f))
                                    .border(1.dp, Accent.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                                    .clickable { open = false; onShow() }.padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text("Show me the tips", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Icon(QIcons.ChevronRight, contentDescription = null, tint = Accent, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The ready dot: breathing softly with full motion, still otherwise (no clock runs then). */
@Composable
private fun ReadyDot() {
    if (!Motion.decorative || !LocalPageShown.current) { Box(Modifier.size(7.dp).background(Accent, CircleShape)); return }
    val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "readyGlow")
        .animateFloat(0.55f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600), androidx.compose.animation.core.RepeatMode.Reverse), label = "readyDot")
    Box(Modifier.size(7.dp).graphicsLayer { alpha = glow }.background(Accent, CircleShape))
}

/** A mailto link that reports a reply of Quado's to ask@quadoai.com, the reply quoted in the body. */
internal fun reportMail(reply: String): String {
    fun enc(t: String) = buildString { t.encodeToByteArray().forEach { b -> val c = b.toInt() and 0xFF; if (c.toChar().isLetterOrDigit() && c < 128 || c.toChar() in "-._~") append(c.toChar()) else append('%').append(c.toString(16).uppercase().padStart(2, '0')) } }
    val body = "This reply from Quado seemed wrong or offensive:\n\n" + reply.take(1500) + "\n\nWhat I expected instead:\n"
    return "mailto:ask@quadoai.com?subject=" + enc("Reporting a Quado reply") + "&body=" + enc(body)
}
