package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.Log
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl

/**
 * The same fourteen tones the phone plays, from the same files, so the two apps sound alike.
 * Clips are opened once and rewound to play again; a machine with no audio device simply
 * gets silence rather than an error.
 */
enum class Sound(val file: String) {
    TAP("sfx_tap"),
    ADD("sfx_add"),
    DONE("sfx_done"),
    DELETE("sfx_delete"),
    UNDO("sfx_undo"),
    SWIPE("sfx_swipe"),
    OPEN("sfx_open"),
    CLOSE("sfx_close"),
    SEND("sfx_send"),
    REPLY("sfx_reply"),
    TIMER_START("sfx_timer_start"),
    TIMER_END("sfx_timer_end"),
    NOPE("sfx_nope"),
    WELCOME("sfx_welcome"),
}

object Sfx {
    @Volatile var enabled: Boolean = true

    private val clips = HashMap<Sound, Clip?>()

    private fun clip(sound: Sound): Clip? = clips.getOrPut(sound) {
        runCatching {
            val stream = Sfx::class.java.getResourceAsStream("/sfx/${sound.file}.wav") ?: return@runCatching null
            val audio = AudioSystem.getAudioInputStream(stream.buffered())
            AudioSystem.getClip().apply { open(audio) }
        }.onFailure { Log.w("Sfx", "no sound for ${sound.file}: ${it.message}") }.getOrNull()
    }

    fun play(sound: Sound) {
        if (!enabled) return
        val c = clip(sound) ?: return
        runCatching {
            if (c.isRunning) c.stop()
            c.framePosition = 0
            // Desktop speakers are further away than a phone's, so these play at full level.
            (c.getControl(FloatControl.Type.MASTER_GAIN) as? FloatControl)?.value = 0f
            c.start()
        }
    }
}
