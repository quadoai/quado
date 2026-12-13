package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import android.graphics.Bitmap
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.PdfEdit
import com.quadrant.app.data.PdfTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A picked PDF, by where it is and what it's called. */
data class PickedPdf(val uri: Uri, val name: String)

@Composable
private fun EditFrame(title: String, subtitle: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(AppBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        // imePadding: the keyboard must not sit over the lower fields or the save button.
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            ToolHeader("PDF tools", title, onClose, subtitle = subtitle, icon = QIcons.Pdf)
            content()
        }
    }
}

/**
 * Signing a PDF: draw your signature with a finger, then tap where it goes on the page and
 * size it. The signature is put into the PDF as an image; the text around it stays text.
 */
@Composable
fun SignPdfScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val strokes = remember { mutableStateListOf<MutableList<Offset>>() }
        var padSize by remember { mutableStateOf(IntSize.Zero) }
        var signature by remember { mutableStateOf<Bitmap?>(null) }
        var pages by remember { mutableStateOf(0) }
        var page by remember { mutableStateOf(0) }
        var preview by remember { mutableStateOf<Bitmap?>(null) }
        var spot by remember { mutableStateOf(Offset(0.7f, 0.85f)) }
        var width by remember { mutableStateOf(0.3f) }
        var busy by remember { mutableStateOf(false) }
        val ink = Color(0xFF14161A)
        var previewTried by remember(source, page) { mutableStateOf(false) }
        LaunchedEffect(source, page) {
            preview = withContext(Dispatchers.IO) {
                runCatching { PdfTools.open(context, source.uri).use { r -> pages = r.pageCount; PdfTools.render(r, page.coerceIn(0, r.pageCount - 1), 1000) } }.getOrNull()
            }
            previewTried = true
        }
        EditFrame("Sign a PDF", source.name, onClose) {
            if (signature == null) {
                Text("Sign in the box", color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(bottom = 8.dp))
                Box(
                    Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .border(1.dp, BorderColor, RoundedCornerShape(16.dp)).onSizeChanged { padSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { strokes.add(mutableStateListOf(it)) },
                                onDrag = { change, _ -> strokes.lastOrNull()?.add(change.position) },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        strokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                                drawPath(path, ink, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        drawLine(Color(0x33000000), Offset(24.dp.toPx(), size.height * 0.78f), Offset(size.width - 24.dp.toPx(), size.height * 0.78f), strokeWidth = 1.dp.toPx())
                    }
                    if (strokes.isEmpty()) Text("Draw here", color = Color(0x66000000), fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QButton("Clear", onClick = { strokes.clear() }, primary = false, modifier = Modifier.weight(1f))
                    QButton("Use this signature", enabled = strokes.any { it.size > 1 }, onClick = { signature = signatureBitmap(strokes, padSize, ink) }, modifier = Modifier.weight(1.6f))
                }
            } else {
                Text("Tap or drag where the signature goes", color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(bottom = 8.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    preview?.let { bmp ->
                        var box by remember { mutableStateOf(IntSize.Zero) }
                        Box(
                            Modifier.aspectRatio(bmp.width.toFloat() / bmp.height).clip(RoundedCornerShape(6.dp)).background(Color.White)
                                .border(1.dp, BorderColor, RoundedCornerShape(6.dp)).onSizeChanged { box = it }
                                .pointerInput(Unit) { detectTapGestures { o -> spot = Offset(o.x / size.width, o.y / size.height) } }
                                // Or drag it there: the signature follows the finger.
                                .pointerInput(Unit) {
                                    detectDragGestures { change, d ->
                                        change.consume()
                                        spot = Offset((spot.x + d.x / size.width).coerceIn(0f, 1f), (spot.y + d.y / size.height).coerceIn(0f, 1f))
                                    }
                                },
                        ) {
                            Image(bmp.asImageBitmap(), contentDescription = "Page ${page + 1}", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                            signature?.let { sig ->
                                val w = box.width * width
                                val h = w * sig.height / sig.width
                                Image(
                                    sig.asImageBitmap(), contentDescription = "Signature",
                                    modifier = Modifier
                                        .offset { androidx.compose.ui.unit.IntOffset((box.width * spot.x - w / 2).toInt(), (box.height * spot.y - h / 2).toInt()) }
                                        .size(with(androidx.compose.ui.platform.LocalDensity.current) { w.toDp() }, with(androidx.compose.ui.platform.LocalDensity.current) { h.toDp() })
                                        .border(1.dp, Accent.copy(alpha = 0.6f)),
                                )
                            }
                        }
                    } ?: Text(if (previewTried) "This page couldn't be opened." else "Opening the page…", color = TextMuted)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Size", color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.width(44.dp))
                    Slider(value = width, onValueChange = { width = it }, valueRange = 0.12f..0.6f, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
                }
                if (pages > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconChip(QIcons.ChevronLeft, "Previous page", onClick = { if (page > 0) page-- })
                        Text("Page ${page + 1} of $pages", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        IconChip(QIcons.ChevronRight, "Next page", onClick = { if (page < pages - 1) page++ })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    QButton("Redraw", onClick = { signature = null; strokes.clear() }, primary = false, modifier = Modifier.weight(1f))
                    QButton(if (busy) "Signing…" else "Sign and save", enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            val f = withContext(Dispatchers.IO) {
                                runCatching { com.quadrant.app.data.PdfOps.placeImage(context, source.uri, source.name.substringBeforeLast('.'), signature!!, page, spot.x, spot.y, width) }.getOrNull()
                            }
                            busy = false
                            // Say so when it didn't work, rather than a button that seems to do nothing.
                            if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }, modifier = Modifier.weight(1.6f))
                }
            }
        }
    }
}

/** The drawn strokes as a transparent picture, cropped to the ink. */
private fun signatureBitmap(strokes: List<List<Offset>>, size: IntSize, ink: Color): Bitmap {
    val all = strokes.flatten()
    val pad = 12f
    val minX = (all.minOf { it.x } - pad).coerceAtLeast(0f); val minY = (all.minOf { it.y } - pad).coerceAtLeast(0f)
    val maxX = (all.maxOf { it.x } + pad).coerceAtMost(size.width.toFloat()); val maxY = (all.maxOf { it.y } + pad).coerceAtMost(size.height.toFloat())
    val scale = 2f
    val bmp = Bitmap.createBitmap(((maxX - minX) * scale).toInt().coerceAtLeast(1), ((maxY - minY) * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((ink.alpha * 255).toInt(), (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt())
        style = android.graphics.Paint.Style.STROKE; strokeWidth = 7f * scale / 2; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    strokes.filter { it.size > 1 }.forEach { pts ->
        val p = android.graphics.Path()
        p.moveTo((pts[0].x - minX) * scale, (pts[0].y - minY) * scale)
        pts.drop(1).forEach { p.lineTo((it.x - minX) * scale, (it.y - minY) * scale) }
        c.drawPath(p, paint)
    }
    return bmp
}

/** Filling in a PDF form: every field the form has, in order, then saved as a new PDF. */
@Composable
fun FillFormScreen(pdf: PickedPdf?, onDone: (File) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible = pdf != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val source = remember(pdf) { pdf } ?: return@AnimatedVisibility
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var fields by remember { mutableStateOf<List<PdfEdit.Field>?>(null) }
        val values = remember { mutableStateMapOf<String, String>() }
        var busy by remember { mutableStateOf(false) }
        var lockIn by remember { mutableStateOf(true) }
        LaunchedEffect(source) {
            val found = withContext(Dispatchers.IO) { runCatching { PdfEdit.fields(context, source.uri) }.getOrDefault(emptyList()) }
            found.forEach { values[it.name] = it.value }
            fields = found
        }
        EditFrame("Fill in a form", source.name, onClose) {
            val list = fields
            when {
                list == null -> Text("Reading the form…", color = TextMuted, modifier = Modifier.padding(16.dp))
                list.isEmpty() -> {
                    Text("This PDF has no fields to fill in.", color = TextPrimary, fontSize = 15.sp, modifier = Modifier.padding(top = 16.dp))
                    Text("Forms made to be filled in on paper can still be filled: PDF tools → Add text.", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
                else -> {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.forEach { f ->
                            Column {
                                Text(f.label.ifBlank { f.name }, color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 4.dp))
                                when (f.kind) {
                                    "check" -> CheckRow(if (values[f.name] == "true") "Ticked" else "Not ticked", values[f.name] == "true", { values[f.name] = it.toString() })
                                    "choice" -> SegmentedBar(f.options.map { Seg(it) }, f.options.indexOf(values[f.name]), { values[f.name] = f.options[it] }, scroll = f.options.size > 4)
                                    else -> QField(value = values[f.name].orEmpty(), onValueChange = { values[f.name] = it }, placeholder = f.label.ifBlank { "Type here" })
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    CheckRow("Lock the answers in", lockIn, { lockIn = it }, subtitle = if (lockIn) "They show in every viewer and can't be changed by accident" else "The form stays fillable; some viewers won't show the answers")
                    QButton(if (busy) "Saving…" else "Save the filled form", enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            val f = withContext(Dispatchers.IO) { runCatching { PdfEdit.fill(context, source.uri, source.name.substringBeforeLast('.'), values.toMap(), lockIn) }.getOrNull() }
                            busy = false
                            // Say so when it didn't work, rather than a button that seems to do nothing.
                            if (f != null) onDone(f) else android.widget.Toast.makeText(context, "Couldn't save this PDF. It may be locked or damaged.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                }
            }
        }
    }
}

/** Splitting: every page on its own, or a range of pages as one PDF. */
@Composable
fun SplitPdfDialog(pdf: PickedPdf?, pages: Int, onSplit: (each: Boolean, from: Int, to: Int) -> Unit, onDismiss: () -> Unit) {
    if (pdf == null) return
    var each by remember { mutableStateOf(true) }
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf(pages.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        title = { Text("Split “${pdf.name}”", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$pages page${if (pages == 1) "" else "s"}", color = TextMuted, fontSize = 12.5.sp)
                SegmentedBar(listOf(Seg("Every page"), Seg("Some pages")), if (each) 0 else 1, { each = it == 0 })
                if (!each) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pages", color = TextSecondary, fontSize = 13.sp)
                    QField(value = from, onValueChange = { from = it.filter(Char::isDigit).take(4) }, placeholder = "1", modifier = Modifier.width(70.dp))
                    Text("to", color = TextSecondary, fontSize = 13.sp)
                    QField(value = to, onValueChange = { to = it.filter(Char::isDigit).take(4) }, placeholder = "$pages", modifier = Modifier.width(70.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSplit(each, from.toIntOrNull() ?: 1, to.toIntOrNull() ?: pages) }) { Text("Split", color = Accent, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
