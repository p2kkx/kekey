// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import kotlin.math.abs

private const val MAX_SECONDS = 30
private const val SEARCH_SECONDS = 5

/** Splits long recordings into pieces the model handles well, preferably cutting in pauses. */
fun audioChunks(samples: ShortArray, sampleRate: Int): List<IntRange> {
    val max = MAX_SECONDS * sampleRate
    val window = sampleRate / 10
    val chunks = ArrayList<IntRange>()
    var start = 0
    while (samples.size - start > max) {
        val from = start + max - SEARCH_SECONDS * sampleRate
        val quietest = (from..start + max - window step window).minBy { position ->
            (position until position + window).sumOf { abs(samples[it].toInt()) }
        }
        val cut = quietest + window / 2
        chunks.add(start until cut)
        start = cut
    }
    if (start < samples.size) chunks.add(start until samples.size)
    return chunks
}
