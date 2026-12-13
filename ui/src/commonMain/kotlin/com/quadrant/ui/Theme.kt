package com.quadrant.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.ThemeMode

// Quado's look on every system (Phase B): the phone, the iPhone and the computer read the same
// palettes, type and motion budget from here, so a person who themes the phone Lavender
// recognises the computer. Both apps had their own copy of this file until 7.7.9.

/**
 * The full set of surface / text colours for one appearance. The layout never changes
 * between palettes — only these values do — which is what keeps the design intact.
 */
data class Palette(
    val isDark: Boolean,
    val bg: Color,
    val bgTop: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val surface4: Color,
    val border: Color,
    val borderAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    /** Text drawn on top of [accent]. */
    val onAccent: Color,
    val danger: Color,
)

fun darkPalette(accent: Color) = Palette(
    // Evergreen night (2026-11-23): the darkest shade of the brand, so dark mode is the brand's
    // own colour at night rather than a grey. Same steps as before: each surface a little lighter.
    isDark = true,
    bg = Color(0xFF00292B),
    bgTop = Color(0xFF032F31),
    surface1 = Color(0xFF0C3638),
    surface2 = Color(0xFF123F41),
    surface3 = Color(0xFF19494B),
    surface4 = Color(0xFF215456),
    border = Color(0xFF1F4A4C),
    borderAccent = Color(0xFF36686A),
    textPrimary = Color(0xFFF6F3EC),
    textSecondary = Color(0xFFC4D4D5),
    textMuted = Color(0xFF8FA7A8),
    accent = accent,
    onAccent = if (accent.luminance() > 0.45f) Color(0xFF0A2021) else Color(0xFFF6F3EC),
    danger = Color(0xFFF08A7E),
)

fun lightPalette(accent: Color) = Palette(
    // Evergreen day (2026-11-23): warm white paper and spruce ink, as on quadoai.com.
    isDark = false,
    bg = Color(0xFFF8F5EF),
    bgTop = Color(0xFFFBF9F4),
    surface1 = Color(0xFFFEFCF9),
    surface2 = Color(0xFFF3EFE8),
    surface3 = Color(0xFFE8E3DA),
    surface4 = Color(0xFFDCD6CC),
    border = Color(0xFFDDD9D0),
    borderAccent = Color(0xFFC2BCB1),
    textPrimary = Color(0xFF0A2021),
    textSecondary = Color(0xFF2F4445),
    textMuted = Color(0xFF4E6061),
    accent = accent,
    onAccent = if (accent.luminance() > 0.45f) Color(0xFF0A2021) else Color(0xFFFFFFFF),
    danger = Color(0xFFB4412F),
)

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

fun paletteFor(mode: ThemeMode, palette: AppPalette, systemDark: Boolean): Palette {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.BLACK, ThemeMode.MONO, ThemeMode.SILVER -> true
    }
    if (mode == ThemeMode.MONO) return monoPalette(true)
    if (mode == ThemeMode.SILVER) return silverPalette()
    if (!dark) return if (palette == AppPalette.STONE) stonePalette(false) else lightPalette(Color(palette.lightAccent))
    val base = if (palette == AppPalette.STONE) stonePalette(true) else darkPalette(Color(palette.darkAccent))
    // Black drops the canvas to nothing and lifts the surfaces just enough to keep the
    // layers apart: on an OLED screen the background then costs no light at all.
    return if (mode != ThemeMode.BLACK) base else base.copy(
        bg = Color(0xFF000000),
        bgTop = Color(0xFF000000),
        surface1 = Color(0xFF0B0C0E),
        surface2 = Color(0xFF131418),
        surface3 = Color(0xFF1B1D22),
        surface4 = Color(0xFF23262C),
        border = Color(0xFF1E2126),
    )
}

/**
 * Stone (2026-12-01): ink on warm stone by day, warm ink black by night, a clay accent. Calm and
 * paper like; the sister of the Dubsar site's look. Surfaces step a little darker by day and
 * a little lighter by night, like the others.
 */
fun stonePalette(dark: Boolean) = if (dark) Palette(
    isDark = true,
    bg = Color(0xFF11100E), bgTop = Color(0xFF151412),
    surface1 = Color(0xFF1B1A17), surface2 = Color(0xFF23211D),
    surface3 = Color(0xFF2C2A25), surface4 = Color(0xFF36332D),
    border = Color(0xFF2B2924), borderAccent = Color(0xFF45413A),
    textPrimary = Color(0xFFEEE9DF), textSecondary = Color(0xFFB3AC9F), textMuted = Color(0xFF7F796E),
    accent = Color(0xFFD7835A), onAccent = Color(0xFF1C110A),
    danger = Color(0xFFE5866F),
) else Palette(
    isDark = false,
    bg = Color(0xFFEFEBE3), bgTop = Color(0xFFF3EFE8),
    surface1 = Color(0xFFF8F5EF), surface2 = Color(0xFFEAE5DC),
    surface3 = Color(0xFFE0DACF), surface4 = Color(0xFFD5CEC1),
    border = Color(0xFFDCD5C9), borderAccent = Color(0xFFC6BDAE),
    textPrimary = Color(0xFF161513), textSecondary = Color(0xFF5C564D), textMuted = Color(0xFF8A8377),
    accent = Color(0xFFA4532E), onAccent = Color(0xFFFFF8F1),
    danger = Color(0xFFB4412F),
)

/**
 * Black and white (7.0.0): neutral greys with no tint, white ink for the accent. Since 7.7.6
 * the theme is always the dark one, on true black; the light one is kept for drawing only.
 */
fun monoPalette(dark: Boolean) = if (dark) Palette(
    isDark = true,
    bg = Color(0xFF000000), bgTop = Color(0xFF000000),
    surface1 = Color(0xFF0E0E0E), surface2 = Color(0xFF161616),
    surface3 = Color(0xFF1F1F1F), surface4 = Color(0xFF292929),
    border = Color(0xFF242424), borderAccent = Color(0xFF3F3F3F),
    textPrimary = Color(0xFFFFFFFF), textSecondary = Color(0xFFA6A6A6), textMuted = Color(0xFF6C6C6C),
    accent = Color(0xFFFFFFFF), onAccent = Color(0xFF000000),
    danger = Color(0xFFD0D0D0),
) else Palette(
    isDark = false,
    bg = Color(0xFFEAEAEA), bgTop = Color(0xFFEFEFEF),
    surface1 = Color(0xFFF9F9F9), surface2 = Color(0xFFF1F1F1),
    surface3 = Color(0xFFE3E3E3), surface4 = Color(0xFFD5D5D5),
    border = Color(0xFFD7D7D7), borderAccent = Color(0xFFB9B9B9),
    textPrimary = Color(0xFF121212), textSecondary = Color(0xFF555555), textMuted = Color(0xFF878787),
    accent = Color(0xFF121212), onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFF2A2A2A),
)

/**
 * Black and silver (7.7.6): true black, surfaces with the faintest cool cast, and silver where
 * the accent would be. Text is a soft silver white rather than pure white, so it reads as metal.
 */
fun silverPalette() = Palette(
    isDark = true,
    bg = Color(0xFF000000), bgTop = Color(0xFF020304),
    surface1 = Color(0xFF0D0F12), surface2 = Color(0xFF15181C),
    surface3 = Color(0xFF1E2227), surface4 = Color(0xFF282D33),
    border = Color(0xFF23272D), borderAccent = Color(0xFF3D434B),
    textPrimary = Color(0xFFE6E9EE), textSecondary = Color(0xFFA3AAB4), textMuted = Color(0xFF69707A),
    accent = Color(0xFFC3C9D2), onAccent = Color(0xFF07080A),
    danger = Color(0xFFC9CED6),
)

/**
 * Whether the app is in black and white (or black and silver), for the colours that aren't read
 * from the palette: the four boxes, item colours, the to do tint and the logo. Snapshot state, so
 * everything that drew a colour redraws when the theme changes. [QuadrantTheme] keeps it in step.
 */
object BlackAndWhite {
    private val onState = androidx.compose.runtime.mutableStateOf(false)
    private val darkState = androidx.compose.runtime.mutableStateOf(true)
    private val silverState = androidx.compose.runtime.mutableStateOf(false)
    var on: Boolean get() = onState.value; set(v) { onState.value = v }
    var dark: Boolean get() = darkState.value; set(v) { darkState.value = v }
    /** Silver rather than white: the greys carry a faint cool cast. */
    var silver: Boolean get() = silverState.value; set(v) { silverState.value = v }

    /** Keeps the flags in step with [mode]; the palette says whether it's dark. */
    fun follow(mode: ThemeMode, isDark: Boolean) {
        val bw = mode.fixedAccent
        if (on != bw) on = bw
        if (dark != isDark) dark = isDark
        val s = mode == ThemeMode.SILVER
        if (silver != s) silver = s
    }

    /** The same lightness, without the hue (with a cool cast in silver). */
    fun grey(c: Color): Color {
        val l = (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue).coerceIn(0f, 1f)
        return if (silver) Color((l * 0.96f).coerceIn(0f, 1f), (l * 0.985f).coerceIn(0f, 1f), (l * 1.05f + 0.01f).coerceIn(0f, 1f), c.alpha)
        else Color(l, l, l, c.alpha)
    }

    /** The boxes as four steps of grey, strongest for Do first, so they still read apart. */
    fun quadrants(): Map<String, Color> = if (silver) mapOf(
        "do" to Color(0xFFE4E8EE), "schedule" to Color(0xFFB8BFC9), "delegate" to Color(0xFF8D95A1), "eliminate" to Color(0xFF666D78),
    ) else if (dark) mapOf(
        "do" to Color(0xFFE6E6E6), "schedule" to Color(0xFFB4B4B4), "delegate" to Color(0xFF8C8C8C), "eliminate" to Color(0xFF666666),
    ) else mapOf(
        "do" to Color(0xFF1A1A1A), "schedule" to Color(0xFF4A4A4A), "delegate" to Color(0xFF747474), "eliminate" to Color(0xFF9C9C9C),
    )
}

val LocalPalette = staticCompositionLocalOf { darkPalette(Color(AppPalette.EVERGREEN.darkAccent)) }

// Colour names used throughout the UI. They resolve against the current palette, so a
// composable written as `background(Surface1)` follows the user's theme automatically.
val AppBg: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
val AppBgTop: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bgTop
val Surface1: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface1
val Surface2: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface2
val Surface3: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface3
val Surface4: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface4
val BorderColor: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.border
val BorderAccent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.borderAccent
val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textPrimary
val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textSecondary
val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textMuted
val Accent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.onAccent
val Danger: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.danger
val IsDarkTheme: Boolean @Composable @ReadOnlyComposable get() = LocalPalette.current.isDark

// Urgency colours, shared by the matrix screen and the matrix widget (Evergreen, 2026-11-23):
// warm is urgent, cool is not; strong is important, soft is not. These are the fills (quadoai.com's
// matrix), bright enough for dark backgrounds; [QuadrantHuesOnLight] are the same hues deepened so
// a line or a dot still stands out on warm white. Every pair stays apart under each kind of colour
// blindness.
val QuadrantHues = mapOf(
    "do" to Color(0xFFF99377),
    "schedule" to Color(0xFF4BC6D9),
    "delegate" to Color(0xFFFFCD9F),
    "eliminate" to Color(0xFFC6DFEC),
)
val QuadrantHuesOnLight = mapOf(
    "do" to Color(0xFFE0603F),
    "schedule" to Color(0xFF1A93A8),
    "delegate" to Color(0xFFC7772A),
    "eliminate" to Color(0xFF6A8BA0),
)

/** The four boxes' colours, or their greys in black and white. */
val QuadrantColors: Map<String, Color> get() = if (BlackAndWhite.on) BlackAndWhite.quadrants() else if (BlackAndWhite.dark) QuadrantHues else QuadrantHuesOnLight

fun Quadrant.color(): Color = QuadrantColors[id] ?: Color(0xFF8FA7A8)

/** The colour of the plain to do list, which belongs to no box. */
val TodoTint: Color get() = Color(if (BlackAndWhite.dark) 0xFF9DB3B1 else 0xFF5F7C7A).let { if (BlackAndWhite.on) BlackAndWhite.grey(it) else it }

fun TaskColor.color(): Color = Color(argb).let { if (BlackAndWhite.on) BlackAndWhite.grey(it) else it }

/** The colour a task should be drawn in: its own colour if set, else its quadrant's. */
fun taskTint(colorKey: String, quadrantId: String): Color {
    val c = TaskColor.fromKey(colorKey)
    if (c != TaskColor.NONE) return c.color()
    // A to do in no box wears a quiet slate of its own.
    return if (quadrantId == com.quadrant.core.data.TODO_LIST) TodoTint else Quadrant.fromId(quadrantId).color()
}

/** The colour an event is drawn in: its own colour if set, else the accent. */
@Composable
@ReadOnlyComposable
fun eventTint(colorKey: String): Color {
    val c = TaskColor.fromKey(colorKey)
    return if (c == TaskColor.NONE) Accent else c.color()
}

val LocalAnimationLevel = staticCompositionLocalOf { AnimationLevel.FULL }

/** The current plan, and a way to ask for an upgrade nudge from anywhere. */
val LocalPlan = staticCompositionLocalOf { com.quadrant.core.data.Plan.FREE }
val LocalNudge = staticCompositionLocalOf<(com.quadrant.core.data.Feature) -> Unit> { {} }

/**
 * True when [f] isn't in the plan on this device: only then does a control wear the glowing
 * outline (7.3.0, the user: in Plus or Ultra, no glow on what the plan already includes).
 */
@Composable
@ReadOnlyComposable
fun locked(f: com.quadrant.core.data.Feature): Boolean = !LocalPlan.current.has(f)

/** True when the feature is unlocked; otherwise shows the nudge and returns false. */
@Composable
fun rememberGate(): (com.quadrant.core.data.Feature) -> Boolean {
    val plan = LocalPlan.current
    val nudge = LocalNudge.current
    return { f -> if (plan.has(f)) true else { nudge(f); false } }
}

/**
 * Motion budget for the current setting. Two tiers: *essential* motion carries meaning
 * (a sheet rising, a page sliding, a view unravelling) and survives "Minimal"; *decorative*
 * motion is flourish (staggered list entrances, icon springs) and is the first thing dropped.
 */
object Motion {
    val level: AnimationLevel @Composable @ReadOnlyComposable get() = LocalAnimationLevel.current
    val essential: Boolean @Composable @ReadOnlyComposable get() = LocalAnimationLevel.current != AnimationLevel.NONE
    val decorative: Boolean @Composable @ReadOnlyComposable get() = LocalAnimationLevel.current == AnimationLevel.FULL
}

/** [full] ms, trimmed to the user's motion setting. 0 means "snap, don't animate". */
@Composable
@ReadOnlyComposable
fun motionDuration(full: Int = 260, decorative: Boolean = false): Int = when (LocalAnimationLevel.current) {
    AnimationLevel.FULL -> full
    AnimationLevel.MINIMAL -> if (decorative) 0 else (full * 0.6f).toInt()
    AnimationLevel.NONE -> 0
}

/** A tween that honours the motion setting, collapsing to [snap] when animation is off. */
@Composable
@ReadOnlyComposable
fun <T> motionTween(full: Int = 260, decorative: Boolean = false, delayMillis: Int = 0): FiniteAnimationSpec<T> {
    val d = motionDuration(full, decorative)
    return if (d <= 0) snap() else tween(durationMillis = d, delayMillis = delayMillis, easing = FastOutSlowInEasing)
}

/**
 * Quado's one feel, the same on every platform (Material 3 Expressive values, which Apple's
 * fluid interface springs match closely). Spatial moves position, size and shape; Effect moves
 * colour and opacity and never overshoots. Fast for small controls, plain for sheets and rows,
 * Slow for whole screens. Bounce (the 0.6 damping) is for moves that carry a finger's speed.
 */
enum class Feel(val damping: Float, val stiffness: Float, val spatial: Boolean) {
    SpatialFast(0.6f, 800f, true), Spatial(0.8f, 380f, true), SpatialSlow(0.8f, 200f, true),
    EffectFast(1f, 3800f, false), Effect(1f, 1600f, false), EffectSlow(1f, 800f, false),
}

/**
 * A spring in Quado's [Feel] that honours the motion setting: Minimal keeps essential moves but
 * drops their bounce (and drops decorative ones), Off snaps.
 */
@Composable
@ReadOnlyComposable
fun <T> motionSpring(feel: Feel = Feel.Spatial, decorative: Boolean = false, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    when (LocalAnimationLevel.current) {
        AnimationLevel.FULL -> spring(feel.damping, feel.stiffness, visibilityThreshold)
        AnimationLevel.MINIMAL -> if (decorative) snap() else spring(1f, maxOf(feel.stiffness, 1400f), visibilityThreshold)
        AnimationLevel.NONE -> snap()
    }

/**
 * The app's face. Space Grotesk: a grotesque with enough character in its a, g and y to be
 * recognisable at a glance, and still plain enough to read a whole note in. Bundled, so it
 * looks the same on every phone and computer. Each system keeps the files its own way ([Faces]).
 */
val QuadrantFont: FontFamily get() = Faces.app

/** Its sibling, for counts, times and labels: anything that is data rather than a sentence. */
val QuadrantMono: FontFamily get() = Faces.mono

/** The family for a setting. OG is the device's own sans, which is what "OG" means here. */
fun fontFamilyFor(font: com.quadrant.core.data.AppFont): FontFamily = when (font) {
    com.quadrant.core.data.AppFont.QUADRANT -> Faces.app
    com.quadrant.core.data.AppFont.OG -> FontFamily.Default
    com.quadrant.core.data.AppFont.GEOMETRIC -> Faces.geometric
    com.quadrant.core.data.AppFont.ROUNDED -> Faces.rounded
    com.quadrant.core.data.AppFont.SERIF -> Faces.serif
    com.quadrant.core.data.AppFont.MONO -> Faces.mono
}

/** The bundled font files, loaded the way each system wants them. */
internal expect object Faces {
    val app: FontFamily
    val geometric: FontFamily
    val rounded: FontFamily
    val serif: FontFamily
    val mono: FontFamily
}

/** The face the app is currently set in; screens that build their own TextStyle read this. */
val LocalAppFont = staticCompositionLocalOf { QuadrantFont }

/**
 * The face notes use. Long writing and a bar of chips want different things from a typeface,
 * so notes may keep their own; by default it is whatever the app is set to.
 */
val LocalNoteFont = staticCompositionLocalOf { QuadrantFont }

private val QuadrantShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun QuadrantTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    palette: AppPalette = AppPalette.EVERGREEN,
    font: com.quadrant.core.data.AppFont = com.quadrant.core.data.AppFont.QUADRANT,
    /** Null means notes read in the same face as everything else. */
    noteFont: com.quadrant.core.data.AppFont? = null,
    /** Multiplies density (dp and sp alike). Window insets are pixel values, so system bars stay clear. */
    uiScale: Float = 1f,
    /** How far [uiScale] may go: the phone 1 to 1.5, a computer (further from the eye) 0.8 to 2. */
    scaleRange: ClosedFloatingPointRange<Float> = 1f..1.5f,
    animations: AnimationLevel = AnimationLevel.FULL,
    content: @Composable () -> Unit,
) {
    val p = paletteFor(mode, palette, isSystemInDarkTheme())
    // The colours that aren't read from the palette follow the theme too.
    BlackAndWhite.follow(mode, p.isDark)

    // System bar icons follow the *app's* palette, not the system dark mode flag (the phone's
    // status bar; nothing to do on a computer).
    SystemBars(p.isDark)

    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    val density = remember(baseDensity, uiScale) {
        androidx.compose.ui.unit.Density(baseDensity.density * uiScale.coerceIn(scaleRange), baseDensity.fontScale)
    }
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent,
        onPrimary = p.onAccent,
        secondary = p.textSecondary,
        background = p.bg,
        onBackground = p.textPrimary,
        surface = p.surface1,
        onSurface = p.textPrimary,
        surfaceVariant = p.surface2,
        onSurfaceVariant = p.textSecondary,
        surfaceContainer = p.surface2,
        surfaceContainerHigh = p.surface3,
        surfaceContainerHighest = p.surface4,
        outline = p.border,
        outlineVariant = p.border,
        error = p.danger,
    )
    val face = fontFamilyFor(font)
    val typography = Typography(
        displaySmall = TextStyle(fontFamily = face, fontSize = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp, color = p.textPrimary),
        headlineSmall = TextStyle(fontFamily = face, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp, color = p.textPrimary),
        titleLarge = TextStyle(fontFamily = face, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, color = p.textPrimary),
        titleMedium = TextStyle(fontFamily = face, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary),
        bodyLarge = TextStyle(fontFamily = face, fontSize = 15.sp, color = p.textPrimary),
        bodyMedium = TextStyle(fontFamily = face, fontSize = 13.5.sp, color = p.textPrimary),
        bodySmall = TextStyle(fontFamily = face, fontSize = 12.sp, color = p.textSecondary),
        labelLarge = TextStyle(fontFamily = face, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.textPrimary),
        labelMedium = TextStyle(fontFamily = face, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp, color = p.textSecondary),
        labelSmall = TextStyle(fontFamily = QuadrantMono, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp, color = p.textMuted),
    )
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalAnimationLevel provides animations,
        LocalAppFont provides face,
        LocalNoteFont provides (noteFont?.let { fontFamilyFor(it) } ?: face),
        androidx.compose.ui.platform.LocalDensity provides density,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = QuadrantShapes) {
            androidx.compose.material3.ProvideTextStyle(
                androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(fontFamily = face),
                content,
            )
        }
    }
}

/** The phone colours its status and navigation bar icons to match the app; a computer has none. */
@Composable
internal expect fun SystemBars(dark: Boolean)

/** Dark or light ink that stays readable on top of an arbitrary colour (task tints, swatches). */
fun contrastOn(c: Color): Color = if (c.luminance() > 0.45f) Color(0xFF0A2021) else Color(0xFFF7F8FA)

/** True for the tab page on screen. The pager keeps its neighbours composed, and they must not take Back. */
val LocalPageShown = androidx.compose.runtime.compositionLocalOf { true }
