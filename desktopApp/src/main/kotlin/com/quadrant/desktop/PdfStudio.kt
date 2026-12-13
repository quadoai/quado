package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.NumberSpot
import com.quadrant.core.data.PageRanges
import com.quadrant.core.data.PdfGroup
import com.quadrant.core.data.PdfTool
import com.quadrant.core.data.ScanMath
import com.quadrant.core.data.Squeeze
import com.quadrant.core.data.sizeWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.File
import com.quadrant.core.time.*

/** A PDF tool waiting on its screen: the file and the tool, plus a line to show (a locked PDF's reason). */
data class PdfJob(val file: File, val tool: PdfTool, val note: String? = null)

/** The scanner's photos, and where the PDF goes: a note, or Files when [noteId] is null. */
/** Photos to scan, for a note ([noteId]) or for Files, in [folder] when one is open (7.5.0). */
/** A scan to make: photos of pages, for a note or Files; a [session] (Quick scan, 7.5.7) takes one document after another. */
data class DesktopScan(val photos: List<File>, val noteId: String?, val onAdded: ((com.quadrant.core.data.Attachment) -> Unit)? = null, val folder: String = "", val session: Boolean = false)

/**
 * PDF tools on the desktop: the phone's list, grouped the same way, drawn as a grid of tiles.
 * Picking a tool asks for the file, then opens the tool's own screen or runs it.
 */
@Composable
fun PdfToolsOverlay(state: AppState, onClose: () -> Unit) {
    val gate = rememberGate()
    Overlay(onClose, width = 760) {
        Column {
            OverlayHeader("PDF tools", onClose, eyebrow = "Notes", icon = QIcons.Pdf) {
                Btn("Open a PDF") { Attachments.choose("Open a PDF", listOf("pdf")).firstOrNull()?.let { f -> onClose(); state.viewingPdf = f to f.name } }
            }
            Text("Everything happens on this computer. Nothing is uploaded.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 600.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfGroup.entries.forEach { group ->
                    item { Box(Modifier.padding(top = 10.dp, bottom = 2.dp)) { EmblemHeader(pdfToolIcon(PdfTool.inGroup(group).first()), group.title, Accent) } }
                    PdfTool.inGroup(group).chunked(3).forEach { row ->
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                                row.forEach { tool -> ToolTile(tool, Modifier.weight(1f).fillMaxHeight()) { if (tool.feature?.let { gate(it) } != false) PdfFlow.start(state, tool, onClose) } }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: PdfTool, modifier: Modifier, onClick: () -> Unit) {
    val (source, hovered) = rememberHover()
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (hovered.value) Surface3 else Surface2)
            .then(if (tool.feature?.let { locked(it) } == true) Modifier.premiumGlow(RoundedCornerShape(12.dp)) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(pdfToolIcon(tool), null, tint = Accent, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(tool.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(tool.desktopBlurb ?: tool.blurb, color = TextMuted, fontSize = 11.sp)
    }
}

/** What each tool does once it's picked, and the work behind the one step ones. */
object PdfFlow {
    /**
     * Quick scan (7.5.0): photos of the pages straight into the scanner, the PDF into Files (and
     * the open folder). The computer has no camera, so it starts from photos on disk (note 105).
     */
    fun quickScan(state: AppState, folder: String = "", close: () -> Unit = {}) {
        val photos = Attachments.choose("Photos of the pages", listOf("png", "jpg", "jpeg", "webp", "bmp"))
        if (photos.isNotEmpty()) { close(); state.scanning = DesktopScan(photos, null, folder = folder, session = true) }
    }

    private fun scratch() = java.nio.file.Files.createTempDirectory("quado-pdf-").toFile()

    fun start(state: AppState, tool: PdfTool, close: () -> Unit) {
        when (tool) {
            PdfTool.SCAN -> quickScan(state, close = close)
            PdfTool.FROM_PICTURES -> {
                val picked = Attachments.choose("Pictures for the PDF", listOf("png", "jpg", "jpeg", "bmp", "gif"))
                if (picked.isNotEmpty()) { close(); PdfActions.fromPictures(state, picked) }
            }
            PdfTool.MERGE -> {
                val picked = Attachments.choose("PDFs to merge", listOf("pdf"))
                if (picked.size >= 2) { close(); PdfActions.keep(state, "${picked.size} PDFs merged and saved to Files") { dir -> PdfEdit.merge(picked, File(dir, "Merged ${com.quadrant.core.time.Dates.prettyIso(kotlinx.datetime.LocalDate.now().toString())}.pdf")) } }
                else if (picked.isNotEmpty()) state.say("Pick two or more PDFs to merge")
            }
            else -> {
                val f = Attachments.choose(tool.title, listOf("pdf")).firstOrNull() ?: return
                close()
                state.run {
                    val locked = tool != PdfTool.UNLOCK && withContext(Dispatchers.IO) { PdfOps.needsPassword(f) }
                    if (locked) { state.pdfJob = PdfJob(f, PdfTool.UNLOCK, "This PDF has a password. Unlock it first, then use ${tool.title} on the unlocked copy."); return@run }
                    when (tool) {
                        PdfTool.SIGN -> state.signingPdf = f
                        PdfTool.FILL -> state.fillingPdf = f
                        PdfTool.TO_NOTE -> PdfActions.toNote(state, f, f.name)
                        PdfTool.SPLIT -> split(state, f)
                        PdfTool.OCR -> keep(state, "Reading the pages…", "That PDF couldn't be read") { dir ->
                            val (out, words) = PdfOps.makeSearchable(f, dir)
                            out to if (words == 0) "No words were found to make searchable. Saved a copy to Files" else "Searchable copy saved to Files"
                        }
                        PdfTool.REPAIR -> keep(state, "Repairing…", "Nothing in that PDF could be read") { dir -> PdfOps.repair(f, dir).first to "Repaired and saved to Files" }
                        PdfTool.TO_PICTURES -> state.run {
                            val dir = scratch()
                            val made = withContext(Dispatchers.IO) { runCatching { PdfOps.toPictures(f, dir).mapNotNull { Attachments.importFile(it, "") } }.getOrDefault(emptyList()) }
                            dir.deleteRecursively()
                            made.forEach { state.content.addFile(it) }
                            state.say(if (made.isEmpty()) "That PDF couldn't be drawn" else "${made.size} picture${if (made.size == 1) "" else "s"} saved to Files")
                        }
                        else -> state.pdfJob = PdfJob(f, tool)
                    }
                }
            }
        }
    }

    private fun split(state: AppState, f: File) {
        state.run {
            val dir = scratch()
            val made = withContext(Dispatchers.IO) { runCatching { PdfEdit.split(f, dir, true, 1, Int.MAX_VALUE).mapNotNull { Attachments.importFile(it, "") } }.getOrDefault(emptyList()) }
            made.forEach { state.content.addFile(it) }
            dir.deleteRecursively()
            state.say(if (made.isEmpty()) "That PDF couldn't be split" else "${made.size} PDFs saved to Files")
        }
    }

    /** Runs [work] off the UI thread in a scratch folder, keeps what it made in Files and opens it. */
    fun keep(state: AppState, busy: String, fail: String, folder: String = "", work: (File) -> Pair<File, String>) {
        state.say(busy)
        state.run {
            val dir = scratch()
            val got = withContext(Dispatchers.IO) { runCatching { val (out, line) = work(dir); Attachments.importFile(out, folder)?.let { it to line } }.getOrNull() }
            dir.deleteRecursively()
            if (got == null) { state.say(fail); return@run }
            state.content.addFile(got.first)
            state.sound(Sound.DONE)
            state.say(got.second)
            state.viewingPdf = Attachments.file("file-" + got.first.id, got.first.name) to got.first.label
        }
    }
}

/** Pages of [file] drawn small, for the page grid and the page screens. */
private fun renderPages(file: File, width: Int, max: Int = 300): List<BufferedImage> = PdfOps.load(file).use { doc ->
    val r = PDFRenderer(doc)
    (0 until minOf(doc.numberOfPages, max)).map { i -> val p = PdfOps.Place(doc.getPage(i)); r.renderImage(i, width / maxOf(p.w, 1f), ImageType.RGB) }
}

private data class Slot(val index: Int, val turn: Int = 0, val marked: Boolean = false)

/** Organise, remove, extract or rotate: the pages as a grid of pictures. */
@Composable
fun PageGridOverlay(state: AppState, job: PdfJob, onClose: () -> Unit) {
    val thumbs by produceState<List<ImageBitmap>?>(null, job.file) {
        value = withContext(Dispatchers.IO) { runCatching { renderPages(job.file, 220).map { it.toComposeImageBitmap() } }.getOrDefault(emptyList()) }
    }
    val slots = remember(job) { mutableStateListOf<Slot>() }
    LaunchedEffect(thumbs) { if (slots.isEmpty()) thumbs?.indices?.forEach { slots.add(Slot(it)) } }
    val history = remember(job) { mutableStateListOf<List<Slot>>() }
    fun change(block: () -> Unit) { history.add(slots.toList()); block() }
    var typed by remember(job) { mutableStateOf("") }
    val tool = job.tool
    val marked = slots.count { it.marked }
    Overlay(onClose, width = 820) {
        Column {
            OverlayHeader(tool.title, onClose, eyebrow = job.file.name, icon = pdfToolIcon(tool))
            Text(
                when (tool) {
                    PdfTool.ORGANISE -> "Click pages to pick them, then move, turn or remove them."
                    PdfTool.REMOVE -> "Click the pages to take out, or type their numbers."
                    PdfTool.EXTRACT -> "Click the pages to keep, or type their numbers."
                    else -> "Click a page to turn it a quarter turn."
                },
                color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp),
            )
            if (tool == PdfTool.REMOVE || tool == PdfTool.EXTRACT) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(typed, { typed = it }, modifier = Modifier.width(260.dp), placeholder = "Pages, like 1 to 3, 7")
                Chip("Pick") {
                    val picked = PageRanges.parse(typed, slots.size)
                    if (picked == null) state.say("Type page numbers between 1 and ${slots.size}")
                    else change { val set = picked.toSet(); slots.indices.forEach { i -> slots[i] = slots[i].copy(marked = slots[i].index in set) } }
                }
            }
            Spacer(Modifier.height(6.dp))
            val t = thumbs
            if (t == null) Text("Opening…", color = TextMuted, fontSize = 12.sp)
            else LazyVerticalGrid(GridCells.Adaptive(130.dp), Modifier.fillMaxWidth().heightIn(max = 440.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(slots, key = { _, s -> s.index }) { pos, s ->
                    val ring = when { tool == PdfTool.REMOVE && s.marked -> Danger; s.marked -> Accent; else -> Surface3 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(8.dp)).background(Surface2).border(2.dp, ring, RoundedCornerShape(8.dp))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { change { slots[pos] = if (tool == PdfTool.ROTATE) s.copy(turn = (s.turn + 90) % 360) else s.copy(marked = !s.marked) } }
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            t.getOrNull(s.index)?.let {
                                Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().graphicsLayer(rotationZ = s.turn.toFloat(), alpha = if (tool == PdfTool.REMOVE && s.marked) 0.35f else 1f))
                            }
                        }
                        Text("${s.index + 1}" + if (s.turn != 0) " · turned" else "", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val picked = slots.indices.filter { slots[it].marked }
            // The tool's own actions as a tool bar (7.5.7, as on the phone).
            if (tool == PdfTool.ORGANISE) ToolBar(Modifier.padding(bottom = 8.dp)) {
                ToolAction(QIcons.Rotate, "Turn left", flip = true) { change { picked.ifEmpty { slots.indices.toList() }.forEach { i -> slots[i] = slots[i].copy(turn = (slots[i].turn + 270) % 360) } } }
                ToolAction(QIcons.Rotate, "Turn right") { change { picked.ifEmpty { slots.indices.toList() }.forEach { i -> slots[i] = slots[i].copy(turn = (slots[i].turn + 90) % 360) } } }
                ToolAction(QIcons.ChevronLeft, "Earlier", enabled = picked.isNotEmpty() && picked.first() > 0) { if (picked.isNotEmpty() && picked.first() > 0) change { picked.forEach { i -> val x = slots[i - 1]; slots[i - 1] = slots[i]; slots[i] = x } } }
                ToolAction(QIcons.ChevronRight, "Later", enabled = picked.isNotEmpty() && picked.last() < slots.size - 1) { if (picked.isNotEmpty() && picked.last() < slots.size - 1) change { picked.reversed().forEach { i -> val x = slots[i + 1]; slots[i + 1] = slots[i]; slots[i] = x } } }
                ToolAction(QIcons.Trash, "Remove", danger = true, enabled = picked.isNotEmpty() && picked.size < slots.size) { if (picked.isNotEmpty() && picked.size < slots.size) change { picked.reversed().forEach { slots.removeAt(it) } } }
            }
            if (tool == PdfTool.ROTATE) ToolBar(Modifier.padding(bottom = 8.dp)) {
                ToolAction(QIcons.Rotate, "Turn all left", flip = true) { change { slots.indices.forEach { i -> slots[i] = slots[i].copy(turn = (slots[i].turn + 270) % 360) } } }
                ToolAction(QIcons.Rotate, "Turn all right") { change { slots.indices.forEach { i -> slots[i] = slots[i].copy(turn = (slots[i].turn + 90) % 360) } } }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Undo", enabled = history.isNotEmpty()) { val last = history.removeAt(history.size - 1); slots.clear(); slots.addAll(last) }
                Spacer(Modifier.weight(1f))
                val (label, result) = when (tool) {
                    PdfTool.REMOVE -> (if (marked == 0) "Pick pages to remove" else "Remove $marked page${if (marked == 1) "" else "s"}") to slots.filter { !it.marked }.takeIf { marked > 0 && it.isNotEmpty() }
                    PdfTool.EXTRACT -> (if (marked == 0) "Pick pages to keep" else "Make a PDF of $marked page${if (marked == 1) "" else "s"}") to slots.filter { it.marked }.takeIf { it.isNotEmpty() }
                    else -> "Save" to slots.toList().takeIf { it.isNotEmpty() }
                }
                Btn(label, enabled = result != null) {
                    val pages = result!!.map { PdfOps.PageOut(it.index, it.turn) }
                    val suffix = when (tool) { PdfTool.REMOVE -> "pages removed"; PdfTool.EXTRACT -> "${pages.size} page${if (pages.size == 1) "" else "s"}"; PdfTool.ROTATE -> "rotated"; else -> "organised" }
                    onClose()
                    PdfFlow.keep(state, "Saving…", "That PDF couldn't be saved") { dir ->
                        PdfOps.arrange(job.file, dir, "${job.file.nameWithoutExtension} ($suffix)", pages) to "${pages.size} page${if (pages.size == 1) "" else "s"} saved to Files"
                    }
                }
            }
        }
    }
}

/** The choices a one step tool needs: compress, numbers, watermark, crop, protect, unlock. */
@Composable
fun PdfOptionsOverlay(state: AppState, job: PdfJob, onClose: () -> Unit) {
    var level by remember(job) { mutableStateOf(Squeeze.RECOMMENDED) }
    var spot by remember(job) { mutableStateOf(NumberSpot.BOTTOM_CENTRE) }
    var start by remember(job) { mutableStateOf("1") }
    var ofTotal by remember(job) { mutableStateOf(false) }
    var words by remember(job) { mutableStateOf("Confidential") }
    var strength by remember(job) { mutableStateOf(1) }
    var slant by remember(job) { mutableStateOf(true) }
    var auto by remember(job) { mutableStateOf(false) }
    var margin by remember(job) { mutableStateOf(6) }
    var pw by remember(job) { mutableStateOf("") }
    var pw2 by remember(job) { mutableStateOf("") }
    var angle by remember(job) { mutableStateOf(45f) }
    var span by remember(job) { mutableStateOf(0.85f) }
    var strengthLevel by remember(job) { mutableStateOf(0.28f) }
    val inks = listOf("Red" to 0x8C1A1A, "Grey" to 0x5A5F66, "Blue" to 0x1E4FB8, "Black" to 0x14161A)
    var ink by remember(job) { mutableStateOf(inks[0].second) }
    var frame by remember(job) { mutableStateOf(floatArrayOf(0.06f, 0.06f, 0.94f, 0.94f)) }
    val f = job.file
    // The first page, for the watermark and crop previews.
    val first by produceState<ImageBitmap?>(null, f, job.tool) {
        if (job.tool == PdfTool.WATERMARK || job.tool == PdfTool.CROP) value = withContext(Dispatchers.IO) { runCatching { renderPages(f, 520, 1).firstOrNull()?.toComposeImageBitmap() }.getOrNull() }
    }
    Overlay(onClose, width = if (job.tool == PdfTool.WATERMARK || job.tool == PdfTool.CROP) 620 else 520) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OverlayHeader(job.tool.title, onClose, eyebrow = f.name, icon = pdfToolIcon(job.tool))
            job.note?.let { Text(it, color = TextSecondary, fontSize = 12.5.sp) }
            when (job.tool) {
                PdfTool.COMPRESS -> Squeeze.entries.forEach { s -> Toggle(s.label, s.blurb, checked = level == s) { level = s } }
                PdfTool.PAGE_NUMBERS -> {
                    SegmentedBar(NumberSpot.entries.map { Seg(it.label) }, NumberSpot.entries.indexOf(spot), { spot = NumberSpot.entries[it] }, scroll = true)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Start at", color = TextSecondary, fontSize = 12.sp)
                        Field(start, { start = it.filter(Char::isDigit).take(4) }, modifier = Modifier.width(80.dp))
                    }
                    Toggle("Show the total, like 3 of 12", checked = ofTotal) { ofTotal = it }
                }
                PdfTool.WATERMARK -> {
                    first?.let { img ->
                        val density = LocalDensity.current
                        val em = remember(words) { java.awt.Canvas().getFontMetrics(java.awt.Font("SansSerif", java.awt.Font.PLAIN, 100)).stringWidth(words.ifBlank { "Copy" }) / 100f }
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            var box by remember { mutableStateOf(IntSize.Zero) }
                            Box(Modifier.heightIn(max = 300.dp).aspectRatio(img.width.toFloat() / img.height).background(Color.White).onSizeChanged { box = it }, contentAlignment = Alignment.Center) {
                                Image(img, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                                Text(words.ifBlank { "Copy" }, color = Color(0xFF000000 or ink.toLong()), maxLines = 1, softWrap = false,
                                    fontSize = with(density) { (box.width * span / em.coerceAtLeast(0.5f)).toSp() },
                                    modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer { rotationZ = -angle; alpha = strengthLevel })
                            }
                        }
                    }
                    Field(words, { words = it.take(60) }, modifier = Modifier.fillMaxWidth(), placeholder = "Words to stamp")
                    @Composable fun slider(label: String, v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) =
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(110.dp))
                            androidx.compose.material3.Slider(value = v, onValueChange = set, valueRange = range, modifier = Modifier.weight(1f),
                                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
                        }
                    slider("Angle ${angle.toInt()}°", angle, -90f..90f) { angle = kotlin.math.round(it) }
                    val angles = listOf("Flat" to 0f, "Diagonal" to 45f, "Down" to -45f)
                    SegmentedBar(angles.map { Seg(it.first) }, angles.indexOfFirst { it.second == angle }, { angle = angles[it].second })
                    slider("Size", span, 0.25f..1.3f) { span = it }
                    slider("Strength", strengthLevel, 0.08f..0.7f) { strengthLevel = it }
                    SegmentedBar(inks.map { (n, c) -> Seg(n, dot = Color(0xFF000000 or c.toLong())) }, inks.indexOfFirst { it.second == ink }, { ink = inks[it].second }, tint = Accent)
                }
                PdfTool.CROP -> {
                    Toggle("Trim to what's printed", "Finds the white edges of each page", checked = auto) { auto = it }
                    if (!auto) first?.let { img ->
                        Text("Drag the corners or edges to the part to keep. Every page is cut the same.", color = TextSecondary, fontSize = 12.sp)
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(Modifier.heightIn(max = 320.dp).aspectRatio(img.width.toFloat() / img.height).background(Color.White)) {
                                Image(img, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                                val latest by rememberUpdatedState(frame)
                                val accent = Accent
                                Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                                    var hold = ""
                                    detectDragGestures(
                                        onDragStart = { o ->
                                            val fr = latest; val x = o.x / size.width; val y = o.y / size.height
                                            val nx = 14.dp.toPx() / size.width; val ny = 14.dp.toPx() / size.height
                                            hold = buildString {
                                                if (kotlin.math.abs(x - fr[0]) < nx) append('l'); if (kotlin.math.abs(x - fr[2]) < nx) append('r')
                                                if (kotlin.math.abs(y - fr[1]) < ny) append('t'); if (kotlin.math.abs(y - fr[3]) < ny) append('b')
                                            }
                                            if (hold.isEmpty() && x in fr[0]..fr[2] && y in fr[1]..fr[3]) hold = "m"
                                        },
                                        onDrag = { c, d ->
                                            c.consume()
                                            val fr = latest.copyOf(); val dx = d.x / size.width; val dy = d.y / size.height; val m = 0.08f
                                            if (hold == "m") { val mx = dx.coerceIn(-fr[0], 1f - fr[2]); val my = dy.coerceIn(-fr[1], 1f - fr[3]); fr[0] += mx; fr[2] += mx; fr[1] += my; fr[3] += my }
                                            else {
                                                if ('l' in hold) fr[0] = (fr[0] + dx).coerceIn(0f, fr[2] - m); if ('r' in hold) fr[2] = (fr[2] + dx).coerceIn(fr[0] + m, 1f)
                                                if ('t' in hold) fr[1] = (fr[1] + dy).coerceIn(0f, fr[3] - m); if ('b' in hold) fr[3] = (fr[3] + dy).coerceIn(fr[1] + m, 1f)
                                            }
                                            frame = fr
                                        },
                                    )
                                }) {
                                    val l = frame[0] * size.width; val t = frame[1] * size.height; val r = frame[2] * size.width; val b = frame[3] * size.height
                                    val dim = Color.Black.copy(alpha = 0.45f)
                                    drawRect(dim, Offset.Zero, Size(size.width, t)); drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                                    drawRect(dim, Offset(0f, t), Size(l, b - t)); drawRect(dim, Offset(r, t), Size(size.width - r, b - t))
                                    drawRect(accent, Offset(l, t), Size(r - l, b - t), style = Stroke(2f))
                                    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { drawCircle(Color.White, 7f, it); drawCircle(accent, 5f, it) }
                                }
                            }
                        }
                    }
                }
                PdfTool.PROTECT -> {
                    Field(pw, { pw = it }, modifier = Modifier.fillMaxWidth(), placeholder = "Password")
                    Field(pw2, { pw2 = it }, modifier = Modifier.fillMaxWidth(), placeholder = "The same again")
                    Text(
                        when { pw.isNotEmpty() && pw.length < 4 -> "Use at least 4 characters."; pw2.isNotEmpty() && pw != pw2 -> "The two don't match yet."; else -> "Anyone opening the PDF will need this password. Quado can't recover it." },
                        color = TextMuted, fontSize = 11.5.sp,
                    )
                }
                else -> Field(pw, { pw = it }, modifier = Modifier.fillMaxWidth(), placeholder = "Its password")
            }
            val ready = when (job.tool) {
                PdfTool.PROTECT -> pw.length >= 4 && pw == pw2
                PdfTool.UNLOCK -> pw.isNotEmpty()
                PdfTool.WATERMARK -> words.isNotBlank()
                PdfTool.PAGE_NUMBERS -> start.toIntOrNull() != null
                else -> true
            }
            Row { Spacer(Modifier.weight(1f)); Btn(job.tool.title, enabled = ready) {
                onClose()
                when (job.tool) {
                    PdfTool.COMPRESS -> { val lv = level; PdfFlow.keep(state, "Compressing…", "That PDF couldn't be compressed") { dir ->
                        val out = PdfOps.compress(f, dir, lv)
                        out to if (out.length() < f.length() * 0.97) "Compressed from ${sizeWords(f.length())} to ${sizeWords(out.length())}. Saved to Files" else "It was already about as small as it gets (${sizeWords(out.length())}). Saved a copy to Files"
                    } }
                    PdfTool.PAGE_NUMBERS -> { val s = spot; val st = start.toIntOrNull() ?: 1; val ot = ofTotal; PdfFlow.keep(state, "Numbering…", "That PDF couldn't be numbered") { dir -> PdfOps.pageNumbers(f, dir, s, st, ot) to "Numbered and saved to Files" } }
                    PdfTool.WATERMARK -> { val w = words.trim(); val o = strengthLevel; val a = angle; val sp = span; val c = ink; PdfFlow.keep(state, "Stamping…", "That PDF couldn't be stamped") { dir -> PdfOps.watermark(f, dir, w, o, a, sp, c) to "Watermarked and saved to Files" } }
                    PdfTool.CROP -> { val fr = frame.copyOf(); val a = auto; PdfFlow.keep(state, "Cropping…", "That PDF couldn't be cropped") { dir -> (if (a) PdfOps.crop(f, dir, null) else PdfOps.cropTo(f, dir, fr)) to "Cropped and saved to Files" } }
                    PdfTool.PROTECT -> { val p = pw; PdfFlow.keep(state, "Locking…", "That PDF couldn't be locked") { dir -> PdfOps.protect(f, dir, p) to "Locked with your password and saved to Files" } }
                    else -> { val p = pw; state.run {
                        val ok = withContext(Dispatchers.IO) { runCatching { PdfOps.load(f, p).close(); true }.getOrDefault(false) }
                        if (!ok) { state.say("That password isn't right"); state.pdfJob = job }
                        else PdfFlow.keep(state, "Unlocking…", "That PDF couldn't be unlocked") { dir -> PdfOps.unlock(f, dir, p) to "Unlocked and saved to Files" }
                    } }
                }
            } }
        }
    }
}

/** Add text or black out: one page at a time, click to place text or drag boxes. */
@Composable
fun PageMarkOverlay(state: AppState, job: PdfJob, onClose: () -> Unit) {
    val redacting = job.tool == PdfTool.REDACT
    val pages by produceState<List<Pair<ImageBitmap, Float>>?>(null, job.file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                PdfOps.load(job.file).use { doc ->
                    val r = PDFRenderer(doc)
                    (0 until minOf(doc.numberOfPages, 200)).map { i -> val p = PdfOps.Place(doc.getPage(i)); r.renderImage(i, 900f / p.w, ImageType.RGB).toComposeImageBitmap() to p.w }
                }
            }.getOrDefault(emptyList())
        }
    }
    var page by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var textSize by remember { mutableStateOf(12f) }
    val colors = listOf("Black" to 0x14161A, "Blue" to 0x1946BE, "Red" to 0xBE1E1E)
    var color by remember { mutableStateOf(colors[0].second) }
    val stamps = remember { mutableStateListOf<PdfOps.Stamp>() }
    val boxes = remember { mutableStateMapOf<Int, List<FloatArray>>() }
    var dragging by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    val density = LocalDensity.current
    Overlay(onClose, width = 760) {
        Column {
            OverlayHeader(job.tool.title, onClose, eyebrow = job.file.name, icon = pdfToolIcon(job.tool))
            Text(
                if (redacting) "Drag across anything to hide. Click a box to take it off. Pages with boxes are saved as pictures, so what's under them is gone for good."
                else if (text.isBlank()) "Type below, then click the page where it goes." else "Now click the page where it goes.",
                color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp),
            )
            val list = pages
            val shown = list?.getOrNull(page)
            if (shown == null) Text(if (list == null) "Opening…" else "This PDF couldn't be opened.", color = TextMuted, fontSize = 12.sp)
            else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                var box by remember { mutableStateOf(IntSize.Zero) }
                Box(Modifier.heightIn(max = 480.dp).aspectRatio(shown.first.width.toFloat() / shown.first.height).background(Color.White).onSizeChanged { box = it }) {
                    Image(shown.first, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    if (redacting) Canvas(
                        Modifier.fillMaxSize()
                            .pointerInput(page) { detectTapGestures { o -> val fx = o.x / size.width; val fy = o.y / size.height; val l = boxes[page].orEmpty(); l.lastOrNull { fx in it[0]..it[2] && fy in it[1]..it[3] }?.let { hit -> boxes[page] = l - hit } } }
                            .pointerInput(page) {
                                detectDragGestures(
                                    onDragStart = { dragging = it to it },
                                    onDrag = { c, _ -> dragging = dragging?.let { it.first to c.position } },
                                    onDragEnd = {
                                        dragging?.let { (a, b) ->
                                            val r = floatArrayOf(minOf(a.x, b.x) / size.width, minOf(a.y, b.y) / size.height, maxOf(a.x, b.x) / size.width, maxOf(a.y, b.y) / size.height).map { it.coerceIn(0f, 1f) }.toFloatArray()
                                            if (r[2] - r[0] > 0.01f && r[3] - r[1] > 0.005f) boxes[page] = boxes[page].orEmpty() + r
                                        }
                                        dragging = null
                                    },
                                )
                            },
                    ) {
                        boxes[page].orEmpty().forEach { r -> drawRect(Color.Black, Offset(r[0] * size.width, r[1] * size.height), Size((r[2] - r[0]) * size.width, (r[3] - r[1]) * size.height)) }
                        dragging?.let { (a, b) -> drawRect(Color.Black.copy(alpha = 0.55f), Offset(minOf(a.x, b.x), minOf(a.y, b.y)), Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y))) }
                    } else {
                        Box(Modifier.fillMaxSize().pointerInput(text, textSize, color, page) {
                            detectTapGestures { o -> if (text.isNotBlank()) { stamps.add(PdfOps.Stamp(page, o.x / this.size.width, o.y / this.size.height, text.trim(), textSize, color)); text = "" } }
                        })
                        stamps.filter { it.page == page }.forEach { s ->
                            val px = s.size * box.width / shown.second
                            Text(s.text, color = Color(0xFF000000 or s.rgb.toLong()), fontSize = with(density) { px.toSp() }, modifier = Modifier.offset { IntOffset((s.fx * box.width).toInt(), (s.fy * box.height).toInt()) })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if ((list?.size ?: 0) > 1) {
                    Chip("‹") { if (page > 0) page-- }
                    Text("Page ${page + 1} of ${list?.size}", color = TextSecondary, fontSize = 11.5.sp)
                    Chip("›") { if (page < (list?.size ?: 1) - 1) page++ }
                }
                if (!redacting) {
                    Field(text, { text = it }, modifier = Modifier.width(220.dp), placeholder = "Words to add")
                    Chip("Smaller") { textSize = (textSize - 2f).coerceAtLeast(7f) }
                    Chip("Larger") { textSize = (textSize + 2f).coerceAtMost(36f) }
                    SegmentedBar(colors.map { (n, _) -> Seg(n) }, colors.indexOfFirst { it.second == color }, { color = colors[it].second }, Modifier.width(240.dp))
                }
                Spacer(Modifier.weight(1f))
                val count = if (redacting) boxes.values.sumOf { it.size } else stamps.size
                Btn(if (redacting) "Black out and save" else "Save", enabled = count > 0) {
                    onClose()
                    if (redacting) { val b = boxes.toMap(); PdfFlow.keep(state, "Blacking out…", "That PDF couldn't be saved") { dir -> PdfOps.redact(job.file, dir, b) to "Blacked out and saved to Files" } }
                    else { val s = stamps.toList(); PdfFlow.keep(state, "Saving…", "That PDF couldn't be saved") { dir -> PdfOps.addText(job.file, dir, s) to "Text added and saved to Files" } }
                }
            }
        }
    }
}

private class DeskPage(val photo: File, val corners: FloatArray, val look: ScanMath.Look, val turns: Int, val done: BufferedImage, val thumb: ImageBitmap, val tilt: Float = 0f)

/**
 * Scanning on the desktop: photos of pages, each with its corners found and adjustable, then
 * straightened and cleaned with the same arithmetic as the phone, and saved as one PDF. A Quick
 * scan session (7.5.7, as on the phone) keeps going: Next document shelves this one and asks for
 * the next one's photos, a shelved one opens again, and Finish asks one PDF each or merged.
 */
@Composable
fun ScanOverlay(state: AppState, scan: DesktopScan, onClose: () -> Unit) {
    val today = remember(scan) { com.quadrant.core.time.Dates.prettyIsoLong(kotlinx.datetime.LocalDate.now().toString()) }
    fun nameFor(n: Int) = "Scan $today" + if (n > 1) " ($n)" else ""
    val pages = remember(scan) { mutableStateListOf<DeskPage>() }
    val shelf = remember(scan) { mutableStateListOf<Triple<List<DeskPage>, String, Boolean>>() }
    var current by remember(scan) { mutableStateOf(0) }
    var editing by remember(scan) { mutableStateOf<Int?>(null) }
    var corners by remember(scan) { mutableStateOf(ScanMath.FULL.copyOf()) }
    var working by remember(scan) { mutableStateOf<String?>("Straightening…") }
    var name by remember(scan) { mutableStateOf(nameFor(1)) }
    var searchable by remember(scan) { mutableStateOf(true) }
    var askMerge by remember(scan) { mutableStateOf(false) }
    suspend fun make(photo: File, c: FloatArray, look: ScanMath.Look, turns: Int, tilt: Float = 0f): DeskPage? = withContext(Dispatchers.Default) {
        runCatching {
            val img = PdfOps.readPhoto(photo) ?: return@runCatching null
            val done = PdfOps.straighten(img, c, look, turns, tilt)
            val tw = 160; val th = (160f * done.height / done.width).toInt().coerceAtLeast(1)
            val thumb = BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { drawImage(done, 0, 0, tw, th, null); dispose() } }
            DeskPage(photo, c.copyOf(), look, turns, done, thumb.toComposeImageBitmap(), tilt)
        }.getOrNull()
    }
    suspend fun load(photos: List<File>) {
        working = "Straightening…"
        photos.forEach { f ->
            val c = withContext(Dispatchers.Default) { PdfOps.readPhoto(f, 1600)?.let { PdfOps.corners(it) } } ?: return@forEach
            make(f, c, ScanMath.Look.CLEAN, 0)?.let { pages.add(it) }
        }
        working = null
    }
    LaunchedEffect(scan) {
        load(scan.photos)
        if (pages.isEmpty()) { state.say("Those photos couldn't be read"); onClose() }
    }
    fun choosePhotos() = Attachments.choose("Photos of the pages", listOf("png", "jpg", "jpeg", "webp", "bmp"))
    fun shelveCurrent() {
        if (pages.isNotEmpty()) shelf.add(Triple(pages.toList(), name.trim().ifBlank { nameFor(shelf.size + 1) }, searchable))
        pages.clear(); current = 0
    }
    fun nextDocument() {
        val more = choosePhotos()
        if (more.isEmpty()) return
        shelveCurrent(); name = nameFor(shelf.size + 1); searchable = true
        state.run { load(more) }
    }
    fun reopen(i: Int) {
        val d = shelf.getOrNull(i) ?: return
        shelf.removeAt(i); shelveCurrent()
        pages.addAll(d.first); name = d.second; searchable = d.third; current = 0
    }
    // Each document becomes a PDF in Files (or the note), one by one.
    fun save(docs: List<Triple<List<java.awt.image.BufferedImage>, String, Boolean>>) {
        onClose()
        val into = scan.folder
        val where = into.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.Folders.name(it) } ?: "Files"
        val noteId = scan.noteId
        if (noteId == null && docs.size == 1) {
            val (imgs, n, s) = docs.first()
            PdfFlow.keep(state, "Making the PDF…", "The scan couldn't be saved", into) { dir -> PdfOps.scansToPdf(imgs, dir, n, s) to "${imgs.size} page scan saved to $where" }
            return
        }
        if (noteId == null) {
            state.say("Making ${docs.size} PDFs…")
            state.run {
                var made = 0
                docs.forEach { (imgs, n, s) ->
                    val dir = java.nio.file.Files.createTempDirectory("quado-scan-").toFile()
                    val f = withContext(Dispatchers.IO) { runCatching { Attachments.importFile(PdfOps.scansToPdf(imgs, dir, n, s), into) }.getOrNull() }
                    dir.deleteRecursively()
                    if (f != null) { state.content.addFile(f); made++ }
                }
                state.sound(Sound.DONE)
                state.say("$made PDFs saved to $where" + if (made < docs.size) ". ${docs.size - made} couldn't be made" else "")
            }
            return
        }
        val (imgs, n, s) = docs.first()
        state.run {
            val dir = java.nio.file.Files.createTempDirectory("quado-scan-").toFile()
            val att = withContext(Dispatchers.IO) { runCatching { Attachments.add(noteId, PdfOps.scansToPdf(imgs, dir, n, s), com.quadrant.core.data.ImageMode.ORIGINAL) }.getOrNull() }
            dir.deleteRecursively()
            // The open editor takes the attachment itself, so its own copy of the note stays current.
            val add = scan.onAdded
            val note = state.content.notesNow().firstOrNull { it.id == noteId }
            when {
                att == null -> state.say("The scan couldn't be saved")
                add != null -> { add(att); state.say("Scanned into the note") }
                note != null -> { state.content.updateNote(note.copy(attachments = note.attachments + att)); state.say("Scanned into the note") }
                else -> state.say("The scan couldn't be saved")
            }
        }
    }
    fun docs() = shelf.map { (ps, n, s) -> Triple(ps.map { it.done }, n, s) }
    fun finish() {
        shelveCurrent()
        when (shelf.size) {
            0 -> onClose()
            1 -> save(docs())
            else -> askMerge = true
        }
    }
    val editPhoto by produceState<ImageBitmap?>(null, editing) {
        value = editing?.let { i -> pages.getOrNull(i)?.photo }?.let { f -> withContext(Dispatchers.IO) { PdfOps.readPhoto(f, 1200)?.toComposeImageBitmap() } }
    }
    Overlay(onClose, width = 820) {
        Column {
            OverlayHeader(
                when { editing != null -> "Fit the corners"; askMerge -> "Merge into one PDF?"; scan.session && shelf.isNotEmpty() -> "Document ${shelf.size + 1}"; else -> "Scan" },
                onClose, eyebrow = if (scan.noteId != null) "Scan into this note" else if (scan.session) "Quick scan" else "Scanner", icon = QIcons.Scanner,
            )
            Spacer(Modifier.height(8.dp))
            val ed = editing
            if (askMerge) {
                val total = shelf.sumOf { it.first.size }
                Text("You scanned ${shelf.size} documents, $total pages in all. Keep them as ${shelf.size} PDFs, or put them together as one, in the order you scanned them.", color = TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Chip("Keep ${shelf.size} PDFs") { askMerge = false; save(docs()) }
                    Btn("Merge into one") { askMerge = false; save(listOf(Triple(shelf.flatMap { d -> d.first.map { it.done } }, "Scans $today", shelf.any { it.third }))) }
                }
            } else if (ed != null) {
                Text("Drag each corner onto a corner of the page.", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                val ph = editPhoto
                if (ph == null) Text("Opening…", color = TextMuted, fontSize = 12.sp) else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.heightIn(max = 480.dp).aspectRatio(ph.width.toFloat() / ph.height)) {
                        Image(ph, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                        var active by remember { mutableStateOf(-1) }
                        val latest by rememberUpdatedState(corners)
                        val accent = Accent
                        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> active = (0 until 4).minBy { k -> val dx = latest[k * 2] * size.width - o.x; val dy = latest[k * 2 + 1] * size.height - o.y; dx * dx + dy * dy } },
                                onDrag = { c, d -> if (active >= 0) { c.consume(); val n = latest.copyOf(); n[active * 2] = (n[active * 2] + d.x / size.width).coerceIn(0f, 1f); n[active * 2 + 1] = (n[active * 2 + 1] + d.y / size.height).coerceIn(0f, 1f); corners = n } },
                                onDragEnd = { active = -1 },
                            )
                        }) {
                            val pts = (0 until 4).map { Offset(corners[it * 2] * size.width, corners[it * 2 + 1] * size.height) }
                            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                            drawPath(path, accent, style = Stroke(2.5f))
                            pts.forEach { drawCircle(Color.White, 9f, it); drawCircle(accent, 9f, it, style = Stroke(3f)) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ToolBar(Modifier.width(220.dp)) {
                        ToolAction(QIcons.Image, "Whole photo") { corners = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f) }
                        ToolAction(QIcons.Search, "Find the page") { val p = pages[ed]; state.run { corners = withContext(Dispatchers.Default) { PdfOps.readPhoto(p.photo, 1600)?.let { PdfOps.corners(it) } } ?: corners } }
                    }
                    Spacer(Modifier.weight(1f))
                    Chip("Cancel") { editing = null }
                    Btn("Keep these corners", enabled = working == null) {
                        val p = pages[ed]; val c = corners
                        state.run { working = "Straightening…"; make(p.photo, c, p.look, p.turns, p.tilt)?.let { pages[ed] = it }; working = null; editing = null }
                    }
                }
            } else {
                // The documents already done in this session, to open again.
                if (scan.session && shelf.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState())) {
                        shelf.forEachIndexed { i, d ->
                            val (src, hov) = rememberHover()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (hov.value) Surface3 else Surface2).border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                                    .pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = src, indication = null) { reopen(i) }.padding(5.dp),
                            ) {
                                Image(d.first.first().thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(26.dp, 34.dp).clip(RoundedCornerShape(4.dp)))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.padding(end = 6.dp)) {
                                    Text(d.second, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    Text("${d.first.size} page${if (d.first.size == 1) "" else "s"} · click to open", color = TextMuted, fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }
                val p = pages.getOrNull(current)
                if (p == null) Text(working ?: "No pages", color = TextMuted, fontSize = 12.sp)
                else {
                    val big = remember(p) { p.done.toComposeImageBitmap() }
                    // The straightening angle being dragged, shown live; applied when the slider is let go.
                    var tiltDraft by remember(p) { mutableStateOf(p.tilt) }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(big, null, contentScale = ContentScale.Fit, modifier = Modifier.heightIn(max = 380.dp).aspectRatio(big.width.toFloat() / big.height).graphicsLayer { rotationZ = tiltDraft - p.tilt })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Text("Straighten ${if (tiltDraft == 0f) "0°" else String.format(java.util.Locale.US, "%.1f°", tiltDraft).replace(".0°", "°")}", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(120.dp))
                        androidx.compose.material3.Slider(
                            value = tiltDraft, onValueChange = { tiltDraft = (it * 2).let { v -> kotlin.math.round(v) } / 2f }, valueRange = -45f..45f,
                            onValueChangeFinished = { val t = tiltDraft; if (t != p.tilt) state.run { working = "Straightening…"; make(p.photo, p.corners, p.look, p.turns, t)?.let { pages[current] = it }; working = null } },
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                        )
                        Chip("0°") { tiltDraft = 0f; if (p.tilt != 0f) state.run { make(p.photo, p.corners, p.look, p.turns, 0f)?.let { pages[current] = it } } }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(3.dp)) {
                        pages.forEachIndexed { i, pg ->
                            Image(pg.thumb, "Page ${i + 1}", contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp, 58.dp).drawnOutline(i == current, RoundedCornerShape(4.dp), outset = 2.5.dp).clip(RoundedCornerShape(4.dp))
                                .border(1.dp, Surface3, RoundedCornerShape(4.dp)).pointerHoverIcon(PointerIcon.Hand).clickable { current = i })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val looks = ScanMath.Look.entries
                    SegmentedBar(looks.map { Seg(it.label) }, looks.indexOf(p.look), { i -> val lk = looks[i]; if (p.look != lk) state.run { working = "Cleaning up…"; make(p.photo, p.corners, lk, p.turns, p.tilt)?.let { pages[current] = it }; working = null } })
                    Spacer(Modifier.height(8.dp))
                    ToolBar {
                        ToolAction(QIcons.Rotate, "Turn left", flip = true) { state.run { working = "Turning…"; make(p.photo, p.corners, p.look, p.turns - 1, p.tilt)?.let { pages[current] = it }; working = null } }
                        ToolAction(QIcons.Rotate, "Turn right") { state.run { working = "Turning…"; make(p.photo, p.corners, p.look, p.turns + 1, p.tilt)?.let { pages[current] = it }; working = null } }
                        ToolAction(QIcons.Crop, "Corners") { corners = p.corners.copyOf(); editing = current }
                        ToolAction(QIcons.Pictures, "Add photos") { val more = choosePhotos(); if (more.isNotEmpty()) state.run { load(more) } }
                        ToolAction(QIcons.Trash, "Remove page", danger = true) {
                            pages.removeAt(current); current = current.coerceAtMost(pages.size - 1).coerceAtLeast(0)
                            if (pages.isEmpty() && shelf.isEmpty()) onClose()
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(name, { name = it.take(70) }, modifier = Modifier.width(240.dp), placeholder = "Name")
                        Toggle("Make the words searchable", checked = searchable) { searchable = it }
                        Spacer(Modifier.weight(1f))
                        if (scan.session) {
                            Chip(if (shelf.isEmpty()) "Finish" else "Finish (${shelf.size + 1})", enabled = working == null) { finish() }
                            Btn(working ?: "Next document", enabled = working == null) { nextDocument() }
                        } else {
                            Btn(working ?: "Save ${pages.size} page${if (pages.size == 1) "" else "s"}", enabled = working == null) { finish() }
                        }
                    }
                }
            }
        }
    }
}

/** Each PDF tool's icon, as on the phone. */
internal fun pdfToolIcon(tool: PdfTool): androidx.compose.ui.graphics.vector.ImageVector = when (tool) {
    PdfTool.SCAN -> QIcons.Scanner
    PdfTool.FROM_PICTURES -> QIcons.Image
    PdfTool.MERGE -> QIcons.Merge
    PdfTool.SPLIT -> QIcons.Split
    PdfTool.ORGANISE -> QIcons.Pages
    PdfTool.REMOVE -> QIcons.PageRemove
    PdfTool.EXTRACT -> QIcons.Extract
    PdfTool.ROTATE -> QIcons.Rotate
    PdfTool.COMPRESS -> QIcons.Compress
    PdfTool.OCR -> QIcons.FindText
    PdfTool.REPAIR -> QIcons.Repair
    PdfTool.TO_PICTURES -> QIcons.Pictures
    PdfTool.TO_NOTE -> QIcons.Note
    PdfTool.SIGN -> QIcons.Signature
    PdfTool.FILL -> QIcons.Form
    PdfTool.ADD_TEXT -> QIcons.TextAdd
    PdfTool.PAGE_NUMBERS -> QIcons.PageNumber
    PdfTool.WATERMARK -> QIcons.Stamp
    PdfTool.CROP -> QIcons.Crop
    PdfTool.PROTECT -> QIcons.Lock
    PdfTool.UNLOCK -> QIcons.Unlock
    PdfTool.REDACT -> QIcons.Redact
}
