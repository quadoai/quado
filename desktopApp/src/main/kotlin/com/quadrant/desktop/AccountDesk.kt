package com.quadrant.desktop

import com.quadrant.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.account.Account
import com.quadrant.core.account.AccountClient
import com.quadrant.core.account.Link
import com.quadrant.core.data.Plan
import com.quadrant.core.sync.Identity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Quado accounts on the computer (7.9). The plan follows the account: a check in when the app
 * starts and every few hours, quickly after a checkout is opened, a key typed or an account joined.
 */
object AccountDesk {
    private var claimTried = false

    // Privacy: a computer that never bought, typed a key, linked or restored never talks to the
    // server at all. The first of those turns this on, and it stays on (it is not a setting).
    private val prefs = java.util.prefs.Preferences.userRoot().node("quado/account")
    fun mark() = runCatching { prefs.putBoolean("talks", true); prefs.flush() }.let { }
    fun talks(s: com.quadrant.core.data.Settings): Boolean =
        s.licenceKey.isNotBlank() || runCatching { prefs.getBoolean("talks", false) }.getOrDefault(false)

    /** Runs for the life of the window. */
    @Composable
    fun CheckIns(state: AppState) {
        LaunchedEffect(state.accountPoke) {
            delay(if (state.accountPoke == 0) 4_000 else 300)
            val until = System.currentTimeMillis() + if (state.accountFast) 6 * 60_000 else 0
            while (isActive) {
                checkInOnce(state)
                if (System.currentTimeMillis() < until) delay(5_000) else { state.accountFast = false; delay(4 * 3_600_000L) }
            }
        }
    }

    private suspend fun checkInOnce(state: AppState) {
        // A typed key needs an account to be confirmed for (7.21.2): one without codes gets its passcode now.
        state.content.settingsNow().let { s0 ->
            if (Account.id(s0) == null && Account.claimable(s0.licenceKey)) state.content.editSettings { it.copy(lanCode = it.lanCode.ifBlank { com.quadrant.core.sync.Identity.newPasscode() }, userId = it.userId.ifBlank { com.quadrant.core.sync.Identity.newUserId() }) }
        }
        val s = state.content.settingsNow()
        if (Account.id(s) == null || !talks(s)) return
        val tryClaim = !claimTried
        val before = s.licenceKey.trim()
        val out = withContext(Dispatchers.IO) { AccountClient.refresh(s, tryClaim) }
        if (tryClaim) claimTried = true
        out.key?.let { k -> state.content.editSettings { cur -> if (cur.licenceKey.trim() == before) cur.copy(licenceKey = k) else cur } }
        if (out.verified != null || out.pending != null) state.content.editSettings { it.copy(keyVerified = out.verified ?: it.keyVerified, pendingKey = out.pending ?: it.pendingKey) }
        // Offline, a paid key never confirmed for this computer works only in its first week (7.21.2); then it is set
        // aside, and comes back by itself the first time the server can be reached.
        val now = state.content.settingsNow()
        if (out.offline && Account.needsOnlineCheck(now.licenceKey, now.keyVerified, com.quadrant.core.time.Dates.today().toEpochDays().toLong())) {
            state.content.editSettings { it.copy(pendingKey = it.licenceKey.trim(), licenceKey = "") }
            state.say("Your key needs one check online. Connect to the internet and your plan comes back by itself.")
        }
        // Unlinked by the owner: a fresh account of its own, sync off; everything on this computer stays.
        if (out.unlinked) state.content.editSettings {
            it.copy(userId = com.quadrant.core.sync.Identity.newUserId(), lanCode = com.quadrant.core.sync.Identity.newPasscode(), lanPin = "",
                syncEnabled = false, lanEnabled = false, lanTrusted = emptySet())
        }
        out.message?.let { state.say(it) }
    }

    /**
     * Linking means syncing (2026-11-28, the user: "both are linked, I pressed link everything and yet
     * nothing linked"): both sides switch sync on through Quado and run a round at once. A computer
     * that syncs through its own server keeps it.
     */
    suspend fun syncOn(state: AppState) {
        state.content.editSettings { it.copy(syncEnabled = true, syncCloud = it.syncCloud || it.syncUrl.isBlank()) }
        state.syncNow(state.content.settingsNow())
    }

    /** A key was typed: offer it to the account at the next check in, which is now. */
    fun keyTyped(state: AppState) { mark(); claimTried = false; state.accountPoke++ }

    /** Joins another device's account, bringing this one's plan along ([AccountClient.carryPlan]). */
    suspend fun join(state: AppState, userId: String, passcode: String, name: String = "", forgetTrusted: Boolean = true, pin: String = "") {
        val old = state.content.settingsNow()
        val joined = old.copy(userId = userId, lanCode = passcode, lanPin = pin.trim())
        // A computer unlinked once comes back with this link (2026-11-28). Cleared before the new codes
        // are kept, so no check in can see the old unlink in between; and if it can't be cleared, the
        // link doesn't half happen.
        if (withContext(Dispatchers.IO) { AccountClient.relinkSurely(joined) }.isFailure) {
            state.say("The link didn't finish: Quado's server couldn't be reached. Check the internet and link again.")
            return
        }
        // Sync waits for the Transfer choice (what this computer brings in); closing it switches sync on.
        state.content.editSettings { it.copy(userId = userId, lanCode = passcode, lanPin = pin.trim(), syncEnabled = false, userName = it.userName.ifBlank { name }, lanTrusted = if (forgetTrusted) emptySet() else it.lanTrusted) }
        val moved = withContext(Dispatchers.IO) { AccountClient.carryPlan(old, state.content.settingsNow()) }
        if (moved.isFailure) state.say("Your plan couldn't move to this account yet. Use Restore a purchase if it doesn't come back.")
        keyTyped(state)
        state.transferOpen = true
    }

    /** 14 days of Ultra, one click, no card: the pass arrives with the next check in. */
    fun startTrial(state: AppState) {
        mark()
        state.run {
            if (Account.id(state.content.settingsNow()) == null) state.content.editSettings { it.copy(lanCode = com.quadrant.core.sync.Identity.newPasscode(), userId = it.userId.ifBlank { com.quadrant.core.sync.Identity.newUserId() }) }
            val r = withContext(Dispatchers.IO) { AccountClient.trial(state.content.settingsNow(), machineId()) }
            state.say(when (r.getOrNull()) {
                "started" -> { claimTried = false; state.accountPoke++; "Ultra is yours for 14 days. No card, nothing to cancel." }
                "paid" -> "You already have a plan."
                null -> "The trial didn't start. Check the internet and try again."
                else -> "This account or computer has had its free trial."
            })
        }
    }

    fun buy(state: AppState, plan: Plan, term: String) {
        mark()
        state.run {
            val s = state.content.settingsNow()
            val url = withContext(Dispatchers.IO) { AccountClient.checkout(s, plan.name.lowercase(), term) }
            url.onSuccess { u ->
                runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(u)) }.onFailure { state.say("No browser to open the checkout with") }
                state.accountFast = true; state.accountPoke++
            }.onFailure { state.say("The checkout didn't open. Check the internet and try again") }
        }
    }

    /**
     * Deletes the account on the server (7.20.1), then this computer gets fresh codes with sync off and
     * stops talking to the server until it buys, links or restores again. Everything on it stays.
     */
    fun deleteAccount(state: AppState) {
        state.run {
            val s = state.content.settingsNow()
            if (withContext(Dispatchers.IO) { AccountClient.deleteAccount(s) }.isFailure) { state.say(com.quadrant.core.sync.SyncWords.DELETE_FAILED); return@run }
            state.content.editSettings {
                it.copy(userId = com.quadrant.core.sync.Identity.newUserId(), lanCode = com.quadrant.core.sync.Identity.newPasscode(), lanPin = "",
                    syncEnabled = false, licenceKey = if (Account.isLease(it.licenceKey)) "" else it.licenceKey)
            }
            runCatching { prefs.putBoolean("talks", false); prefs.flush() }
            claimTried = false; state.accountPoke++
            state.say(com.quadrant.core.sync.SyncWords.DELETE_DONE)
        }
    }

    /** After a new passcode: what was paid for moves to the new account hash. */
    fun rekey(state: AppState, old: com.quadrant.core.data.Settings, new: com.quadrant.core.data.Settings) {
        if (!talks(old)) return
        state.run {
            val r = withContext(Dispatchers.IO) { AccountClient.rekey(old, new) }
            if (r.isFailure && Keys.planOf(old.licenceKey) != Plan.FREE) state.say("Your plan couldn't move to the new passcode yet. It will try again; or use Restore a purchase")
            state.accountPoke++
        }
    }
}

private typealias Keys = com.quadrant.core.licence.Keys

/** Monthly and yearly, side by side: each opens the checkout for this account. Ultra on Free also offers the trial. */
@Composable
fun BuyButtons(state: AppState, plan: Plan, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("${plan.label} monthly · $${plan.webMonthlyCents / 100}", modifier = Modifier.weight(1f)) { AccountDesk.buy(state, plan, "month") }
            Btn("Yearly · $${plan.webYearlyCents / 100}", primary = false, modifier = Modifier.weight(1f)) { AccountDesk.buy(state, plan, "year") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val key by state.content.settings.collectAsState(null)
            if (plan == Plan.ULTRA && com.quadrant.core.licence.Keys.planOf(key?.licenceKey.orEmpty()) == Plan.FREE)
                Chip("Try Ultra free for ${Plan.TRIAL_DAYS} days") { AccountDesk.startTrial(state) }
            Chip("Student? ${Plan.STUDENT_PERCENT}% off a year") { state.studentOpen = true }
        }
    }
}

/** Right after joining: what this computer brings in, and what happens to what it already holds. */
@Composable
fun TransferOverlay(state: AppState, onClose: () -> Unit) {
    val T = com.quadrant.core.sync.Transfer
    var mode by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf(T.KINDS.map { it.first }.toSet()) }
    var keepHere by remember { mutableStateOf(false) }
    Overlay(onClose, width = 480) {
        Column {
            OverlayHeader(T.TITLE, onClose, eyebrow = "Quado account")
            Spacer(Modifier.height(10.dp))
            listOf(Triple(0, T.EVERYTHING, T.EVERYTHING_LINE), Triple(1, T.CHOOSE, T.CHOOSE_LINE), Triple(2, T.FRESH, T.FRESH_LINE)).forEach { (m, title, line) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Chip(title, selected = mode == m) { mode = m }
                    Spacer(Modifier.width(10.dp))
                    Text(line, color = TextMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
            }
            if (mode == 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T.KINDS.forEach { (k, label) -> Chip(label, selected = k in picked) { picked = if (k in picked) picked - k else picked + k } }
            }
            Spacer(Modifier.height(10.dp))
            Text(T.HERE_TITLE, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(T.HERE_JOIN, selected = !keepHere) { keepHere = false }
                Chip(T.HERE_KEEP, selected = keepHere) { keepHere = true }
            }
            Spacer(Modifier.height(14.dp))
            Btn("Done", enabled = mode != 1 || picked.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                state.run {
                    val c = state.content
                    if (keepHere) c.keepLocal((c.allTasksNow().map { it.id } + c.allEventsNow().map { it.id } + c.allNotesNow().map { it.id } + c.allHabitsNow().map { it.id }).toSet())
                    c.editSettings { it.copy(syncKinds = if (mode == 1) T.kinds(picked) else "", syncSince = if (mode == 2) com.quadrant.core.time.nowMillis() else 0L) }
                    onClose()
                }
            }
        }
    }
}

/** Settings, Sync, Linked devices (2026-11-28): every device on the account, and Unlink. */
@Composable
fun LinkedDevicesOverlay(state: AppState, onClose: () -> Unit) {
    var list by remember { mutableStateOf<List<AccountClient.LinkedDevice>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        val s = state.content.settingsNow()
        withContext(Dispatchers.IO) { AccountClient.devices(s) }.onSuccess { list = it }.onFailure { note = "The list didn't load. Check the internet and try again." }
    }
    Overlay(onClose, width = 480) {
        Column {
            OverlayHeader("Linked devices", onClose, eyebrow = "Quado account")
            Spacer(Modifier.height(8.dp))
            Text("Every phone and computer on your account. Names are sealed on your devices, so only they can read them.", color = TextMuted, fontSize = 12.5.sp)
            Spacer(Modifier.height(12.dp))
            val l = list
            when {
                l == null && note == null -> Text("Loading…", color = TextMuted, fontSize = 12.5.sp)
                l != null && l.isEmpty() -> Text("No devices yet. They show up after their first check in.", color = TextMuted, fontSize = 12.5.sp)
                l != null -> l.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name + if (d.mine) " (this computer)" else "", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Text("Last seen " + com.quadrant.core.time.Dates.prettyIso(kotlinx.datetime.LocalDate.fromEpochDays(d.lastDay).toString()), color = TextMuted, fontSize = 11.5.sp)
                        }
                        if (!d.mine) Chip("Unlink") {
                            state.ask(ConfirmSpec("Unlink ${d.name}?", "It stops getting your plan and syncing. To lock it out completely, make a new passcode afterwards and link your other devices again.", "Unlink") {
                                state.run {
                                    val s = state.content.settingsNow()
                                    withContext(Dispatchers.IO) { AccountClient.unlink(s, d.id) }
                                        .onSuccess { state.say("${d.name} is unlinked."); tick++ }
                                        .onFailure { state.say("That didn't go through. Check the internet and try again.") }
                                }
                            })
                        }
                    }
                }
            }
            note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.sp) }
        }
    }
}

/** Students: a code to a school address, then 40% off a year of Plus or Ultra for a year. */
@Composable
fun StudentOverlay(state: AppState, onClose: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Overlay(onClose, width = 440) {
        Column {
            OverlayHeader("${Plan.STUDENT_PERCENT}% off for students", onClose, eyebrow = "Quado account")
            Spacer(Modifier.height(10.dp))
            Text("Type your school email. A six digit code arrives there, and a year of Plus or Ultra is ${Plan.STUDENT_PERCENT}% off. We don't keep the address.", color = TextMuted, fontSize = 12.5.sp)
            Spacer(Modifier.height(12.dp))
            Field(email, { email = it.trim(); note = null }, placeholder = "you@school.edu", modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            if (!sent) Btn("Send the code", enabled = "@" in email, modifier = Modifier.fillMaxWidth()) {
                state.run {
                    if (Account.id(state.content.settingsNow()) == null) state.content.editSettings { it.copy(lanCode = com.quadrant.core.sync.Identity.newPasscode(), userId = it.userId.ifBlank { com.quadrant.core.sync.Identity.newUserId() }) }
                    note = when (withContext(Dispatchers.IO) { AccountClient.studentStart(email) }.getOrNull()) {
                        "sent" -> { sent = true; null }
                        "school" -> "That doesn't look like a school address. Write to ask@quadoai.com with proof you're a student and we'll set it up."
                        "busy" -> "Lots of people are asking right now. Try again in a minute."
                        else -> "That didn't send. Check the internet and try again."
                    }
                }
            } else {
                Field(code, { code = it.filter(Char::isDigit).take(6); note = null }, placeholder = "Six digit code", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Btn("Confirm", enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) {
                    state.run {
                        withContext(Dispatchers.IO) { AccountClient.studentConfirm(state.content.settingsNow(), email, code) }
                            .onSuccess { state.say("You're verified. Pick a yearly plan and the student price is applied."); onClose() }
                            .onFailure { note = it.message?.replaceFirstChar(Char::uppercase) ?: "That didn't work." }
                    }
                }
            }
            note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.sp) }
        }
    }
}

/** A QR code drawn in the app's ink on its paper. */
@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier) {
    val matrix = remember(text) {
        com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0,
            mapOf(com.google.zxing.EncodeHintType.MARGIN to 0, com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M))
    }
    Box(modifier.size(size + 24.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
        Canvas(Modifier.size(size)) {
            val cell = this.size.width / matrix.width
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) drawRect(Color(0xFF0A2021), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

/**
 * Linking by QR. [gives] true: this computer is on the account and a new phone joins it (the phone
 * opens the code with its camera, says hello, the person allows it here). False: this computer
 * joins the account of a phone that opens the code.
 */
@Composable
fun LinkOverlay(state: AppState, gives: Boolean, onClose: () -> Unit) {
    val session = remember { Link.start(gives) }
    val shown = remember { Link.Shown(session) }
    var hello by remember { mutableStateOf<Pair<String, String>?>(null) }
    var got by remember { mutableStateOf<Link.Payload?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var expired by remember { mutableStateOf(false) }
    LaunchedEffect(session) {
        val end = System.currentTimeMillis() + 14 * 60_000
        while (isActive && System.currentTimeMillis() < end && done == null) {
            delay(1_500)
            if (gives && hello == null) {
                withContext(Dispatchers.IO) { AccountClient.linkGet(session.channel, "hello").getOrNull() }?.let { box -> shown.hello(box)?.let { hello = it } }
            } else if (!gives && got == null) {
                withContext(Dispatchers.IO) { AccountClient.linkGet(session.channel, "box").getOrNull() }?.let { box ->
                    got = shown.receive(box) ?: run { done = "That didn't open. Make a new code and try again."; null }
                }
            }
        }
        if (done == null && System.currentTimeMillis() >= end) expired = true
    }
    Overlay(onClose, width = 460) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            OverlayHeader(if (gives) "Link a phone or tablet" else "Join your account from your phone", onClose, eyebrow = "Quado account")
            Spacer(Modifier.height(14.dp))
            when {
                done != null -> Text(done!!, color = TextPrimary, fontSize = 14.sp, textAlign = TextAlign.Center)
                expired -> Text("This code ran out. Close this and make a new one.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                gives && hello != null -> {
                    val (name, check) = hello!!
                    Text("$name wants to join your account", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("Allow it only if it shows the same code:", color = TextMuted, fontSize = 12.5.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(check, color = Accent, fontSize = 34.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("Not mine", primary = false) { onClose() }
                        Btn("Allow") {
                            state.run {
                                val s = state.content.settingsNow()
                                val box = shown.give(Link.Payload(s.userId, s.lanCode, s.userName, s.lanPin))
                                val ok = withContext(Dispatchers.IO) { AccountClient.linkPost(session.channel, "box", box) }.getOrNull() == true
                                if (ok) { AccountDesk.keyTyped(state); AccountDesk.syncOn(state) }
                                done = if (ok) "$name is on your account. Sync is on, so everything shows up there in a moment." else "That didn't send. Check the internet and make a new code."
                            }
                        }
                    }
                }
                !gives && got != null -> {
                    val p = got!!
                    Text("Join the account from your phone?", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("This computer takes its plan and syncs with it. What's here stays and joins in.", color = TextMuted, fontSize = 12.5.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("Cancel", primary = false) { onClose() }
                        Btn("Join") {
                            state.run {
                                AccountDesk.join(state, p.userId, p.passcode, p.name, pin = p.pin)
                                done = "Joined. Pick what this computer brings in and it syncs at once."
                            }
                        }
                    }
                }
                else -> {
                    QrCode(session.url, 220.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (gives) "On the new phone, install Quado, then point its camera at this code and tap the link."
                        else "On your phone, open the camera, point it at this code and tap the link. Quado opens there and asks you to allow it.",
                        color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("The code holds no secret: your account travels sealed, and only to the device that opens it.", color = TextMuted, fontSize = 11.5.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Every device lost: the email on the receipt brings the plan back to this account. */
@Composable
fun RestoreOverlay(state: AppState, onClose: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Overlay(onClose, width = 440) {
        Column {
            OverlayHeader("Restore a purchase", onClose, eyebrow = "Quado account")
            Spacer(Modifier.height(10.dp))
            Text("Type the email on your receipt. If it bought Quado, a six digit code arrives there. We look the email up at the payment company and don't keep it.", color = TextMuted, fontSize = 12.5.sp)
            Spacer(Modifier.height(12.dp))
            Field(email, { email = it.trim(); note = null }, placeholder = "you@example.com", modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            if (!sent) Btn("Send the code", enabled = "@" in email, modifier = Modifier.fillMaxWidth()) {
                state.run {
                    val r = withContext(Dispatchers.IO) { AccountClient.restore(email) }
                    if (r.isSuccess) sent = true else note = "That didn't send. Check the internet and try again."
                }
            } else {
                Field(code, { code = it.filter(Char::isDigit).take(6); note = null }, placeholder = "Six digit code", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Btn("Restore", enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) {
                    state.run {
                        val s = state.content.settingsNow()
                        val r = withContext(Dispatchers.IO) { AccountClient.restoreConfirm(s, email, code) }
                        r.onSuccess { n ->
                            if (n > 0) { AccountDesk.mark(); state.accountPoke++; state.say("Your plan is back"); onClose() } else note = "No running plan was found for that email."
                        }.onFailure { note = it.message?.replaceFirstChar(Char::uppercase) ?: "That didn't work." }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("No email? Look in spam. It comes from keys@quadoai.com.", color = TextMuted, fontSize = 11.5.sp)
            }
            note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.sp) }
        }
    }
}

/**
 * This computer's own id, kept across reinstalls (7.21.2), so a free trial can't restart by wiping the app: Linux's
 * machine id, Windows' MachineGuid, the Mac's hardware UUID. Only ever sent hashed ([Account.trialDevice]).
 */
internal fun machineId(): String? = runCatching {
    val os = System.getProperty("os.name").orEmpty()
    when {
        os.startsWith("Windows") -> ProcessBuilder("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid").redirectErrorStream(true).start()
            .inputStream.bufferedReader().readText().lineSequence().firstOrNull { "MachineGuid" in it }?.trim()?.split(Regex("\\s+"))?.lastOrNull()
        os.startsWith("Mac") -> ProcessBuilder("ioreg", "-rd1", "-c", "IOPlatformExpertDevice").redirectErrorStream(true).start()
            .inputStream.bufferedReader().readText().lineSequence().firstOrNull { "IOPlatformUUID" in it }?.substringAfter("= ")?.trim('"', ' ')
        else -> listOf("/etc/machine-id", "/var/lib/dbus/machine-id").map { java.io.File(it) }.firstOrNull { it.canRead() }?.readText()?.trim()
    }
}.getOrNull()?.takeIf { it.isNotBlank() }
