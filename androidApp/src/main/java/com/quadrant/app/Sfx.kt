package com.quadrant.app

import com.quadrant.ui.*

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.staticCompositionLocalOf
import com.quadrant.core.Log

/**
 * The app's voice. Every sound is a short, soft tone from the same pentatonic set, so two
 * that land together still sound like music rather than a machine — a tick for a tap, two
 * notes up for something new, a fifth for something finished, the same two notes backwards
 * for undoing it.
 *
 * Nothing here ever blocks: the pool loads in the background and a sound that is not ready
 * yet is simply skipped. Turned off in Settings, [play] returns immediately.
 */
/** The sound file for each [Sound] (the enum itself is shared, in :ui). */
private val Sound.res: Int get() = when (this) {
    Sound.TAP -> R.raw.sfx_tap
    Sound.ADD -> R.raw.sfx_add
    Sound.DONE -> R.raw.sfx_done
    Sound.DELETE -> R.raw.sfx_delete
    Sound.UNDO -> R.raw.sfx_undo
    Sound.SWIPE -> R.raw.sfx_swipe
    Sound.OPEN -> R.raw.sfx_open
    Sound.CLOSE -> R.raw.sfx_close
    Sound.SEND -> R.raw.sfx_send
    Sound.REPLY -> R.raw.sfx_reply
    Sound.TIMER_START -> R.raw.sfx_timer_start
    Sound.TIMER_END -> R.raw.sfx_timer_end
    Sound.NOPE -> R.raw.sfx_nope
    Sound.WELCOME -> R.raw.sfx_welcome
}

object Sfx {
    private var pool: SoundPool? = null
    private val ids = HashMap<Sound, Int>()
    private val ready = HashSet<Int>()

    /** Follows the setting; nothing plays until the app says otherwise. */
    @Volatile var enabled: Boolean = true

    /** Full: the tones are short and soft by design, so they need the level to be heard. */
    private const val VOLUME = 1.0f

    fun init(context: Context) {
        if (pool != null) return
        val attrs = AudioAttributes.Builder()
            // Media, not "sonification": the sonification stream follows the system volume,
            // which on most phones sits far below the one the person actually turns up.
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
        p.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) ready += sampleId }
        runCatching {
            Sound.entries.forEach { ids[it] = p.load(context.applicationContext, it.res, 1) }
        }.onFailure { Log.w("Sfx", "could not load the sounds: ${it.message}") }
        pool = p
    }

    fun play(sound: Sound, volume: Float = VOLUME) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[sound] ?: return
        if (id !in ready) return
        runCatching { p.play(id, volume, volume, 1, 0, 1f) }
    }

    fun release() {
        pool?.release()
        pool = null
        ids.clear()
        ready.clear()
    }
}

