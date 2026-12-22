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

    @Test fun speechWithoutPausesIsCutBeforeItGetsTooLong() {
        val segments = feed(70.0, 3000)
        assertEquals(2, segments.size)
        assertTrue(segments.all { it.size <= 30 * rate })
        assertEquals(70 * rate, segments.sumOf { it.size } + segmenter.finish()!!.size)
    }
}
