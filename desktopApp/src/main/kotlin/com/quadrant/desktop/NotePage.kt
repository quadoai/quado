package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.CorePlugin
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLinks
import com.quadrant.core.data.Settings
import com.quadrant.core.time.Dates
import kotlinx.coroutines.delay
import com.quadrant.core.time.*

/**
 * Markdown drawn as you write it (7.7.7): headings large, `[[links]]` in the accent, `#tags` on a
 * tint, **bold**, *italics*, `code`, quotes. Nothing is added or removed, so the caret and the
 * stored words line up exactly; the checklist circles underneath keep their own mapping.
 */
class MarkdownTransformation(private val accent: Color, private val muted: Color, private val code: Color) : VisualTransformation {
    private val check = ChecklistTransformation(accent)
    override fun filter(text: AnnotatedString): TransformedText {
        val base = check.filter(text)
        val t = base.text.text
        val styled = buildAnnotatedString {
            append(base.text)
            Regex("""^(#{1,3})\s+.*$""", RegexOption.MULTILINE).findAll(t).forEach { m ->
                val size = when (m.groupValues[1].length) { 1 -> 26.sp; 2 -> 20.sp; else -> 16.5.sp }
                addStyle(SpanStyle(fontSize = size, fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
                addStyle(SpanStyle(color = muted), m.range.first, m.range.first + m.groupValues[1].length)
            }
            Regex("""\[\[[^\[\]\n]+]]""").findAll(t).forEach { m ->
                addStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
                addStyle(SpanStyle(color = muted), m.range.first, m.range.first + 2)
                addStyle(SpanStyle(color = muted), m.range.last - 1, m.range.last + 1)
            }
            Regex("""(?<![\p{L}\p{N}_/&#])#[\p{L}][\p{L}\p{N}_/-]*""").findAll(t).forEach { m ->
                addStyle(SpanStyle(color = accent, background = accent.copy(alpha = 0.12f)), m.range.first, m.range.last + 1)
            }
            Regex("""\*\*[^*\n]+\*\*""").findAll(t).forEach { m -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1) }
            Regex("""(?<![*\w])[*_][^*_\n]+[*_](?![*\w])""").findAll(t).forEach { m -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1) }
            Regex("""`[^`\n]+`""").findAll(t).forEach { m -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code), m.range.first, m.range.last + 1) }
            Regex("""^>\s.*$""", RegexOption.MULTILINE).findAll(t).forEach { m -> addStyle(SpanStyle(color = muted, fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1) }
        }
        return TransformedText(styled, base.offsetMapping)
    }
}

/**
 * A note as a page (7.7.7): the name large, its properties, the words written in place with
 * markdown drawn as it's typed, `[[` suggesting notes to link, Ctrl and a click following a link,
 * and beside it the notes that link here, the links out, the outline and the tags.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotePage(state: AppState, settings: Settings, id: String) {
    val notes by state.content.notes.collectAsState(emptyList())
    val stored = notes.firstOrNull { it.id == id }
    val draft = state.ws.drafts[id]
    val original = stored ?: draft
    if (original == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("This note isn't here any more.", color = TextSecondary, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                Btn("Go home") { state.ws.open(Page(PageKind.HOME)) }
            }
        }
        return
    }
    if (original.isLocked) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(QIcons.Lock, null, tint = Accent, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(10.dp))
                Text("This note is locked.", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Btn("Open it") { state.unlockingNote = original }
            }
        }
        return
    }
    val props = CorePlugin.on(settings, CorePlugin.PROPERTIES)
    var title by remember(id) { mutableStateOf(original.title) }
    var properties by remember(id) { mutableStateOf(NoteLinks.properties(original.body)) }
    var field by remember(id) { mutableStateOf(TextFieldValue(if (props) NoteLinks.stripProperties(original.body) else original.body)) }
    val body = if (props) NoteLinks.withProperties(field.text, properties) else field.text
    var reading by remember(id) { mutableStateOf(settings.notesOpenPreview && original.body.isNotBlank()) }
    // The name links point at: renamed only when the title is left, so half typed names never rewrite links.
    var linkedTitle by remember(id) { mutableStateOf(original.title) }
    val latestNotes by rememberUpdatedState(notes)

    // What was last written, so a change from elsewhere (sync, Claude) can be told from typing.
    var lastSaved by remember(id) { mutableStateOf(original.body) }
    fun save() {
        val now = state.content
        // Read from the state itself, never from this composition's values: the page's last save
        // runs from a closure made when it opened.
        val t = title
        val b = if (props) NoteLinks.withProperties(field.text, properties) else field.text
        state.run {
            val live = now.notesNow().firstOrNull { it.id == id }
            if (live == null) {
                val d = state.ws.drafts[id] ?: return@run
                if (t.isBlank() && b.isBlank()) return@run
                state.ws.drafts.remove(id)
                lastSaved = b
                if (!now.addNote(d.copy(title = t, body = b))) state.roomSpent()
            } else if (live.title != t || live.body != b) {
                lastSaved = b
                now.updateNote(live.copy(title = t, body = b))
            }
        }
    }
    // Words that changed elsewhere while nothing was typed here come in.
    LaunchedEffect(stored?.body) {
        val fresh = stored?.body ?: return@LaunchedEffect
        if (fresh != lastSaved && body == lastSaved) {
            lastSaved = fresh
            properties = NoteLinks.properties(fresh)
            field = TextFieldValue(if (props) NoteLinks.stripProperties(fresh) else fresh, TextRange((if (props) NoteLinks.stripProperties(fresh) else fresh).length))
        }
    }
    fun relink() {
        val old = linkedTitle
        if (old.isBlank() || NoteLinks.key(old) == NoteLinks.key(title) || title.isBlank()) { linkedTitle = title; return }
        val changed = NoteLinks.renamed(old, title, latestNotes)
        linkedTitle = title
        if (changed.isNotEmpty()) state.run { changed.forEach { state.content.updateNote(it) }; state.say("Links in ${changed.size} note${if (changed.size == 1) "" else "s"} follow the new name") }
    }
    LaunchedEffect(title, body) { delay(600); save() }
    DisposableEffect(id) { onDispose { save(); relink() } }

    fun follow(target: String, newTab: Boolean = false) {
        val n = NoteLinks.resolve(target, latestNotes)
        if (n != null) {
            state.openNote(n, newTab)
        } else {
            // A link to a note that doesn't exist yet makes it, as in note apps.
            val made = Note(title = target.trim(), body = "", folder = original.folder)
            state.run { if (state.content.addNote(made)) state.openNote(made, newTab) else state.roomSpent() }
        }
    }
    var tagShown by remember { mutableStateOf<String?>(null) }
    var addingInk by remember(id) { mutableStateOf(false) }

    // In a narrow pane (a split, a small window) the side panel waits for room (7.7.8).
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val roomy = maxWidth > 860.dp
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 780.dp).fillMaxWidth().padding(horizontal = if (roomy) 48.dp else 20.dp)) {
                // Where it lives, and what the page can do.
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (original.folder.isBlank()) "Notes" else original.folder.replace("/", " / ")) + " / " + title.ifBlank { "Untitled" },
                        color = TextMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    NoteToolbar(state, settings, original.copy(title = title, body = body), reading, { reading = it }, onInk = { addingInk = true }, onBody = { b ->
                        properties = NoteLinks.properties(b); field = TextFieldValue(if (props) NoteLinks.stripProperties(b) else b)
                    })
                }
                // A day's note steps to the day before and after.
                val day = runCatching { kotlinx.datetime.LocalDate.parse(title) }.getOrNull()
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (day != null) IconBtn(QIcons.ChevronLeft, "The day before") { save(); openDaily(state, day.minusDays(1)) }
                    BasicTextField(
                        title, { title = it.replace("\n", " ") },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 29.sp, fontWeight = FontWeight.Bold, fontFamily = LocalAppFont.current),
                        cursorBrush = SolidColor(Accent), singleLine = true,
                        modifier = Modifier.weight(1f).onFocusChanged { if (!it.isFocused) relink() },
                        decorationBox = { inner -> Box { if (title.isEmpty()) Text("Untitled", color = TextMuted.copy(alpha = 0.6f), fontSize = 29.sp, fontWeight = FontWeight.Bold); inner() } },
                    )
                    if (day != null) IconBtn(QIcons.ChevronRight, "The day after") { save(); openDaily(state, day.plusDays(1)) }
                }
                if (props) Properties(properties) { properties = it }
                Spacer(Modifier.height(14.dp))
                if (reading) {
                    ReadView(field.text, onToggle = { line ->
                        val lines = field.text.split("\n").toMutableList()
                        val l = lines[line]
                        lines[line] = if (l.startsWith("[x] ", true)) "[ ] " + l.drop(4) else "[x] " + l.drop(4)
                        field = TextFieldValue(lines.joinToString("\n"))
                    }, onLink = { follow(it) }, onTag = { tagShown = it }, onEdit = { reading = false })
                } else {
                    LinkEditor(state, notes, id, field, { field = it }, onFollow = { t, newTab -> follow(t, newTab) })
                }
                Spacer(Modifier.height(16.dp))
                // Ink in a note (7.7.8): written by hand under the typed words, the same page as a full ink page.
                if (stored != null && (addingInk || InkStore.isInk(stored)) && CorePlugin.on(settings, CorePlugin.INK)) {
                    Spacer(Modifier.height(16.dp))
                    InkPage(state, settings, stored.id, embedded = true)
                }
                if (stored != null) AttachmentStrip(state, stored, settings)
                if (CorePlugin.on(settings, CorePlugin.WORDS)) {
                    val words = NoteLinks.words(body)
                    Text(
                        "$words word${if (words == 1) "" else "s"} · ${NoteLinks.readMinutes(body)} min read · " + Dates.relative(stored?.updatedAt ?: nowMillis()),
                        color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 18.dp, bottom = 60.dp),
                    )
                }
            }
        }
        if (state.ws.sidePanel && roomy) NoteSidePanel(state, settings, original.copy(title = title, body = body), notes, onFollow = { follow(it) }, onTag = { tagShown = it }, onJump = { offset ->
            reading = false
            field = field.copy(selection = TextRange(offset.coerceIn(0, field.text.length)))
        })
    }
    }
    tagShown?.let { tag -> TagOverlay(state, tag, notes) { tagShown = null } }
}

/** The page's buttons: Read or Edit, Ask Quado, and everything else in a menu. */
@Composable
private fun NoteToolbar(state: AppState, settings: Settings, current: Note, reading: Boolean, onReading: (Boolean) -> Unit, onInk: () -> Unit, onBody: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(if (reading) "Edit" else "Read", selected = reading) { onReading(!reading) }
        FolderMenu(state, current) { f -> state.run { state.content.notesNow().firstOrNull { it.id == current.id }?.let { state.content.updateNote(it.copy(folder = f)) } } }
        AddMenu(state, current, settings) { added -> state.run { state.content.notesNow().firstOrNull { it.id == current.id }?.let { state.content.updateNote(it.copy(attachments = it.attachments + added)) } } }
        AskQuadoButton { NoteOut.sendToQuado(state, current) }
        MenuButton("⋯", items = listOf(
            "Open in a new tab" to { state.openNote(current, newTab = true) },
            "Add an ink page" to onInk,
            "Convert to checklist / plain text" to { onBody(NoteOut.toggleChecklist(current.body)) },
            "Add to calendar" to { NoteOut.addToCalendar(state, current) },
            "Copy text" to { NoteOut.copy(state, current) },
            "Save as Markdown" to { NoteOut.saveText(state, current) },
            "Save as PDF" to { NoteOut.savePdf(state, current) },
            "Print" to { Printing.printNote(state, current) },
            "Save as template" to { state.run { state.content.noteAsTemplate(current); state.say("Saved as a template") }; Unit },
            "Lock this note" to {
                if (!com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.NOTE_LOCK)) state.nudge = com.quadrant.core.data.Feature.NOTE_LOCK
                else state.lockingNote = current
            },
            (if (current.archived) "Take out of the archive" else "Archive") to { state.run { state.content.toggleArchived(current.id) } ; Unit },
            "Delete" to {
                state.ask(ConfirmSpec("Delete this note?", "It goes to the trash; you can put it back.") {
                    state.run { state.content.trashNote(current.id) }; state.ws.forget(current.id); state.say("Note moved to the trash")
                })
            },
        ), premium = if (locked(com.quadrant.core.data.Feature.NOTE_LOCK)) setOf("Lock this note") else emptySet())
    }
}

/** The fields at the top of a note: name and value, edited in place. */
@Composable
private fun Properties(props: List<Pair<String, String>>, onChange: (List<Pair<String, String>>) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        props.forEachIndexed { i, (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(QIcons.ListBullets, null, tint = TextMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.width(150.dp)) { Field(k, { n -> onChange(props.toMutableList().also { it[i] = n.replace(":", "") to v }) }, plain = true, placeholder = "Name") }
                Box(Modifier.weight(1f)) { Field(v, { n -> onChange(props.toMutableList().also { it[i] = k to n }) }, plain = true, placeholder = "Empty") }
                IconBtn(QIcons.Close, "Remove", size = 22.dp) { onChange(props.toMutableList().also { it.removeAt(i) }) }
            }
        }
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).clickable { onChange(props + ("" to "")) }.padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(QIcons.Add, null, tint = TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add a property", color = TextMuted, fontSize = 12.5.sp)
        }
    }
}

/**
 * The words being written. Typing `[[` lists notes to link (arrows to pick, Enter or Tab to put it
 * in, Escape to close); Ctrl and a click on a link opens it.
 */
@Composable
private fun LinkEditor(state: AppState, notes: List<Note>, id: String, value: TextFieldValue, onValue: (TextFieldValue) -> Unit, onFollow: (String, Boolean) -> Unit) {
    val accent = Accent
    val muted = TextMuted
    val codeTint = Surface3
    val transformation = remember(accent, muted, codeTint) { MarkdownTransformation(accent, muted, codeTint) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val typed = remember(value) {
        val before = value.text.substring(0, value.selection.start.coerceIn(0, value.text.length))
        Regex("""\[\[([^\[\]\n]*)$""").find(before)?.groupValues?.get(1)
    }
    val choices = remember(typed, notes) { typed?.let { NoteLinks.suggest(it, notes.filter { n -> n.id != id }) }.orEmpty() }
    var pick by remember(typed) { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val current by rememberUpdatedState(value)

    fun insert(name: String) {
        val v = current
        val start = v.text.substring(0, v.selection.start).lastIndexOf("[[")
        if (start < 0) return
        val after = v.text.substring(v.selection.start)
        val closing = if (after.startsWith("]]")) 2 else 0
        val text = v.text.substring(0, start) + "[[" + name + "]]" + after.drop(closing)
        onValue(TextFieldValue(text, TextRange(start + name.length + 4)))
    }

    Box(Modifier.fillMaxWidth().heightIn(min = 160.dp)) {
        if (value.text.isEmpty()) Text("Write it down. Type [[ to link a note, # for a tag.", color = TextMuted.copy(alpha = 0.7f), fontSize = 15.sp)
        BasicTextField(
            value = value,
            onValueChange = { next -> onValue(ChecklistEdit.typing(value, ChecklistEdit.repair(value, next))) },
            textStyle = TextStyle(fontFamily = LocalNoteFont.current, color = TextPrimary, fontSize = 14.5.sp, lineHeight = 23.sp),
            cursorBrush = SolidColor(Accent),
            visualTransformation = transformation,
            onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || typed == null) return@onPreviewKeyEvent false
                    val total = choices.size + if (typed.isNotBlank() && choices.none { NoteLinks.key(it.title) == NoteLinks.key(typed) }) 1 else 0
                    when (e.key) {
                        Key.DirectionDown -> { if (total > 0) pick = (pick + 1) % total; true }
                        Key.DirectionUp -> { if (total > 0) pick = (pick - 1 + total) % total; true }
                        Key.Enter, Key.Tab -> {
                            if (total == 0) false else { insert(if (pick < choices.size) choices[pick].title else typed.trim()); true }
                        }
                        Key.Escape -> { onValue(current.copy(text = current.text)); false }
                        else -> false
                    }
                }
                .pointerInput(Unit) {
                    // Ctrl and a click on a link follows it; with Shift as well it opens in a new tab.
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.type != PointerEventType.Press || !e.keyboardModifiers.isCtrlPressed) continue
                            val l = layout ?: continue
                            val pos = e.changes.first().position
                            val shown = l.getOffsetForPosition(pos)
                            val at = transformation.filter(AnnotatedString(current.text)).offsetMapping.transformedToOriginal(shown)
                            val link = NoteLinks.links(current.text).firstOrNull { at in it.range.first..(it.range.last + 1) } ?: continue
                            e.changes.forEach { it.consume() }
                            onFollow(link.target, e.keyboardModifiers.isShiftPressed)
                        }
                    }
                },
        )
        // The notes to link, under the caret.
        if (typed != null) {
            val l = layout
            val caret = runCatching {
                val shown = transformation.filter(AnnotatedString(value.text)).offsetMapping.originalToTransformed(value.selection.start)
                l?.getCursorRect(shown)
            }.getOrNull()
            val density = androidx.compose.ui.platform.LocalDensity.current
            Column(
                Modifier.offset { IntOffset((caret?.left ?: 0f).toInt(), ((caret?.bottom ?: 0f) + with(density) { 6.dp.toPx() }).toInt()) }
                    .width(300.dp).clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp)).padding(4.dp),
            ) {
                Text("Link to a note", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                choices.forEachIndexed { i, n ->
                    LinkChoice(n.title.ifBlank { "Untitled" }, n.folder, i == pick) { insert(n.title) }
                }
                if (typed.isNotBlank() && choices.none { NoteLinks.key(it.title) == NoteLinks.key(typed) }) {
                    LinkChoice("Make “${typed.trim()}”", "New note", pick == choices.size) { insert(typed.trim()) }
                }
                if (choices.isEmpty() && typed.isBlank()) Text("No notes yet", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

@Composable
private fun LinkChoice(title: String, sub: String, picked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(if (picked) Ws.picked else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(QIcons.Note, null, tint = TextSecondary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (sub.isNotBlank()) Text(sub, color = TextMuted, fontSize = 11.sp, maxLines = 1)
    }
}

/** The note read: links and tags to click, checklists to tick, headings and points drawn as such. */
@Composable
private fun ReadView(body: String, onToggle: (Int) -> Unit, onLink: (String) -> Unit, onTag: (String) -> Unit, onEdit: () -> Unit) {
    val accent = Accent
    Column(Modifier.fillMaxWidth().heightIn(min = 160.dp).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { }) {
        if (body.isBlank()) Text("Nothing written yet. Click Edit to start.", color = TextMuted, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onEdit))
        body.split("\n").forEachIndexed { i, line ->
            val check = Note.CHECK_LINE.find(line)
            when {
                check != null -> {
                    val done = line.startsWith("[x] ", true)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onToggle(i) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(17.dp).clip(RoundedCornerShape(5.dp)).border(1.5.dp, if (done) accent else TextMuted, RoundedCornerShape(5.dp)).background(if (done) accent else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) { if (done) Icon(QIcons.Check, null, tint = OnAccent, modifier = Modifier.size(12.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Rich(line.drop(4), accent, onLink, onTag, 14.5.sp, if (done) TextMuted else TextPrimary, strike = done)
                    }
                }
                line.startsWith("# ") -> Rich(line.drop(2), accent, onLink, onTag, 26.sp, TextPrimary, FontWeight.Bold, Modifier.padding(top = 14.dp, bottom = 4.dp))
                line.startsWith("## ") -> Rich(line.drop(3), accent, onLink, onTag, 20.sp, TextPrimary, FontWeight.Bold, Modifier.padding(top = 12.dp, bottom = 3.dp))
                line.startsWith("### ") -> Rich(line.drop(4), accent, onLink, onTag, 16.5.sp, TextPrimary, FontWeight.SemiBold, Modifier.padding(top = 10.dp, bottom = 2.dp))
                line.startsWith("> ") -> Row(Modifier.padding(vertical = 4.dp)) {
                    Box(Modifier.width(3.dp).height(22.dp).background(accent.copy(alpha = 0.5f)))
                    Spacer(Modifier.width(10.dp))
                    Rich(line.drop(2), accent, onLink, onTag, 14.5.sp, TextSecondary, style = FontStyle.Italic)
                }
                line.startsWith("- ") || line.startsWith("* ") -> Row(Modifier.padding(vertical = 2.dp)) {
                    Text("•", color = accent, fontSize = 14.5.sp, modifier = Modifier.width(18.dp))
                    Rich(line.drop(2), accent, onLink, onTag, 14.5.sp, TextPrimary)
                }
                line.trim() == "---" -> Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(BorderColor))
                line.isBlank() -> Spacer(Modifier.height(12.dp))
                else -> Rich(line, accent, onLink, onTag, 14.5.sp, TextPrimary, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

/** One line with its links, tags, bold, italics and code drawn, the links and tags clickable. */
@Composable
private fun Rich(
    text: String, accent: Color, onLink: (String) -> Unit, onTag: (String) -> Unit, size: androidx.compose.ui.unit.TextUnit, color: Color,
    weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, strike: Boolean = false, style: FontStyle = FontStyle.Normal,
) {
    val code = Surface3
    val shown = remember(text, accent) {
        buildAnnotatedString {
            val token = Regex("""\[\[([^\[\]|#\n]+)(?:#[^\[\]|\n]+)?(?:\|([^\[\]\n]+))?]]|(?<![\p{L}\p{N}_/&#])#([\p{L}][\p{L}\p{N}_/-]*)|\*\*([^*\n]+)\*\*|`([^`\n]+)`|(?<![*\w])[*_]([^*_\n]+)[*_](?![*\w])""")
            var at = 0
            token.findAll(text).forEach { m ->
                append(text.substring(at, m.range.first))
                when {
                    m.groupValues[1].isNotEmpty() -> {
                        val target = m.groupValues[1]
                        withLink(LinkAnnotation.Clickable(target) { onLink(target) }) {
                            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline)) { append(m.groupValues[2].ifBlank { target }) }
                        }
                    }
                    m.groupValues[3].isNotEmpty() -> {
                        val tag = m.groupValues[3]
                        withLink(LinkAnnotation.Clickable("#$tag") { onTag(tag) }) {
                            withStyle(SpanStyle(color = accent, background = accent.copy(alpha = 0.12f))) { append("#$tag") }
                        }
                    }
                    m.groupValues[4].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[4]) }
                    m.groupValues[5].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(m.groupValues[5]) }
                    else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[6]) }
                }
                at = m.range.last + 1
            }
            append(text.substring(at))
        }
    }
    Text(
        shown, color = color, fontSize = size, fontWeight = weight, fontStyle = style, fontFamily = LocalNoteFont.current, lineHeight = size * 1.55f,
        textDecoration = if (strike) TextDecoration.LineThrough else null, modifier = modifier,
    )
}

/** Beside a note: what links here, mentions that could, the links out, the outline and the tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteSidePanel(state: AppState, settings: Settings, note: Note, notes: List<Note>, onFollow: (String) -> Unit, onTag: (String) -> Unit, onJump: (Int) -> Unit) {
    val back = remember(note.title, notes) { NoteLinks.backlinks(note, notes) }
    val mentions = remember(note.title, notes) { NoteLinks.mentions(note, notes) }
    val outgoing = remember(note.body) { NoteLinks.links(note.body).distinctBy { NoteLinks.key(it.target) } }
    val stripped = remember(note.body) { NoteLinks.stripProperties(note.body) }
    val outline = remember(stripped) { NoteLinks.outline(stripped) }
    val tags = remember(note.body) { NoteLinks.tags(note.body) }
    Column(
        Modifier.width(300.dp).fillMaxHeight().background(Ws.sidebar).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        if (CorePlugin.on(settings, CorePlugin.BACKLINKS)) {
            PanelHead("Linked here", back.size)
            if (back.isEmpty()) PanelEmpty("No notes link here yet.")
            back.forEach { b -> PanelNote(b.from.title, b.line) { state.openNote(b.from) } }
            if (mentions.isNotEmpty()) {
                PanelHead("Mentioned, not linked", mentions.size)
                mentions.forEach { m ->
                    PanelNote(m.from.title, m.line, action = "Link") {
                        val t = note.title.trim()
                        val re = Regex("""(?<![\p{L}\p{N}\[])${Regex.escape(t)}(?![\p{L}\p{N}\]])""", RegexOption.IGNORE_CASE)
                        val linked = re.find(m.from.body)?.let { hit -> m.from.body.replaceRange(hit.range, "[[" + t + (if (hit.value != t) "|" + hit.value else "") + "]]") } ?: m.from.body
                        state.run { state.content.updateNote(m.from.copy(body = linked)) }
                        state.say("Linked in ${m.from.title}")
                    }
                }
            }
        }
        PanelHead("Links out", outgoing.size)
        if (outgoing.isEmpty()) PanelEmpty("Type [[ in the note to link one.")
        outgoing.forEach { l ->
            val there = NoteLinks.resolve(l.target, notes) != null
            PanelLink(l.target, there) { onFollow(l.target) }
        }
        if (CorePlugin.on(settings, CorePlugin.OUTLINE) && outline.isNotEmpty()) {
            PanelHead("Outline", outline.size)
            outline.forEach { h ->
                Text(
                    h.text, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onJump(h.offset) }
                        .padding(start = (6 + (h.level - 1) * 14).dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                )
            }
        }
        if (CorePlugin.on(settings, CorePlugin.TAGS) && tags.isNotEmpty()) {
            PanelHead("Tags", tags.size)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { t ->
                    Text("#$t", color = Accent, fontSize = 12.5.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Accent.copy(alpha = 0.12f)).clickable { onTag(t) }.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

@Composable
private fun PanelHead(text: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text("$count", color = TextMuted, fontSize = 11.5.sp)
    }
}

@Composable
private fun PanelEmpty(text: String) = Text(text, color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))

@Composable
private fun PanelNote(title: String, line: String, action: String? = null, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (hovered.value) Ws.hover else Ws.page)
            .border(1.dp, Ws.line, RoundedCornerShape(8.dp)).hoverable(source)
            .clickable(interactionSource = source, indication = null, onClick = onClick).padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.ifBlank { "Untitled" }, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (action != null) Text(action, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(line.replace(Regex("""\[\[([^\]|]+)(?:\|([^\]]+))?]]""")) { it.groupValues[2].ifBlank { it.groupValues[1] } }, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PanelLink(target: String, exists: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(QIcons.Link, null, tint = if (exists) Accent else TextMuted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(target, color = if (exists) TextPrimary else TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (!exists) Text("Make it", color = Accent, fontSize = 11.5.sp)
    }
}

/** Every note with a tag. */
@Composable
private fun TagOverlay(state: AppState, tag: String, notes: List<Note>, onClose: () -> Unit) {
    val with = remember(tag, notes) { notes.filter { !it.inTrash && !it.isLocked && NoteLinks.tags(it.body).any { t -> t.equals(tag, true) } } }
    Overlay(onClose, width = 460) {
        OverlayHeader("#$tag", onClose, eyebrow = "${with.size} note${if (with.size == 1) "" else "s"}", icon = QIcons.Tag)
        Spacer(Modifier.height(8.dp))
        with.forEach { n -> PanelNote(n.title, n.body.lineSequence().firstOrNull { it.contains("#$tag", true) }.orEmpty()) { onClose(); state.openNote(n) } }
    }
}
