package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import com.quadrant.ui.drawInkPaper
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Attachment
import com.quadrant.core.data.Note
import com.quadrant.core.data.Settings
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.hypot
import com.quadrant.core.time.*

/**
 * Ink pages (7.7.7, the user: "a place where you can write down notes with a stylus on a blank
 * canvas"). A page of paper, blank, lined, squared or dotted, written on with a pen, a finger or
 * the mouse. The strokes are kept beside the note as `ink-strokes.json` (not listed, so the phone
 * never shows it as a file), and a picture of the page, `ink-page.png`, is the note's one listed
 * attachment, so the page shows as a picture everywhere else and travels in backups.
 *
 * The desktop's pointer gives no pen pressure (a plain Java window can't read it), so the line
 * thins as it speeds up and thickens as it slows, the way ink runs from a nib. A pen's eraser end
 * or its side button rubs out.
 */
object InkStore {
    const val PREFIX = "ink-"
    const val PICTURE = "ink-page.png"
    private const val STROKES = "ink-strokes.json"
    const val WIDTH = 1400f

    enum class Tool { PEN, MARKER, ERASER, MOVE }
    data class Pt(val x: Float, val y: Float, val w: Float)
    data class Line(val marker: Boolean, val color: Long, val size: Float, val points: List<Pt>)
    data class Doc(val lines: List<Line>, val paper: com.quadrant.ui.InkPaper = com.quadrant.ui.InkPaper.LINES)

    fun isInk(n: Note) = n.attachments.any { it.name == PICTURE }

    fun load(noteId: String): Doc = runCatching {
        val o = JSONObject(Attachments.file(noteId, STROKES).readText())
        val ls = o.optJSONArray("lines") ?: JSONArray()
        Doc(
            (0 until ls.length()).map { i ->
                val l = ls.getJSONObject(i)
                val p = l.getJSONArray("p")
                Line(l.optBoolean("m"), l.optLong("c"), l.optDouble("s", 3.0).toFloat(), (0 until p.length() / 3).map { k -> Pt(p.getDouble(k * 3).toFloat(), p.getDouble(k * 3 + 1).toFloat(), p.getDouble(k * 3 + 2).toFloat()) })
            },
            com.quadrant.ui.InkPaper.of(o.optString("paper", "LINES")),
        )
    }.getOrDefault(Doc(emptyList()))

    fun save(noteId: String, doc: Doc) = runCatching {
        val o = JSONObject().put("v", 1).put("paper", doc.paper.name).put("lines", JSONArray().apply {
            doc.lines.forEach { l ->
                put(JSONObject().put("m", l.marker).put("c", l.color).put("s", l.size.toDouble()).put("p", JSONArray().apply {
                    l.points.forEach { put(Math.round(it.x * 10) / 10.0); put(Math.round(it.y * 10) / 10.0); put(Math.round(it.w * 100) / 100.0) }
                }))
            }
        })
        val f = Attachments.file(noteId, STROKES); f.parentFile.mkdirs()
        val tmp = File(f.parentFile, "$STROKES.tmp"); tmp.writeText(o.toString())
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /**
     * The page as a picture, on white, written as the note's attachment. The page is endless since
     * 2026-11-28: the picture spans the first page width, widened and lengthened to whatever is
     * written beyond it, left, right, above or below.
     */
    fun picture(noteId: String, doc: Doc): Attachment? = runCatching {
        val pts = doc.lines.flatMap { it.points }
        val minX = minOf(0f, (pts.minOfOrNull { it.x } ?: 0f) - 60f)
        val minY = minOf(0f, (pts.minOfOrNull { it.y } ?: 0f) - 60f)
        val maxX = maxOf(WIDTH, (pts.maxOfOrNull { it.x } ?: 0f) + 60f)
        val maxY = maxOf(minY + 300f, (pts.maxOfOrNull { it.y } ?: 400f) + 60f)
        val w = (maxX - minX).coerceIn(1f, 12000f).toInt(); val h = (maxY - minY).coerceIn(300f, 12000f).toInt()
        val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = java.awt.Color.WHITE; g.fillRect(0, 0, w, h)
        g.translate(-minX.toDouble(), -minY.toDouble())
        doc.lines.forEach { l ->
            val c = java.awt.Color(l.color.toInt(), true)
            g.color = if (l.marker) java.awt.Color(c.red, c.green, c.blue, 90) else c
            l.points.zipWithNext().forEach { (a, b) ->
                g.stroke = java.awt.BasicStroke(((a.w + b.w) / 2f), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
                g.drawLine(a.x.toInt(), a.y.toInt(), b.x.toInt(), b.y.toInt())
            }
            if (l.points.size == 1) l.points[0].let { p -> g.fillOval((p.x - p.w / 2).toInt(), (p.y - p.w / 2).toInt(), p.w.toInt().coerceAtLeast(2), p.w.toInt().coerceAtLeast(2)) }
        }
        g.dispose()
        val out = Attachments.file(noteId, PICTURE); out.parentFile.mkdirs()
        javax.imageio.ImageIO.write(img, "png", out)
        Attachment(PICTURE, "image", out.length(), label = "Ink page", size = 3)
    }.getOrNull()
}

/** A new ink page in the notes, opened in the tab in front. */
fun newInkPage(state: AppState) {
    state.run {
        val n = Note(title = "Ink page " + kotlinx.datetime.LocalDate.now().format("d MMM"), body = "")
        val pic = InkStore.picture(n.id, InkStore.Doc(emptyList()))
        val made = n.copy(attachments = listOfNotNull(pic))
        if (state.content.addNote(made)) state.ws.open(Page(PageKind.INK, made.id)) else state.roomSpent()
    }
}

private val INKS = listOf(0xFF1B1D22, 0xFF2F6FAE, 0xFFC1554A, 0xFF4E8A48, 0xFF6F63B5, 0xFFB0812C)
private val MARKERS = listOf(0xFFF5D547, 0xFF8FE0A0, 0xFF8FC8F5, 0xFFF5A3C7)

@Composable
fun InkPage(state: AppState, settings: Settings, id: String, embedded: Boolean = false) {
    val notes by state.content.notes.collectAsState(emptyList())
    val note = notes.firstOrNull { it.id == id }
    if (note == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("This page isn't here any more.", color = TextSecondary) }; return }
    val lines = remember(id) { mutableStateListOf<InkStore.Line>().also { it.addAll(InkStore.load(id).lines) } }
    val undone = remember(id) { mutableStateListOf<InkStore.Line>() }
    var paper by remember(id) { mutableStateOf(InkStore.load(id).paper) }
    var tool by remember { mutableStateOf(InkStore.Tool.PEN) }
    var ink by remember { mutableStateOf(INKS[0]) }
    var marker by remember { mutableStateOf(MARKERS[0]) }
    var nib by remember { mutableStateOf(3f) }
    // The endless page (2026-11-28, the user: "zoom out and endlessly move around"): pan is the page
    // point at the top left corner, in page units; zoom 1 fits the first page width to the window.
    var zoom by remember(id) { mutableStateOf(1f) }
    var pan by remember(id) { mutableStateOf(Offset.Zero) }
    var viewW by remember { mutableStateOf(1f) }
    var live by remember { mutableStateOf<List<InkStore.Pt>?>(null) }
    var dirty by remember { mutableStateOf(0) }
    var title by remember(id) { mutableStateOf(note.title) }

    fun persist() {
        val doc = InkStore.Doc(lines.toList(), paper)
        state.run {
            InkStore.save(id, doc)
            val pic = InkStore.picture(id, doc)
            state.content.notesNow().firstOrNull { it.id == id }?.let { n ->
                val atts = n.attachments.filter { it.name != InkStore.PICTURE } + listOfNotNull(pic)
                // Inside a note the note owns its title; the ink only brings its picture (7.7.8).
                state.content.updateNote(n.copy(title = if (embedded) n.title else title, attachments = atts))
            }
        }
    }
    LaunchedEffect(dirty, title, paper) { if (dirty > 0 || (!embedded && title != note.title)) { delay(700); persist() } }
    DisposableEffect(id) { onDispose { if (dirty > 0) persist() } }

    Column(
        if (embedded) Modifier.fillMaxWidth().height(560.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, BorderColor, RoundedCornerShape(12.dp))
        else Modifier.fillMaxSize(),
    ) {
        // The title, and the tools in one floating bar.
        Row(Modifier.fillMaxWidth().padding(horizontal = if (embedded) 10.dp else 24.dp, vertical = if (embedded) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (embedded) {
                Text("Ink", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Chip("Full page") { state.ws.open(Page(PageKind.INK, id)) }
                Spacer(Modifier.width(8.dp))
            } else BasicTextField(
                title, { title = it.replace("\n", " ") }, singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = LocalAppFont.current),
                cursorBrush = SolidColor(Accent), modifier = Modifier.weight(1f),
            )
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconBtn(QIcons.Pen, "Pen", selected = tool == InkStore.Tool.PEN) { tool = InkStore.Tool.PEN }
                IconBtn(QIcons.Highlighter, "Highlighter", selected = tool == InkStore.Tool.MARKER) { tool = InkStore.Tool.MARKER }
                IconBtn(QIcons.Eraser, "Eraser: rubs out whole strokes", selected = tool == InkStore.Tool.ERASER) { tool = InkStore.Tool.ERASER }
                IconBtn(QIcons.Move, "Move the page. The middle button or the wheel moves it too", selected = tool == InkStore.Tool.MOVE) { tool = InkStore.Tool.MOVE }
                Spacer(Modifier.width(6.dp))
                (if (tool == InkStore.Tool.MARKER) MARKERS else INKS).forEach { c ->
                    val on = if (tool == InkStore.Tool.MARKER) marker == c else ink == c
                    Box(
                        Modifier.padding(2.dp).size(if (LocalTouch.current) 30.dp else 22.dp).clip(CircleShape).background(shownInk(c, IsDarkTheme))
                            .border(2.dp, if (on) Accent else Color.Transparent, CircleShape)
                            .clickable { if (tool == InkStore.Tool.MARKER) marker = c else { ink = c; if (tool == InkStore.Tool.ERASER) tool = InkStore.Tool.PEN } },
                    )
                }
                Spacer(Modifier.width(6.dp))
                listOf(1.8f, 3f, 5.5f).forEach { s ->
                    Box(
                        Modifier.size(if (LocalTouch.current) 34.dp else 26.dp).clip(RoundedCornerShape(7.dp)).background(if (nib == s) Ws.picked else Color.Transparent).clickable { nib = s },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size((s * 2.2f).dp).clip(CircleShape).background(TextPrimary)) }
                }
                Spacer(Modifier.width(6.dp))
                IconBtn(QIcons.Undo, "Undo  Ctrl Z", enabled = lines.isNotEmpty()) { undone.add(lines.removeAt(lines.lastIndex)); dirty++ }
                IconBtn(QIcons.Repeat, "Redo", enabled = undone.isNotEmpty()) { lines.add(undone.removeAt(undone.lastIndex)); dirty++ }
                MenuButton("Paper", items = com.quadrant.ui.InkPaper.entries.map { p -> (if (p == paper) "✓  " else "") + p.label to { paper = p; dirty++ } })
                Spacer(Modifier.width(4.dp))
                MenuButton("⋯", items = listOf(
                    "Turn the writing into text" to {
                        state.run {
                            val pic = Attachments.file(id, InkStore.PICTURE)
                            persist()
                            delay(400)
                            val words = TextReader.read(pic).getOrNull().orEmpty().joinToString("\n").trim()
                            if (words.isBlank()) state.say("No writing could be read. Larger, clearer letters read best.")
                            else {
                                val made = Note(title = "$title (typed)", body = words, folder = note.folder)
                                if (state.content.addNote(made)) { state.openNote(made, newTab = true); state.say("Typed out into a new note") } else state.roomSpent()
                            }
                        }
                    },
                    "Clear the page" to { state.ask(ConfirmSpec("Clear the page?", "Every stroke on it goes. Undo brings them back one at a time.", "Clear") { undone.addAll(lines.reversed()); lines.clear(); dirty++ }) },
                    "Save as picture" to { Attachments.open(id, InkStore.PICTURE) },
                ))
            }
        }
        // The paper, endless. Pens and the mouse write; the wheel moves up and down, Shift and the wheel
        // (or a touchpad) sideways; Ctrl and the wheel zooms where the pointer is; the middle button or
        // the Move tool drags the page.
        val dark = IsDarkTheme
        val paperColor = if (dark) Color(0xFF16181D) else Color.White
        val rule = if (IsDarkTheme) Color.White.copy(alpha = 0.07f) else Color(0xFF8FA3BF).copy(alpha = 0.25f)
        fun scaleFor(width: Float) = (width / InkStore.WIDTH) * zoom
        fun zoomAt(factor: Float, at: Offset) {
            val before = scaleFor(viewW)
            val point = Offset(at.x / before + pan.x, at.y / before + pan.y)
            zoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
            val after = scaleFor(viewW)
            pan = Offset(point.x - at.x / after, point.y - at.y / after)
        }
        fun fit() {
            val pts = lines.flatMap { it.points }
            if (pts.isEmpty()) { zoom = 1f; pan = Offset.Zero; return }
            val minX = pts.minOf { it.x } - 40f; val maxX = pts.maxOf { it.x } + 40f; val minY = pts.minOf { it.y } - 40f
            zoom = (InkStore.WIDTH / (maxX - minX)).coerceIn(MIN_ZOOM, MAX_ZOOM)
            pan = Offset(minX, minY)
        }
        Box(Modifier.fillMaxSize().clip(if (embedded) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(paperColor)) {
            Canvas(
                Modifier.fillMaxSize()
                    .onSizeChanged { viewW = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(id) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent()
                                // Inside a note the wheel scrolls the note; Ctrl and the wheel still zooms.
                                if (e.type == PointerEventType.Scroll && (!embedded || e.keyboardModifiers.isCtrlPressed)) {
                                    val ch = e.changes.first()
                                    val d = ch.scrollDelta
                                    val scale = scaleFor(size.width.toFloat())
                                    when {
                                        e.keyboardModifiers.isCtrlPressed -> zoomAt(if (d.y < 0) 1.1f else 1 / 1.1f, ch.position)
                                        e.keyboardModifiers.isShiftPressed -> pan = pan.copy(x = pan.x + d.y * 60f / scale)
                                        else -> pan = Offset(pan.x + d.x * 60f / scale, pan.y + d.y * 60f / scale)
                                    }
                                    e.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                    .pointerInput(id, tool, ink, marker, nib) {
                        awaitEachGesture {
                            val first = awaitPointerEvent()
                            val down = first.changes.firstOrNull { it.pressed && !it.previousPressed } ?: return@awaitEachGesture
                            val scale = scaleFor(this.size.width.toFloat())
                            fun toPage(o: Offset) = Offset(o.x / scale + pan.x, o.y / scale + pan.y)
                            // The middle button, or the Move tool, drags the page instead of writing.
                            if (tool == InkStore.Tool.MOVE || first.buttons.isTertiaryPressed) {
                                var at = down.position
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) break
                                    pan = Offset(pan.x - (ch.position.x - at.x) / scale, pan.y - (ch.position.y - at.y) / scale)
                                    at = ch.position; ch.consume()
                                }
                                return@awaitEachGesture
                            }
                            // A pen's eraser end rubs out whatever this is set to.
                            val erasing = tool == InkStore.Tool.ERASER || down.type == PointerType.Eraser
                            val points = mutableListOf<InkStore.Pt>()
                            var last = toPage(down.position)
                            var lastTime = down.uptimeMillis
                            var width = nib
                            fun rub(at: Offset) {
                                val hit = lines.indexOfLast { l -> l.points.any { hypot(it.x - at.x, it.y - at.y) < 10f / zoom + l.size } }
                                if (hit >= 0) { undone.add(lines.removeAt(hit)); dirty++ }
                            }
                            if (erasing) rub(last) else { points += InkStore.Pt(last.x, last.y, width); live = points.toList() }
                            down.consume()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                                val at = toPage(ch.position)
                                if (erasing) { rub(at) } else {
                                    // Ink thins as the pen speeds up, like a nib: pressure where a pen gives it.
                                    val dt = (ch.uptimeMillis - lastTime).coerceAtLeast(1L)
                                    val speed = hypot(at.x - last.x, at.y - last.y) / dt
                                    val pressure = if (ch.type == PointerType.Stylus && ch.pressure in 0.05f..1f) ch.pressure * 1.6f else (1.25f - speed * 0.35f).coerceIn(0.55f, 1.25f)
                                    width = width * 0.7f + nib * pressure * 0.3f
                                    if (hypot(at.x - last.x, at.y - last.y) > 0.8f / zoom) {
                                        points += InkStore.Pt(at.x, at.y, width)
                                        live = points.toList()
                                        last = at; lastTime = ch.uptimeMillis
                                    }
                                }
                                ch.consume()
                            }
                            if (!erasing && points.isNotEmpty()) {
                                val marking = tool == InkStore.Tool.MARKER
                                lines.add(InkStore.Line(marking, if (marking) marker else ink, if (marking) nib * 4f else nib, if (marking) points.map { it.copy(w = nib * 4f) } else points.toList()))
                                undone.clear(); dirty++
                            }
                            live = null
                        }
                    },
            ) {
                val scale = scaleFor(size.width)
                drawInkPaper(paper, rule, scale, pan)
                withTransform({ scale(scale, scale, Offset.Zero); translate(-pan.x, -pan.y) }) {
                    lines.forEach { drawLine(it, dark) }
                    live?.let { pts ->
                        val marking = tool == InkStore.Tool.MARKER
                        drawLine(InkStore.Line(marking, if (marking) marker else ink, if (marking) nib * 4f else nib, if (marking) pts.map { it.copy(w = nib * 4f) } else pts), dark)
                    }
                }
            }
            // Zoom, in the corner where map and canvas apps keep it.
            Row(
                Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(RoundedCornerShape(10.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(10.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val middle = Offset(viewW / 2f, 200f)
                Text("−", color = TextSecondary, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { zoomAt(1 / 1.25f, middle) }.padding(horizontal = 8.dp, vertical = 2.dp))
                Text("${(zoom * 100).roundToInt()}%", color = TextSecondary, fontSize = 11.5.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { zoom = 1f; pan = Offset(0f, pan.y.coerceAtLeast(0f)) }.padding(horizontal = 6.dp, vertical = 4.dp))
                Text("+", color = TextSecondary, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { zoomAt(1.25f, middle) }.padding(horizontal = 8.dp, vertical = 2.dp))
                Text("Fit", color = TextSecondary, fontSize = 11.5.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { fit() }.padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
    }
}

private const val MIN_ZOOM = 0.1f
private const val MAX_ZOOM = 4f

private fun inkColor(c: Long) = Color(c.toInt())
/** The first ink is black on white paper and white on dark paper; the saved picture stays black on white. */
private fun shownInk(c: Long, dark: Boolean) = if (dark && c == INKS[0]) Color(0xFFECEEF2) else inkColor(c)

/** A stroke, smoothed through the midpoints, each piece as wide as the ink was there. */
private fun DrawScope.drawLine(l: InkStore.Line, dark: Boolean) {
    val c = shownInk(l.color, dark).let { if (l.marker) it.copy(alpha = if (dark) 0.5f else 0.38f) else it }
    val pts = l.points
    if (pts.size == 1) { drawCircle(c, pts[0].w / 2f, Offset(pts[0].x, pts[0].y)); return }
    if (l.marker) {
        val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
        drawPath(path, c, style = Stroke(l.size, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = if (dark) BlendMode.Screen else BlendMode.Multiply)
        return
    }
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]
        val m0 = if (i == 1) Offset(a.x, a.y) else Offset((pts[i - 2].x + a.x) / 2f, (pts[i - 2].y + a.y) / 2f)
        val m1 = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val path = Path().apply { moveTo(m0.x, m0.y); quadraticTo(a.x, a.y, m1.x, m1.y) }
        drawPath(path, c, style = Stroke((a.w + b.w) / 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val end = pts.last(); val before = pts[pts.size - 2]
    drawLine(c, Offset((before.x + end.x) / 2f, (before.y + end.y) / 2f), Offset(end.x, end.y), end.w, StrokeCap.Round)
}
