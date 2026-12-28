// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeechSegmenterTest {
    private val rate = 1000
    private val segmenter = SpeechSegmenter(rate)

    /** Feeds [seconds] of audio with constant loudness in 100 ms frames, returns the completed segments. */
    private fun feed(seconds: Double, level: Int): List<ShortArray> =
        (0 until (seconds * 10).toInt()).mapNotNull { segmenter.add(ShortArray(rate / 10) { level.toShort() }) }

    @Test fun aPauseCompletesASegment() {
        assertEquals(emptyList(), feed(2.0, 3000))
        val segments = feed(1.0, 20)
        assertEquals(1, segments.size)
        assertTrue(segments.single().size in 2500..2800)
        feed(1.0, 3000)
        assertTrue(segmenter.finish()!!.size >= 1000)
    }

    @Test fun silenceAloneIsNeverTranscribed() {
        assertEquals(emptyList(), feed(60.0, 20))
        assertNull(segmenter.finish())
    }

    @Test fun sensitivityDecidesWhetherVeryQuietSpeechIsKept() {
        fun hears(sensitivity: Int, level: Int) = SpeechSegmenter(rate, sensitivity)
            .apply { repeat(10) { add(ShortArray(rate / 10) { level.toShort() }) } }.finish() != null
        assertTrue(hears(10, 50))
        assertTrue(!hears(5, 50))
        assertTrue(hears(5, 150))
        assertTrue(!hears(0, 150))
    }

    @Test fun speechWithoutPausesIsCutBeforeItGetsTooLong() {
        val segments = feed(70.0, 3000)
        assertEquals(2, segments.size)
        assertTrue(segments.all { it.size <= 30 * rate })
        assertEquals(70 * rate, segments.sumOf { it.size } + segmenter.finish()!!.size)
    }

    // levels measured on a Fairphone 6, one value per 100 ms: quiet speech after a louder sentence
    @Test fun quietSpeechAfterALoudSentenceIsKept() {
        feed(2.0, 800)
        feed(1.0, 20)
        val quiet = listOf(22, 16, 26, 39, 26, 40, 44, 183, 43, 297, 259, 258, 231, 83, 102, 78, 81, 116, 193, 102,
            110, 190, 153, 71, 16, 17, 11, 10, 16, 15, 20, 12, 15, 11, 8, 12)
        val segment = quiet.mapNotNull { level -> segmenter.add(ShortArray(rate / 10) { level.toShort() }) }.single()
        assertTrue(segment.size >= 1700) // the whole utterance from the first word on
    }
}
