package com.quadrant.app.ui

import com.quadrant.ui.*

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.PdfTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.navigationBarsPadding
import java.io.File

/**
 * A PDF, read inside the app: every page down one scroll, rendered as it comes into view.
 *
 * 7.3.0 (the user: the ⋮ only led to the phone's own viewer, which is where sharing, saving and
 * turning were): a bar along the bottom with Share, Save as and Rotate, right here. Rotate turns
 * every page a quarter at a time; what's shared or saved then is the turned copy. The ⋮ keeps
 * the rest: a note from it, printing, and another app.
 */
@Composable
fun PdfViewer(
    file: File?,
    title: String,
    onClose: () -> Unit,
    onShare: (File) -> Unit,
    onToNote: (File) -> Unit,
    onOpenElsewhere: (File) -> Unit,
    onPrint: (File) -> Unit = {},
    onSaveCopy: (File) -> Unit = {},
) {
    AnimatedVisibility(visible = file != null, enter = fadeIn(), exit = fadeOut()) {
        val f = remember(file) { file } ?: return@AnimatedVisibility
        BackHandler(onBack = onClose)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        // A PDF with a password opens only with it (7.6.7, the user: "do not allow a preview without
        // a password"): nothing of it is drawn until the password opens a private reading copy,
        // which goes when the viewer closes.
        var opened by remember(f) { mutableStateOf<File?>(null) }
        // The password it was opened with, so a turned copy can be locked again before it leaves.
        var openedWith by remember(f) { mutableStateOf<String?>(null) }
        DisposableEffect(f) { onDispose { opened?.delete() } }
        val renderer = remember(f, opened) { runCatching { PdfTools.open(opened ?: f) }.getOrNull() }
        val locked = remember(f) { runCatching { PdfTools.open(f).close(); false }.getOrElse { com.quadrant.app.data.PdfOps.needsPassword(ctx, android.net.Uri.fromFile(f)) } }
        DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
        val widthPx = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp.dp - 24.dp).roundToPx() }
        var turn by remember(f) { mutableStateOf(0) }
        var more by remember(f) { mutableStateOf(false) }
        var working by remember(f) { mutableStateOf(false) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        // The file as it should leave: the turned copy when the pages were turned.
        fun outgoing(then: (File) -> Unit) {
            if (turn == 0) { then(f); return }
            working = true
            scope.launch {
                val made = withContext(Dispatchers.IO) {
                    runCatching {
                        val r = renderer ?: return@runCatching null
                        // A PDF opened with its password is turned from the reading copy and locked
                        // again with the same password, so it never leaves without one.
                        val turned = com.quadrant.app.data.PdfOps.arrange(ctx, android.net.Uri.fromFile(opened ?: f), f.nameWithoutExtension + " turned", (0 until r.pageCount).map { com.quadrant.app.data.PdfOps.PageOut(it, turn) })
                        val pw = openedWith
                        if (pw == null) turned else com.quadrant.app.data.PdfOps.protect(ctx, android.net.Uri.fromFile(turned), f.nameWithoutExtension + " turned", pw).also { turned.delete() }
                    }.getOrNull()
                }
                working = false
                then(made ?: f)
            }
        }
        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
                ) {
                    IconChip(QIcons.ArrowBack, "Back", onClick = onClose)
                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                        Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(renderer?.let { "${it.pageCount} page${if (it.pageCount == 1) "" else "s"}" } ?: if (locked) "Locked with a password" else "Couldn't open this PDF", color = TextMuted, fontSize = 11.5.sp)
                    }
                    Box {
                        IconChip(QIcons.More, "More", onClick = { more = true })
                        QMenu(expanded = more, onDismissRequest = { more = false }) {
                            QMenuItem("Turn into a note", onClick = { more = false; onToNote(f) }, icon = QIcons.Note)
                            QMenuItem("Print", onClick = { more = false; outgoing(onPrint) }, icon = QIcons.Print)
                            QMenuItem("Open in another app", onClick = { more = false; onOpenElsewhere(f) }, icon = QIcons.Upload)
                        }
                    }
                }
                if (renderer == null && locked) {
                    PdfPasswordGate { pw ->
                        val got = withContext(Dispatchers.IO) {
                            runCatching { com.quadrant.app.data.PdfOps.openWithPassword(ctx, android.net.Uri.fromFile(f), pw) }
                        }
                        got.getOrNull()?.let { opened = it; openedWith = pw; true } ?: false
                    }
                } else if (renderer == null) {
                    Text(
                        "This file couldn't be read as a PDF. PDF tools → Repair may be able to rescue it.",
                        color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                }
                if (renderer != null) {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items((0 until renderer.pageCount).toList(), key = { it }) { index ->
                            // Each page is drawn off the main thread as it scrolls into view.
                            val page by produceState<Bitmap?>(null, index) {
                                value = withContext(Dispatchers.IO) { runCatching { PdfTools.render(renderer, index, widthPx) }.getOrNull() }
                            }
                            // Under the same lock the renderer uses: it allows one open page at a time, and a
                            // clash here left pages squashed or stuck on their placeholder. Once drawn,
                            // the bitmap's own shape wins.
                            val measured = remember(index) { runCatching { synchronized(renderer) { renderer.openPage(index).use { it.width.toFloat() / it.height } } }.getOrDefault(0.707f) }
                            val shown = remember(page, turn) {
                                page?.let { b -> if (turn == 0) b else runCatching { Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn.toFloat()) }, true) }.getOrDefault(b) }
                            }
                            val ratio = shown?.let { it.width.toFloat() / it.height } ?: if (turn % 180 == 0) measured else 1f / measured
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(6.dp)).background(Color.White)
                                    .border(1.dp, BorderColor, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                shown?.let { Image(it.asImageBitmap(), contentDescription = "Page ${index + 1}", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxSize()) }
                                    ?: Text("Page ${index + 1}", color = Color.Gray, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            // Share, save and turn, without leaving the app.
            if (renderer != null || locked) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)
                    .shadow(16.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp)).background(Surface1)
                    .border(1.dp, BorderColor, RoundedCornerShape(999.dp)).padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                ViewerAction(QIcons.Upload, if (working) "Turning…" else "Share", enabled = !working) { outgoing(onShare) }
                ViewerAction(QIcons.Download, "Save as", enabled = !working) { outgoing(onSaveCopy) }
                if (renderer != null) ViewerAction(QIcons.Rotate, if (turn == 0) "Rotate" else "${turn}°", enabled = !working, lit = turn != 0) { turn = (turn + 90) % 360 }
            }
        }
    }
}

/** One labelled action in the viewer's bottom bar. */
@Composable
private fun ViewerAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, lit: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (lit) Accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (lit) Accent else TextPrimary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (enabled) TextPrimary else TextMuted, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
}

/** A locked PDF's door: its password, then Open (7.6.7). [tryOpen] says whether it was right. */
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
    ArrivalScope(Unit) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(56.dp).arrive().background(Accent.copy(alpha = 0.14f), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(QIcons.Lock, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("This PDF has a password", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.arrive())
            Spacer(Modifier.height(4.dp))
            Text("Type it to read the pages. Nothing is shown without it.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.arrive())
            Spacer(Modifier.height(16.dp))
            QField(
                pw, { pw = it; wrong = false }, "Password", modifier = Modifier.fillMaxWidth(), fontSize = 15, minHeight = 46,
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoFocus = true, onSubmit = { go() },
            )
            if (wrong) Text("That isn't the password.", color = Danger, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            QButton(if (trying) "Opening…" else "Open", onClick = { go() }, primary = pw.isNotBlank() && !trying, modifier = Modifier.fillMaxWidth())
        }
    }
}
