package com.quadrant.app.account

import androidx.compose.foundation.clickable
import com.quadrant.ui.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.quadrant.app.data.Repository
import com.quadrant.core.account.Account
import com.quadrant.core.account.AccountClient
import com.quadrant.core.account.Link
import com.quadrant.core.data.Plan
import com.quadrant.core.licence.Keys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quado accounts on the phone (7.9), the same as the computer's (desktopApp AccountDesk.kt): check
 * ins on open and every few hours, buying in the app, keys joining the account, and the QR link.
 * A QR shown by another device arrives as a link (quadoai.com/link#… or quado://link#…) that the
 * phone's own camera opened, so Quado needs no camera permission.
 */
object AccountPhone {
    lateinit var repo: Repository
    // Privacy: a phone that never bought, typed a key, linked or restored never talks to the
    // server at all. The first of those turns this on, and it stays on (it is not a setting).
    lateinit var prefs: android.content.SharedPreferences
    fun mark() { runCatching { prefs.edit().putBoolean("talks", true).apply() } }
    fun talks(s: com.quadrant.core.data.Settings): Boolean =
        s.licenceKey.isNotBlank() || runCatching { prefs.getBoolean("talks", false) }.getOrDefault(false)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val poke = MutableStateFlow(0)
    private var fastUntil = 0L
    private var claimTried = false
    private var lastCheck = 0L

    /** A link another device showed, opened here by the camera. */
    val opened = MutableStateFlow<Link.Code?>(null)
    /** This phone shows a QR: true gives its account, false joins another's. */
    val showing = MutableStateFlow<Boolean?>(null)
    val restoring = MutableStateFlow(false)
    val studenting = MutableStateFlow(false)
    val devicesOpen = MutableStateFlow(false)
    /** After a join: asks what this phone brings in (Transfer). */
    val transferAsk = MutableStateFlow(false)
    /** The in-app scanner (2026-11-28): a code read opens the same linking as a tapped link. */
    val scanning = MutableStateFlow(false)

    fun startScan() = gate("Confirm it's you to link a device") { scanning.value = true }
    val message = MutableStateFlow<String?>(null)

    /**
     * Confirms it's the owner before any linking (2026-11-28, the user: biometrics before linking, as
     * Signal asks). MainActivity sets it to the fingerprint, face or PIN prompt; a phone with no screen
     * lock has nothing to check against and goes ahead.
     */
    @Volatile var gate: (String, () -> Unit) -> Unit = { _, ok -> ok() }

    /** Show this account's code (true) or open the way to join another's (false), after the check. */
    fun startShow(gives: Boolean) = gate("Confirm it's you to link a device") { showing.value = gives }

    /** Reads a link from an intent; true when it was one. */
    fun handle(intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        val isLink = (data.scheme == "https" && data.host == "quadoai.com" && data.path?.startsWith("/link") == true) || (data.scheme == "quado" && data.host == "link")
        if (!isLink) return false
        Link.parse(data.toString())?.let { code -> gate("Confirm it's you to link this device") { opened.value = code } }
            ?: run { message.value = "That code didn't read. Make a new one and try again." }
        return true
    }

    fun keyTyped() { mark(); claimTried = false; poke.value++ }

    /**
     * Linking means syncing (2026-11-28, the user: "both are linked ... and yet nothing linked"): sync
     * switches on through Quado (a phone on its own server keeps it); MainActivity's sync effects see
     * the switch and run a round at once.
     */
    suspend fun syncOn() {
        val s = repo.settingsNow()
        repo.setSync(enabled = true, cloud = s.syncCloud || s.syncUrl.isBlank())
    }

    /** Joins another device's account, bringing this one's plan along ([AccountClient.carryPlan]). */
    suspend fun join(userId: String, passcode: String, pin: String = "") {
        val old = repo.settingsNow()
        val joined = old.copy(userId = com.quadrant.core.sync.Identity.normalise(userId), lanCode = com.quadrant.core.sync.Identity.normalise(passcode), lanPin = pin.trim())
        // A phone unlinked once comes back with this link (2026-11-28). Cleared before the new codes are
        // kept, so no check in can see the old unlink in between; if it can't be, the link doesn't half happen.
        if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AccountClient.relinkSurely(joined) }.isFailure) {
            message.value = "The link didn't finish: Quado's server couldn't be reached. Check the internet and link again"
            return
        }
        // Sync waits for the Transfer choice (what this phone brings in); closing it switches sync on.
        repo.setSync(enabled = false)
        repo.joinAccount(userId, passcode, pin)
        val moved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AccountClient.carryPlan(old, repo.settingsNow()) }
        if (moved.isFailure) message.value = "Your plan couldn't move to this account yet. Use Restore a purchase if it doesn't come back"
        keyTyped()
        transferAsk.value = true
    }

    private suspend fun checkInOnce() {
        // A typed key needs an account to be confirmed for (7.21.2): one without codes gets its passcode now.
        if (Account.id(repo.settingsNow()) == null && Account.claimable(repo.settingsNow().licenceKey) && repo.settingsNow().userId.isNotBlank()) repo.newPasscode()
        val s = repo.settingsNow()
        if (Account.id(s) == null || !talks(s)) return
        val tryClaim = !claimTried
        val out = AccountClient.refresh(s, tryClaim)
        if (tryClaim) claimTried = true
        lastCheck = System.currentTimeMillis()
        out.key?.let { k -> if (repo.settingsNow().licenceKey.trim() == s.licenceKey.trim()) repo.setLicenceKey(k) }
        out.verified?.let { repo.applySetting("keyVerified", it) }
        out.pending?.let { repo.applySetting("pendingKey", it) }
        // Offline, a paid key never confirmed for this device works only in its first week (7.21.2); after that it is
        // set aside, and comes back by itself the first time the server can be reached.
        val now = repo.settingsNow()
        if (out.offline && Account.needsOnlineCheck(now.licenceKey, now.keyVerified, com.quadrant.core.time.Dates.today().toEpochDays().toLong())) {
            repo.applySetting("pendingKey", now.licenceKey.trim()); repo.setLicenceKey("")
            message.value = "Your key needs one check online. Connect to the internet and your plan comes back by itself"
        }
        // Unlinked by the owner: a fresh account of its own, sync off; everything on this phone stays.
        if (out.unlinked) {
            repo.joinAccount(com.quadrant.core.sync.Identity.newUserId(), com.quadrant.core.sync.Identity.newPasscode(), "")
            repo.setSync(enabled = false)
        }
        out.message?.let { message.value = it }
    }

    /** The system's id for this phone (ANDROID_ID: kept across reinstalls), so a free trial can't restart by wiping the app. */
    @Volatile var systemId: String? = null

    /** 14 days of Ultra, one tap, no card: the pass arrives with the next check in, a moment later. */
    fun startTrial() {
        mark()
        io.launch {
            val s = repo.settingsNow()
            if (Account.id(s) == null) repo.newPasscode()
            val r = AccountClient.trial(repo.settingsNow(), systemId)
            message.value = when (r.getOrNull()) {
                "started" -> { claimTried = false; poke.value++; "Ultra is yours for 14 days. No card, nothing to cancel" }
                "paid" -> "You already have a plan"
                null -> "The trial didn't start. Check the internet and try again"
                else -> "This account or phone has had its free trial"
            }
        }
    }

    fun say(text: String) { message.value = text }

    /** The account a purchase is made for, made now if this phone has no codes yet: its [Account.playTag]. */
    suspend fun ensureAccount(): String? {
        mark()
        if (Account.id(repo.settingsNow()) == null) repo.newPasscode()
        return Account.playTag(repo.settingsNow())
    }

    /** A Google Play purchase went through: our server checks it with Google, then the pass arrives with a check in. */
    suspend fun playBought(token: String) {
        val r = AccountClient.play(repo.settingsNow(), token)
        r.onSuccess { plan ->
            claimTried = false; fastUntil = System.currentTimeMillis() + 2 * 60_000; poke.value++
            if (plan != "free") message.value = "${plan.replaceFirstChar { it.uppercase() }} is yours. Thank you"
        }.onFailure { message.value = "Your purchase went through. The plan arrives as soon as Quado's server can be reached" }
    }

    fun buy(context: Context, plan: Plan, term: String) {
        // A copy from Google Play buys only through Play's own checkout (Play's payments rules).
        if (com.quadrant.app.PhonePlatform.fromPlay(context)) return PlayBilling.buy(context, plan, term)
        mark()
        io.launch {
            val r = AccountClient.checkout(repo.settingsNow(), plan.name.lowercase(), term)
            withContext(Dispatchers.Main) {
                r.onSuccess { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { message.value = "No browser to open the checkout with" }
                    fastUntil = System.currentTimeMillis() + 6 * 60_000; poke.value++
                }.onFailure { message.value = "The checkout didn't open. Check the internet and try again" }
            }
        }
    }

    /**
     * Deletes the account on the server after the owner check (7.20.1). This phone then gets fresh codes
     * with sync off and stops talking to the server until it buys, links or restores again. Everything on it stays.
     */
    fun deleteAccount() = gate("Confirm it's you to delete your Quado account") {
        io.launch {
            val s = repo.settingsNow()
            if (AccountClient.deleteAccount(s).isFailure) { message.value = com.quadrant.core.sync.SyncWords.DELETE_FAILED.removeSuffix("."); return@launch }
            repo.setSync(enabled = false)
            repo.joinAccount(com.quadrant.core.sync.Identity.newUserId(), com.quadrant.core.sync.Identity.newPasscode(), "")
            if (Account.isLease(repo.settingsNow().licenceKey)) repo.setLicenceKey("")
            runCatching { prefs.edit().putBoolean("talks", false).apply() }
            claimTried = false; poke.value++
            message.value = com.quadrant.core.sync.SyncWords.DELETE_DONE.removeSuffix(".")
        }
    }

    /** The sync password, set, changed or removed ("") after the owner check; the plan moves to the new account. */
    fun setPin(pin: String) = gate("Confirm it's you to change the sync PIN") {
        io.launch {
            val old = repo.settingsNow()
            repo.setPin(pin)
            if (talks(old)) AccountClient.rekey(old, repo.settingsNow())
            poke.value++
            message.value = com.quadrant.core.sync.SyncWords.pinSaved(pin).removeSuffix(".")
        }
    }

    /** Before a new passcode replaces the old one: [make] makes it, then the plan moves across. */
    fun newPasscode(make: suspend () -> Unit) {
        io.launch {
            val old = repo.settingsNow()
            make()
            if (!talks(old)) return@launch
            val r = AccountClient.rekey(old, repo.settingsNow())
            if (r.isFailure && Keys.planOf(old.licenceKey) != Plan.FREE) message.value = "Your plan couldn't move to the new passcode yet. Use Restore a purchase if it doesn't come back"
            poke.value++
        }
    }

    /** Check ins, the dialogs and the messages. Once, near the top of the app. */
    @Composable
    fun Host(say: (String) -> Unit) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val obs = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME && System.currentTimeMillis() - lastCheck > 30 * 60_000) poke.value++
            }
            lifecycle.addObserver(obs)
            onDispose { lifecycle.removeObserver(obs) }
        }
        val p by poke.collectAsState()
        LaunchedEffect(p) {
            delay(if (p == 0) 3_000 else 300)
            while (isActive) {
                withContext(Dispatchers.IO) { runCatching { checkInOnce() } }
                if (System.currentTimeMillis() < fastUntil) delay(5_000) else delay(4 * 3_600_000L)
            }
        }
        val m by message.collectAsState()
        LaunchedEffect(m) { m?.let { say(it); message.value = null } }

        opened.collectAsState().value?.let { code -> OpenedLink(code) { opened.value = null } }
        showing.collectAsState().value?.let { g -> ShowLink(g) { showing.value = null } }
        if (restoring.collectAsState().value) Restore { restoring.value = false }
        if (studenting.collectAsState().value) Student { studenting.value = false }
        if (devicesOpen.collectAsState().value) Devices { devicesOpen.value = false }
        // Closed either way (Done or a swipe), the phone syncs: everything unless it chose otherwise.
        if (transferAsk.collectAsState().value) TransferSheet { transferAsk.value = false; io.launch { syncOn() } }
        if (scanning.collectAsState().value) Sheet({ scanning.value = false }) {
            LinkScanner(onRead = { code -> scanning.value = false; opened.value = code }, onClose = { scanning.value = false })
        }
    }
}

@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1)
                .border(1.dp, BorderColor, RoundedCornerShape(24.dp)).padding(22.dp),
            content = content,
        )
    }
}

@Composable
private fun Eyebrow() = Text("QUADO ACCOUNT", color = Accent, fontSize = 11.sp, fontFamily = QuadrantMono, letterSpacing = 1.6.sp)

@Composable
fun QrCode(text: String, size: Dp) {
    val matrix = remember(text) {
        com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0,
            mapOf(com.google.zxing.EncodeHintType.MARGIN to 0, com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M))
    }
    Box(Modifier.size(size + 24.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
        Canvas(Modifier.size(size)) {
            val cell = this.size.width / matrix.width
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) drawRect(Color(0xFF0A2021), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

/** Another device's code, opened by this phone's camera. */
@Composable
private fun OpenedLink(code: Link.Code, onClose: () -> Unit) {
    val scanner = remember(code) { Link.Scanner(code) }
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(if (code.gives) "hello" else "confirm") }
    var note by remember { mutableStateOf("") }
    // gives: say hello at once, then wait for the other device to allow it.
    LaunchedEffect(code) {
        if (!code.gives) return@LaunchedEffect
        val sent = withContext(Dispatchers.IO) { AccountClient.linkPost(code.channel, "hello", scanner.hello(android.os.Build.MODEL ?: "A phone")) }
        if (sent.getOrNull() != true) { stage = "done"; note = if (sent.isSuccess) "Another device answered this code first. Make a new code on the computer." else "That didn't reach the other device. Check the internet."; return@LaunchedEffect }
        stage = "waiting"
        val end = System.currentTimeMillis() + 10 * 60_000
        while (isActive && System.currentTimeMillis() < end) {
            delay(1_500)
            val box = withContext(Dispatchers.IO) { AccountClient.linkGet(code.channel, "box").getOrNull() } ?: continue
            val p = scanner.receive(box)
            if (p == null) { stage = "done"; note = "That didn't open. Make a new code and try again."; return@LaunchedEffect }
            AccountPhone.join(p.userId, p.passcode, p.pin)
            if (AccountPhone.repo.settingsNow().userName.isBlank() && p.name.isNotBlank()) AccountPhone.repo.setUserName(p.name)
            stage = "done"; note = "This phone is on your account. Your plan arrives in a moment; switch on sync in Settings, Sync."
            return@LaunchedEffect
        }
        if (stage == "waiting") { stage = "done"; note = "Nobody allowed it in time. Make a new code and try again." }
    }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        when (stage) {
            "confirm" -> {
                Text("Link that device to your account?", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("It gets your plan and can sync with this phone. Only link a device that's yours.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QButton("Cancel", onClick = onClose, primary = false)
                    QButton("Link it", onClick = {
                        scope.launch {
                            val s = AccountPhone.repo.settingsNow()
                            val ok = withContext(Dispatchers.IO) { AccountClient.linkPost(code.channel, "box", scanner.give(Link.Payload(s.userId, s.lanCode, s.userName, s.lanPin))) }.getOrNull() == true
                            if (ok) { AccountPhone.keyTyped(); AccountPhone.syncOn() }
                            stage = "done"; note = if (ok) "Linked. Sync is on; the other device asks what to bring in." else "That didn't send. Make a new code and try again."
                        }
                    })
                }
            }
            "hello", "waiting" -> {
                Text("Allow it on the computer", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("It shows the same code:", color = TextMuted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Text(scanner.check, color = Accent, fontSize = 34.sp, fontFamily = QuadrantMono, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            }
            else -> {
                Text(note, color = TextPrimary, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                QButton("Done", onClick = onClose)
            }
        }
    }
}

/** This phone shows a code: [gives] to a new phone, or asks to join a phone that's on the account. */
@Composable
private fun ShowLink(gives: Boolean, onClose: () -> Unit) {
    val session = remember { Link.start(gives) }
    val shown = remember { Link.Shown(session) }
    val scope = rememberCoroutineScope()
    var hello by remember { mutableStateOf<Pair<String, String>?>(null) }
    var got by remember { mutableStateOf<Link.Payload?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        val end = System.currentTimeMillis() + 14 * 60_000
        while (isActive && System.currentTimeMillis() < end && note == null) {
            delay(1_500)
            if (gives && hello == null) withContext(Dispatchers.IO) { AccountClient.linkGet(session.channel, "hello").getOrNull() }?.let { shown.hello(it)?.let { h -> hello = h } }
            else if (!gives && got == null) withContext(Dispatchers.IO) { AccountClient.linkGet(session.channel, "box").getOrNull() }?.let { got = shown.receive(it) ?: run { note = "That didn't open. Make a new code."; null } }
        }
        if (note == null && hello == null && got == null) note = "This code ran out. Make a new one."
    }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        val h = hello; val g = got
        when {
            note != null -> { Text(note!!, color = TextPrimary, fontSize = 15.sp, textAlign = TextAlign.Center); Spacer(Modifier.height(16.dp)); QButton("Done", onClick = onClose) }
            h != null -> {
                Text("${h.first} wants to join your account", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Allow it only if it shows the same code:", color = TextMuted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Text(h.second, color = Accent, fontSize = 34.sp, fontFamily = QuadrantMono, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QButton("Not mine", onClick = onClose, primary = false)
                    QButton("Allow", onClick = {
                        scope.launch {
                            val s = AccountPhone.repo.settingsNow()
                            val ok = withContext(Dispatchers.IO) { AccountClient.linkPost(session.channel, "box", shown.give(Link.Payload(s.userId, s.lanCode, s.userName, s.lanPin))) }.getOrNull() == true
                            if (ok) { AccountPhone.keyTyped(); AccountPhone.syncOn() }
                            note = if (ok) "${h.first} is on your account. Sync is on, so everything shows up there in a moment." else "That didn't send. Make a new code."
                        }
                    })
                }
            }
            g != null -> {
                Text("Join that account?", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("This phone takes its plan and syncs with it. What's here stays and joins in.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QButton("Cancel", onClick = onClose, primary = false)
                    QButton("Join", onClick = {
                        scope.launch {
                            AccountPhone.join(g.userId, g.passcode, g.pin)
                            if (AccountPhone.repo.settingsNow().userName.isBlank() && g.name.isNotBlank()) AccountPhone.repo.setUserName(g.name)
                            note = "Joined. Your plan arrives in a moment."
                        }
                    })
                }
            }
            else -> {
                Text(if (gives) "Link a new phone" else "Join your account", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))
                QrCode(session.url, 220.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    if (gives) "On the new phone, install Quado, open its camera, point it here and tap the link."
                    else "On a phone already on your account, open the camera, point it here and tap the link.",
                    color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text("The code holds no secret: your account travels sealed, only to the device that opens it.", color = TextMuted, fontSize = 11.5.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Right after joining: what this phone brings in, and what happens to what it already holds. */
@Composable
private fun TransferSheet(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val T = com.quadrant.core.sync.Transfer
    var mode by remember { mutableStateOf(0) } // 0 everything, 1 choose, 2 fresh
    var picked by remember { mutableStateOf(T.KINDS.map { it.first }.toSet()) }
    var keepHere by remember { mutableStateOf(false) }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        Text(T.TITLE, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        listOf(Triple(0, T.EVERYTHING, T.EVERYTHING_LINE), Triple(1, T.CHOOSE, T.CHOOSE_LINE), Triple(2, T.FRESH, T.FRESH_LINE)).forEach { (m, title, line) ->
            QButton(title, onClick = { mode = m }, primary = mode == m, modifier = Modifier.fillMaxWidth())
            Text(line, color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp))
        }
        if (mode == 1) T.KINDS.forEach { (k, label) ->
            Row(Modifier.fillMaxWidth().clickable { picked = if (k in picked) picked - k else picked + k }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (k in picked) "✓" else "○", color = Accent, fontSize = 16.sp, modifier = Modifier.width(28.dp))
                Text(label, color = TextPrimary, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(T.HERE_TITLE, color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QButton(T.HERE_JOIN, onClick = { keepHere = false }, primary = !keepHere, modifier = Modifier.weight(1f))
            QButton(T.HERE_KEEP, onClick = { keepHere = true }, primary = keepHere, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        QButton("Done", enabled = mode != 1 || picked.isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                val repo = AccountPhone.repo
                if (keepHere) {
                    val c = com.quadrant.core.data.Content(repo.asStore())
                    c.keepLocal((c.allTasksNow().map { it.id } + c.allEventsNow().map { it.id } + c.allNotesNow().map { it.id } + c.allHabitsNow().map { it.id }).toSet())
                }
                repo.setTransfer(if (mode == 1) T.kinds(picked) else "", if (mode == 2) com.quadrant.core.time.nowMillis() else 0L)
                onClose()
            }
        })
    }
}

/** Settings, Sync, Linked devices (2026-11-28): every device on the account, and Unlink. */
@Composable
private fun Devices(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<AccountClient.LinkedDevice>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var asking by remember { mutableStateOf<AccountClient.LinkedDevice?>(null) }
    LaunchedEffect(tick) {
        val s = AccountPhone.repo.settingsNow()
        withContext(Dispatchers.IO) { AccountClient.devices(s) }.onSuccess { list = it; note = null }.onFailure { note = "The list didn't load. Check the internet and try again." }
    }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        Text("Linked devices", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Every phone and computer on your account. Names are sealed on your devices, so only they can read them.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        val l = list
        when {
            l == null && note == null -> Text("Loading…", color = TextMuted, fontSize = 13.sp)
            l != null && l.isEmpty() -> Text("No devices yet. They show up after their first check in.", color = TextMuted, fontSize = 13.sp)
            l != null -> l.forEach { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name + if (d.mine) " (this phone)" else "", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Last seen " + com.quadrant.core.time.Dates.prettyIso(kotlinx.datetime.LocalDate.fromEpochDays(d.lastDay).toString()), color = TextMuted, fontSize = 12.sp)
                    }
                    if (!d.mine) QButton("Unlink", onClick = { asking = d }, primary = false)
                }
            }
        }
        note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.5.sp) }
    }
    asking?.let { d ->
        com.quadrant.ui.AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Unlink ${d.name}?") },
            text = { Text("It stops getting your plan and syncing. To lock it out completely, make a new passcode afterwards and link your other devices again.") },
            confirmButton = { com.quadrant.ui.TextButton(onClick = {
                asking = null
                AccountPhone.gate("Confirm it's you to unlink a device") {
                    scope.launch {
                        val s = AccountPhone.repo.settingsNow()
                        withContext(Dispatchers.IO) { AccountClient.unlink(s, d.id) }
                            .onSuccess { AccountPhone.message.value = "${d.name} is unlinked"; tick++ }
                            .onFailure { note = "That didn't go through. Check the internet and try again." }
                    }
                }
            }) { Text("Unlink") } },
            dismissButton = { com.quadrant.ui.TextButton(onClick = { asking = null }) { Text("Keep it") } },
        )
    }
}

/** Students: a code to a school address, then 40% off a year of Plus or Ultra for a year. */
@Composable
private fun Student(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        Text("${com.quadrant.core.data.Plan.STUDENT_PERCENT}% off for students", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Type your school email. A six digit code arrives there, and a year of Plus or Ultra is ${com.quadrant.core.data.Plan.STUDENT_PERCENT}% off. We don't keep the address.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        QField(email, { email = it.trim(); note = null }, placeholder = "you@school.edu", modifier = Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        if (!sent) QButton("Send the code", enabled = "@" in email, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                if (Account.id(AccountPhone.repo.settingsNow()) == null) AccountPhone.repo.newPasscode()
                when (withContext(Dispatchers.IO) { AccountClient.studentStart(email) }.getOrNull()) {
                    "sent" -> sent = true
                    "school" -> note = "That doesn't look like a school address. Write to ask@quadoai.com with proof you're a student and we'll set it up."
                    "busy" -> note = "Lots of people are asking right now. Try again in a minute."
                    else -> note = "That didn't send. Check the internet."
                }
            }
        }) else {
            QField(code, { code = it.filter(Char::isDigit).take(6); note = null }, placeholder = "Six digit code", modifier = Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            Spacer(Modifier.height(8.dp))
            QButton("Confirm", enabled = code.length == 6, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { AccountClient.studentConfirm(AccountPhone.repo.settingsNow(), email, code) }
                        .onSuccess { AccountPhone.message.value = "You're verified. Pick a yearly plan and the student price is applied"; onClose() }
                        .onFailure { note = it.message?.replaceFirstChar(Char::uppercase) ?: "That didn't work." }
                }
            })
        }
        note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.5.sp) }
    }
}

@Composable
private fun Restore(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Sheet(onClose) {
        Eyebrow()
        Spacer(Modifier.height(12.dp))
        Text("Restore a purchase", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Type the email on your receipt. If it bought Quado, a six digit code arrives there. We look it up at the payment company and don't keep it.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        QField(email, { email = it.trim(); note = null }, placeholder = "you@example.com", modifier = Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        if (!sent) QButton("Send the code", enabled = "@" in email, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch { if (withContext(Dispatchers.IO) { AccountClient.restore(email) }.isSuccess) sent = true else note = "That didn't send. Check the internet." }
        }) else {
            QField(code, { code = it.filter(Char::isDigit).take(6); note = null }, placeholder = "Six digit code", modifier = Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            Spacer(Modifier.height(8.dp))
            QButton("Restore", enabled = code.length == 6, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { AccountClient.restoreConfirm(AccountPhone.repo.settingsNow(), email, code) }
                    r.onSuccess { n -> if (n > 0) { AccountPhone.mark(); AccountPhone.poke.value++; AccountPhone.message.value = "Your plan is back"; onClose() } else note = "No running plan was found for that email." }
                        .onFailure { note = it.message?.replaceFirstChar(Char::uppercase) ?: "That didn't work." }
                }
            })
            Spacer(Modifier.height(6.dp))
            Text("No email? Look in spam. It comes from keys@quadoai.com.", color = TextMuted, fontSize = 12.sp)
        }
        note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 12.5.sp) }
    }
}
