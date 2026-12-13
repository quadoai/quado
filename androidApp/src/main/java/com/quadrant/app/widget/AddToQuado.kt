package com.quadrant.app.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * "Add to Quado" in every app's text selection menu (2026-11-28, the user: Quado should be
 * everywhere, the way a password manager offers to fill in). Select words in any app (a message,
 * an email, a web page), pick Add to Quado, and Quado's sheet opens over that app and acts on the
 * words straight away, the way it does everywhere: the day, the time and the box read, with an Undo.
 * Nothing is read unless they pick it, and the words go no further than this phone.
 */
class AddToQuadoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val words = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty().take(2_000)
        if (words.isNotBlank()) startActivity(quickAssistIntent(this, words))
        finish()
    }
}
