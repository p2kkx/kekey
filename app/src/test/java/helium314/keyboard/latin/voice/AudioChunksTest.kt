// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioChunksTest {
    private val rate = 1000

    @Test fun shortAudioStaysWhole() {
        assertEquals(listOf(0 until 5000), audioChunks(ShortArray(5000), rate))
        assertEquals(emptyList(), audioChunks(ShortArray(0), rate))
    }

    @Test fun longAudioIsCutInAPause() {
        val samples = ShortArray(70_000) { 1000 }
        samples.fill(0, 27_000, 27_200)
        val chunks = audioChunks(samples, rate)
        assertTrue(chunks.first().last in 27_000..27_200, "cut at ${chunks.first().last}")
        assertTrue(chunks.all { it.last - it.first < 30_000 })
        assertEquals(samples.size, chunks.sumOf { it.count() })
        chunks.zipWithNext { a, b -> assertEquals(a.last + 1, b.first) }
    }
}
