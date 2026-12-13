package com.quadrant.desktop

import com.quadrant.ui.*

import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.Image
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import java.io.File
import com.quadrant.core.time.*

/** A PDF read inside the app, page after page; it can be made into a note or opened elsewhere. */
@Composable
fun PdfViewerOverlay(state: AppState, file: File, title: String, onClose: () -> Unit) {
    // A PDF with a password shows nothing until it is typed (7.6.7, as on the phone); the pages
    // then come from a reading copy in a scratch folder that is removed when the viewer goes.
    val locked by produceState<Boolean?>(null, file) { value = withContext(Dispatchers.IO) { PdfOps.needsPassword(file) } }
    var opened by remember(file) { mutableStateOf<File?>(null) }
    // The password it was opened with, so a turned copy is locked again before it is saved.
    var openedWith by remember(file) { mutableStateOf<String?>(null) }
    DisposableEffect(file) { onDispose { opened?.parentFile?.deleteRecursively() } }
    val pages by produceState<List<ImageBitmap>?>(null, file, locked, opened) {
        if (locked != false && opened == null) { value = null; return@produceState }
        value = withContext(Dispatchers.IO) { runCatching { PdfTools.renderAll(opened ?: file, 1100).map { it.toComposeImageBitmap() } }.getOrDefault(emptyList()) }
    }
    // Turned a quarter at a time (7.3.0, as on the phone); Save as then writes the turned pages.
    var turn by remember(file) { mutableStateOf(0) }
    Overlay(onClose, width = 820) {
        Column {
            OverlayHeader(title, onClose) {
                Chip(if (turn == 0) "Rotate" else "Rotated ${turn}°", selected = turn != 0) { turn = (turn + 90) % 360 }
                Spacer(Modifier.width(6.dp))
                Chip("Save as") {
                    val to = Attachments.chooseSave("Save the PDF", title.substringBeforeLast('.').ifBlank { "PDF" } + ".pdf") ?: return@Chip
                    state.run {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                if (turn == 0) file.copyTo(to, overwrite = true)
                                else {
                                    // From the reading copy when it was opened with a password, then locked again.
                                    val source = opened ?: file
                                    val dir = java.nio.file.Files.createTempDirectory("quado-turn-").toFile()
                                    val n = PdfTools.pageCount(source)
                                    val turned = PdfOps.arrange(source, dir, "turned", (0 until n).map { PdfOps.PageOut(it, turn) })
                                    val pw = openedWith
                                    (if (pw == null) turned else PdfOps.protect(turned, dir, pw)).copyTo(to, overwrite = true)
                                    dir.deleteRecursively()
                                }
                                true
                            }.getOrDefault(false)
                        }
                        state.say(if (ok) "Saved to ${to.name}" else "That PDF couldn't be saved there")
                    }
                }
                Spacer(Modifier.width(6.dp))
                Chip("Make it a note") { PdfActions.toNote(state, file, title); onClose() }
                Spacer(Modifier.width(6.dp))
                Chip("Print") { Printing.printPdf(state, file, title) }
                Spacer(Modifier.width(6.dp))
                Chip("Open elsewhere") { runCatching { java.awt.Desktop.getDesktop().open(file) } }
            }
            Spacer(Modifier.height(10.dp))
            when {
                locked == true && opened == null -> PdfPasswordGate { pw ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = java.nio.file.Files.createTempDirectory("quado-open-").toFile()
                            PdfOps.unlock(file, dir, pw)
                        }.getOrNull()
                    }?.let { opened = it; openedWith = pw; true } ?: false
                }
                pages == null -> Text("Opening…", color = TextMuted, fontSize = 12.sp)
                pages!!.isEmpty() -> Text("This PDF couldn't be opened.", color = TextMuted, fontSize = 12.sp)
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(pages!!) { page ->
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color.White)) {
                            Image(page, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth()
                                .then(if (turn % 180 == 0) Modifier.aspectRatio(page.width.toFloat() / page.height) else Modifier.aspectRatio(page.height.toFloat() / page.width))
                                .graphicsLayer { rotationZ = turn.toFloat(); if (turn % 180 != 0) { val k = page.height.toFloat() / page.width; scaleX = k; scaleY = k } })
                        }
                    }
                }
            }
        }
    }
}

/** The work behind the tools, off the UI thread. */
object PdfActions {
    fun toNote(state: AppState, file: File, name: String) {
        state.say("Reading the PDF…")
        state.run {
            val text = withContext(Dispatchers.IO) { runCatching { PdfTools.readText(file) }.getOrDefault("") }
            val note = com.quadrant.core.data.Note(title = name.substringBeforeLast('.').ifBlank { "PDF" }, body = text.ifBlank { "(No words could be read from this PDF. It's attached below.)" })
            if (!state.content.addNote(note)) { state.roomSpent(); return@run }
            val att = withContext(Dispatchers.IO) { Attachments.add(note.id, file, com.quadrant.core.data.ImageMode.ORIGINAL) }
            val saved = if (att != null) note.copy(attachments = listOf(att)).also { state.content.updateNote(it) } else note
            state.say(if (text.isBlank()) "Saved as a note (no words found)" else "Saved as a note")
            state.edit(saved)
        }
    }

    /** Makes a PDF with [make] (given a scratch folder), keeps it in Files and opens it. */
    fun keep(state: AppState, line: String, make: (File) -> File) {
        state.run {
            val dir = java.nio.file.Files.createTempDirectory("quado-pdf-").toFile()
            val made = withContext(Dispatchers.IO) { runCatching { val f = make(dir); Attachments.importFile(f, "") }.getOrNull() }
            dir.deleteRecursively()
            if (made == null) { state.say("That PDF couldn't be made"); return@run }
            state.content.addFile(made)
            state.sound(Sound.DONE)
            state.say(line)
            state.viewingPdf = Attachments.file("file-" + made.id, made.name) to made.label
        }
    }

    fun fromPictures(state: AppState, pictures: List<File>) {
        state.run {
            val name = "Pictures ${com.quadrant.core.time.Dates.prettyIso(kotlinx.datetime.LocalDate.now().toString())}.pdf"
            // Owner only temporary folders (D15): other people on this computer can't read the pages.
            val tmp = File(java.nio.file.Files.createTempDirectory("quado-pics-").toFile(), name)
            val made = withContext(Dispatchers.IO) { runCatching { PdfTools.fromImages(pictures, tmp); Attachments.importFile(tmp, "") }.getOrNull() }
            if (made == null) { state.say("Those pictures couldn't be made into a PDF"); return@run }
            state.content.addFile(made)
            state.sound(Sound.ADD)
            state.say("PDF of ${pictures.size} picture${if (pictures.size == 1) "" else "s"} saved to Files")
            state.viewingPdf = Attachments.file("file-" + made.id, made.name) to made.label
            tmp.parentFile.deleteRecursively()
        }
    }
}

/** Signing a PDF: draw with the mouse, click where it goes, size it, save. */
@Composable
fun SignPdfOverlay(state: AppState, file: File, onClose: () -> Unit) {
    val strokes = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<androidx.compose.runtime.snapshots.SnapshotStateList<androidx.compose.ui.geometry.Offset>>() }
    var padSize by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var signature by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<java.awt.image.BufferedImage?>(null) }
    var page by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    var spot by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset(0.7f, 0.85f)) }
    var width by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0.3f) }
    val pages by produceState<List<ImageBitmap>?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { PdfTools.renderAll(file, 700, 40).map { it.toComposeImageBitmap() } }.getOrDefault(emptyList()) }
    }
    Overlay(onClose, width = 760) {
        Column {
            OverlayHeader("Sign a PDF", onClose, eyebrow = file.name, icon = QIcons.Signature)
            Spacer(Modifier.height(8.dp))
            if (signature == null) {
                Text("Sign in the box with the mouse or a trackpad.", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                        .androidx_onSize { padSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { strokes.add(androidx.compose.runtime.mutableStateListOf(it)) },
                                onDrag = { change, _ -> strokes.lastOrNull()?.add(change.position) },
                            )
                        },
                ) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        strokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                                drawPath(path, Color(0xFF14161A), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row { Chip("Clear") { strokes.clear() }; Spacer(Modifier.weight(1f)); Btn("Use this signature", enabled = strokes.any { it.size > 1 }) { signature = signatureImage(strokes, padSize) } }
            } else {
                Text("Click the page where the signature goes.", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                val shown = pages?.getOrNull(page)
                if (shown == null) Text("Opening…", color = TextMuted, fontSize = 12.sp) else {
                    val sigBitmap = androidx.compose.runtime.remember(signature) { signature!!.toComposeImageBitmap() }
                    var box by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.heightIn(max = 460.dp).aspectRatioOf(shown).background(Color.White).androidx_onSize { box = it }
                                .pointerInput(Unit) { detectTapGestures { o -> spot = androidx.compose.ui.geometry.Offset(o.x / size.width, o.y / size.height) } },
                        ) {
                            Image(shown, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            val w = box.width * width
                            val h = w * sigBitmap.height / sigBitmap.width
                            Image(
                                sigBitmap, contentDescription = "Signature",
                                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset((box.width * spot.x - w / 2).toInt(), (box.height * spot.y - h / 2).toInt()) }
                                    .size(with(density) { w.toDp() }, with(density) { h.toDp() }),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if ((pages?.size ?: 0) > 1) {
                        Chip("‹") { if (page > 0) page-- }
                        Text("Page ${page + 1} of ${pages?.size}", color = TextSecondary, fontSize = 11.5.sp)
                        Chip("›") { if (page < (pages?.size ?: 1) - 1) page++ }
                    }
                    Chip("Smaller") { width = (width - 0.05f).coerceAtLeast(0.1f) }
                    Chip("Larger") { width = (width + 0.05f).coerceAtMost(0.7f) }
                    Spacer(Modifier.weight(1f))
                    Chip("Redraw") { signature = null; strokes.clear() }
                    Btn("Sign and save") {
                        val sig = signature!!
                        onClose()
                        PdfActions.keep(state, "Signed and saved to Files") { dir -> PdfOps.placeImage(file, dir, sig, page, spot.x, spot.y, width) }
                    }
                }
            }
        }
    }
}

private fun Modifier.androidx_onSize(block: (androidx.compose.ui.unit.IntSize) -> Unit): Modifier = this.onSizeChanged(block)
private fun Modifier.aspectRatioOf(img: ImageBitmap): Modifier = this.aspectRatio(img.width.toFloat() / img.height)

private fun signatureImage(strokes: List<List<androidx.compose.ui.geometry.Offset>>, size: androidx.compose.ui.unit.IntSize): java.awt.image.BufferedImage {
    val all = strokes.flatten()
    val pad = 10f
    val minX = (all.minOf { it.x } - pad).coerceAtLeast(0f); val minY = (all.minOf { it.y } - pad).coerceAtLeast(0f)
    val maxX = (all.maxOf { it.x } + pad).coerceAtMost(size.width.toFloat()); val maxY = (all.maxOf { it.y } + pad).coerceAtMost(size.height.toFloat())
    val scale = 2f
    val img = java.awt.image.BufferedImage(((maxX - minX) * scale).toInt().coerceAtLeast(1), ((maxY - minY) * scale).toInt().coerceAtLeast(1), java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = java.awt.Color(0x14, 0x16, 0x1A)
    g.stroke = java.awt.BasicStroke(3f * scale, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
    strokes.filter { it.size > 1 }.forEach { pts ->
        for (i in 1 until pts.size) g.drawLine(((pts[i - 1].x - minX) * scale).toInt(), ((pts[i - 1].y - minY) * scale).toInt(), ((pts[i].x - minX) * scale).toInt(), ((pts[i].y - minY) * scale).toInt())
    }
    g.dispose()
    return img
}

/** Filling in a PDF form: each field the form has, then saved as a new PDF. */
@Composable
fun FillFormOverlay(state: AppState, file: File, onClose: () -> Unit) {
    val fields by produceState<List<PdfEdit.Field>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfEdit.fields(file) }.getOrDefault(emptyList()) } }
    val values = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    androidx.compose.runtime.LaunchedEffect(fields) { fields?.forEach { if (it.name !in values) values[it.name] = it.value } }
    Overlay(onClose, width = 600) {
        Column {
            OverlayHeader("Fill in a form", onClose, eyebrow = file.name, icon = QIcons.Form)
            Spacer(Modifier.height(8.dp))
            val list = fields
            when {
                list == null -> Text("Reading the form…", color = TextMuted, fontSize = 12.sp)
                list.isEmpty() -> Text("This PDF has no fields to fill in. A paper form can still be filled: PDF tools → Add text.", color = TextSecondary, fontSize = 12.5.sp)
                else -> {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list) { f ->
                            Column {
                                Text(f.label.ifBlank { f.name }, color = TextSecondary, fontSize = 11.5.sp)
                                Spacer(Modifier.height(3.dp))
                                when (f.kind) {
                                    "check" -> Toggle(if (values[f.name] == "true") "Ticked" else "Not ticked", checked = values[f.name] == "true") { values[f.name] = it.toString() }
                                    "choice" -> SegmentedBar(f.options.map { Seg(it) }, f.options.indexOf(values[f.name]), { values[f.name] = f.options[it] }, scroll = f.options.size > 4)
                                    else -> Field(values[f.name].orEmpty(), { values[f.name] = it }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    var lockIn by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
                    Toggle("Lock the answers in", if (lockIn) "They show in every viewer and can't be changed by accident" else "The form stays fillable; some viewers won't show the answers", checked = lockIn) { lockIn = it }
                    Row { Spacer(Modifier.weight(1f)); Btn("Save the filled form") {
                        val v = values.toMap(); val flat = lockIn; onClose()
                        PdfActions.keep(state, "Filled in and saved to Files") { dir -> PdfEdit.fill(file, File(dir, file.nameWithoutExtension + " (filled).pdf"), v, flat) }
                    } }
                }
            }
        }
    }
}

/** A locked PDF's door in the viewer: its password, then Open. [tryOpen] says whether it was right. */
@Composable
private fun PdfPasswordGate(tryOpen: suspend (String) -> Boolean) {
    var pw by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var trying by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun go() {
        if (pw.isBlank() || trying) return
        trying = true
        scope.launch { val ok = tryOpen(pw); trying = false; wrong = !ok; if (!ok) pw = "" }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("This PDF has a password", color = TextPrimary, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Type it to read the pages. Nothing is shown without it.", color = TextSecondary, fontSize = 12.5.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(pw, { pw = it; wrong = false }, Modifier.width(260.dp), placeholder = "Password", secret = true, onEnter = { go() })
            Spacer(Modifier.width(8.dp))
            Btn(if (trying) "Opening…" else "Open", enabled = pw.isNotBlank() && !trying) { go() }
        }
        if (wrong) Text("That isn't the password.", color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Putting a password on a PDF in Files, or taking it off (7.6.7, as on the phone). */
@Composable
fun PdfPasswordOverlay(state: AppState, file: com.quadrant.core.data.StoredFile, locked: Boolean, onClose: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val ok = (if (locked) a.isNotBlank() else a.length >= 4 && a == b) && !working
    fun go() {
        // One job at a time: a second click mid way would read the file while it is rewritten.
        if (!ok) return
        working = true
        state.run {
            val target = Attachments.file("file-" + file.id, file.name)
            val dir = java.nio.file.Files.createTempDirectory("quado-pw-").toFile()
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    val made = if (locked) PdfOps.unlock(target, dir, a) else PdfOps.protect(target, dir, a)
                    made.copyTo(target, overwrite = true)
                    target.length()
                }
            }
            dir.deleteRecursively()
            working = false
            done.onSuccess { bytes ->
                state.content.fileChanged(file.id, bytes)
                state.say(if (locked) "${file.label} opens without a password now" else "${file.label} is locked with a password")
                onClose()
            }.onFailure { e -> error = if (e is PdfOps.Locked) "That isn't the password." else "That couldn't be done to this PDF." }
        }
    }
    Overlay(onClose, width = 440) {
        Column {
            OverlayHeader(if (locked) "Remove the password" else "Add a password", onClose)
            Spacer(Modifier.height(8.dp))
            Field(a, { a = it; error = null }, Modifier.fillMaxWidth(), placeholder = "Password", secret = true, onEnter = { if (locked) go() })
            if (!locked) {
                Spacer(Modifier.height(8.dp))
                Field(b, { b = it; error = null }, Modifier.fillMaxWidth(), placeholder = "Again, to be sure", secret = true, onEnter = { go() })
            }
            Text(
                error ?: if (locked) "The password this PDF opens with." else "It will open only with this password, here and anywhere it is shared. There is no way to recover a forgotten one.",
                color = if (error != null) Danger else TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                Btn(if (locked) "Remove" else "Lock it", enabled = ok) { go() }
            }
        }
    }
}
