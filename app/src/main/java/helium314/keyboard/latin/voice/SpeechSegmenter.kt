// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import helium314.keyboard.latin.settings.Defaults
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Cuts a recording into pieces at speech pauses, so text can appear while the user is still speaking.
 * Loudness based, frames of about 100 ms are expected.
 * @param sensitivity 0 (loud speech only) to [MAX_SENSITIVITY] (very quiet speech)
 */
class SpeechSegmenter(private val sampleRate: Int, sensitivity: Int = Defaults.PREF_VOICE_SENSITIVITY) {
    // measured on a Fairphone 6: speech often only 100 to 300, pauses 10 to 60
    private val speechLevel = 100 * 2f.pow((Defaults.PREF_VOICE_SENSITIVITY - sensitivity) * 0.3f)
    private val minLevel = speechLevel * 0.6f // mean amplitude of 16 bit samples below this is silence

    private val frames = ArrayList<ShortArray>()
    private var length = 0
    private var silence = 0
    private var peak = 0

    /** @return a finished segment, or null if the current one is still going on */
    fun add(frame: ShortArray): ShortArray? {
        if (frame.isEmpty()) return null
        frames.add(frame)
        length += frame.size
        val level = frame.sumOf { abs(it.toInt()) } / frame.size
        peak = max(peak, level)
        silence = if (level < max(minLevel, peak / 8f)) silence + frame.size else 0
        val hasSpeech = peak >= speechLevel
        if (!hasSpeech) {
            // keep only a short lead in, transcribing silence produces made up words
            while (length > sampleRate / 2 && frames.size > 1) length -= frames.removeAt(0).size
            return null
        }
        return if (silence >= sampleRate * 7 / 10 || length >= sampleRate * MAX_SECONDS) take() else null
    }

    /** The remaining speech at the end of the recording, if any. */
    fun finish(): ShortArray? = if (peak >= speechLevel) take() else null

    private fun take(): ShortArray {
        val result = ShortArray(length)
        var offset = 0
        for (frame in frames) {
            frame.copyInto(result, offset)
            offset += frame.size
        }
        frames.clear()
        length = 0
        silence = 0
        peak = 0
        return result
    }

    companion object {
        const val MAX_SENSITIVITY = 10
        private const val MAX_SECONDS = 30
    }
}
