package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Quota
import com.quadrant.core.time.*

/*
 * The phone's PlanUi in desktop clothes. The desktop is never installed from a store, so it
 * always shows the website's price.
 */

/** A paid plan's price: the website's, with the store's struck through beside it. */
@Composable
fun PlanPrice(plan: Plan, big: Boolean = false) {
    if (plan == Plan.FREE) {
        Text("Free, for good", color = TextPrimary, fontSize = if (big) 14.sp else 12.5.sp, fontWeight = FontWeight.SemiBold)
        return
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(Plan.dollars(plan.webMonthlyCents), color = TextPrimary, fontSize = if (big) 20.sp else 15.sp, fontWeight = FontWeight.Bold)
        Text(" a month", color = TextSecondary, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 2.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            Plan.dollars(plan.monthlyCents), color = TextMuted, fontSize = 11.sp,
            textDecoration = TextDecoration.LineThrough, modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

fun priceNote(plan: Plan): String =
    if (plan == Plan.FREE) "No card, no trial, no end date"
    else "On our website · ${plan.perDay(true)} · ${Plan.dollars(plan.webYearlyCents)} a year saves ${plan.webYearlySavesPercent}%"

@Composable
fun Tick(line: String, strong: Boolean = false) {
    Row(Modifier.padding(vertical = 1.5.dp), verticalAlignment = Alignment.Top) {
        Text("✓", color = Accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(7.dp))
        Text(line, color = TextPrimary, fontSize = 12.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun Tag(text: String) {
    Text(
        text, color = contrastOn(Accent), fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Accent).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** One plan as a card, the same on Settings and in onboarding. */
@Composable
fun PlanCard(plan: Plan, current: Plan, picked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.drawnOutline(picked, shape, outset = 3.dp).clip(shape)
            .background(eased(if (picked) Accent.copy(alpha = 0.10f) else Surface1))
            .then(if (plan != Plan.FREE) Modifier.premiumGlow(shape) else Modifier.border(1.dp, BorderColor, shape))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(plan.label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (plan == Plan.PLUS && current == Plan.FREE) { Spacer(Modifier.width(7.dp)); Tag("Our pick") }
            Spacer(Modifier.weight(1f))
            if (plan == current) Text("Yours", color = Accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(5.dp))
        PlanPrice(plan)
        Text(priceNote(plan), color = TextMuted, fontSize = 10.5.sp)
        Spacer(Modifier.height(8.dp))
        Tick(plan.allowanceLine, strong = true)
        plan.highlights.drop(if (plan == Plan.FREE) 0 else 1).forEach { Tick(it) }
    }
}

/** How much room is left, as a bar and a line. */
@Composable
fun RoomMeter(quota: Quota.State) {
    val frac = if (quota.allowance <= 0) 0f else (quota.left.toFloat() / quota.allowance).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your room", color = TextSecondary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
            Text(quota.summary(nowMillis()), color = if (quota.full) Danger else TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Surface3)) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(if (quota.full) Danger else Accent))
        }
    }
}

/**
 * The quiet offer, rising in the bottom right corner: no scrim, nothing blocked. What happened,
 * the one plan that answers it with honest arithmetic, the promise, "Not now" and "See".
 */
@Composable
fun UpsellCard(visible: Boolean, title: String, line: String, plan: Plan, aside: String?, onNotNow: () -> Unit, onSee: () -> Unit) {
    // It grows out of what was clicked ([TapOrigin]) and goes back into it when put away (7.3.0).
    var origin by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    androidx.compose.runtime.LaunchedEffect(visible) { if (visible) origin = TapOrigin.at }
    val p by androidx.compose.animation.core.animateFloatAsState(
        if (visible) 1f else 0f,
        tween(motionDuration(if (visible) 340 else 260), easing = androidx.compose.animation.core.FastOutSlowInEasing),
    )
    if (!visible && p == 0f) return
    var home by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomEnd) {
        run {
            val shape = RoundedCornerShape(20.dp)
            Column(
                Modifier.width(380.dp)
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
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuadoMark(spread = 0f, size = 16.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Text(line, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp)
                if (aside != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(aside, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.08f))
                        .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(plan.label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        PlanPrice(plan)
                    }
                    Text(priceNote(plan), color = TextMuted, fontSize = 10.5.sp)
                    Spacer(Modifier.height(6.dp))
                    plan.highlights.drop(if (plan == Plan.FREE) 0 else 1).take(3).forEach { Tick(it) }
                }
                Spacer(Modifier.height(8.dp))
                Text(Plan.PROMISE, color = TextMuted, fontSize = 11.sp, lineHeight = 15.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Not now", primary = false, modifier = Modifier.weight(1f)) { onNotNow() }
                    Btn("See ${plan.label}", modifier = Modifier.weight(1f)) { onSee() }
                }
            }
        }
    }
}

/** A Plus or Ultra feature tried on a plan without it. */
@Composable
fun FeatureUpsell(feature: Feature?, onNotNow: () -> Unit, onSee: () -> Unit) {
    var last by remember { mutableStateOf(feature) }
    if (feature != null) last = feature
    val f = last ?: return
    val needed = Plan.firstWith(f)
    UpsellCard(feature != null, "${f.label} comes with ${needed.label}", f.blurb, needed, null, onNotNow, onSee)
}

/** Free's room spent: how much was made, when more arrives, that nothing made is touched. */
@Composable
fun RoomUpsell(state: Quota.State?, onNotNow: () -> Unit, onSee: () -> Unit) {
    var last by remember { mutableStateOf(state) }
    if (state != null) last = state
    val s = last ?: return
    val plus = s.plan == Plan.PLUS
    val n = { v: Int -> "%,d".format(v) }
    val day = dateOfMillis(s.refreshesAt)
    val dayWords = com.quadrant.core.data.ItemView.dayWords(day.toString())
    val days = ((nowMillis() - s.windowStart) / 86_400_000L + 1).coerceAtLeast(1)
    UpsellCard(
        visible = state != null,
        title = "You've made all ${n(s.allowance)}",
        line = "${n(s.allowance)} tasks, events and notes in ${if (days == 1L) "a day" else "$days days"}. You're back up to ${n(s.refill)} ${if (dayWords == "Today" || dayWords == "Tomorrow") dayWords.lowercase() else "on $dayWords"}.",
        plan = if (plus) Plan.ULTRA else Plan.PLUS,
        aside = "Everything you've made stays, and you can still edit, finish and move all of it.",
        onNotNow = onNotNow, onSee = onSee,
    )
}
