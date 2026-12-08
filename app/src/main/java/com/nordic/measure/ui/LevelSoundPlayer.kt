package com.nordic.measure.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Short beeps for the level's "hot / cold" guidance.
 *
 * Plays on the notification stream so it follows the ringer: in silent or
 * vibrate mode no sound is played and the guidance falls back to vibration only.
 */
class LevelSoundPlayer(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    // ToneGenerator can throw if the audio system can't allocate a track; sound is optional.
    private val toneGenerator: ToneGenerator? =
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, TONE_VOLUME) }.getOrNull()

    /** True when the ringer is in silent/vibrate mode, so only vibration is used. */
    val isMuted: Boolean
        get() = audioManager?.ringerMode != AudioManager.RINGER_MODE_NORMAL

    fun beep() = play(ToneGenerator.TONE_PROP_BEEP, durationMs = 40)

    fun levelChime() = play(ToneGenerator.TONE_PROP_ACK, durationMs = 220)

    fun release() {
        toneGenerator?.release()
    }

    private fun play(tone: Int, durationMs: Int) {
        if (isMuted) return
        toneGenerator?.startTone(tone, durationMs)
    }

    private companion object {
        const val TONE_VOLUME = 80
    }
}
