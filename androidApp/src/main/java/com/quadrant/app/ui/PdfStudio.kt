package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.PdfOps
import com.quadrant.app.data.PdfTools
import com.quadrant.core.data.NumberSpot
import com.quadrant.core.data.PageRanges
import com.quadrant.core.data.PdfGroup
import com.quadrant.core.data.PdfTool
import com.quadrant.core.data.Squeeze
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun pdfToolIcon(tool: PdfTool): ImageVector = when (tool) {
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

/** A full screen frame for the PDF screens: the tool header (a line in capitals, the title, the file) and close. */
@Composable
private fun StudioFrame(
    title: String,
    subtitle: String,
    onClose: () -> Unit,
    eyebrow: String = "PDF tools",
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(AppBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            ToolHeader(eyebrow, title, onClose, subtitle = subtitle, icon = QIcons.Pdf, actions = actions)
            content()
        }
    }
}

/**
 * PDF tools: every tool on one page, grouped the way people look for them (make, organise,
 * shrink and fix, convert, edit, security), with Open a PDF on top. A tool asks for its PDF
 * when tapped; the result is saved to Files and opened.
 */
@Composable
fun PdfToolsScreen(visible: Boolean, busy: String?, onOpen: () -> Unit, onPick: (PdfTool) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        // Scanning is a plan feature, as it is from a note's Add menu.
        val gate = rememberGate()
        // Each tool past the everyday ones needs its plan (PdfTool.feature, 7.0.0).
        val pick: (PdfTool) -> Unit = { tool -> if (tool.feature?.let { gate(it) } != false) onPick(tool) }
        StudioFrame("PDF tools", "Everything happens on this phone. Nothing is uploaded.", onClose, eyebrow = "Notes") {
            Box(Modifier.weight(1f)) {
                LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Accent.copy(alpha = 0.12f))
                                .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp)).clickable(enabled = busy == null, onClick = onOpen)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                                Icon(QIcons.Pdf, contentDescription = null, tint = OnAccent, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Open a PDF", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("Read it here, print it, share it or keep it in Files", color = TextSecondary, fontSize = 12.sp)
                            }
                            Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    PdfGroup.entries.forEach { group ->
                        item {
                            // The emblem header the rest of the app's sections wear (7.5.7).
                            Box(Modifier.padding(top = 12.dp, bottom = 2.dp, start = 4.dp)) { EmblemHeader(pdfToolIcon(PdfTool.inGroup(group).first()), group.title, Accent) }
                        }
                        PdfTool.inGroup(group).chunked(2).forEach { pair ->
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                                    pair.forEach { tool -> ToolTile(tool, enabled = busy == null, modifier = Modifier.weight(1f).fillMaxHeight()) { pick(tool) } }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                busy?.let { BusyCard(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)) }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: PdfTool, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Surface2)
            .then(if (tool.feature?.let { locked(it) } == true) Modifier.premiumGlow(RoundedCornerShape(16.dp)) else Modifier.border(1.dp, BorderColor, RoundedCornerShape(16.dp)))
            .clickable(enabled = enabled, onClick = onClick).padding(12.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(pdfToolIcon(tool), contentDescription = null, tint = Accent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(tool.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(tool.blurb, color = TextMuted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BusyCard(text: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Accent)
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextSecondary, fontSize = 13.sp)
    }
}

// ---- pages: organise, remove, extract, rotate ----

data class PageJob(val pdf: PickedPdf, val tool: PdfTool)

private data class Slot(val index: Int, val turn: Int = 0, val marked: Boolean = false, val spin: Int = 0) {
    /** A quarter turn right (+1) or left (-1); [spin] keeps counting so the picture never spins the long way round. */
    fun turned(by: Int) = copy(turn = ((turn + by * 90) % 360 + 360) % 360, spin = spin + by * 90)
}

/**
 * Every page as a picture, to arrange. Organise picks pages and moves, turns or removes them;
 * Remove and Extract mark pages (or take typed page numbers); Rotate turns a page per tap.
 */
@Composable
fun PageGridScreen(job: PageJob?, onSave: (PageJob, List<PdfOps.PageOut>) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = job != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val j = remember(job) { job } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val renderer = remember(j) { runCatching { PdfTools.open(context, j.pdf.uri) }.getOrNull() }
        DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
        val count = renderer?.pageCount ?: 0
        val slots = remember(j) { mutableStateListOf<Slot>().apply { addAll((0 until count).map { Slot(it) }) } }
        val history = remember(j) { mutableStateListOf<List<Slot>>() }
        fun change(block: () -> Unit) { history.add(slots.toList()); if (history.size > 30) history.removeAt(0); block() }
        var typed by remember(j) { mutableStateOf("") }
        val tool = j.tool
        val marked = slots.count { it.marked }
        val hint = when (tool) {
            PdfTool.ORGANISE -> "Tap pages to pick them, then move, turn or remove them."
            PdfTool.REMOVE -> "Tap the pages to take out, or type their numbers."
            PdfTool.EXTRACT -> "Tap the pages to keep, or type their numbers."
            else -> "Tap a page to turn it right, or turn them all either way below."
        }
        StudioFrame(tool.title, "${j.pdf.name} · $count page${if (count == 1) "" else "s"}", onClose) {
            if (renderer == null) {
                Text("This PDF couldn't be opened. If it has a password, unlock it first.", color = TextSecondary, modifier = Modifier.padding(top = 16.dp))
                return@StudioFrame
            }
            Text(hint, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
            if (tool == PdfTool.REMOVE || tool == PdfTool.EXTRACT) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    QField(typed, { typed = it }, placeholder = "Pages, like 1 to 3, 7", modifier = Modifier.weight(1f), onSubmit = {})
                    QButton("Pick", primary = false, onClick = {
                        val picked = PageRanges.parse(typed, count)
                        if (picked == null) android.widget.Toast.makeText(context, "Type page numbers between 1 and $count", android.widget.Toast.LENGTH_SHORT).show()
                        else change { val set = picked.toSet(); slots.indices.forEach { i -> slots[i] = slots[i].copy(marked = slots[i].index in set) } }
                    })
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(slots, key = { _, s -> s.index }) { pos, s ->
                    val thumb by produceState<Bitmap?>(null, s.index) {
                        value = withContext(Dispatchers.IO) { runCatching { PdfTools.render(renderer, s.index, 280) }.getOrNull() }
                    }
                    val removing = tool == PdfTool.REMOVE && s.marked
                    val ring = when {
                        removing -> Danger
                        s.marked -> Accent
                        else -> BorderColor
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(10.dp)).background(Surface2)
                                .border(if (s.marked) 2.dp else 1.dp, ring, RoundedCornerShape(10.dp))
                                .clickable {
                                    change {
                                        slots[pos] = if (tool == PdfTool.ROTATE) s.turned(1) else s.copy(marked = !s.marked)
                                    }
                                }
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val spinShown by androidx.compose.animation.core.animateFloatAsState(s.spin.toFloat(), motionTween(260), label = "pageSpin")
                            thumb?.let {
                                Image(
                                    it.asImageBitmap(), contentDescription = "Page ${s.index + 1}", contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().graphicsLayer(rotationZ = spinShown, alpha = if (removing) 0.35f else 1f),
                                )
                            } ?: Text("${s.index + 1}", color = TextMuted)
                            if (removing) Icon(QIcons.Close, contentDescription = null, tint = Danger, modifier = Modifier.size(28.dp))
                            if (s.marked && !removing) Box(Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                                Icon(QIcons.Check, contentDescription = null, tint = OnAccent, modifier = Modifier.size(13.dp))
                            }
                        }
                        Text(
                            "${s.index + 1}" + if (s.turn != 0) " · turned" else "",
                            color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
            // The tool's own actions, then Undo and the button that saves.
            if (tool == PdfTool.ORGANISE) {
                val picked = slots.indices.filter { slots[it].marked }
                ToolBar(Modifier.padding(bottom = 8.dp)) {
                    ToolAction(QIcons.Rotate, "Turn left", flip = true) {
                        change { (picked.ifEmpty { slots.indices.toList() }).forEach { i -> slots[i] = slots[i].turned(-1) } }
                    }
                    ToolAction(QIcons.Rotate, "Turn right") {
                        change { (picked.ifEmpty { slots.indices.toList() }).forEach { i -> slots[i] = slots[i].turned(1) } }
                    }
                    ToolAction(QIcons.ChevronLeft, "Earlier", enabled = picked.isNotEmpty() && picked.first() > 0) {
                        if (picked.isNotEmpty() && picked.first() > 0) change { picked.forEach { i -> val t = slots[i - 1]; slots[i - 1] = slots[i]; slots[i] = t } }
                    }
                    ToolAction(QIcons.ChevronRight, "Later", enabled = picked.isNotEmpty() && picked.last() < slots.size - 1) {
                        if (picked.isNotEmpty() && picked.last() < slots.size - 1) change { picked.reversed().forEach { i -> val t = slots[i + 1]; slots[i + 1] = slots[i]; slots[i] = t } }
                    }
                    ToolAction(QIcons.Trash, "Remove", danger = true, enabled = picked.isNotEmpty()) {
                        if (picked.isNotEmpty() && picked.size < slots.size) change { picked.reversed().forEach { slots.removeAt(it) } }
                        else if (picked.size == slots.size) android.widget.Toast.makeText(context, "A PDF needs at least one page", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (tool == PdfTool.ROTATE) {
                ToolBar(Modifier.padding(bottom = 8.dp)) {
                    ToolAction(QIcons.Rotate, "Turn all left", flip = true) { change { slots.indices.forEach { i -> slots[i] = slots[i].turned(-1) } } }
                    ToolAction(QIcons.Rotate, "Turn all right") { change { slots.indices.forEach { i -> slots[i] = slots[i].turned(1) } } }
                }
            }
            val (label, result) = when (tool) {
                PdfTool.REMOVE -> (if (marked == 0) "Pick pages to remove" else "Remove $marked page${if (marked == 1) "" else "s"}") to
                    slots.filter { !it.marked }.takeIf { marked > 0 && it.isNotEmpty() }
                PdfTool.EXTRACT -> (if (marked == 0) "Pick pages to keep" else "Make a PDF of $marked page${if (marked == 1) "" else "s"}") to
                    slots.filter { it.marked }.takeIf { it.isNotEmpty() }
                else -> "Save" to slots.toList().takeIf { it.isNotEmpty() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                QButton("Undo", primary = false, enabled = history.isNotEmpty(), onClick = {
                    val last = history.removeAt(history.size - 1); slots.clear(); slots.addAll(last)
                }, modifier = Modifier.weight(1f))
                QButton(label, enabled = result != null, onClick = { result?.let { onSave(j, it.map { s -> PdfOps.PageOut(s.index, s.turn) }) } }, modifier = Modifier.weight(2f))
            }
            if (tool == PdfTool.REMOVE && marked == count && count > 0) Text("Every page is picked: a PDF needs at least one.", color = Danger, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
    }
}

// ---- options for the one step tools ----

data class OptionJob(val pdf: PickedPdf, val tool: PdfTool, val note: String? = null)

sealed class PdfChoice {
    data class Compress(val level: Squeeze) : PdfChoice()
    data class Numbers(val spot: NumberSpot, val startAt: Int, val ofTotal: Boolean) : PdfChoice()
    data class Watermark(val text: String, val opacity: Float, val slant: Boolean) : PdfChoice()
    data class Crop(val fraction: Float?) : PdfChoice()
    data class Password(val value: String) : PdfChoice()
}

/** The few choices a tool needs before it runs: how hard to compress, where numbers go, and so on. */
@Composable
fun PdfOptionsDialog(job: OptionJob?, onRun: (OptionJob, PdfChoice) -> Unit, onDismiss: () -> Unit) {
    val j = job ?: return
    var level by remember(j) { mutableStateOf(Squeeze.RECOMMENDED) }
    var spot by remember(j) { mutableStateOf(NumberSpot.BOTTOM_CENTRE) }
    var start by remember(j) { mutableStateOf("1") }
    var ofTotal by remember(j) { mutableStateOf(false) }
    var words by remember(j) { mutableStateOf("Confidential") }
    var strength by remember(j) { mutableStateOf(1) }
    var slant by remember(j) { mutableStateOf(true) }
    var auto by remember(j) { mutableStateOf(true) }
    var margin by remember(j) { mutableStateOf(0.06f) }
    var pw by remember(j) { mutableStateOf("") }
    var pw2 by remember(j) { mutableStateOf("") }
    val (title, action) = when (j.tool) {
        PdfTool.COMPRESS -> "Compress" to "Compress"
        PdfTool.PAGE_NUMBERS -> "Page numbers" to "Number the pages"
        PdfTool.WATERMARK -> "Watermark" to "Add the watermark"
        PdfTool.CROP -> "Crop" to "Crop"
        PdfTool.PROTECT -> "Protect with a password" to "Protect"
        else -> "Unlock" to "Unlock"
    }
    val ready = when (j.tool) {
        PdfTool.PROTECT -> pw.length >= 4 && pw == pw2
        PdfTool.UNLOCK -> pw.isNotEmpty()
        PdfTool.WATERMARK -> words.isNotBlank()
        PdfTool.PAGE_NUMBERS -> start.toIntOrNull() != null
        else -> true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        title = { Text(title, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(j.pdf.name, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                j.note?.let { Text(it, color = TextSecondary, fontSize = 13.sp) }
                when (j.tool) {
                    PdfTool.COMPRESS -> Squeeze.entries.forEach { s ->
                        CheckRow(s.label, level == s, { level = s }, subtitle = s.blurb)
                    }
                    PdfTool.PAGE_NUMBERS -> {
                        SegmentedBar(NumberSpot.entries.map { Seg(it.label) }, NumberSpot.entries.indexOf(spot), { spot = NumberSpot.entries[it] }, scroll = true)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Start at", color = TextSecondary, fontSize = 13.sp)
                            QField(start, { start = it.filter(Char::isDigit).take(4) }, placeholder = "1", modifier = Modifier.width(80.dp), keyboardType = KeyboardType.Number)
                        }
                        CheckRow("Show the total, like 3 of 12", ofTotal, { ofTotal = it })
                    }
                    PdfTool.WATERMARK -> {
                        QField(words, { words = it.take(60) }, placeholder = "Words to stamp")
                        SegmentedBar(listOf("Light", "Medium", "Strong").map { Seg(it) }, strength, { strength = it })
                        CheckRow("Across the page at a slant", slant, { slant = it })
                    }
                    PdfTool.CROP -> {
                        CheckRow("Trim to what's printed", auto, { auto = it }, subtitle = "Finds the white edges of each page")
                        if (!auto) {
                            Text("Cut ${(margin * 100).toInt()}% from each side", color = TextSecondary, fontSize = 13.sp)
                            Slider(value = margin, onValueChange = { margin = it }, valueRange = 0.01f..0.25f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
                        }
                    }
                    PdfTool.PROTECT -> {
                        QField(pw, { pw = it }, placeholder = "Password", keyboardType = KeyboardType.Password)
                        QField(pw2, { pw2 = it }, placeholder = "The same again", keyboardType = KeyboardType.Password)
                        Text(
                            when {
                                pw.isNotEmpty() && pw.length < 4 -> "Use at least 4 characters."
                                pw2.isNotEmpty() && pw != pw2 -> "The two don't match yet."
                                else -> "Anyone opening the PDF will need this password. Quado can't recover it."
                            },
                            color = TextMuted, fontSize = 12.sp,
                        )
                    }
                    else -> QField(pw, { pw = it }, placeholder = "Its password", keyboardType = KeyboardType.Password, autoFocus = true)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                val choice = when (j.tool) {
                    PdfTool.COMPRESS -> PdfChoice.Compress(level)
                    PdfTool.PAGE_NUMBERS -> PdfChoice.Numbers(spot, start.toIntOrNull() ?: 1, ofTotal)
                    PdfTool.WATERMARK -> PdfChoice.Watermark(words.trim(), listOf(0.15f, 0.28f, 0.45f)[strength], slant)
                    PdfTool.CROP -> PdfChoice.Crop(if (auto) null else margin)
                    else -> PdfChoice.Password(pw)
                }
                onRun(j, choice)
            }) { Text(action, color = if (ready) Accent else TextMuted, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}

// ---- a page to work on: add text, black out ----

/** One page of [source], drawn to fit, with [overlay] laid over it at the same size. */
@Composable
private fun PageStage(
    source: PickedPdf,
    page: Int,
    onInfo: (pages: Int, widthPt: Float) -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.(IntSize) -> Unit,
) {
    val context = LocalContext.current
    var bmp by remember(source) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(source) { mutableStateOf(false) }
    LaunchedEffect(source, page) {
        val got = withContext(Dispatchers.IO) {
            runCatching {
                PdfTools.open(context, source.uri).use { r ->
                    val i = page.coerceIn(0, r.pageCount - 1)
                    val w = synchronized(r) { r.openPage(i).use { it.width.toFloat() } }
                    Triple(r.pageCount, w, PdfTools.render(r, i, 1200))
                }
            }.getOrNull()
        }
        if (got == null) failed = true else { onInfo(got.first, got.second); bmp = got.third }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b == null) Text(if (failed) "This page couldn't be opened." else "Opening the page…", color = TextMuted)
        else {
            var size by remember { mutableStateOf(IntSize.Zero) }
            Box(
                Modifier.aspectRatio(b.width.toFloat() / b.height).clip(RoundedCornerShape(6.dp)).background(Color.White)
                    .border(1.dp, BorderColor, RoundedCornerShape(6.dp)).onSizeChanged { size = it },
            ) {
                Image(b.asImageBitmap(), contentDescription = "Page ${page + 1}", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                overlay(size)
            }
        }
    }
}

@Composable
private fun PageSwitcher(page: Int, pages: Int, onPage: (Int) -> Unit) {
    if (pages <= 1) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        IconChip(QIcons.ChevronLeft, "Previous page", onClick = { if (page > 0) onPage(page - 1) })
        Text("Page ${page + 1} of $pages", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        IconChip(QIcons.ChevronRight, "Next page", onClick = { if (page < pages - 1) onPage(page + 1) })
    }
}

/**
 * Typing onto a PDF: write the words, tap where they go. Each tap places what's in the box;
 * placed text can be taken off again from the list. Saved as real text, not a picture.
 */
@Composable
fun AddTextScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var page by remember { mutableStateOf(0) }
        var pages by remember { mutableStateOf(1) }
        var widthPt by remember { mutableStateOf(595f) }
        var text by remember { mutableStateOf("") }
        var size by remember { mutableStateOf(16f) }
        val colors = listOf("Black" to android.graphics.Color.rgb(20, 22, 26), "Blue" to android.graphics.Color.rgb(25, 70, 190), "Red" to android.graphics.Color.rgb(190, 30, 30))
        var color by remember { mutableStateOf(colors[0].second) }
        val stamps = remember { mutableStateListOf<PdfOps.Stamp>() }
        var busy by remember { mutableStateOf(false) }
        val density = LocalDensity.current
        StudioFrame("Add text", source.name, onClose, actions = { if (stamps.isNotEmpty()) IconChip(QIcons.Undo, "Take the last off", onClick = { stamps.removeAt(stamps.size - 1) }) }) {
            Text(if (text.isBlank()) "Type below, then tap the page where it goes. Drag placed words to move them." else "Now tap the page where it goes.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            PageStage(source, page, onInfo = { n, w -> pages = n; widthPt = w }, modifier = Modifier.weight(1f).fillMaxWidth()) { box ->
                Box(Modifier.fillMaxSize().pointerInput(text, size, color, page) {
                    detectTapGestures { o ->
                        if (text.isNotBlank()) {
                            stamps.add(PdfOps.Stamp(page, o.x / this.size.width, o.y / this.size.height, text.trim(), size, color))
                            text = ""
                        }
                    }
                }.pointerInput(page, widthPt) {
                    // A drag that starts near placed words picks up the nearest and moves it.
                    var held = -1
                    detectDragGestures(
                        onDragStart = { o ->
                            val reach = 48.dp.toPx()
                            held = stamps.indices.filter { stamps[it].page == page }.minByOrNull { i ->
                                val st = stamps[i]
                                val h = st.size * this.size.width / widthPt
                                val cx = st.fx * this.size.width + h * st.text.length * 0.25f
                                val cy = st.fy * this.size.height + h * 0.5f
                                kotlin.math.hypot(o.x - cx, o.y - cy)
                            }?.takeIf { i ->
                                val st = stamps[i]; val h = st.size * this.size.width / widthPt
                                kotlin.math.hypot(o.x - (st.fx * this.size.width + h * st.text.length * 0.25f), o.y - (st.fy * this.size.height + h * 0.5f)) < reach + h * st.text.length * 0.3f
                            } ?: -1
                        },
                        onDrag = { change, d ->
                            if (held >= 0) {
                                change.consume()
                                val cur = stamps[held]
                                stamps[held] = cur.copy(fx = (cur.fx + d.x / this.size.width).coerceIn(0f, 0.98f), fy = (cur.fy + d.y / this.size.height).coerceIn(0f, 0.98f))
                            }
                        },
                        onDragEnd = { held = -1 },
                    )
                })
                stamps.indices.filter { stamps[it].page == page }.forEach { i ->
                    val s = stamps[i]
                    val px = s.size * box.width / widthPt
                    Text(
                        s.text, color = Color(s.color), fontSize = with(density) { px.toSp() }, lineHeight = with(density) { (px * 1.2f).toSp() },
                        modifier = Modifier.offset { IntOffset((s.fx * box.width).toInt(), (s.fy * box.height).toInt()) }
                            .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(3.dp)),
                    )
                }
            }
            PageSwitcher(page, pages) { page = it }
            Spacer(Modifier.height(8.dp))
            QField(text, { text = it }, placeholder = "Words to add", singleLine = false, minHeight = 44)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text("Size", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.width(40.dp))
                Slider(value = size, onValueChange = { size = it }, valueRange = 7f..36f, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
            }
            SegmentedBar(colors.map { (name, c) -> Seg(name, dot = Color(0xFF000000 or c.toLong())) }, colors.indexOfFirst { it.second == color }, { color = colors[it].second }, scroll = colors.size > 5)
            QButton(if (busy) "Saving…" else if (stamps.isEmpty()) "Place some text first" else "Save", enabled = !busy && stamps.isNotEmpty(), onClick = {
                busy = true
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { PdfOps.addText(context, source.uri, source.name.substringBeforeLast('.'), stamps.toList()) }.getOrNull() }
                    busy = false
                    if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        }
    }
}

/**
 * Blacking out: drag a box over anything to hide. Pages with boxes are saved as pictures with
 * the boxes painted in, so the hidden words are gone from the file, not merely covered.
 */
@Composable
fun RedactScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var page by remember { mutableStateOf(0) }
        var pages by remember { mutableStateOf(1) }
        val boxes = remember { mutableStateMapOf<Int, List<RectF>>() }
        var dragging by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
        var busy by remember { mutableStateOf(false) }
        val total = boxes.values.sumOf { it.size }
        StudioFrame("Black out", source.name, onClose) {
            Text("Drag across anything to hide. Tap a box to take it off.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            PageStage(source, page, onInfo = { n, _ -> pages = n }, modifier = Modifier.weight(1f).fillMaxWidth()) { box ->
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures { o ->
                                val fx = o.x / size.width; val fy = o.y / size.height
                                val list = boxes[page].orEmpty()
                                val hit = list.lastOrNull { it.contains(fx, fy) }
                                if (hit != null) boxes[page] = list - hit
                            }
                        }
                        .pointerInput(page) {
                            detectDragGestures(
                                onDragStart = { dragging = it to it },
                                onDrag = { change, _ -> dragging = dragging?.let { it.first to change.position } },
                                onDragEnd = {
                                    dragging?.let { (a, b) ->
                                        val r = RectF(
                                            (minOf(a.x, b.x) / size.width).coerceIn(0f, 1f), (minOf(a.y, b.y) / size.height).coerceIn(0f, 1f),
                                            (maxOf(a.x, b.x) / size.width).coerceIn(0f, 1f), (maxOf(a.y, b.y) / size.height).coerceIn(0f, 1f),
                                        )
                                        if (r.width() > 0.01f && r.height() > 0.005f) boxes[page] = boxes[page].orEmpty() + r
                                    }
                                    dragging = null
                                },
                                onDragCancel = { dragging = null },
                            )
                        },
                ) {
                    boxes[page].orEmpty().forEach { r ->
                        drawRect(Color.Black, Offset(r.left * size.width, r.top * size.height), Size(r.width() * size.width, r.height() * size.height))
                    }
                    dragging?.let { (a, b) ->
                        val tl = Offset(minOf(a.x, b.x), minOf(a.y, b.y))
                        val sz = Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y))
                        drawRect(Color.Black.copy(alpha = 0.55f), tl, sz)
                        drawRect(Color(0xFFE53935), tl, sz, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            PageSwitcher(page, pages) { page = it }
            Text("Pages you black out are saved as pictures, so what's under the boxes is gone for good.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            QButton(if (busy) "Saving…" else if (total == 0) "Draw a box first" else "Black out and save", enabled = !busy && total > 0, onClick = {
                busy = true
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { PdfOps.redact(context, source.uri, source.name.substringBeforeLast('.'), boxes.toMap()) }.getOrNull() }
                    busy = false
                    if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        }
    }
}

/**
 * A watermark, set by eye: the words over the first page as they will print, with the angle on
 * a ruler (or one tap for flat or diagonal), the size and strength on sliders, and a colour.
 */
@Composable
fun WatermarkScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var words by remember { mutableStateOf("Confidential") }
        var angle by remember { mutableStateOf(45f) }
        var span by remember { mutableStateOf(0.85f) }
        var strength by remember { mutableStateOf(0.28f) }
        val inks = listOf("Red" to 0x8C1A1A, "Grey" to 0x5A5F66, "Blue" to 0x1E4FB8, "Black" to 0x14161A)
        var ink by remember { mutableStateOf(inks[0].second) }
        var busy by remember { mutableStateOf(false) }
        val density = LocalDensity.current
        val face = remember { androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.quadrant.ui.R.font.quadrant_regular)) }
        // How wide the words are per unit of type size, in the face the PDF will use.
        val em = remember(words) {
            val paint = android.graphics.Paint().apply {
                typeface = runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, com.quadrant.ui.R.font.quadrant_regular) }.getOrNull()
                textSize = 100f
            }
            (paint.measureText(words.ifBlank { "Copy" }) / 100f).coerceAtLeast(0.5f)
        }
        StudioFrame("Watermark", source.name, onClose) {
            PageStage(source, 0, onInfo = { _, _ -> }, modifier = Modifier.weight(1f).fillMaxWidth()) { box ->
                val px = box.width * span / em
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        words.ifBlank { "Copy" }, color = Color(0xFF000000 or ink.toLong()), fontFamily = face, maxLines = 1, softWrap = false,
                        fontSize = with(density) { px.toSp() },
                        modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer { rotationZ = -angle; alpha = strength },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            QField(words, { words = it.take(60) }, placeholder = "Words to stamp")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Angle ${degreesWords(angle)}", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.width(92.dp))
                val angles = listOf(0f to "Flat", 45f to "Diagonal", -45f to "Down")
                SegmentedBar(angles.map { Seg(it.second) }, angles.indexOfFirst { it.first == angle }, { angle = angles[it].first })
            }
            AngleRuler(angle, { angle = it }, range = -90f..90f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.width(64.dp))
                Slider(value = span, onValueChange = { span = it }, valueRange = 0.25f..1.3f, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Strength", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.width(64.dp))
                Slider(value = strength, onValueChange = { strength = it }, valueRange = 0.08f..0.7f, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
            }
            SegmentedBar(inks.map { (n, c) -> Seg(n, dot = Color(0xFF000000 or c.toLong())) }, inks.indexOfFirst { it.second == ink }, { ink = inks[it].second }, tint = Accent)
            QButton(if (busy) "Stamping…" else "Add to every page", enabled = !busy && words.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { PdfOps.watermark(context, source.uri, source.name.substringBeforeLast('.'), words.trim(), strength, angle, span, ink) }.getOrNull() }
                    busy = false
                    if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        }
    }
}

/**
 * Cropping by hand: a frame over the page, its corners and edges dragged to the part to keep,
 * or the whole frame moved. "Trim to what's printed" finds each page's own edges instead.
 */
@Composable
fun CropScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onTrim: (PickedPdf) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var frame by remember { mutableStateOf(RectF(0f, 0f, 1f, 1f)) }
        var busy by remember { mutableStateOf(false) }
        val accent = Accent
        // Start the frame around what's printed on the first page, so nothing is cut by default.
        LaunchedEffect(source) {
            val ink = withContext(Dispatchers.IO) { runCatching { PdfOps.inkOf(context, source.uri, 0) }.getOrNull() }
            ink?.let { frame = RectF((it.left - 0.03f).coerceAtLeast(0f), (it.top - 0.03f).coerceAtLeast(0f), (it.right + 0.03f).coerceAtMost(1f), (it.bottom + 0.03f).coerceAtMost(1f)) }
        }
        StudioFrame("Crop", source.name, onClose) {
            Text("Drag the corners or edges to the part to keep. Every page is cut the same.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            PageStage(source, 0, onInfo = { _, _ -> }, modifier = Modifier.weight(1f).fillMaxWidth()) { _ ->
                val latest by rememberUpdatedState(frame)
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        // Which part is held: a corner, an edge, or the middle (moves the whole frame).
                        var hold = ""
                        detectDragGestures(
                            onDragStart = { o ->
                                val f = latest
                                val x = o.x / size.width; val y = o.y / size.height
                                val near = 28.dp.toPx() / size.width; val nearY = 28.dp.toPx() / size.height
                                val l = kotlin.math.abs(x - f.left) < near; val r = kotlin.math.abs(x - f.right) < near
                                val t = kotlin.math.abs(y - f.top) < nearY; val b = kotlin.math.abs(y - f.bottom) < nearY
                                hold = buildString { if (l) append('l'); if (r) append('r'); if (t) append('t'); if (b) append('b') }
                                if (hold.isEmpty() && f.contains(x, y)) hold = "m"
                            },
                            onDrag = { change, d ->
                                change.consume()
                                val dx = d.x / size.width; val dy = d.y / size.height
                                val f = RectF(latest)
                                val min = 0.08f
                                if (hold == "m") {
                                    val mx = dx.coerceIn(-f.left, 1f - f.right); val my = dy.coerceIn(-f.top, 1f - f.bottom)
                                    f.offset(mx, my)
                                } else {
                                    if ('l' in hold) f.left = (f.left + dx).coerceIn(0f, f.right - min)
                                    if ('r' in hold) f.right = (f.right + dx).coerceIn(f.left + min, 1f)
                                    if ('t' in hold) f.top = (f.top + dy).coerceIn(0f, f.bottom - min)
                                    if ('b' in hold) f.bottom = (f.bottom + dy).coerceIn(f.top + min, 1f)
                                }
                                frame = f
                            },
                        )
                    },
                ) {
                    val f = frame
                    val l = f.left * size.width; val t = f.top * size.height; val r = f.right * size.width; val b = f.bottom * size.height
                    val dim = Color.Black.copy(alpha = 0.45f)
                    drawRect(dim, Offset.Zero, Size(size.width, t))
                    drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(dim, Offset(0f, t), Size(l, b - t))
                    drawRect(dim, Offset(r, t), Size(size.width - r, b - t))
                    drawRect(accent, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                    // Thirds, to line things up by.
                    for (k in 1..2) {
                        drawLine(accent.copy(alpha = 0.35f), Offset(l + (r - l) * k / 3, t), Offset(l + (r - l) * k / 3, b))
                        drawLine(accent.copy(alpha = 0.35f), Offset(l, t + (b - t) * k / 3), Offset(r, t + (b - t) * k / 3))
                    }
                    val h = 14.dp.toPx()
                    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { c ->
                        drawCircle(Color.White, h / 2 + 2.dp.toPx(), c); drawCircle(accent, h / 2, c)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Keeping ${(frame.width() * 100).toInt()}% of the width and ${(frame.height() * 100).toInt()}% of the height", color = TextMuted, fontSize = 12.sp)
            ToolBar(Modifier.padding(vertical = 6.dp)) {
                ToolAction(QIcons.Crop, "Trim each page") { onTrim(source) }
                ToolAction(QIcons.FindText, "Fit the print") {
                    scope.launch {
                        val ink = withContext(Dispatchers.IO) { runCatching { PdfOps.inkOf(context, source.uri, 0) }.getOrNull() }
                        ink?.let { frame = RectF((it.left - 0.03f).coerceAtLeast(0f), (it.top - 0.03f).coerceAtLeast(0f), (it.right + 0.03f).coerceAtMost(1f), (it.bottom + 0.03f).coerceAtMost(1f)) }
                    }
                }
                ToolAction(QIcons.Pages, "Whole page") { frame = RectF(0f, 0f, 1f, 1f) }
            }
            QButton(if (busy) "Cropping…" else "Crop every page", enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { PdfOps.cropTo(context, source.uri, source.name.substringBeforeLast('.'), RectF(frame)) }.getOrNull() }
                    busy = false
                    if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        }
    }
}
