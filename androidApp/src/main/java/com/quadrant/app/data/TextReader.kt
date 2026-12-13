package com.quadrant.app.data

import com.quadrant.ui.*

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The words on a photo or screenshot, read on the phone by a text reader bundled with the
 * app — the picture goes nowhere. Used to bring in a list from another app, or from
 * paper, and to save a photographed page as a note.
 */
object TextReader {

    /** What was read: one entry per block (a list item, wrapped lines joined), and the full text. */
    data class Read(val items: List<String>, val text: String)

    suspend fun read(context: Context, uri: Uri): Result<Read> = runCatching {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(Result.success(it)) }
                    .addOnFailureListener { cont.resume(Result.failure(it)) }
            }.getOrThrow()
            // A block is usually one item; its wrapped lines belong together.
            val items = text.textBlocks.flatMap { block ->
                val lines = block.lines.map { it.text.trim() }.filter { it.isNotBlank() }
                // A block whose lines each start with a marker is several items, not one.
                val marked = lines.count { Regex("""^(?:[-*•○◯☐☑□✓✔O0C]\s|\[[ xX]?\]|\d{1,2}[.)]\s)""").containsMatchIn(it) }
                if (lines.size > 1 && marked * 2 >= lines.size) lines else listOf(lines.joinToString(" "))
            }
            Read(items, text.text)
        } finally {
            recognizer.close()
        }
    }
}
