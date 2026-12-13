package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.NoteLinks
import com.quadrant.core.data.Settings
import org.json.JSONObject
import java.io.File
import kotlinx.datetime.LocalDate
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt
import com.quadrant.core.time.*

// The graph view and flashcards went in the cuts (2026-11-27, the user approved them).
/**
 * Connections (7.7.7): Claude on this computer can put things into Quado and read what's there,
 * once the person turns it on. Off by default; what Claude reads goes to Claude, so it says so.
 */
@Composable
fun ConnectPage(state: AppState, settings: Settings) {
    var result by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 40.dp)) {
            PageHead(QIcons.Plug, "Connections", "Let other apps on this computer work with Quado")
            MailCard(state)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(QIcons.Plug, null, tint = Accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Claude", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Ask Claude to add tasks, events and notes to Quado, or to read your notes and plans.", color = TextSecondary, fontSize = 13.sp)
                    }
                    Text(if (settings.claudeLink) "On" else "Off", color = if (settings.claudeLink) Accent else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(14.dp))
                Toggle("Let Claude use Quado", "Only Claude on this computer can reach it, with a secret kept in Quado's own folder. Whatever Claude reads from Quado goes to Claude, under your Claude account's own terms. Quado sends nothing anywhere unless you ask Claude to use it.", settings.claudeLink) { on ->
                    state.run { state.content.editSettings { it.copy(claudeLink = on) } }
                }
                Spacer(Modifier.height(14.dp))
                Text("Set it up", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text("1. Turn on the switch above.\n2. Add Quado to Claude Desktop with the button below.\n3. Quit Claude Desktop fully, then open it again.\n4. Ask Claude something like: put my dentist appointment on Friday at 3pm into Quado.", color = TextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Add Quado to Claude Desktop", enabled = settings.claudeLink) { result = ClaudeLink.addToClaudeDesktop() }
                    Btn("Copy the Claude Code line", primary = false) {
                        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(ClaudeLink.claudeCodeLine()), null)
                        state.say("Copied. Paste it into a terminal.")
                    }
                }
                result?.let { Text(it, color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp)) }
                Spacer(Modifier.height(14.dp))
                Text("What Claude can do in Quado", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                listOf(
                    "Add a task, in a box of the matrix, with a due day, steps and notes",
                    "Put an event on the calendar, once or repeating, with a reminder",
                    "Save a note in Markdown, in a folder, with tags and links",
                    "Add to the end of a note",
                    "Search your notes and read one in full (never a locked note)",
                    "List your open tasks and show what's coming up",
                    "Mark a task done",
                ).forEach { Text("•  $it", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            Spacer(Modifier.height(18.dp))
            BrowserCard(state, settings)
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** Words with `[[Note|shown]]` links shown as just their words. */
fun plainLinks(t: String): String = t.replace(Regex("""\[\[([^\[\]|#\n]+)(?:#[^\[\]|\n]+)?(?:\|([^\[\]\n]+))?]]""")) { it.groupValues[2].ifBlank { it.groupValues[1] } }


/**
 * The browser extension (2026-11-23): Chrome, Edge, Brave, Opera, Vivaldi, Arc and Firefox reach
 * this app through `Quado --native-host` and the same private link as Claude. Off by default.
 */
@Composable
private fun BrowserCard(state: AppState, settings: Settings) {
    var result by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(QIcons.Globe, null, tint = Accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Your browser", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Add to Quado from any page: the toolbar button, a right click on words or a page, and today's plan in the side panel.", color = TextSecondary, fontSize = 13.sp)
            }
            Text(if (settings.browserLink) "On" else "Off", color = if (settings.browserLink) Accent else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(14.dp))
        Toggle("Let the Quado extension use Quado", "Only the Quado extension in your own browsers can reach it, through this app on this computer. Nothing goes to a server: the extension talks to this app and to nothing else.", settings.browserLink) { on ->
            state.run { state.content.editSettings { it.copy(browserLink = on) } }
            if (on) result = BrowserLink.install()
        }
        Spacer(Modifier.height(12.dp))
        Text("1. Add the Quado extension to your browser.\n2. Turn on the switch above. Quado tells each browser on this computer where to find it.\n3. Click the Quado button in the toolbar and type what you need.", color = TextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(12.dp))
        Btn("Set up my browsers again", enabled = settings.browserLink) { result = BrowserLink.install() }
        result?.let { Text(it, color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp)) }
    }
}
