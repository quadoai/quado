package com.quadrant.desktop

import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import com.quadrant.ui.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.zIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.QuadoQuery
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.data.Event
import com.quadrant.core.time.*

/** One turn of the conversation. */
private sealed interface Msg {
    /** [picks]: what was picked from the @ list for it, so its chips are drawn as they were in the box. */
    data class User(val text: String, val picks: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList()) : Msg
    /** [saved]/[savedMade]: what a reopened chat's answer did, shown as it was and never done again. */
    data class Bot(
        val answer: Quado.Answer, val applied: Set<Int> = emptySet(),
        val saved: List<com.quadrant.core.assist.QuadoChats.Item> = emptyList(), val savedMade: List<Quado.Made> = emptyList(),
    ) : Msg
}

/** The chat in Quado's pane, kept while the app runs so leaving the pane and coming back finds it (7.6.6). */
private object LiveChat {
    fun newId() = java.util.UUID.randomUUID().toString()
    var id: String = newId()
    var createdAt: Long = nowMillis()
    var messages: List<Msg> = emptyList()
    /** The last tour clear acted on, so returning to the pane doesn't clear again. */
    var clearedAt: Int = 0
}

/**
 * Quado, as a conversation. It is the same assistant the phone has — the same reading of the
 * words, the same refusal for anything outside the app, the same instant-then-undo way of
 * working — with the room a window gives it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuadoPane(state: AppState, settings: Settings, model: LocalServerBrain.Server?) {
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    val calendars by state.content.calendars.collectAsState(emptyList())
    val habits by state.content.habits.collectAsState(emptyList())
    val templates by state.content.templates.collectAsState(emptyList())
    val stats by state.content.stats.collectAsState(com.quadrant.core.data.Stats())
    // Quado's chats (7.6.6, as on the phone): kept beside the data file, reopened from the side panel.
    LaunchedEffect(Unit) { com.quadrant.core.assist.QuadoChatStore.attach(java.io.File(FileStore.defaultLocation().parentFile, "quado-chats.json")) }
    val chats by com.quadrant.core.assist.QuadoChatStore.chats.collectAsState()
    var chatId by remember { mutableStateOf(LiveChat.id) }
    var messages by remember { mutableStateOf(LiveChat.messages) }
    var chatsOpen by remember { mutableStateOf(false) }
    var waveTick by remember { mutableStateOf(0) }
    val waves = Motion.decorative
    var text by remember { mutableStateOf("") }
    // The box's own value, with the cursor: text set from elsewhere puts the cursor at its end.
    var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val box = if (field.text == text) field else androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
    // Things picked from the @ list (7.2.0), handed to Quado with the message.
    val picked = remember { androidx.compose.runtime.mutableStateListOf<com.quadrant.core.assist.Mentions.Candidate>() }
    val everything = remember(tasks, events, notes) { com.quadrant.core.assist.Mentions.all(tasks, events, notes) }
    var swapping by remember { mutableStateOf<com.quadrant.core.assist.Mentions.Chip?>(null) }
    var emailOpen by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    var editing by remember { mutableStateOf(false) }
    var profileOpen by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val gate = rememberGate()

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

    fun turns(): List<Quado.Turn> = buildList {
        var pending: String? = null
        messages.forEach { m ->
            when (m) {
                is Msg.User -> pending = m.text
                is Msg.Bot -> pending?.let { u ->
                    add(Quado.Turn(u, m.answer.reply.orEmpty(), m.answer.asks, m.savedMade.ifEmpty { madeBy(m.answer) }, m.answer.focus))
                    pending = null
                }
            }
        }
    }

    fun undoOf(p: Quado.Proposal): Suggestion? = when (val s = p.suggestion) {
        is Suggestion.NewTask -> Suggestion.DeleteTask(s.task, "Replaced")
        is Suggestion.NewEvent -> Suggestion.DeleteEvent(s.event, "Replaced")
        is Suggestion.NewNote -> Suggestion.DeleteNote(s.note, "Replaced")
        else -> null
    }

    fun send(request: String) {
        val t = request.trim()
        if (t.isBlank() || thinking) return
        // A whole list at once is checked over in Schedule it first (7.7.0, as on the phone).
        if (!editing && !state.tourPracticing && picked.none { m -> t.contains("@" + m.title) } && com.quadrant.core.assist.ScheduleIt.wants(t)) {
            state.sound(Sound.TAP); text = ""; state.openSchedule(t, true); return
        }
        state.sound(Sound.SEND)
        thinking = true
        startedAt = System.nanoTime()
        val replacing = if (editing) lastBot?.let { b -> b.answer.items.filterIndexed { i, _ -> i in b.applied }.mapNotNull(::undoOf) }.orEmpty() else emptyList()
        val wasEditing = editing
        editing = false
        val priorTurns = turns()
        val picks = picked.filter { m -> t.contains("@" + m.title) }
        val mentions = picks.map { it.made }
        picked.clear()
        // A note handed over from Notes shows as the note, and isn't kept in past requests.
        // A note, task or event handed over shows as the thing itself, not as the hand over.
        messages = messages + Msg.User(com.quadrant.core.assist.Focus.userLine(t, tasks, events, notes) ?: t, picks)
        text = ""
        // The tour's practice asks are typed here and counted as they go.
        if (state.tourPracticing) { state.tourTries++; state.tourAwaiting++ }
        state.run {
            // Every request is remembered, so it can be asked again or edited later.
            // The tour's practice asks are not kept: nothing from the tutorial stays.
            if (state.tourAwaiting == 0 && !com.quadrant.core.assist.NoteHandoff.isToken(t) && !com.quadrant.core.assist.Focus.isToken(t)) state.content.editSettings { s ->
                s.copy(quadoHistory = (listOf(QuadoQuery(t, nowMillis())) + s.quadoHistory).take(QuadoQuery.MAX))
            }
            val answer = Quado.plan(
                brain = if (model != null) state.brain else null,
                text = t, calendars = calendars, defaultReminder = settings.defaultReminderMin,
                tasks = tasks, events = events, notes = notes,
                profile = Quado.Profile(settings.quadoProfile, Purpose.fromKey(settings.purpose), settings.userName),
                turns = priorTurns,
                settings = settings, habits = habits, templates = templates, stats = stats,
                mentions = mentions,
            )
            // What was asked for goes in straight away — each row then offers Undo. Anything
            // that removes something waits for a tap; that one is not ours to guess at.
            val wanted = answer.items.indices.filter {
                val s = answer.items[it].suggestion
                s !is Suggestion.DeleteTask && s !is Suggestion.DeleteEvent && s !is Suggestion.DeleteNote
            }.toSet()
            // Out of room: say so and show the room card, rather than "Filed" over something the
            // store then turns away. Changes to what's already there still go through.
            val room = state.content.quota()
            val applied = com.quadrant.core.data.Quota.fits(answer.items.map { it.suggestion }, wanted, room)
            val full = applied != wanted
            applied.forEach { i ->
                when (val s = answer.items[i].suggestion) {
                    is Suggestion.OpenPlace -> state.open(s.place, com.quadrant.core.licence.Keys.planOf(settings.licenceKey))
                    else -> state.content.perform(s)
                }
            }
            var bot = if (full) {
                state.roomSpent()
                Msg.Bot(answer.copy(reply = room.refusal + ".", failed = true, items = answer.items.filterIndexed { i, _ -> i in applied }), applied.indices.toSet())
            } else Msg.Bot(answer, applied)
            if (!full && wasEditing && replacing.isNotEmpty() && !answer.failed && answer.items.isNotEmpty()) {
                replacing.forEach { state.content.perform(it) }
                bot = Msg.Bot(answer.copy(reply = (answer.reply?.let { "$it " } ?: "") + "Replaced what the earlier request added."), applied)
            }
            messages = messages + bot
            // A practice ask: what it made is noted, to be taken away when the tour ends.
            if (state.tourAwaiting > 0) {
                state.tourAwaiting--
                state.tourMade += applied.map { answer.items[it].suggestion }
                if (state.tourTidyLate && state.tourAwaiting == 0) { state.tourTidyLate = false; state.tidyTour() }
            }
            state.sound(if (answer.failed || (answer.items.isEmpty() && answer.options.isEmpty())) Sound.NOPE else Sound.REPLY)
            thinking = false
        }
    }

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
                        items = m.saved.ifEmpty { a.items.mapIndexed { i, p -> com.quadrant.core.assist.QuadoChats.Item(com.quadrant.core.assist.QuadoChats.kindOf(p.suggestion), p.suggestion.title, p.details, i in m.applied) } },
                        made = m.savedMade.ifEmpty { madeBy(a) }, focus = a.focus, soft = a.soft,
                    ))
                    user = null
                }
            }
        }
    }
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
        if (messages.none { it is Msg.Bot }) return
        val es = entries()
        val old = chats.firstOrNull { it.id == chatId }
        // Only a chat that changed is saved: reading an old one must not move it to Today.
        if (old != null && old.entries == es) return
        // A new chat is named in a few words from what it did (7.7.6), then Quado's model may name it better once.
        val firstEntry = es.firstOrNull { it.user.isNotBlank() }
        com.quadrant.core.assist.QuadoChatStore.save(com.quadrant.core.assist.QuadoChats.Chat(chatId, old?.title ?: firstEntry?.let { com.quadrant.core.assist.QuadoChats.name(it) } ?: "New chat", LiveChat.createdAt, nowMillis(), es, auto = old?.auto ?: true))
        if (old == null && firstEntry != null && model != null) {
            val id = chatId
            state.run { com.quadrant.core.assist.QuadoChats.think(state.brain, firstEntry)?.let { com.quadrant.core.assist.QuadoChatStore.retitle(id, it) } }
        }
    }
    /** A fresh chat; [wave]: the light rolls up the pane as it clears (the user's charging wave). */
    fun fresh(wave: Boolean) {
        keepChat()
        if (wave && waves) waveTick++
        messages = emptyList(); text = ""; editing = false
        chatId = LiveChat.newId(); LiveChat.id = chatId; LiveChat.createdAt = nowMillis(); LiveChat.messages = emptyList()
    }
    fun reset() { if (!thinking) { state.sound(Sound.TAP); fresh(wave = true) } }
    fun openChat(chat: com.quadrant.core.assist.QuadoChats.Chat) {
        if (thinking) return
        keepChat()
        chatId = chat.id; LiveChat.id = chat.id; LiveChat.createdAt = chat.createdAt
        messages = restore(chat); text = ""; editing = false; chatsOpen = false
    }
    // A chat picked in the workspace sidebar, or a new chat asked for there (7.7.7).
    LaunchedEffect(state.openChatId, chats) {
        val id = state.openChatId ?: return@LaunchedEffect
        chats.firstOrNull { it.id == id }?.let { openChat(it) }
        state.openChatId = null
    }
    LaunchedEffect(state.newChatTick) { if (state.newChatTick > 0 && messages.isNotEmpty()) reset() }
    LaunchedEffect(messages, thinking) {
        LiveChat.messages = messages
        if (!thinking) keepChat()
    }
    // Answers are read from the request down, not from their end (7.6.6, as on the phone).
    var askTop by remember { mutableStateOf(0) }
    LaunchedEffect(messages.size, thinking) {
        if (thinking || messages.lastOrNull() !is Msg.Bot) { scroll.animateScrollTo(scroll.maxValue); return@LaunchedEffect }
        kotlinx.coroutines.delay(40)
        scroll.animateScrollTo((askTop - 8).coerceIn(0, scroll.maxValue))
    }
    // The tour's practice chat is cleared and not kept (note 216).
    LaunchedEffect(state.quadoClear) {
        if (state.quadoClear > LiveChat.clearedAt) {
            LiveChat.clearedAt = state.quadoClear
            com.quadrant.core.assist.QuadoChatStore.delete(chatId); messages = emptyList(); fresh(wave = false)
        }
    }
    // A shape from the tour's practice card, put in the box to change and send.
    LaunchedEffect(state.quadoDraft) { state.quadoDraft?.let { text = it; editing = false; state.quadoDraft = null } }
    // A list from the builder, or a note sent to Quado.
    // Keyed on thinking too: a request handed over mid reply (the tour's practice step) waits for it.
    LaunchedEffect(state.quadoPending, thinking) {
        state.quadoPending?.let { p -> if (!thinking) { state.quadoPending = null; send(p) } }
    }
    LaunchedEffect(state.quadoChatsOpen) { if (state.quadoChatsOpen) { state.quadoChatsOpen = false; chatsOpen = true } }
    // A schedule checked over in Schedule it and added (7.7.0): the chat shows the list and each
    // thing made, with its own Undo.
    LaunchedEffect(state.quadoSchedule, thinking) {
        val (list, answer) = state.quadoSchedule ?: return@LaunchedEffect
        if (thinking) return@LaunchedEffect
        state.quadoSchedule = null
        if (answer.items.isEmpty()) return@LaunchedEffect
        messages = messages + Msg.User(com.quadrant.core.assist.ScheduleIt.asked(list)) + Msg.Bot(answer, answer.items.indices.toSet())
    }

    Box(Modifier.fillMaxSize()) {
        // No mark behind the page any more (2026-11-27, the user: it looked out of place).

        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Box(Modifier.fillMaxWidth()) {
                // New chat at the top left (7.6.6, the user); Chats sits over the box (7.7.0).
                Row(Modifier.align(Alignment.TopStart).zIndex(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundIconButton(QIcons.NewChat, "New chat", enabled = !thinking) { reset() }
                }
                PaneHeader("Quado", if (model != null) "Thinking on this computer" else "Reading your words", modifier = Modifier.padding(start = 44.dp)) {
                    QuadoTip { send("tips") }
                    Spacer(Modifier.width(8.dp))
                    Chip("Profile", selected = settings.quadoProfile.isNotBlank()) { profileOpen = true }
                }
                // Quado's bigger tools, in one place at the top middle.
                QuadoTools(
                    modifier = Modifier.align(Alignment.TopCenter),
                    hint = messages.isEmpty() && !thinking,
                    templates = templates.map { it.name },
                    canRestart = messages.isNotEmpty(),
                    onList = { state.listOpen = true },
                    onListen = { m ->
                        val needs = m.feature
                        if (needs == null || gate(needs)) { state.listenMode = m; state.listenOpen = true }
                    },
                    onSend = { send(it) },
                    onPaid = { f, t -> if (gate(f)) send(t) },
                    onDraft = { text = it },
                    onHistory = { if (gate(Feature.QUADO_HISTORY)) chatsOpen = true },
                    onRestart = { reset() },
                    onEmail = { emailOpen = true },
                )
            }

            // While the tour's practice card lies over the top of the pane, the chat starts below it.
            var chatTop by remember { mutableStateOf(0f) }
            val density = androidx.compose.ui.platform.LocalDensity.current
            val inset by androidx.compose.animation.core.animateDpAsState(
                if (state.tourPracticing && state.tourCardBottom > chatTop) with(density) { (state.tourCardBottom - chatTop).toDp() + 8.dp } else 0.dp,
                label = "quadoInset",
            )
            Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { chatTop = it.boundsInWindow().top }.padding(top = inset)) {
                if (messages.isEmpty() && !thinking) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Centred when it fits, scrolling when the window is short (the showcase is tall).
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            greeting(settings.userName),
                            color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Say it the way you'd say it out loud. Type @ to name a task, event or note.", color = TextMuted, fontSize = 12.5.sp)
                        Spacer(Modifier.height(18.dp))
                        // The day changed under a plan (7.2.0, Ultra), and the day in one look.
                        val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)
                        if (settings.replanWatch && plan.has(Feature.PLAN_DAY)) {
                            val clashes = remember(tasks, events) { com.quadrant.core.assist.Replan.clashes(kotlinx.datetime.LocalDate.now(), kotlinx.datetime.LocalTime.now(), tasks, events) }
                            val key = com.quadrant.core.assist.Replan.key(clashes)
                            if (clashes.isNotEmpty() && key !in ReplanQuiet.keys) {
                                Card(Modifier.widthIn(max = 560.dp).padding(bottom = 12.dp), padding = 14, tint = Accent) {
                                    Column {
                                        Text(com.quadrant.core.assist.Replan.line(clashes), color = TextPrimary, fontSize = 13.sp)
                                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                            Chip("Leave it") { ReplanQuiet.keys.add(key) }
                                            Btn("Plan my day again") { send("Re plan my day") }
                                        }
                                    }
                                }
                            }
                        }
                        // A promise found in a note (7.9.0).
                        if (settings.helper(com.quadrant.core.data.Helper.PROMISES) && com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.PROMISES)) {
                            // Read off the main thread: every note is scanned.
                            val promise by androidx.compose.runtime.produceState<com.quadrant.core.assist.Promises.Found?>(null, notes, tasks, settings.promisesSeen) {
                                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.quadrant.core.assist.Promises.find(notes, tasks, settings.promisesSeen.split(',').toSet()).firstOrNull() }
                            }
                            promise?.let { f ->
                                Card(Modifier.widthIn(max = 560.dp).padding(bottom = 12.dp), padding = 14, tint = Accent) {
                                    Column {
                                        Text(com.quadrant.core.assist.Promises.line(f), color = TextPrimary, fontSize = 13.sp)
                                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                            Chip("Not a promise") { send(com.quadrant.core.assist.Focus.promiseToken(f.key, false)) }
                                            Btn("Make it a task") { send(com.quadrant.core.assist.Focus.promiseToken(f.key, true)) }
                                        }
                                    }
                                }
                            }
                        }
                        // Stuck after three moves, and a planned out task that slipped (7.9.0).
                        com.quadrant.core.assist.Stuck.of(tasks).firstOrNull()?.takeIf { settings.helper(com.quadrant.core.data.Helper.STUCK) }?.let { st ->
                            Card(Modifier.widthIn(max = 560.dp).padding(bottom = 12.dp), padding = 14, tint = com.quadrant.core.data.Quadrant.DO.color()) {
                                Column {
                                    Text(com.quadrant.core.assist.Stuck.line(st), color = TextPrimary, fontSize = 13.sp)
                                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                        listOf(com.quadrant.core.assist.Stuck.KEEP, com.quadrant.core.assist.Stuck.LET_GO, com.quadrant.core.assist.Stuck.HAND_OFF).forEach { c -> Chip(c) { send(com.quadrant.core.assist.Focus.stuckToken(st, c)) } }
                                        Btn(com.quadrant.core.assist.Stuck.BREAK) { send(com.quadrant.core.assist.Focus.stuckToken(st, com.quadrant.core.assist.Stuck.BREAK)) }
                                    }
                                }
                            }
                        }
                        val behind = remember(tasks) { com.quadrant.core.assist.BackPlan.behind(tasks, kotlinx.datetime.LocalDate.now()) }
                        behind.firstOrNull { it.id !in ReplanQuiet.keys }?.takeIf { settings.helper(com.quadrant.core.data.Helper.PLAN_OUT) }?.let { p ->
                            Card(Modifier.widthIn(max = 560.dp).padding(bottom = 12.dp), padding = 14, tint = Accent) {
                                Column {
                                    Text(com.quadrant.core.assist.BackPlan.behindLine(p, com.quadrant.core.assist.BackPlan.slipped(p, tasks, kotlinx.datetime.LocalDate.now())), color = TextPrimary, fontSize = 13.sp)
                                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                        Chip("Leave it") { ReplanQuiet.keys.add(p.id) }
                                        Btn("Spread it out") { send(com.quadrant.core.assist.Focus.spreadToken(p)) }
                                    }
                                }
                            }
                        }
                        if (settings.briefCard) {
                            // Today, the week or the month, picked in the box (7.7.3, as on the phone).
                            var span by remember { mutableStateOf(com.quadrant.core.assist.Brief.Span.TODAY) }
                            val brief = remember(tasks, events, habits, span, settings.restDays) { com.quadrant.core.assist.Brief.lines(span, kotlinx.datetime.LocalDate.now(), kotlinx.datetime.LocalTime.now(), tasks, events, habits, settings.dayStart, settings.dayEnd, com.quadrant.core.data.Gentle.isEasy(settings), com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.GOAL_PLAN)) }
                            if (brief.isNotEmpty()) {
                                Card(Modifier.widthIn(max = 560.dp).padding(bottom = 16.dp).clip(RoundedCornerShape(20.dp)).clickable { send(span.ask) }, padding = 14) {
                                    Column {
                                        EmblemHeader(if (span == com.quadrant.core.assist.Brief.Span.TODAY) QIcons.Sun else QIcons.Calendar, span.label, Accent) { Text("Brief me", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                        Spacer(Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            com.quadrant.core.assist.Brief.Span.entries.forEach { sp -> Chip(sp.label, selected = sp == span) { span = sp } }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        brief.forEach { l -> Text("• $l", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 1.dp)) }
                                    }
                                }
                            }
                        }
                        // Quado at work, always playing (7.6.3, as on the phone).
                        val showcase = remember { com.quadrant.core.assist.QuadoTips.showcase(true) }
                        QuadoDemo(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(bottom = 16.dp), scenes = showcase, header = "See what Quado can do", height = 290.dp)
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        messages.forEachIndexed { index, m ->
                            when (m) {
                                is Msg.User -> Box(if (index == messages.indexOfLast { it is Msg.User }) Modifier.onGloballyPositioned { askTop = it.positionInParent().y.toInt() } else Modifier) { UserBubble(m.text, m.picks, isLast = index == messages.lastIndex - 1 || index == messages.lastIndex, everything = everything) { action ->
                                    when (action) {
                                        "copy" -> { copyToClipboard(m.text); state.say("Copied") }
                                        "edit" -> { text = m.text; editing = true }
                                    }
                                } }
                                is Msg.Bot -> {
                                    BotBubble(state, m.answer, m.applied, everything = everything) { chosen -> send(chosen) }
                                    m.saved.forEach { SavedItemRow(it) }
                                    if (m.saved.isNotEmpty()) Spacer(Modifier.height(12.dp))
                                }
                            }
                        }
                        if (thinking) {
                            Spacer(Modifier.height(8.dp))
                            ThinkingRow(startedAt)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            // "@" (7.2.0): the person's tasks, events and notes, narrowed as they type; arrows and Enter pick.
            val at = com.quadrant.core.assist.Mentions.typing(box.text, box.selection.start, everything, com.quadrant.core.assist.Mentions.chips(box.text, picked.toList(), everything))
            var hidden by remember { mutableStateOf<Int?>(null) }
            val swap = swapping
            val found = remember(at, everything, swap) {
                if (swap != null) com.quadrant.core.assist.Mentions.swapChoices(swap, everything).take(40)
                else at?.let { com.quadrant.core.assist.Mentions.candidates(it.second, everything, 40) }.orEmpty()
            }
            val showing = found.isNotEmpty() && (swap != null || (at != null && hidden != at.first))
            var lit by remember(at?.second) { mutableStateOf(0) }
            fun pickMention(c: com.quadrant.core.assist.Mentions.Candidate) {
                val (t, cursor) = if (swap != null) com.quadrant.core.assist.Mentions.swap(box.text, swap, c)
                    else { val a = at ?: return; com.quadrant.core.assist.Mentions.insert(box.text, a.first, box.selection.start, c.title) }
                swap?.let { old -> picked.removeAll { it.id == old.candidate.id } }
                picked.removeAll { it.title.equals(c.title, ignoreCase = true) }
                swapping = null
                field = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(cursor)); text = t
                picked.removeAll { it.id == c.id }; picked.add(c)
            }
            val mentionKeys: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { e ->
                if (!showing || e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) false
                else when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionDown -> { lit = (lit + 1).coerceAtMost(found.lastIndex); true }
                    androidx.compose.ui.input.key.Key.DirectionUp -> { lit = (lit - 1).coerceAtLeast(0); true }
                    androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.Key.NumPadEnter, androidx.compose.ui.input.key.Key.Tab -> { found.getOrNull(lit)?.let(::pickMention); true }
                    androidx.compose.ui.input.key.Key.Escape -> { hidden = at?.first; swapping = null; true }
                    else -> false
                }
            }
            if (showing) MentionPopup(found, lit, onHover = { lit = it }, onPick = ::pickMention)
            // The buttons over the box and nothing else (7.7.0, as on the phone): Schedule it and Chats.
            // The computer has no microphone reading of its own (note 105), so there is no Voice here.
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ComposerButton(QIcons.Calendar, com.quadrant.core.assist.ScheduleIt.TITLE, Modifier.weight(1f), enabled = !thinking) {
                    state.openSchedule(text.trim(), false); text = ""
                }
                ComposerButton(QIcons.History, "Chats", Modifier.weight(1f), premium = locked(Feature.QUADO_HISTORY)) { if (gate(Feature.QUADO_HISTORY)) chatsOpen = true }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (editing) {
                    Chip("Editing", tint = Accent) { editing = false; text = "" }
                    Spacer(Modifier.width(8.dp))
                }
                // A chip is one thing (7.4.0), as on the phone.
                val boxChips = remember(box.text, picked.toList(), everything) { com.quadrant.core.assist.Mentions.chips(box.text, picked.toList(), everything) }
                QuadoField(
                    box, { nv ->
                        val e = com.quadrant.core.assist.Mentions.edit(box.text, nv.text, nv.selection.start, nv.selection.end, boxChips)
                        if (e == null) { field = nv; text = nv.text; if (nv.text != box.text || nv.selection != box.selection) swapping = null }
                        else {
                            val v = androidx.compose.ui.text.input.TextFieldValue(e.text, androidx.compose.ui.text.TextRange(e.start, e.end))
                            field = v; text = v.text; swapping = e.swap
                        }
                    },
                    placeholder = "Ask Quado, like “Gym Monday and Thursday at 7am”, or type @",
                    chips = boxChips,
                    modifier = Modifier.weight(1f),
                    onEnter = { send(text) },
                    keys = mentionKeys,
                )
                Spacer(Modifier.width(8.dp))
                val sendBeat = breatheIf(thinking, 0.96f, 1.04f, 900)
                Box(Modifier.graphicsLayer { scaleX = sendBeat.value; scaleY = sendBeat.value }) {
                    Btn(if (thinking) "Thinking" else "Send", enabled = text.isNotBlank() && !thinking) { send(text) }
                }
                if (thinking) { Spacer(Modifier.width(8.dp)); QuadoOrbit(urgency = 0.5f, size = 22.dp) }
            }
            // Whether Quado is ready (7.6.1, as on the phone): the computer's own model running, or
            // not yet, in which case open questions may not get the answer people expect.
            QuadoStatus(model != null)
        }
        // The charging wave of a new chat, and the chats panel, over the whole pane.
        ChargeWave(waveTick, Modifier.matchParentSize())
        ChatsPanel(
            open = chatsOpen, chats = chats, current = chatId,
            onClose = { chatsOpen = false },
            onNew = { chatsOpen = false; reset() },
            onOpen = { openChat(it) },
            onDelete = { c ->
            // The open chat waits until Quado has answered: the answer would land in a chat of its own.
            if (c.id == chatId && thinking) state.say("Quado is still answering. Delete it once the answer is in.")
            else { com.quadrant.core.assist.QuadoChatStore.delete(c.id); if (c.id == chatId) { messages = emptyList(); fresh(wave = false) } }
        },
        )
    }

    if (emailOpen) EmailOverlay(onClose = { emailOpen = false }) { pasted -> emailOpen = false; send(pasted) }
    if (profileOpen) ProfileOverlay(state, settings) { profileOpen = false }
}

/** One of the buttons over Quado's box (7.7.0): an icon and a word, sharing the width. */
@Composable
private fun ComposerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, premium: Boolean = false, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier.height(36.dp).clip(shape).background(if (hovered.value && enabled) Surface3 else Surface2)
            .then(if (premium) Modifier.premiumGlow(shape) else Modifier.border(1.dp, BorderColor, shape))
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = if (enabled) Accent else TextMuted, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, color = if (enabled) TextPrimary else TextMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun UserBubble(text: String, picks: List<com.quadrant.core.assist.Mentions.Candidate>, isLast: Boolean, everything: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList(), onAction: (String) -> Unit) {
    var shown by remember(text) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(text) { shown = true }
    val slide by androidx.compose.animation.core.animateFloatAsState(
        if (shown || !Motion.essential) 0f else 26f,
        androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
    )
    val fade by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, motionTween(200))
    Column(
        Modifier.fillMaxWidth().graphicsLayer { translationX = slide; alpha = fade },
        horizontalAlignment = Alignment.End,
    ) {
        // Mentions keep their chips once sent.
        val sentChips = remember(text, everything) { com.quadrant.core.assist.Mentions.chips(text, picks, everything) }
        var sentLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        Text(
            mentionAnnotated(text, sentChips, TextPrimary), color = TextPrimary, fontSize = 13.5.sp,
            onTextLayout = { sentLayout = it },
            modifier = Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(14.dp)).background(Surface2)
                .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 13.dp, vertical = 9.dp)
                .mentionChips({ sentLayout }, sentChips),
        )
        Spacer(Modifier.height(3.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Copy", color = TextMuted, fontSize = 10.5.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onAction("copy") }.padding(horizontal = 5.dp, vertical = 2.dp))
            Text("Edit", color = TextMuted, fontSize = 10.5.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onAction("edit") }.padding(horizontal = 5.dp, vertical = 2.dp))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotBubble(state: AppState, answer: Quado.Answer, applied: Set<Int>, everything: List<com.quadrant.core.assist.Mentions.Candidate> = emptyList(), onPick: (String) -> Unit) {
    var undone by remember(answer) { mutableStateOf(setOf<Int>()) }
    var accepted by remember(answer) { mutableStateOf(applied) }
    var shown by remember(answer) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(answer) { shown = true }
    val slide by androidx.compose.animation.core.animateFloatAsState(
        if (shown || !Motion.essential) 0f else -26f,
        androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
    )
    val fade by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, motionTween(220))
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).graphicsLayer { translationX = slide; alpha = fade }) {
        // Every answer in its box, as on the phone (7.3.1); Quado's question carries its answers.
        if (!answer.reply.isNullOrBlank() || answer.options.isNotEmpty()) {
            val card = remember(answer) { com.quadrant.core.assist.ReplyCard.of(answer) }
            // The answer arrives point by point, as the tour's cards do (7.6.0).
            Box(Modifier.widthIn(max = 580.dp)) { ArrivalScope(answer) { ReplyBox(card, options = answer.options, everything = everything, heads = answer.optionHeads) { onPick(it) } } }
        }
        // A tip picked from the list: its film, playing under the line on it (7.6.3).
        answer.demo?.let { id ->
            val film = remember(id) { com.quadrant.core.assist.QuadoTips.scenes(id, true) }
            Spacer(Modifier.height(8.dp))
            QuadoDemo(Modifier.widthIn(max = 580.dp).fillMaxWidth(), scenes = film, height = if (film.any { it.results.size > 2 }) 290.dp else 230.dp)
        }
        answer.items.forEachIndexed { i, p ->
            Spacer(Modifier.height(7.dp))
            Stagger(i) {
            Row(
                Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(12.dp)).background(Surface1)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.suggestion.title.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text(listOfNotNull(p.suggestion.why.ifBlank { null }, p.details.ifBlank { null }).joinToString(" · "), color = TextMuted, fontSize = 10.5.sp)
                }
                // Quado doing it (7.6.1, as on the phone): a moment of Quado at work, then the tick.
                val moving = Motion.essential
                var working by remember(answer, i) { mutableStateOf(i in accepted && moving && !shown) }
                androidx.compose.runtime.LaunchedEffect(working) { if (working) { kotlinx.coroutines.delay(650); working = false } }
                when {
                    i in undone -> Text("Undone", color = TextMuted, fontSize = 11.sp)
                    working -> QuadoOrbit(urgency = 0.6f, size = 20.dp)
                    i in accepted -> {
                        Text("✓", color = Accent, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        Chip("Undo") {
                            state.run { state.content.undo(p.suggestion) }
                            undone = undone + i
                        }
                    }
                    else -> Btn("Do it") {
                        state.run { state.say(state.content.perform(p.suggestion)) }
                        accepted = accepted + i
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun HistoryOverlay(state: AppState, settings: Settings, onPick: (String) -> Unit) {
    Overlay({ state.run { } ; onPick("") }, width = 460) {
        Column {
            OverlayHeader("What you've asked", { onPick("") }) {
                Chip("Forget it all") {
                    state.run { state.content.editSettings { it.copy(quadoHistory = emptyList()) } }
                    state.say("History cleared")
                }
            }
            Spacer(Modifier.height(10.dp))
            if (settings.quadoHistory.isEmpty()) Empty("Nothing yet.")
            Scroller(Modifier.height(340.dp)) {
                settings.quadoHistory.forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { onPick(q.text) }.padding(vertical = 7.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(q.text, color = TextPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f), maxLines = 2)
                        Spacer(Modifier.width(8.dp))
                        Text(com.quadrant.core.time.Dates.relative(q.at), color = TextMuted, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileOverlay(state: AppState, settings: Settings, onClose: () -> Unit) {
    var about by remember { mutableStateOf(settings.quadoProfile) }
    var name by remember { mutableStateOf(settings.userName) }
    Overlay(onClose, width = 460) {
        Column {
            OverlayHeader("What Quado knows about you", onClose)
            Spacer(Modifier.height(8.dp))
            Text(
                "This is kept on this computer and goes into what Quado reads, so it can pitch its answers at your week.",
                color = TextMuted, fontSize = 11.5.sp,
            )
            Labelled("Your name") { Field(name, { name = it }, placeholder = "What should it call you", modifier = Modifier.fillMaxWidth()) }
            Labelled("About you", "“Second year law student, working Tuesdays and Thursdays.”") {
                Field(about, { about = it }, placeholder = "Anything worth knowing", singleLine = false, modifier = Modifier.fillMaxWidth().height(110.dp))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = onClose)
                Spacer(Modifier.width(8.dp))
                Btn("Save") {
                    state.run { state.content.editSettings { it.copy(quadoProfile = about.trim(), userName = name.trim()) } }
                    state.say("Saved")
                    onClose()
                }
            }
        }
    }
}

private fun greeting(name: String): String {
    val hour = kotlinx.datetime.LocalTime.now().hour
    val hello = when {
        hour < 5 -> "You're up late"
        hour < 12 -> "Morning"
        hour < 18 -> "Afternoon"
        else -> "Evening"
    }
    return if (name.isBlank()) "$hello." else "$hello, $name."
}

/** The clipboard, so a request can be taken somewhere else. */
private fun copyToClipboard(text: String) {
    runCatching {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard
            .setContents(java.awt.datatransfer.StringSelection(text), null)
    }
}


/** The pill at the top of the Quado pane: the mark and the name, opening onto Quado's tools. */
@Composable
private fun QuadoTools(
    modifier: Modifier,
    hint: Boolean,
    templates: List<String>,
    canRestart: Boolean,
    onList: () -> Unit,
    onListen: (com.quadrant.core.assist.ListenMode) -> Unit,
    onSend: (String) -> Unit,
    /** Sends only if the plan has the feature; otherwise the card that says so. */
    onPaid: (Feature, String) -> Unit,
    onDraft: (String) -> Unit,
    onHistory: () -> Unit,
    onRestart: () -> Unit,
    onEmail: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 45f else 0f, androidx.compose.animation.core.tween(260), label = "toolsTurn")
    val part by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, androidx.compose.animation.core.tween(260), label = "toolsPart")
    fun pick(action: () -> Unit) { open = false; action() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (open) Accent.copy(alpha = 0.16f) else Surface2)
                    .border(1.dp, if (open) Accent.copy(alpha = 0.5f) else BorderColor, RoundedCornerShape(999.dp))
                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                    .clickable { open = !open }
                    .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            ) {
                QuadoMark(spread = part, size = 16.dp, cellScale = 0.86f, modifier = Modifier.graphicsLayer { rotationZ = turn })
                Spacer(Modifier.width(8.dp))
                Text("Tools", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Text(if (open) "▴" else "▾", color = TextSecondary, fontSize = 12.sp)
            }
        }
        Box(Modifier.width(280.dp)) {
            QMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(280.dp)) {
                @Composable fun heading(t: String) = Text(t.uppercase(), color = TextMuted, fontSize = 10.sp, fontFamily = Mono, modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 1.dp))
                @Composable fun item(title: String, detail: String?, premium: Boolean = false, action: () -> Unit) = QMenuItem(title, onClick = { pick(action) }, sub = detail, premium = premium)
                heading("Listen and write it up")
                com.quadrant.core.assist.ListenMode.entries.forEach { m -> item(m.label, m.blurb, premium = m.feature?.let { locked(it) } == true) { onListen(m) } }
                heading("Plan")
                item("Plan my day", "Your tasks fitted around your events", premium = locked(Feature.PLAN_DAY)) { onPaid(Feature.PLAN_DAY, "Plan my day") }
                item("Make a list", "Several things at once, one per line", action = onList)
                item("Brief me", "Your day in one look") { onSend("Brief me") }
                item("Plan tomorrow", "Sort what's left and pick tomorrow's top three") { onSend("Plan tomorrow's top three") }
                item("To dos from an email", "Paste an email and Quado finds what it asks of you", action = onEmail)
                item("Review my week", "What you finished and what's next") { onSend("Review my week") }
                item("Add a habit", "Something to tick off each day") { onDraft("Add a habit to ") }
                if (templates.isNotEmpty()) {
                    heading("Templates")
                    templates.take(4).forEach { name -> item(name, "Copy it in fresh") { onSend("Use the $name template") } }
                }
                heading("More")
                item("Make it mine", "Quado sets the app up around how you use it", premium = locked(Feature.TAILOR)) { onPaid(Feature.TAILOR, "Set the app up for me") }
                item("Chats", "Every chat with Quado, to reopen or search", premium = locked(Feature.QUADO_HISTORY), action = onHistory)
                if (canRestart) item("Start a new conversation", null, action = onRestart)
                item("What can you do?", null) { onSend("What can you do?") }
            }
        }
        if (hint) Text("Listening, planning and more", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** "Leave it" on a changed day: those clashes stay quiet until Quado is next started. */
private object ReplanQuiet { val keys = androidx.compose.runtime.mutableStateListOf<String>() }

/** Quado's box: a field with a cursor Quado can place, "@Title" in the accent colour, and keys the @ list can take first. */
@Composable
private fun QuadoField(
    value: androidx.compose.ui.text.input.TextFieldValue,
    onValue: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    placeholder: String,
    chips: List<com.quadrant.core.assist.Mentions.Chip>,
    modifier: Modifier,
    onEnter: () -> Unit,
    keys: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
) {
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (value.text.isEmpty()) Text(placeholder, color = TextMuted, fontSize = 14.sp)
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = LocalAppFont.current, color = TextPrimary, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onEnter() }),
            visualTransformation = MentionChipsTransform(chips, TextPrimary),
            onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent(keys).mentionChips({ layout }, chips),
        )
    }
}

/** The @ list over Quado's box: what fits what's typed, the lit one picked with Enter or Tab. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MentionPopup(items: List<com.quadrant.core.assist.Mentions.Candidate>, lit: Int, onHover: (Int) -> Unit, onPick: (com.quadrant.core.assist.Mentions.Candidate) -> Unit) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(lit) { if (lit !in list.layoutInfo.visibleItemsInfo.map { it.index }) list.animateScrollToItem(lit) }
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), padding = 6) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Marker("Mention", modifier = Modifier.weight(1f))
                Text("↑ ↓ to move · Enter to pick · Esc to close", color = TextMuted, fontSize = 10.5.sp)
            }
            androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                items(items.size) { i ->
                    val c = items[i]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (i == lit) Accent.copy(alpha = 0.14f) else Color.Transparent)
                            .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Enter) { onHover(i) }
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                            .clickable { onPick(c) }.padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        val tint = mentionTint(c)
                        Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(tint.copy(alpha = 0.16f)).border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) { KindMark(c.kind, tint, 13.dp) }
                        Spacer(Modifier.width(10.dp))
                        Text(c.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                        if (c.detail.isNotBlank()) Text(c.detail, color = TextMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** An email pasted in (7.2.0): Quado reads it for what it asks of the person. */
@Composable
private fun EmailOverlay(onClose: () -> Unit, onFind: (String) -> Unit) {
    var pasted by remember { mutableStateOf("") }
    Overlay(onClose, width = 560) {
        Column {
            OverlayHeader("To dos from an email", onClose)
            Text("Paste the whole email, with who it's from if you can. Quado finds what it asks of you and adds each as a task, with an Undo. It stays on this computer.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Field(pasted, { pasted = it }, placeholder = "From: Sam\nSubject: The report\n\nHi, could you send the slides by Friday?", singleLine = false, fontSize = 13, modifier = Modifier.fillMaxWidth().height(260.dp))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Chip("Cancel") { onClose() }
                Btn("Find the to dos", enabled = pasted.isNotBlank()) {
                    // Read as an email even when it came without its headers.
                    val t = pasted.trim()
                    onFind(if (com.quadrant.core.assist.ActionItems.looksLikeEmail(t)) t else "Hi,\n$t\nThanks")
                }
            }
        }
    }
}

/**
 * Under the box: what Quado is working with. On the desktop there is nothing to wait for: with a
 * model running here it thinks on this computer; without one it reads the words, which is ready too
 * and simply how it works until a model is woken from the header (review, 7.6.2: a spinning "getting
 * ready" and a red warning there would never have gone away).
 */
@Composable
private fun QuadoStatus(thinking: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).enterOn(thinking)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (thinking) Accent else TextMuted))
        Spacer(Modifier.width(7.dp))
        Text(
            if (thinking) "Quado is ready · thinking on this computer, private" else "Quado is ready · reading your words on this computer. Open questions go further with a model woken up here",
            color = TextMuted, fontSize = 11.sp,
        )
    }
}

/**
 * The tip beside Quado's profile (7.6.3, as on the phone): a bulb; clicked, a small card says to
 * type “tips” or “help”, and its bar asks for them straight away.
 */
@Composable
private fun QuadoTip(onShow: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val (source, hovered) = rememberHover()
    Box {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(if (open) Accent.copy(alpha = 0.16f) else if (hovered.value) Surface3 else Surface2)
                .border(1.dp, if (open) Accent.copy(alpha = 0.5f) else BorderColor, CircleShape)
                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable(interactionSource = source, indication = null) { open = !open },
            contentAlignment = Alignment.Center,
        ) { androidx.compose.material3.Icon(QIcons.Tip, contentDescription = "Tip", tint = if (open) Accent else TextSecondary, modifier = Modifier.size(16.dp)) }
        if (open) androidx.compose.ui.window.Popup(
            alignment = Alignment.TopEnd,
            offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 38.dp.roundToPx() }),
            onDismissRequest = { open = false },
            properties = androidx.compose.ui.window.PopupProperties(focusable = true),
        ) {
            ArrivalScope(Unit) {
                Column(
                    Modifier.widthIn(max = 300.dp).shadow(14.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Surface1)
                        .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.arrive()) {
                        androidx.compose.material3.Icon(QIcons.Tip, contentDescription = null, tint = Accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tip", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Type “tips” or “help” for how to use ${Quado.NAME}'s features efficiently, plus a few tricks.",
                        color = TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.arrive(),
                    )
                    Spacer(Modifier.height(10.dp))
                    val (barSource, barHover) = rememberHover()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().arrive().clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = if (barHover.value) 0.16f else 0.10f))
                            .border(1.dp, Accent.copy(alpha = 0.32f), RoundedCornerShape(10.dp))
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand).clickable(interactionSource = barSource, indication = null) { open = false; onShow() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Show me the tips", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        androidx.compose.material3.Icon(QIcons.ChevronRight, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}
