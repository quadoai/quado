package com.quadrant.app

import com.quadrant.ui.*

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.Repository
import com.quadrant.ui.BottomSheet
import com.quadrant.ui.ChoiceChip
import com.quadrant.ui.SegmentedBar
import com.quadrant.ui.Seg
import com.quadrant.ui.IconChip
import com.quadrant.ui.QButton
import com.quadrant.ui.QField
import com.quadrant.ui.QIcons
import com.quadrant.ui.TextMuted
import com.quadrant.ui.TextSecondary
import com.quadrant.app.widget.OverlayTheme
import com.quadrant.core.data.Importers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Text shared to Quado from any app — a list from another notes app, a message, a page of a
 * website — saved as a note, or as tasks (one per line, read the way Quado reads a request).
 * A sheet over whatever app it came from; the app itself never has to open.
 */
class ShareInActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val text = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().trim() // rich text arrives as a CharSequence
        val subject = intent?.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().trim()
        if (text.isBlank()) { Toast.makeText(this, "Nothing to save", Toast.LENGTH_SHORT).show(); finish(); return }
        val repo = Repository(applicationContext)
        val io = CoroutineScope(Dispatchers.IO)
        // A short first line is the title; the rest is the body.
        val asNote = Importers.noteFromText(if (subject.isNotBlank()) "$subject\n$text" else text, "Shared note")
        val lines = text.lines().filter { it.isNotBlank() }
        // An email (7.2.0): the to dos it asks for, read the way Quado reads one pasted in.
        val whole = if (subject.isNotBlank() && !text.contains("Subject:", ignoreCase = true)) "Subject: $subject\n$text" else text
        val isEmail = com.quadrant.core.assist.ActionItems.looksLikeEmail(whole)
        val todos = if (isEmail) com.quadrant.core.assist.ActionItems.find(whole) else emptyList()

        setContent {
            OverlayTheme(repo) {
                // 0 a note, 1 a task a line, 2 the to dos an email asks for.
                var mode by remember { mutableStateOf(if (todos.isNotEmpty()) 2 else 0) }
                val asTasks = mode != 0
                var skip by remember { mutableStateOf(emptySet<Int>()) }
                var title by remember { mutableStateOf(asNote?.title.orEmpty()) }
                var body by remember { mutableStateOf(asNote?.body ?: text) }
                val tasks = remember(mode, skip) { when (mode) { 1 -> Importers.tasksFromLines(lines); 2 -> todos.filterIndexed { i, _ -> i !in skip }; else -> emptyList() } }

                fun save() {
                    io.launch {
                        val message = if (asTasks) {
                            val n = repo.addTasks(tasks)
                            if (n == 0) "No room for more this week" else "$n task${if (n == 1) "" else "s"} added to Quado"
                        } else {
                            if (repo.addNote(title.trim(), body.trim()).isBlank()) "No room for more this week" else "Saved to Quado's notes"
                        }
                        withContext(Dispatchers.Main) { Toast.makeText(this@ShareInActivity, message, Toast.LENGTH_SHORT).show(); finish() }
                    }
                }

                Box(Modifier.fillMaxSize()) {
                    BottomSheet(visible = true, onDismiss = { finish() }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("INTO QUADO", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Text("Save what was shared", style = MaterialTheme.typography.titleLarge)
                            }
                            IconChip(QIcons.Close, "Close", onClick = { finish() })
                        }
                        Spacer(Modifier.height(12.dp))
                        val ways = listOfNotNull(2.takeIf { todos.isNotEmpty() }, 0, 1)
                        SegmentedBar(
                            ways.map { m -> Seg(when (m) { 2 -> "To dos (${todos.size})"; 0 -> "As a note"; else -> "Tasks (${lines.size})" }) },
                            ways.indexOf(mode), { mode = ways[it] },
                        )
                        Spacer(Modifier.height(12.dp))
                        if (!asTasks) {
                            QField(title, { title = it }, "Title", fontSize = 16, minHeight = 50, imeAction = ImeAction.Next, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                            QField(body, { body = it }, "The note", singleLine = false, minHeight = 160, modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp))
                        } else if (mode == 2) {
                            Text("What the email asks of you. Tap any you don't want.", color = TextMuted, fontSize = 12.5.sp)
                            Spacer(Modifier.height(8.dp))
                            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                                todos.forEachIndexed { i, t ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().clickable { skip = if (i in skip) skip - i else skip + i }.padding(vertical = 5.dp),
                                    ) {
                                        com.quadrant.ui.RoundCheck(i !in skip, com.quadrant.ui.Accent, onToggle = { skip = if (i in skip) skip - i else skip + i }, size = 20)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(t.text, color = if (i in skip) TextMuted else com.quadrant.ui.TextPrimary, fontSize = 14.sp)
                                            val due = listOfNotNull(t.dueDate.takeIf { it.isNotBlank() }?.let { "Due " + com.quadrant.core.time.Dates.prettyIso(it) }, t.deadline.takeIf { it.isNotBlank() && it != t.dueDate }?.let { "deadline " + com.quadrant.core.time.Dates.prettyIso(it) })
                                            if (due.isNotEmpty()) Text(due.joinToString(" · "), color = TextMuted, fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            Text("Each line becomes a task in the matrix. Days, times and \"urgent\" are read as usual.", color = TextMuted, fontSize = 12.5.sp)
                            Spacer(Modifier.height(8.dp))
                            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                                tasks.forEach { t -> Text("•  ${t.text}", color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 3.dp)) }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Spacer(Modifier.weight(1f))
                            QButton("Cancel", onClick = { finish() }, primary = false)
                            QButton(if (asTasks) "Add ${tasks.size}" else "Save note", onClick = { save() }, enabled = if (asTasks) tasks.isNotEmpty() else (title.isNotBlank() || body.isNotBlank()))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}
