package com.quadrant.app.widget

import com.quadrant.ui.*
import com.quadrant.ui.BottomSheet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.quadrant.app.data.Repository
import com.quadrant.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Opened from the notes widget: jot a note without opening the app. */
class QuickNoteActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        val io = CoroutineScope(Dispatchers.IO)

        setContent {
            OverlayTheme(repo) {
                var title by remember { mutableStateOf("") }
                var body by remember { mutableStateOf("") }

                fun save() {
                    if (title.isBlank() && body.isBlank()) { finish(); return }
                    saveOrRefuse(
                        this@QuickNoteActivity, repo, isNew = true,
                        feedback = setOf(Widgets.NOTES) to "Saved \u201c${title.trim().ifBlank { body.trim().lineSequence().first() }.take(40)}\u201d",
                    ) { repo.addNote(title.trim(), body.trim()) }
                }

                Box(Modifier.fillMaxSize()) {
                    BottomSheet(visible = true, onDismiss = { finish() }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("New note", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            IconChip(QIcons.Close, "Close", onClick = { finish() })
                        }
                        Spacer(Modifier.height(16.dp))
                        QField(title, { title = it }, "Title", fontSize = 16, minHeight = 50, imeAction = ImeAction.Next, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        QField(body, { body = it }, "Write something…", singleLine = false, minHeight = 140, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Spacer(Modifier.weight(1f))
                            QButton("Cancel", onClick = { finish() }, primary = false)
                            QButton("Save", onClick = { save() }, enabled = title.isNotBlank() || body.isNotBlank())
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}
