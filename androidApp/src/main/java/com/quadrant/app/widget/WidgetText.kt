package com.quadrant.app.widget

import com.quadrant.ui.*

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.quadrant.app.R
import com.quadrant.core.data.AppFont

/**
 * The widgets' own text and frame.
 *
 * Glance draws text in the system face, and a launcher ignores an app's own fonts even in a
 * layout of ours (tried in 6.26.0: both the widgets and their picker previews came out in the
 * system face). So widget text is drawn here, in the face the app is set in, onto a bitmap the
 * widget shows as a picture, with the words as its description for screen readers. Every widget
 * file calls this [Text] instead of Glance's (they don't import Glance's).
 *
 * A picture can't wrap or cut itself short, so each knows how wide it may be: [LocalTextWidth],
 * which defaults to the widget's width and is narrowed by the parts that are narrower (a matrix
 * cell, a row with buttons beside its words).
 */
val LocalWidgetFont = staticCompositionLocalOf { AppFont.QUADRANT }

/** How wide the text here may be drawn. [Dp.Unspecified] means the whole widget, less its padding. */
val LocalTextWidth = staticCompositionLocalOf { Dp.Unspecified }

/** Narrows the text inside [content] to [width]. */
@Composable
fun TextWidth(width: Dp, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalTextWidth provides width, content = content)

private val faces = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Typeface>()

internal fun typeface(context: android.content.Context, font: AppFont, weight: Char): android.graphics.Typeface {
    val key = "${font.key}/$weight"
    faces[key]?.let { return it }
    val res = when (font) {
        AppFont.QUADRANT -> when (weight) { 'b' -> com.quadrant.ui.R.font.quadrant_bold; 'm', 'l' -> com.quadrant.ui.R.font.quadrant_medium; else -> com.quadrant.ui.R.font.quadrant_regular }
        AppFont.GEOMETRIC -> when (weight) { 'b' -> com.quadrant.ui.R.font.outfit_bold; 'm', 'l' -> com.quadrant.ui.R.font.outfit_medium; else -> com.quadrant.ui.R.font.outfit_regular }
        AppFont.ROUNDED -> when (weight) { 'b' -> com.quadrant.ui.R.font.nunito_bold; 'm', 'l' -> com.quadrant.ui.R.font.nunito_medium; else -> com.quadrant.ui.R.font.nunito_regular }
        AppFont.SERIF -> when (weight) { 'b' -> com.quadrant.ui.R.font.lora_bold; 'm', 'l' -> com.quadrant.ui.R.font.lora_medium; else -> com.quadrant.ui.R.font.lora_regular }
        AppFont.MONO -> if (weight == 'b') com.quadrant.ui.R.font.quadrant_mono_bold else com.quadrant.ui.R.font.quadrant_mono
        AppFont.OG -> 0
    }
    val tf = (if (res != 0) runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, res) }.getOrNull() else null)
        ?: when (weight) {
            'b' -> android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            'm', 'l' -> android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            else -> android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
    faces[key] = tf
    return tf
}

/** Drawn words, kept a while so a widget that redraws doesn't draw the same words again. */
private val drawn = object : android.util.LruCache<String, Bitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private fun draw(
    context: android.content.Context, text: String, font: AppFont, weight: Char, sizeSp: Float, color: Int,
    maxLines: Int, maxWidthPx: Int, align: android.text.Layout.Alignment, strike: Boolean,
): Bitmap {
    val key = listOf(text, font.key, weight, sizeSp, color, maxLines, maxWidthPx, align, strike).joinToString("\u0000")
    drawn.get(key)?.let { return it }
    val dm = context.resources.displayMetrics
    val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = typeface(context, font, weight)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm)
        this.color = color
        if (weight == 'l') letterSpacing = 0.14f
        isStrikeThruText = strike
    }
    val shown = if (weight == 'l') text.uppercase() else text
    val natural = kotlin.math.ceil(android.text.Layout.getDesiredWidth(shown, paint)).toInt() + 2
    val width = natural.coerceAtMost(maxWidthPx.coerceAtLeast(1)).coerceAtLeast(1)
    val layout = android.text.StaticLayout.Builder.obtain(shown, 0, shown.length, paint, width)
        .setAlignment(align)
        .setIncludePad(false)
        .setMaxLines(maxLines.coerceAtLeast(1))
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()
    // Wide enough for the longest line it actually drew, so short words don't carry empty space.
    val used = if (align == android.text.Layout.Alignment.ALIGN_NORMAL)
        (0 until layout.lineCount).maxOfOrNull { kotlin.math.ceil(layout.getLineWidth(it)).toInt() + 2 }?.coerceIn(1, width) ?: width
    else width
    val height = layout.height.coerceAtLeast(1)
    val b = Bitmap.createBitmap(used, height, Bitmap.Config.ARGB_8888)
    b.density = dm.densityDpi
    layout.draw(Canvas(b))
    drawn.put(key, b)
    return b
}

@Composable
fun Text(text: String, modifier: GlanceModifier = GlanceModifier, style: TextStyle? = null, maxLines: Int = Int.MAX_VALUE) {
    val weight = when (style?.fontWeight) { FontWeight.Bold -> 'b'; FontWeight.Medium -> 'm'; else -> 'r' }
    FaceText(text, weight, style, maxLines, modifier)
}

/** A small tracked capital label, as the app marks its sections ("TODAY", "QUADO"). */
@Composable
fun Label(text: String, color: ColorProvider = WidgetColors.textMuted, size: Float = 9f, modifier: GlanceModifier = GlanceModifier) =
    FaceText(text, 'l', TextStyle(color = color, fontSize = size.sp), 1, modifier)

@Composable
private fun FaceText(text: String, weight: Char, style: TextStyle?, maxLines: Int, modifier: GlanceModifier) {
    if (text.isEmpty()) return
    val context = LocalContext.current
    val dm = context.resources.displayMetrics
    val limit = LocalTextWidth.current.takeIf { it != Dp.Unspecified } ?: (LocalSize.current.width - 28.dp)
    val align = when (style?.textAlign) {
        TextAlign.Center -> android.text.Layout.Alignment.ALIGN_CENTER
        TextAlign.End, TextAlign.Right -> android.text.Layout.Alignment.ALIGN_OPPOSITE
        else -> android.text.Layout.Alignment.ALIGN_NORMAL
    }
    val bitmap = draw(
        context, text, LocalWidgetFont.current, weight, style?.fontSize?.value ?: 14f,
        (style?.color ?: WidgetColors.textPrimary).getColor(context).toArgb(),
        if (maxLines == Int.MAX_VALUE) 6 else maxLines, (limit.value.coerceAtLeast(16f) * dm.density).toInt(), align,
        style?.textDecoration == TextDecoration.LineThrough,
    )
    // In a box, so a text given a weight or a full width still sits at its start (or centre), unstretched.
    Box(modifier = modifier, contentAlignment = if (align == android.text.Layout.Alignment.ALIGN_CENTER) Alignment.Center else if (align == android.text.Layout.Alignment.ALIGN_OPPOSITE) Alignment.CenterEnd else Alignment.CenterStart) {
        androidx.glance.Image(ImageProvider(bitmap), contentDescription = text, contentScale = ContentScale.Fit)
    }
}

/** The four colours of the mark, run corner to corner: the Quado button's colourway. */
private object Ring {
    @Volatile private var cached: Bitmap? = null
    fun bitmap(): Bitmap = cached ?: Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { b ->
        val colors = com.quadrant.core.data.Quadrant.entries.map { q -> (com.quadrant.ui.QuadrantColors[q.id] ?: androidx.compose.ui.graphics.Color.Gray).toArgb() }.toIntArray()
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 64f, 64f, colors, null, Shader.TileMode.CLAMP) }
        Canvas(b).drawRect(0f, 0f, 64f, 64f, p)
        cached = b
    }
}

/** The Quado button's gradient, for a widget's own Quado button. */
fun quadoGradient(): ImageProvider = ImageProvider(Ring.bitmap())

/** The mark: four small cells in the quadrant colours, as the app's QuadoMark draws it. */
@Composable
fun MiniMark(cell: Dp = 7.dp, gap: Dp = 2.dp) {
    val ids = com.quadrant.core.data.Quadrant.entries.map { it.id }
    androidx.glance.layout.Column {
        for (r in 0..1) {
            Row {
                for (c in 0..1) {
                    Box(GlanceModifier.size(cell).background(WidgetColors.quadrant(ids[r * 2 + c])).cornerRadiusCompat(2)) {}
                    if (c == 0) Spacer(GlanceModifier.width(gap))
                }
            }
            if (r == 0) Spacer(GlanceModifier.height(gap))
        }
    }
}

/**
 * Every widget sits in this: the mark's four colours as a thin outline (the Quado button's
 * colourway), the theme's background inside it. A home screen can't animate, so the outline
 * holds still rather than glowing as it does in the app.
 */
@Composable
fun QuadoFrame(modifier: GlanceModifier = GlanceModifier, padding: Dp = 12.dp, content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier.fillMaxSize()
            .background(ImageProvider(Ring.bitmap()), ContentScale.FillBounds)
            .cornerRadiusCompat(24)
            .padding(1.75.dp),
    ) {
        Box(
            modifier = GlanceModifier.fillMaxSize().background(WidgetColors.appBg).cornerRadiusCompat(22).then(modifier).padding(padding),
        ) { content() }
    }
}

/** What the last request from this widget did, with when; nothing when there's nothing recent. */
@Composable
fun FeedbackPill(line: WidgetFeedback.Line?, modifier: GlanceModifier = GlanceModifier, lines: Int = 1) {
    if (line == null) return
    val context = LocalContext.current
    Row(
        modifier = modifier.background(WidgetColors.surface2).cornerRadiusCompat(999).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(6.dp).background(if (line.ok) WidgetColors.quadrant("delegate") else WidgetColors.danger).cornerRadiusCompat(999)) {}
        Spacer(GlanceModifier.width(6.dp))
        // The time keeps its place; a long line gives way before it does.
        val time = WidgetFeedback.time(context, line.at)
        val room = (LocalTextWidth.current.takeIf { it != Dp.Unspecified } ?: (LocalSize.current.width - 28.dp)) - 26.dp - (time.length * 6).dp
        TextWidth(room) {
            Text(line.text, maxLines = lines, style = TextStyle(color = WidgetColors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium))
        }
        Text(" \u00b7 $time", maxLines = 1, style = TextStyle(color = WidgetColors.textMuted, fontSize = 10.sp))
    }
}
