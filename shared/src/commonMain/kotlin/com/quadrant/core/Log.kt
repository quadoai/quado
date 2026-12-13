package com.quadrant.core

/**
 * The little bit of logging the shared code does. Each platform points it at whatever it
 * uses — Android at Logcat, desktop at the console — and it prints nothing until it does.
 */
object Log {
    /** tag, message, throwable. */
    var handler: ((String, String, Throwable?) -> Unit)? = null

    fun d(tag: String, message: String) { handler?.invoke(tag, message, null) }
    fun w(tag: String, message: String, error: Throwable? = null) { handler?.invoke(tag, message, error) }
}
