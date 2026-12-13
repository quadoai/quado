package com.quadrant.app.widget

import com.quadrant.ui.*
import com.quadrant.ui.BottomSheet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.MainActivity
import com.quadrant.app.data.Repository
import com.quadrant.app.ui.*
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Plan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick scan (7.5.0, the user: "add a quick scan tile, widget and function"): the camera opens
 * at once, the page is found and straightened by the app's own scanner ([ScanScreen]). Since 7.5.7
 * it is a session: one document after another, then each becomes a searchable PDF in Files, or
 * all of them one, as the person chooses. The app itself never opens; the sheet says where the
 * PDFs went and offers more.
 *
 * Opened from its tile, its widget and the icon's long press. Scanning is part of Plus, so on
 * Free the sheet says so and "See plans" opens the app's own plan card.
 */
class QuickScanActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)

        setContent {
            OverlayTheme(repo) { settings ->
                val allowed = com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(Feature.SCAN)
                val scope = rememberCoroutineScope()
                // One session at a time: a new job is a new run of the camera.
                var job by remember { mutableStateOf(if (allowed) ScanJob(null, session = true) else null) }
                var busy by remember { mutableStateOf<String?>(null) }
                // What was saved last: each PDF's name and pages, for the sheet that follows.
                var saved by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
                var failed by remember { mutableStateOf(false) }

                Box(Modifier.fillMaxSize()) {
                    if (!allowed) {
                        BottomSheet(visible = true, onDismiss = { finish() }) {
                            ToolHeader("Quick scan", "Comes with ${Plan.firstWith(Feature.SCAN).label}", onClose = { finish() }, icon = QIcons.Scanner)
                            Text(
                                "Scanning comes with ${Plan.firstWith(Feature.SCAN).label}: pages straightened, cleaned and made searchable, all on this phone.",
                                color = TextSecondary, fontSize = 13.5.sp,
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                QButton("Not now", onClick = { finish() }, primary = false, modifier = Modifier.weight(1f))
                                QButton("See plans", onClick = {
                                    startActivity(Intent(this@QuickScanActivity, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        .putExtra(MainActivity.EXTRA_SCAN, true))
                                    finish()
                                }, modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        return@Box
                    }

                    // Done (or the camera put away): where it went, and another session.
                    BottomSheet(visible = job == null, onDismiss = { if (busy == null) finish() }) {
                        // Not while the PDFs are being made: leaving then would lose the scans (review, 7.5.1).
                        ToolHeader(
                            "Quick scan",
                            when { busy != null -> "Making your PDFs"; saved.size > 1 -> "${saved.size} PDFs saved"; saved.isNotEmpty() -> "Saved to Files"; failed -> "Not saved"; else -> "Nothing scanned" },
                            onClose = { if (busy == null) finish() },
                            icon = QIcons.Scanner,
                        )
                        when {
                            busy != null -> BusyCard(busy.orEmpty(), Modifier.fillMaxWidth())
                            saved.size == 1 -> saved.first().let { (name, pages) ->
                                Text("“$name”, $pages page${if (pages == 1) "" else "s"}, is in Notes under Files.", color = TextSecondary, fontSize = 13.5.sp)
                            }
                            saved.size > 1 -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("They're in Notes under Files.", color = TextSecondary, fontSize = 13.5.sp)
                                saved.forEach { (name, pages) ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 9.dp),
                                    ) {
                                        Icon(QIcons.Pdf, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(name, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text("$pages page${if (pages == 1) "" else "s"}", color = TextMuted, fontSize = 12.sp)
                                    }
                                }
                            }
                            failed -> Text("That scan couldn't be saved. Try it again.", color = Danger, fontSize = 13.5.sp)
                            else -> Text("Nothing was scanned.", color = TextSecondary, fontSize = 13.5.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        QButton("Scan more", onClick = { saved = emptyList(); failed = false; job = ScanJob(null, session = true) }, enabled = busy == null, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (saved.isNotEmpty() && busy == null) {
                                QButton("Show in Quado", onClick = {
                                    startActivity(Intent(this@QuickScanActivity, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        .putExtra(MainActivity.EXTRA_TAB, 2))
                                    finish()
                                }, primary = false, modifier = Modifier.weight(1f))
                            }
                            QButton("Done", onClick = { finish() }, primary = false, enabled = busy == null, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    ScanScreen(
                        job,
                        onClose = { job = null },
                        onDone = { _, docs ->
                            job = null
                            scope.launch {
                                val reading = docs.any { it.searchable }
                                val ctx = applicationContext
                                val kept = mutableListOf<Pair<String, Int>>()
                                docs.forEachIndexed { i, d ->
                                    val which = if (docs.size > 1) "PDF ${i + 1} of ${docs.size}" else "the PDF"
                                    busy = "Making $which" + if (reading) " and reading its words…" else "…"
                                    val stored = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val pdf = com.quadrant.app.data.PdfOps.scansToPdf(ctx, d.pages, d.name, d.searchable)
                                            com.quadrant.app.data.Attachments.importFile(ctx, Uri.fromFile(pdf), pdf.name, "")
                                        }.onFailure { android.util.Log.w("QuickScan", "scan failed", it) }.getOrNull()
                                    }
                                    if (stored != null) { repo.addFile(stored); kept += d.name to d.pages.size }
                                }
                                if (kept.isNotEmpty()) {
                                    com.quadrant.app.Sfx.play(com.quadrant.ui.Sound.DONE)
                                    saved = kept
                                    WidgetFeedback.post(ctx, Widgets.SCAN, if (kept.size > 1) "Saved ${kept.size} PDFs" else "Saved “${kept.first().first.take(40)}”")
                                    launch(Dispatchers.Default) { refreshWidgets(ctx, setOf(Widgets.SCAN)) }
                                }
                                failed = kept.size < docs.size
                                busy = null
                            }
                        },
                    )
                }
            }
        }
    }
}

