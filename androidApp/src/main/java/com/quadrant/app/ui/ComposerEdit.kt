package com.quadrant.app.ui

import com.quadrant.ui.*

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ReplacementSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.quadrant.core.assist.Mentions

/**
 * Quado's box as Android's own text field (7.5.1). The user's video: on the Pixel's keyboard (the
 * AOSP LatinIME family GrapheneOS ships) a backspace into a word joined it onto the word before
 * ("@Find socks" became "@Findsoc") and a chip came apart letter by letter. The keyboard reads the
 * text before the cursor straight after its own edit; Compose's text field (foundation 1.6.8)
 * answers from a copy that only catches up once the screen recomposes, so the keyboard worked on
 * stale text and re-composed the wrong range (notes 188, 219). An EditText answers from the text
 * itself, so the keyboard and the box never disagree.
 *
 * Chips are [ChipSpan]s over each "@Title" (a pill with the kind's badge), and stay whole through
 * [Mentions.edit]: a delete touching one removes it all, typing inside goes after it, and a tap
 * inside puts the cursor after it and offers it for swapping ([onSwap]).
 */
internal class ComposerEdit(context: Context) : EditText(context) {
    /** The chips in a text, read live (so a quick run of keys never sees an old list). */
    var chipsOf: (String) -> List<Mentions.Chip> = { emptyList() }
        set(v) { field = { t -> if (t == cacheText && cacheKey == chipsKey) cache else v(t).also { cache = it; cacheText = t; cacheKey = chipsKey } } }
    /** What the chips depend on besides the text (the picks and the things to mention). */
    var chipsKey: Any? = null
    private var cache: List<Mentions.Chip> = emptyList()
    private var cacheText: String? = null
    private var cacheKey: Any? = null
    var tintOf: (Mentions.Candidate) -> Int = { 0 }
    var ink: Int = 0
    /** The text or cursor changed: (text, selection start, selection end). */
    var onChange: (String, Int, Int) -> Unit = { _, _, _ -> }
    /** A chip tapped (to swap it), or null once the cursor or text moves on. */
    var onSwap: (Mentions.Chip?) -> Unit = {}
    var onSend: () -> Unit = {}

    private var internal = false
    private var before = ""
    private var swapAt = -1

    init {
        background = null
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        // Wraps onto up to six lines, but tells the keyboard it is one line, so it shows Send.
        inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES or EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
        setRawInputType(EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES or EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT)
        imeOptions = EditorInfo.IME_ACTION_SEND
        setHorizontallyScrolling(false)
        maxLines = 6
        gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
        isVerticalScrollBarEnabled = true
        setOnEditorActionListener { _, action, event ->
            val enter = event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN
            if (action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_DONE || enter) { onSend(); true } else false
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { if (!internal) before = s?.toString().orEmpty() }
            override fun onTextChanged(s: CharSequence?, start: Int, b: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                if (internal) return
                val now = s.toString()
                val e = Mentions.edit(before, now, selectionStart.coerceAtLeast(0), selectionEnd.coerceAtLeast(0), chipsOf(before))
                if (e != null && (e.text != now || e.start != selectionStart)) {
                    internal = true
                    s.replace(0, s.length, e.text)
                    setSelection(e.start.coerceIn(0, s.length), e.end.coerceIn(0, s.length))
                    internal = false
                    // The keyboard was mid word inside the chip; start it afresh on the new text.
                    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.restartInput(this@ComposerEdit)
                }
                restyle()
                onSwap(null)
                onChange(text.toString(), selectionStart.coerceAtLeast(0), selectionEnd.coerceAtLeast(0))
            }
        })
    }

    /** Where the cursor goes after a chip: past the space that follows it, so the keyboard doesn't take its last word for one being typed. */
    private fun after(c: Mentions.Chip): Int = if (c.end < length() && text?.get(c.end) == ' ') c.end + 1 else c.end

    /** The chip under a finger lifting at ([x], [y]) in this view, if any. */
    private fun chipAt(x: Float, y: Float): Mentions.Chip? {
        val l = layout ?: return null
        val t = text?.toString() ?: return null
        val px = x - totalPaddingLeft + scrollX
        val py = y - totalPaddingTop + scrollY
        val line = l.getLineForVertical(py.toInt())
        return chipsOf(t).firstOrNull { c ->
            l.getLineForOffset(c.start) == line &&
                px >= l.getPrimaryHorizontal(c.start) && px <= (if (l.getLineForOffset(c.end) == line) l.getPrimaryHorizontal(c.end) else l.getLineRight(line))
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        val handled = super.onTouchEvent(event)
        // A pill is one block to Android, so a tap on it lands at its start or end: read the
        // finger instead, put the cursor after the chip and offer it for swapping.
        if (event.action == android.view.MotionEvent.ACTION_UP && event.eventTime - event.downTime < 400) {
            chipAt(event.x, event.y)?.let { c ->
                val to = after(c)
                swapAt = to
                post { setSelection(to.coerceAtMost(length())); onSwap(c) }
            }
        }
        return handled
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Constructed before the fields above are set: ignore the call made from EditText's own init.
        @Suppress("SENSELESS_COMPARISON") if (onChange == null || internal) return
        val t = text?.toString() ?: return
        if (selStart == selEnd) {
            val c = chipsOf(t).firstOrNull { selStart > it.start && selStart < it.end }
            if (c != null) {
                // A tap inside a chip: the cursor goes after it and the chip is offered for swapping.
                val to = after(c)
                swapAt = to
                post { if (selectionStart != to) setSelection(to.coerceAtMost(length())); onSwap(c) }
                return
            }
        }
        if (selStart != swapAt) onSwap(null)
        swapAt = -1
        onChange(t, selStart, selEnd)
    }

    private var styled: List<Any?> = emptyList()

    /** Colours, face, size and hint, set only when they change. */
    fun style(ink: Int, muted: Int, accent: Int, face: android.graphics.Typeface, sizePx: Float, hint: String) {
        val key = listOf(ink, muted, accent, face, sizePx, hint)
        if (key == styled) return
        styled = key
        this.ink = ink
        setTextColor(ink); setHintTextColor(muted); this.hint = hint; typeface = face
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        if (android.os.Build.VERSION.SDK_INT >= 29) textCursorDrawable = android.graphics.drawable.GradientDrawable().apply { setColor(accent); setSize((2 * resources.displayMetrics.density).toInt(), 1) }
    }

    /** Puts [value] in the box when it was changed from outside (a pick, a send, the tour). */
    fun show(value: String, cursor: Int) {
        if (text.toString() == value) return
        internal = true
        setText(value)
        setSelection(cursor.coerceIn(0, value.length))
        internal = false
        restyle()
    }

    /** Draws the chips: one [ChipSpan] over each "@Title". */
    fun restyle() {
        val e = text ?: return
        val want = chipsOf(e.toString()).filter { it.end <= e.length }.map { c -> Triple(c.start, c.end, ChipSpan(c.candidate.kind, tintOf(c.candidate), ink, resources.displayMetrics.density)) }
        val have = e.getSpans(0, e.length, ChipSpan::class.java)
        // Only touch the spans when they would change: each change lays the text out again.
        if (have.size == want.size && have.zip(want).all { (h, w) -> e.getSpanStart(h) == w.first && e.getSpanEnd(h) == w.second && h.sameLook(w.third) }) return
        have.forEach { e.removeSpan(it) }
        want.forEach { (a, b, span) -> e.setSpan(span, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }
}

/** "@Title" drawn as a pill: a round badge with the kind's mark, then the title. */
internal class ChipSpan(private val kind: String, private val tint: Int, private val ink: Int, private val dp: Float) : ReplacementSpan() {
    fun sameLook(o: ChipSpan) = kind == o.kind && tint == o.tint && ink == o.ink
    private val pad = 6 * dp
    private val badge = 15 * dp
    private val gap = 5 * dp

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        val w = paint.measureText(text, (start + 1).coerceAtMost(end), end)
        return (pad + badge + gap + w + pad + 2 * dp).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val fm = paint.fontMetrics
        val r = RectF(x + dp, y + fm.ascent - 2 * dp, x + getSize(paint, text, start, end, null) - dp, y + fm.descent + 2 * dp)
        val radius = r.height() / 2
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(tint, 0.20f) }
        canvas.drawRoundRect(r, radius, radius, fill)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(tint, 0.38f); style = Paint.Style.STROKE; strokeWidth = dp }
        canvas.drawRoundRect(r, radius, radius, edge)
        val cx = r.left + pad - dp + badge / 2
        val cy = r.centerY()
        canvas.drawCircle(cx, cy, badge / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(tint, 0.30f) })
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; style = Paint.Style.STROKE; strokeWidth = 1.4f * dp; strokeCap = Paint.Cap.ROUND }
        val s = badge * 0.5f
        when (kind) {
            "task" -> canvas.drawCircle(cx, cy, s / 2.2f, mark)
            "event" -> {
                val b = RectF(cx - s / 2, cy - s / 2.2f, cx + s / 2, cy + s / 2)
                canvas.drawRoundRect(b, s / 6, s / 6, mark)
                canvas.drawLine(b.left, b.top + s * 0.3f, b.right, b.top + s * 0.3f, mark)
            }
            else -> {
                val b = RectF(cx - s / 2.6f, cy - s / 2, cx + s / 2.6f, cy + s / 2)
                canvas.drawRoundRect(b, s / 7, s / 7, mark)
                canvas.drawLine(b.left + s * 0.18f, cy - s * 0.12f, b.right - s * 0.18f, cy - s * 0.12f, mark)
                canvas.drawLine(b.left + s * 0.18f, cy + s * 0.15f, b.right - s * 0.3f, cy + s * 0.15f, mark)
            }
        }
        val words = Paint(paint).apply { color = ink }
        canvas.drawText(text, (start + 1).coerceAtMost(end), end, r.left + pad - dp + badge + gap, y.toFloat(), words)
    }

    private fun withAlpha(c: Int, a: Float): Int = (c and 0x00FFFFFF) or ((a * 255).toInt() shl 24)
}

/**
 * Puts the keyboard away from Quado's box ([ComposerEdit]) too. Compose's own hide and clearFocus
 * (foundation 1.6.8) only reach Compose's text fields, so the places that drop the keyboard call
 * this as well (review, 7.5.1).
 */
fun dropKeyboard(context: Context) {
    val activity = context as? android.app.Activity ?: (context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity ?: return
    val v = activity.currentFocus as? ComposerEdit ?: return
    v.clearFocus()
    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(v.windowToken, 0)
}
