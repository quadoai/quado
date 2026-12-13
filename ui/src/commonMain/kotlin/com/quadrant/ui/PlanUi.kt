package com.quadrant.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Quota
import com.quadrant.core.time.*

/**
 * Whether this copy may show the website's prices. The direct download always may; a copy
 * from Google Play only once Quado is in Play's external offers programme
 * ([com.quadrant.core.licence.Links.WEB_PRICES_IN_PLAY]).
 */
@Composable
fun rememberWebPrices(): Boolean {
    val platform = LocalPlatform.current
    return remember {
        com.quadrant.core.licence.Links.WEB_PRICES_IN_PLAY || !platform.installedFromPlay()
    }
}

/**
 * A paid plan's price, the way every place in the app says it. With [web], the website price
 * leads and the store price sits beside it struck through, so the saving is visible at a glance.
 */
@Composable
fun PlanPrice(plan: Plan, web: Boolean, big: Boolean = false) {
    if (plan == Plan.FREE) {
        Text("Free, for good", color = TextPrimary, fontSize = if (big) 15.sp else 13.sp, fontWeight = FontWeight.SemiBold)
        return
    }
    // A copy from Google Play shows Play's price for the person's country (7.20.1).
    val store = LocalPlatform.current.storePrice(plan, "month")
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            store ?: Plan.dollars(if (web) plan.webMonthlyCents else plan.monthlyCents),
            color = TextPrimary, fontSize = if (big) 22.sp else 16.sp, fontWeight = FontWeight.Bold,
        )
        Text(" a month", color = TextSecondary, fontSize = if (big) 13.sp else 12.sp, modifier = Modifier.padding(bottom = if (big) 3.dp else 1.dp))
        if (web) {
            Spacer(Modifier.width(6.dp))
            Text(
                Plan.dollars(plan.monthlyCents), color = TextMuted, fontSize = 12.sp,
                textDecoration = TextDecoration.LineThrough, modifier = Modifier.padding(bottom = if (big) 3.dp else 1.dp),
            )
        }
    }
}

/** The one line under a price: where it's from, what a day comes to, the yearly saving. */
// shortcut: the per day and saving lines use US dollar prices even where Play shows another currency; derive them from Play's prices when non US sales matter.
fun priceNote(plan: Plan, web: Boolean): String = when {
    plan == Plan.FREE -> "No card, no trial, no end date"
    web -> "On our website · ${plan.perDay(true)} · ${Plan.dollars(plan.webYearlyCents)} a year saves ${plan.webYearlySavesPercent}%"
    else -> "${plan.perDay(false)} · ${plan.yearlyLabel} saves ${plan.yearlySavesPercent}%"
}

/**
 * The three plans as cards. Yours wears "Yours"; tapping any other picks it, outlines it and
 * opens a button to get it ([onGet]) — so every tier can be looked at and chosen, not just read.
 */
@Composable
fun PlanCards(current: Plan, onPick: (Plan) -> Unit, picked: Plan? = null, onGet: ((Plan, String) -> Unit)? = null) {
    val web = rememberWebPrices()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(4.dp)) {
        Plan.entries.forEach { plan ->
            val on = plan == (picked ?: current)
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawnOutline(on, shape, outset = 3.dp)
                    .clip(shape)
                    .background(eased(if (on) Accent.copy(alpha = 0.10f) else Surface1))
                    // The paid plans wear the glow; Free keeps a plain edge.
                    .then(if (plan != Plan.FREE) Modifier.premiumGlow(shape) else Modifier.border(1.dp, BorderColor, shape))
                    .clickable { onPick(plan) }
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(plan.label, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (plan == Plan.PLUS && current == Plan.FREE) {
                        Spacer(Modifier.width(8.dp))
                        Tag("Our pick")
                    }
                    Spacer(Modifier.weight(1f))
                    if (plan == current) Text("Yours", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                PlanPrice(plan, web)
                Text(priceNote(plan, web), color = TextMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(10.dp))
                Tick(plan.allowanceLine, strong = true)
                plan.highlights.drop(if (plan == Plan.FREE) 0 else 1).forEach { Tick(it) }
                // The mark under the chosen plan (7.6.8).
                ChosenPill(on)
                // A picked paid tier you don't have yet: the way to get it, right on the card.
                if (onGet != null && plan == picked && plan != Plan.FREE && plan != current) {
                    Spacer(Modifier.height(12.dp))
                    BuyButtons(plan, web, onGet)
                }
            }
        }
        Text(Plan.PROMISE, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp))
        if (web) Text(Plan.WEB_WHY, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

/**
 * Monthly or yearly, each opening this copy's checkout for the account (7.9): the website's, or Google
 * Play's in a copy from Play, whose own prices then show (7.20.1). A copy that can't sell right now
 * (from Play, before Play's plans load) shows no buttons at all, never a dead one.
 */
@Composable
fun BuyButtons(plan: Plan, web: Boolean, onBuy: (Plan, String) -> Unit) {
    val platform = LocalPlatform.current
    if (!platform.canBuy()) return
    fun label(term: String, cents: Int) = (if (term == "year") "Yearly · " else "Monthly · ") + (platform.storePrice(plan, term) ?: "$${cents / 100}")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // The prices this copy may show: web prices only where the store allows them (audit).
        QButton(label("month", if (web) plan.webMonthlyCents else plan.monthlyCents), onClick = { onBuy(plan, "month") }, modifier = Modifier.weight(1f))
        QButton(label("year", if (web) plan.webYearlyCents else plan.yearlyCents), onClick = { onBuy(plan, "year") }, primary = false, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Tick(line: String, strong: Boolean = false) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Text("✓", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(line, color = TextPrimary, fontSize = 13.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun Tag(text: String) {
    Text(
        text, color = OnAccent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Accent).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * The plan panel: what you have, and the one box that changes it.
 *
 * On the direct build a key is bought on a web page and pasted here. No account, no sign-in, nothing leaves the device — the app carries the public
 * half of the signing pair and can tell a real key from an invented one on its own.
 */
@Composable
fun PlanPanel(
    licenceKey: String,
    onApply: (String) -> Unit,
    onRemove: () -> Unit,
    onBuy: (Plan, String) -> Unit,
    onOpenFile: () -> Unit = {},
    /** What this plan has left, or null on Ultra, which has no ceiling. */
    quota: Quota.State? = null,
    /** A key set aside until it can be confirmed online (7.21.2). */
    pendingKey: String = "",
) {
    val licence = remember(licenceKey) { com.quadrant.core.licence.Keys.licenceOf(licenceKey) }
    val current = licence?.tier ?: Plan.FREE
    var entering by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (licence == null && pendingKey.isNotBlank()) Text(
            "Your key is waiting for one check online. Connect to the internet and your plan comes back by itself.",
            color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp,
        )
        val fromAccount = licence != null && com.quadrant.core.account.Account.isLease(licenceKey)
        if (fromAccount) {
            // A pass from the account (7.9): renews by itself, nothing to copy or paste.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Accent.copy(alpha = 0.10f))
                    .border(1.5.dp, Accent, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            ) {
                Text("${licence!!.tier.label} · from your Quado account", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text("On every device you link. It renews by itself while your plan runs.", color = TextSecondary, fontSize = 12.5.sp, lineHeight = 16.sp)
                // Play's subscriptions rule: a copy from Play links straight to managing or cancelling there (7.20.1).
                if (LocalPlatform.current.installedFromPlay()) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Manage or cancel in Google Play", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { runCatching { uri.openUri("https://play.google.com/store/account/subscriptions?package=com.quado.app") } }.padding(vertical = 6.dp),
                    )
                }
            }
        } else if (licence != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Accent.copy(alpha = 0.10f))
                    .border(1.5.dp, Accent, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            ) {
                Row {
                    Text("${licence.tier.label} key", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(licence.validity(), color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(3.dp))
                Text("Key ${licence.id}", color = TextSecondary, fontSize = 12.5.sp)
                // A key is a pass for a term, so the last week says so while there is time.
                if (licence.endingSoon()) {
                    val left = licence.daysLeft() ?: 0
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (left == 0L) "This key runs out today. The next month or year is a new key. Paste it below and nothing changes."
                        else "This key runs out in $left ${if (left == 1L) "day" else "days"}. The next month or year is a new key. Paste it below when it arrives.",
                        color = Danger, fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                // The key itself, to keep a copy somewhere safe: a fresh install needs it again (7.6.3).
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                val platform = LocalPlatform.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(label = "Copy key", selected = false, onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(licenceKey.trim()))
                        platform.toast("Key copied. Keep it somewhere safe.")
                    })
                    ChoiceChip(label = "Replace key", selected = false, onClick = { entering = true; draft = ""; problem = "" })
                    ChoiceChip(label = "Remove", selected = false, onClick = { onRemove(); entering = false })
                }
            }
        }

        if (quota != null && !quota.unlimited) RoomMeter(quota)

        if (entering || licence == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Surface1)
                    .border(1.dp, if (problem.isNotBlank()) Danger else BorderColor, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            ) {
                Text("Have a key?", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                QField(
                    value = draft,
                    onValueChange = { draft = it; problem = "" },
                    placeholder = "QD1.…",
                    singleLine = false,
                    minHeight = 64,
                    fontSize = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problem.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(problem, color = Danger, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(label = "Paste", selected = false, onClick = {
                        clipboard.getText()?.text?.let { draft = it.trim(); problem = "" }
                    })
                    ChoiceChip(label = "From a file", selected = false, onClick = onOpenFile)
                    QButton("Apply", onClick = {
                        when (val r = com.quadrant.core.licence.Keys.check(draft)) {
                            is com.quadrant.core.licence.KeyResult.Good -> {
                                onApply(draft.filterNot { it.isWhitespace() })
                                entering = false
                                problem = ""
                            }
                            is com.quadrant.core.licence.KeyResult.Bad -> problem = r.reason
                            com.quadrant.core.licence.KeyResult.Empty -> problem = "Paste the key from your receipt."
                        }
                    })
                    if (licence != null) ChoiceChip(label = "Cancel", selected = false, onClick = { entering = false; problem = "" })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "A key from the website joins your Quado account once, then your plan follows the account to every device you link. Your notes and lists never leave your devices unsealed.",
                    color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp,
                )
            }
        }

        var picked by remember { mutableStateOf<Plan?>(null) }
        PlanCards(current = current, picked = picked, onPick = { picked = if (it == current) null else it }, onGet = onBuy)
        // The trial (no card) and the student price (2026-11-27).
        val platform = LocalPlatform.current
        if (current == Plan.FREE) QButton("Try Ultra free for ${Plan.TRIAL_DAYS} days", onClick = { platform.startTrial() }, modifier = Modifier.fillMaxWidth())
        QButton("Student? ${Plan.STUDENT_PERCENT}% off a year", onClick = { platform.studentDiscount() }, primary = false, modifier = Modifier.fillMaxWidth())

        // Paid plans follow the account (7.9).
        run {
            Text(
                "Paid plans follow your Quado account to every device you link. A key from the website goes in the box above, once.",
                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** How much room is left, as a bar and a line: "15 left · back up to 20 in 9 days". */
@Composable
fun RoomMeter(quota: Quota.State) {
    val now = nowMillis()
    val frac = if (quota.allowance <= 0) 0f else (quota.left.toFloat() / quota.allowance).coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Surface1)
            .border(1.dp, if (quota.full) Danger.copy(alpha = 0.5f) else BorderColor, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your room", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(quota.summary(now), color = if (quota.full) Danger else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Surface3)) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(if (quota.full) Danger else Accent))
        }
    }
}

/**
 * The quiet offer: a card that rises above the tab bar, never a dialog. It doesn't dim the
 * screen or block anything, says what happened in a line, shows the one plan that answers it
 * with the honest arithmetic (price, what a day comes to, the website saving), the promise,
 * and two buttons, "Not now" first. Used both when Free's room is spent and when a Plus or
 * Ultra feature is tapped.
 */
@Composable
fun UpsellCard(
    visible: Boolean,
    title: String,
    line: String,
    plan: Plan,
    onNotNow: () -> Unit,
    onSee: () -> Unit,
    /** Extra reassurance under the line, such as "Everything you've made stays". */
    aside: String? = null,
) {
    val web = rememberWebPrices()
    // The keyboard from the quick add that was turned away would hide half the card. Hiding it
    // alone isn't enough: Quado's box (a BasicTextField2) ignores the keyboard controller, so the
    // focus goes too, which closes the keyboard for every kind of field.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val platform = LocalPlatform.current
    androidx.compose.runtime.LaunchedEffect(visible) { if (visible) { focusManager.clearFocus(); keyboard?.hide(); platform.hideKeyboard() } }
    // Where the tap was that brought it ([TapOrigin]): it grows out of that spot, and goes back
    // into it when it's put away (7.3.0, the user: "go away by leaving where that pop up came from").
    var origin by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    androidx.compose.runtime.LaunchedEffect(visible) { if (visible) origin = TapOrigin.at }
    val p by androidx.compose.animation.core.animateFloatAsState(
        if (visible) 1f else 0f,
        tween(motionDuration(if (visible) 360 else 280), easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "upsell",
    )
    if (!visible && p == 0f) return
    var home by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 88.dp), contentAlignment = Alignment.BottomCenter) {
        run {
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { home = it.boundsInRoot() }
                    .graphicsLayer {
                        val o = origin; val r = home
                        if (o != null && r != null) {
                            translationX = (o.x - r.center.x) * (1f - p)
                            translationY = (o.y - r.center.y) * (1f - p)
                        } else translationY = (1f - p) * size.height / 2f
                        val scale = 0.12f + 0.88f * p
                        scaleX = scale; scaleY = scale
                        alpha = (p * 1.6f).coerceAtMost(1f)
                    }
                    .clip(shape).background(Surface1).premiumGlow(shape, 1.5.dp)
                    // Taps on the card stay on the card.
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuadoMark(spread = 0f, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Text(line, color = TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                if (aside != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(aside, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Accent.copy(alpha = 0.08f))
                        .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(plan.label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        PlanPrice(plan, web)
                    }
                    Text(priceNote(plan, web), color = TextMuted, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    plan.highlights.drop(if (plan == Plan.FREE) 0 else 1).take(3).forEach { Tick(it) }
                }
                Spacer(Modifier.height(10.dp))
                Text(Plan.PROMISE, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QButton("Not now", onClick = onNotNow, primary = false, modifier = Modifier.weight(1f))
                    QButton("See ${plan.label}", onClick = onSee, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** What a gated feature says when tapped on a plan that doesn't include it. */
@Composable
fun FeatureUpsell(feature: Feature?, onNotNow: () -> Unit, onSee: () -> Unit) {
    // Kept while sliding out, so the card doesn't empty itself on the way down.
    var last by remember { mutableStateOf(feature) }
    if (feature != null) last = feature
    val f = last ?: return
    val needed = Plan.firstWith(f)
    UpsellCard(
        visible = feature != null,
        title = "${f.label} comes with ${needed.label}",
        line = f.blurb,
        plan = needed,
        onNotNow = onNotNow,
        onSee = onSee,
    )
}

/**
 * What Free says when its room is spent, at the moment something was turned away: how much
 * was made, the day the next lot arrives, that nothing already made is touched, and Plus.
 */
@Composable
fun RoomUpsell(state: Quota.State?, onNotNow: () -> Unit, onSee: () -> Unit) {
    var last by remember { mutableStateOf(state) }
    if (state != null) last = state
    val s = last ?: return
    val plus = s.plan == Plan.PLUS
    val n = { v: Int -> v.grouped() }
    val now = nowMillis()
    val day = dateTimeOfMillis(s.refreshesAt).toLocalDate()
    val dayWords = com.quadrant.core.data.ItemView.dayWords(day.toString())
    // How quickly the room went: true, and the strongest reason to want more of it.
    val days = ((now - s.windowStart) / 86_400_000L + 1).coerceAtLeast(1)
    UpsellCard(
        visible = state != null,
        title = "You've made all ${n(s.allowance)}",
        line = "${n(s.allowance)} tasks, events and notes in ${if (days == 1L) "a day" else "$days days"}. You're back up to ${n(s.refill)} ${if (dayWords == "Today" || dayWords == "Tomorrow") dayWords.lowercase() else "on $dayWords"}.",
        aside = "Everything you've made stays, and you can still edit, finish and move all of it.",
        plan = if (plus) Plan.ULTRA else Plan.PLUS,
        onNotNow = onNotNow,
        onSee = onSee,
    )
}

/**
 * Where the last touch came down, in the window (7.3.0). Read by cards that grow out of what was
 * tapped (the plan card) so they can go back into it. Set by the app's root on every touch.
 */
object TapOrigin { var at: androidx.compose.ui.geometry.Offset? = null }
