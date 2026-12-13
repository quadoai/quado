package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.ScanPipeline
import com.quadrant.core.data.ScanMath
import com.quadrant.core.time.Dates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * What a scan is for: a note ([noteId]), or Files, in [folder] when one is open (7.5.0). A
 * [session] (Quick scan, 7.5.7) scans one document after another before any PDF is made.
 */
data class ScanJob(val noteId: String?, val folder: String = "", val session: Boolean = false)

/** A finished document from the scanner: its page pictures, its name, and whether to read its words. */
data class ScannedDoc(val pages: List<File>, val name: String, val searchable: Boolean)

/** One scanned page: the photo it came from, where the page is in it, and the finished picture. */
private data class ScanPage(val photo: File, val corners: FloatArray, val look: ScanMath.Look, val turns: Int, val out: File, val thumb: Bitmap, val tilt: Float = 0f)

/** A document already done in a Quick scan session, waiting for the rest. */
private data class Shelved(val pages: List<ScanPage>, val name: String, val searchable: Boolean)

/**
 * The document scanner, all on the phone: take a photo (or pick some), and the page is found,
 * its corners shown to drag where they belong, then straightened and cleaned like a scan.
 * Pages collect in a strip; each can be adjusted, turned, given another look or taken out.
 *
 * A Quick scan session (7.5.7, the user: "dont immediately turn it into a PDF file, instead allow
 * users to scan another document … rapidly … also ask if the user wants the PDFs … merged") keeps
 * going: Next document puts this one on the shelf above and opens the camera for the next, a shelved
 * one can be opened again, and Finish asks whether the documents become one PDF or one each.
 * [onDone] gets the documents (one, when merged); the caller makes the PDFs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScanScreen(job: ScanJob?, onDone: (ScanJob, List<ScannedDoc>) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = job != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val j = remember(job) { job } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val today = remember(j) { Dates.prettyIsoLong(LocalDate.now().toString()) }
        fun nameFor(n: Int) = "Scan $today" + if (n > 1) " ($n)" else ""
        val pages = remember(j) { mutableStateListOf<ScanPage>() }
        val shelf = remember(j) { mutableStateListOf<Shelved>() }
        var current by remember(j) { mutableStateOf(0) }
        var look by remember(j) { mutableStateOf(ScanMath.Look.CLEAN) }
        var name by remember(j) { mutableStateOf(nameFor(1)) }
        var searchable by remember(j) { mutableStateOf(true) }
        var working by remember(j) { mutableStateOf<String?>(null) }
        // Adjusting: the photo on screen, its corners, and which page it replaces (null = a new page).
        var draft by remember(j) { mutableStateOf<Bitmap?>(null) }
        var draftFile by remember(j) { mutableStateOf<File?>(null) }
        var draftCorners by remember(j) { mutableStateOf(ScanMath.FULL.copyOf()) }
        var draftFor by remember(j) { mutableStateOf<Int?>(null) }
        var shot by remember(j) { mutableStateOf<File?>(null) }
        var askedCamera by remember(j) { mutableStateOf(false) }
        // Turning a page: the quarter turns and fine angle being tried, before Apply.
        var turning by remember(j) { mutableStateOf(false) }
        var pendQuarters by remember(j) { mutableStateOf(0) }
        var pendTilt by remember(j) { mutableStateOf(0f) }
        // The end of a session: one PDF or one each? And leaving with scans unsaved.
        var askMerge by remember(j) { mutableStateOf(false) }
        var askLeave by remember(j) { mutableStateOf(false) }

        fun toast(t: String) = android.widget.Toast.makeText(context, t, android.widget.Toast.LENGTH_SHORT).show()

        suspend fun make(photo: File, corners: FloatArray, lk: ScanMath.Look, turns: Int, reuse: File? = null, tilt: Float = 0f): ScanPage? = withContext(Dispatchers.Default) {
            runCatching {
                val bmp = ScanPipeline.decode(context, Uri.fromFile(photo), 2400) ?: return@runCatching null
                val done = ScanPipeline.process(bmp, corners, lk, turns, tilt)
                val out = ScanPipeline.saveJpeg(done, reuse ?: File(ScanPipeline.dir(context), "page-${System.nanoTime()}.jpg"))
                val thumb = Bitmap.createScaledBitmap(done, 300, (300f * done.height / done.width).toInt().coerceAtLeast(1), true)
                done.recycle(); bmp.recycle()
                ScanPage(photo, corners.copyOf(), lk, turns, out, thumb, tilt)
            }.getOrNull()
        }

        fun startAdjust(photo: File, replacing: Int?) {
            scope.launch {
                working = "Finding the page…"
                val got = withContext(Dispatchers.Default) {
                    ScanPipeline.decode(context, Uri.fromFile(photo), 1600)?.let { b -> b to (replacing?.let { pages.getOrNull(it)?.corners } ?: ScanPipeline.corners(b)) }
                }
                working = null
                if (got == null) { toast("That photo couldn't be read"); return@launch }
                draft = got.first; draftFile = photo; draftCorners = got.second.copyOf(); draftFor = replacing
            }
        }

        val camera = rememberTakePhoto(onFail = { toast(it) }) { taken ->
            val f = shot
            if (taken && f != null && f.length() > 0) startAdjust(f, null)
        }
        fun takePhoto() {
            val f = File(ScanPipeline.dir(context), "photo-${nowMillis()}.jpg")
            shot = f
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
            camera(uri)
        }
        val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris: List<Uri> ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            scope.launch {
                uris.forEachIndexed { i, u ->
                    working = "Straightening page ${i + 1} of ${uris.size}…"
                    val f = withContext(Dispatchers.IO) {
                        runCatching {
                            val dest = File(ScanPipeline.dir(context), "photo-${System.nanoTime()}.jpg")
                            context.contentResolver.openInputStream(u)!!.use { inp -> dest.outputStream().use { inp.copyTo(it) } }
                            dest
                        }.getOrNull()
                    } ?: return@forEachIndexed
                    val corners = withContext(Dispatchers.Default) { ScanPipeline.decode(context, Uri.fromFile(f), 1600)?.let { ScanPipeline.corners(it) } } ?: return@forEachIndexed
                    make(f, corners, look, 0)?.let { pages.add(it); current = pages.size - 1 }
                }
                working = null
            }
        }
        LaunchedEffect(j) { if (!askedCamera) { askedCamera = true; takePhoto() } }

        // The document on screen goes onto the shelf; the next one starts empty.
        fun shelveCurrent() {
            if (pages.isNotEmpty()) shelf.add(Shelved(pages.toList(), name.trim().ifBlank { nameFor(shelf.size + 1) }, searchable))
            pages.clear(); current = 0; turning = false
        }
        fun nextDocument() { shelveCurrent(); name = nameFor(shelf.size + 1); searchable = true; takePhoto() }
        fun reopen(i: Int) {
            val d = shelf.getOrNull(i) ?: return
            shelf.removeAt(i)
            shelveCurrent()
            pages.addAll(d.pages); name = d.name; searchable = d.searchable; current = 0
        }
        fun docs() = shelf.map { d -> ScannedDoc(d.pages.map { it.out }, d.name, d.searchable) }
        fun finish() {
            shelveCurrent()
            when (shelf.size) {
                0 -> onClose()
                1 -> onDone(j, docs())
                else -> askMerge = true
            }
        }
        val scanned = shelf.sumOf { it.pages.size } + pages.size
        fun leave() { if (j.session && scanned > 0) askLeave = true else onClose() }

        val adjusting = draft != null
        BackHandler { if (adjusting) { draft = null } else if (turning) turning = false else leave() }
        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
                val docNo = shelf.size + 1
                ToolHeader(
                    eyebrow = when { j.noteId != null -> "Scan into this note"; j.session -> "Quick scan"; else -> "Scanner" },
                    title = when {
                        adjusting -> "Fit the corners"
                        j.session && shelf.isNotEmpty() -> "Document $docNo"
                        else -> "Scan"
                    },
                    subtitle = when {
                        adjusting -> "Drag each corner onto a corner of the page"
                        pages.isEmpty() -> if (j.noteId != null) "Into this note" else if (j.session) "Scan as many as you like, then finish" else "Saved to Files as a PDF"
                        else -> "${pages.size} page${if (pages.size == 1) "" else "s"}" + if (shelf.isNotEmpty()) " · ${shelf.size} more ready" else ""
                    },
                    icon = QIcons.Scanner,
                    back = if (adjusting) ({ draft = null }) else null,
                    onClose = { leave() },
                )
                // The documents already done in this session, to look back at or open again.
                if (j.session && shelf.isNotEmpty() && !adjusting) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        itemsIndexed(shelf, key = { _, d -> d.pages.first().out.path }) { i, d ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).clip(RoundedCornerShape(14.dp)).background(Surface1)
                                    .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).clickable { reopen(i) }.padding(6.dp),
                            ) {
                                Image(
                                    d.pages.first().thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(30.dp, 40.dp).clip(RoundedCornerShape(5.dp)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.widthIn(max = 140.dp).padding(end = 6.dp)) {
                                    Text(d.name, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text("${d.pages.size} page${if (d.pages.size == 1) "" else "s"} · tap to open", color = TextMuted, fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                val d = draft
                when {
                    d != null -> {
                        CornerEditor(d, draftCorners, onChange = { draftCorners = it }, modifier = Modifier.weight(1f).fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        ToolBar {
                            ToolAction(QIcons.Image, "Whole photo") { draftCorners = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f) }
                            ToolAction(QIcons.Search, "Find the page") { scope.launch { draftCorners = withContext(Dispatchers.Default) { ScanPipeline.corners(d) } } }
                            if (draftFor == null) ToolAction(QIcons.Camera, "Retake") { draft = null; takePhoto() }
                        }
                        QButton(if (working != null) "Straightening…" else if (draftFor == null) "Keep this page" else "Keep these corners", enabled = working == null, onClick = {
                            val photo = draftFile ?: return@QButton
                            val replacing = draftFor
                            scope.launch {
                                working = "Straightening…"
                                val old = replacing?.let { pages.getOrNull(it) }
                                val page = make(photo, draftCorners, old?.look ?: look, old?.turns ?: 0, old?.out, old?.tilt ?: 0f)
                                working = null
                                if (page == null) { toast("That photo couldn't be straightened"); return@launch }
                                if (replacing != null && replacing < pages.size) { pages[replacing] = page; current = replacing } else { pages.add(page); current = pages.size - 1 }
                                draft = null
                            }
                        }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
                    }
                    pages.isEmpty() -> {
                        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(64.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                Icon(QIcons.Scanner, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(if (shelf.isEmpty()) "Photograph a page" else "Next document", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (shelf.isEmpty()) "Lay it on a darker surface, in good light, and fill most of the frame. Quado finds the edges, straightens it and cleans it up."
                                else "${shelf.size} scanned so far. Photograph the next one, or finish to make the PDFs.",
                                color = TextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            ToolBar {
                                ToolAction(QIcons.Camera, "Take a photo") { takePhoto() }
                                ToolAction(QIcons.Pictures, "Choose photos") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            }
                            if (shelf.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                QButton("Finish with ${shelf.size} scan${if (shelf.size == 1) "" else "s"}", onClick = { finish() }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    else -> {
                        val page = pages.getOrNull(current) ?: pages.last()
                        val big by produceState<Bitmap?>(null, page.out, page.out.lastModified()) {
                            value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(page.out.path, BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull() }
                        }
                        // While turning, the page on screen turns live; the real work happens on Apply.
                        val delta = if (turning) (pendQuarters - page.turns) * 90f + (pendTilt - page.tilt) else 0f
                        val shownTurn by androidx.compose.animation.core.animateFloatAsState(delta, motionTween(220), label = "scanTurn")
                        var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { box = it }, contentAlignment = Alignment.Center) {
                            (big ?: page.thumb).let { b ->
                                // A page turned on its side must still fit: shrink it by how much wider it would be.
                                val fit = if (box.width == 0 || box.height == 0) 1f else {
                                    val r = Math.toRadians(shownTurn.toDouble())
                                    val sw = b.width.toFloat(); val sh = b.height.toFloat()
                                    val base = minOf(box.width / sw, box.height / sh)
                                    val rw = (abs(Math.cos(r)) * sw + abs(Math.sin(r)) * sh).toFloat()
                                    val rh = (abs(Math.sin(r)) * sw + abs(Math.cos(r)) * sh).toFloat()
                                    minOf(box.width / rw, box.height / rh) / base
                                }
                                Image(
                                    b.asImageBitmap(), contentDescription = "Page ${current + 1}", contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = shownTurn; scaleX = fit; scaleY = fit },
                                )
                                if (turning) Canvas(Modifier.fillMaxSize()) {
                                    // A light grid to line the page's writing up against.
                                    val step = size.minDimension / 6
                                    var x = step; while (x < size.width) { drawLine(Color.White.copy(alpha = 0.18f), Offset(x, 0f), Offset(x, size.height)); x += step }
                                    var y = step; while (y < size.height) { drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y)); y += step }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(3.dp)) {
                            itemsIndexed(pages, key = { _, p -> p.out.path }) { i, p ->
                                Box(
                                    Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).size(52.dp, 68.dp).drawnOutline(i == current, RoundedCornerShape(6.dp), outset = 2.5.dp)
                                        .clip(RoundedCornerShape(6.dp)).border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                        .clickable { current = i },
                                ) {
                                    Image(p.thumb.asImageBitmap(), contentDescription = "Page ${i + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Text("${i + 1}", color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(horizontal = 4.dp))
                                }
                            }
                            item {
                                Box(
                                    Modifier.size(52.dp, 68.dp).clip(RoundedCornerShape(6.dp)).background(Accent.copy(alpha = 0.10f)).border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                        .clickable { takePhoto() },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(QIcons.Add, contentDescription = "Add a page", tint = Accent) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (turning) {
                            TurnPanel(
                                quarters = pendQuarters, tilt = pendTilt,
                                onQuarters = { pendQuarters = it }, onTilt = { pendTilt = it },
                                onCancel = { turning = false },
                                onApply = {
                                    turning = false
                                    val q = pendQuarters; val t = pendTilt
                                    if (q != page.turns || t != page.tilt) scope.launch {
                                        working = "Turning…"
                                        make(page.photo, page.corners, page.look, q, page.out, t)?.let { pages[current] = it }
                                        working = null
                                    }
                                },
                            )
                        } else {
                            val looks = ScanMath.Look.entries
                            SegmentedBar(looks.map { Seg(it.label) }, looks.indexOf(page.look), { i ->
                                val lk = looks[i]
                                if (page.look != lk) scope.launch {
                                    look = lk
                                    working = "Cleaning up…"
                                    make(page.photo, page.corners, lk, page.turns, page.out, page.tilt)?.let { pages[current] = it }
                                    working = null
                                }
                            })
                            Spacer(Modifier.height(8.dp))
                            ToolBar {
                                ToolAction(QIcons.Crop, "Corners") { startAdjust(page.photo, current) }
                                ToolAction(QIcons.Rotate, "Turn") { pendQuarters = page.turns; pendTilt = page.tilt; turning = true }
                                ToolAction(QIcons.Pictures, "From photos") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                ToolAction(QIcons.Trash, "Remove page", danger = true) {
                                    pages.removeAt(current); current = current.coerceAtMost(pages.size - 1).coerceAtLeast(0)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            QField(name, { name = it.take(70) }, placeholder = "Name")
                            CheckRow("Make the words searchable", searchable, { searchable = it }, subtitle = "Read on this phone, so you can find and copy them")
                            if (j.session) {
                                // Scan on, or stop here: nothing becomes a PDF until Finish.
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                                    QButton(
                                        if (working != null) working!! else "Finish" + if (shelf.isNotEmpty()) " (${shelf.size + 1})" else "",
                                        primary = false, enabled = working == null, onClick = { finish() }, modifier = Modifier.weight(1f),
                                    )
                                    QButton("Next document", enabled = working == null, onClick = { nextDocument() }, modifier = Modifier.weight(1.3f))
                                }
                            } else {
                                QButton(
                                    if (working != null) working!! else "Save ${pages.size} page${if (pages.size == 1) "" else "s"} as a PDF",
                                    enabled = working == null,
                                    onClick = { finish() },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
            working?.let { if (draft == null && pages.isEmpty()) BusyCard(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)) }
        }

        if (askMerge) {
            val total = shelf.sumOf { it.pages.size }
            AlertDialog(
                onDismissRequest = { askMerge = false },
                title = { Text("Merge into one PDF?") },
                text = {
                    Text(
                        "You scanned ${shelf.size} documents, $total pages in all. Keep them as ${shelf.size} PDFs, or put them together as one, in the order you scanned them.",
                        color = TextSecondary,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        askMerge = false
                        onDone(j, listOf(ScannedDoc(shelf.flatMap { d -> d.pages.map { it.out } }, "Scans $today", shelf.any { it.searchable })))
                    }) { Text("Merge into one") }
                },
                dismissButton = { TextButton(onClick = { askMerge = false; onDone(j, docs()) }) { Text("Keep ${shelf.size} PDFs") } },
            )
        }
        if (askLeave) {
            AlertDialog(
                onDismissRequest = { askLeave = false },
                title = { Text("Keep what you scanned?") },
                text = { Text("$scanned page${if (scanned == 1) "" else "s"} scanned so far. Keep them as PDFs, or throw them away.", color = TextSecondary) },
                confirmButton = { TextButton(onClick = { askLeave = false; finish() }) { Text("Keep") } },
                dismissButton = { TextButton(onClick = { askLeave = false; onClose() }) { Text("Throw away", color = Danger) } },
            )
        }
    }
}

/** The photo with the page's outline and four handles to drag onto its corners. */
@Composable
private fun CornerEditor(photo: Bitmap, corners: FloatArray, onChange: (FloatArray) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(corners)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(photo.width.toFloat() / photo.height)) {
            Image(photo.asImageBitmap(), contentDescription = "Photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            var active by remember { mutableStateOf(-1) }
            val accent = Accent
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { o ->
                            val c = latest
                            var best = -1; var bestD = Float.MAX_VALUE
                            for (k in 0 until 4) {
                                val dx = c[k * 2] * size.width - o.x; val dy = c[k * 2 + 1] * size.height - o.y
                                val dist = dx * dx + dy * dy
                                if (dist < bestD) { bestD = dist; best = k }
                            }
                            active = if (bestD < (72.dp.toPx() * 72.dp.toPx())) best else -1
                        },
                        onDrag = { change, drag ->
                            if (active >= 0) {
                                change.consume()
                                val c = latest.copyOf()
                                c[active * 2] = (c[active * 2] + drag.x / size.width).coerceIn(0f, 1f)
                                c[active * 2 + 1] = (c[active * 2 + 1] + drag.y / size.height).coerceIn(0f, 1f)
                                onChange(c)
                            }
                        },
                        onDragEnd = { active = -1 },
                        onDragCancel = { active = -1 },
                    )
                },
            ) {
                val pts = (0 until 4).map { Offset(corners[it * 2] * size.width, corners[it * 2 + 1] * size.height) }
                val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                // Dim everything outside the page, so what will be kept is plain to see.
                val outside = Path().apply {
                    fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)); addPath(path)
                }
                drawPath(outside, Color.Black.copy(alpha = 0.5f))
                drawPath(path, Color.Black.copy(alpha = 0.55f), style = Stroke(4.5.dp.toPx()))
                drawPath(path, accent, style = Stroke(2.dp.toPx()))
                pts.forEachIndexed { i, p ->
                    val r = if (i == active) 16.dp.toPx() else 12.dp.toPx()
                    drawCircle(Color.Black.copy(alpha = 0.55f), radius = r + 2.dp.toPx(), center = p)
                    drawCircle(Color.White, radius = r, center = p)
                    drawCircle(accent, radius = r * 0.45f, center = p)
                }
            }
        }
    }
}
