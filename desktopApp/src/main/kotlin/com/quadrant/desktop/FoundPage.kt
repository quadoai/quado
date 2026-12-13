package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Found for you: offers Quado read in the connected mail, each added only with a yes (2026-11-29). */
@Composable
fun FoundPage(state: AppState, settings: Settings) {
    val finds by state.content.finds.collectAsState(emptyList())
    val account = remember(state.mailTick) { MailReader.load() }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 32.dp)) {
            PageHead(QIcons.Inbox, "Found for you", if (account == null) "Connect your mail and Quado offers what it finds" else "From ${account.email}" + (if (account.lastCheck > 0) ", read " + com.quadrant.core.time.Dates.relative(account.lastCheck) else "")) {
                if (account != null) Btn("Check now", primary = false) { state.run { val n = withContext(Dispatchers.IO) { MailReader.check(state.content) }; state.mailTick++; state.say(if (n == 0) "Nothing new to offer" else "Found $n") } }
            }
            if (account == null) {
                MailCard(state)
            } else {
                account.lastError.takeIf { it.isNotBlank() }?.let { Text("The last look didn't work: $it", color = Danger, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 10.dp)) }
                FoundList(
                    finds,
                    onAdd = { f -> state.run { if (state.content.acceptFind(f)) state.say(if (f.kind == "event") "On the calendar" else "Added to To sort") else state.roomSpent() } },
                    onDismiss = { f -> state.run { state.content.setFindStatus(f.id, "dismissed") } },
                    empty = "Nothing to offer yet. When mail arrives with an appointment, a booking or a deadline in it, it shows up here for you to add.",
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Connect one mail account (Connections and the empty Found page): address, app password, and the server it guessed. */
@Composable
fun MailCard(state: AppState) {
    val now = remember(state.mailTick) { MailReader.load() }
    var email by remember { mutableStateOf(now?.email.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(now?.host.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1).border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(QIcons.Inbox, null, tint = Accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Your mail", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Quado reads new mail on this computer and offers the appointments, bookings and deadlines it finds. Nothing is added until you say yes, nothing is marked read, and your mail never leaves this computer.", color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Text(if (now != null) "On" else "Off", color = if (now != null) Accent else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(14.dp))
        if (now != null) {
            Text("Reading ${now.email} every few minutes while Quado is open.", color = TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Open Found for you") { state.ws.open(Page(PageKind.FOUND)) }
                Btn("Disconnect", primary = false) { MailReader.forget(); state.mailTick++; state.say("Mail disconnected. Its password is gone from this computer.") }
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(email, { email = it.trim(); if (it.contains('@')) host = MailReader.preset(it.trim()).first }, placeholder = "you@example.com", modifier = Modifier.weight(1f))
            Field(password, { password = it }, placeholder = "App password", secret = true, modifier = Modifier.weight(1f))
        }
        if (email.contains('@')) Text(MailReader.appPasswordHelp(email) + " Your usual password won't work here.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(host, { host = it.trim() }, placeholder = "Mail server (IMAP)", modifier = Modifier.weight(1f))
            Btn(if (busy) "Connecting…" else "Connect", enabled = !busy && email.contains('@') && password.isNotBlank() && host.isNotBlank()) {
                busy = true; note = ""
                val p = MailReader.preset(email)
                val a = MailReader.Account(email, password.replace(" ", ""), host, if (host == p.first) p.second else 993, host == p.first && p.third)
                state.run {
                    val r = withContext(Dispatchers.IO) { MailReader.test(a) }
                    busy = false
                    r.onSuccess { MailReader.save(a); password = ""; state.mailTick++; state.say("Connected. Quado reads new mail from now on.")
                        val n = withContext(Dispatchers.IO) { MailReader.check(state.content) }; state.mailTick++; if (n > 0) state.say("Found $n") }
                        .onFailure { note = "That didn't sign in: ${it.message?.take(140) ?: "no answer"}. Check the app password and the server." }
                }
            }
        }
        if (note.isNotBlank()) Text(note, color = Danger, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
    }
}
