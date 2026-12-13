package com.quadrant.core.assist

/**
 * The model behind Quado, as the shared code sees it. Android runs one on the device;
 * other platforms may have none, in which case Quado answers from the words alone —
 * which covers most of what people actually ask it.
 */
interface Brain {
    /** False while a model is still being prepared, or always when there is none. */
    val ready: Boolean

    /** Runs one prompt and returns the raw text. May throw; Quado copes. */
    suspend fun answer(prompt: String): String
}

/**
 * True once [text] holds one balanced top level JSON object or array: both apps stop the model there, so a chatty
 * or looping answer can't burn the whole context.
 */
fun jsonComplete(text: CharSequence): Boolean {
    var depth = 0; var started = false; var inString = false; var escape = false
    for (c in text) {
        if (inString) { if (escape) escape = false else if (c == '\\') escape = true else if (c == '"') inString = false; continue }
        when (c) {
            '"' -> inString = true
            '{', '[' -> { depth++; started = true }
            '}', ']' -> { depth--; if (started && depth == 0) return true }
        }
    }
    return false
}
