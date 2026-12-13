package com.quadrant.app.widget

import com.quadrant.ui.*

import android.content.Context
import com.quadrant.core.time.*

/**
 * What a widget request just did, so the widget can say so. A widget can't hold a conversation,
 * so the line sits in the widget itself (with the time it happened) until something newer
 * replaces it or it is a couple of hours old.
 */
object WidgetFeedback {
    private const val PREFS = "widget_feedback"
    private const val KEEP_MS = 2 * 60 * 60 * 1000L

    data class Line(val text: String, val at: Long, val ok: Boolean)

    fun post(context: Context, which: Widgets, text: String, ok: Boolean = true) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(which.name, text).putLong(which.name + ".at", nowMillis()).putBoolean(which.name + ".ok", ok).apply()
    }

    fun latest(context: Context, which: Widgets): Line? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val text = p.getString(which.name, null) ?: return null
        val at = p.getLong(which.name + ".at", 0L)
        if (nowMillis() - at > KEEP_MS) return null
        return Line(text, at, p.getBoolean(which.name + ".ok", true))
    }

    /** "9:41", in the phone's own clock style. */
    fun time(context: Context, at: Long): String = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at))
}
