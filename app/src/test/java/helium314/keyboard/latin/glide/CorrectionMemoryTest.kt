// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.glide

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CorrectionMemoryTest {
    private var time = 0L
    private val file = File.createTempFile("corrections", ".txt").apply { delete(); deleteOnExit() }
    private val memory = CorrectionMemory(file) { time }
    private val candidates = listOf("Haus", "Hans", "Hand")

    private fun CorrectionMemory.delta(word: String) = adjustments(candidates)[word] ?: 0f

    @Test fun replacementMovesPreferenceToTheCorrectedWord() {
        memory.rejected("Haus")
        memory.committed("Hans")
        assertTrue(memory.delta("Hans") > 1f)
        assertTrue(memory.delta("Haus") < -1f)
        assertEquals(0f, memory.delta("Hand"))
    }

    @Test fun plainDeletionCountsOnlyWeakly() {
        memory.rejected("Haus")
        assertTrue(memory.delta("Haus") in -1f..-0.1f)
    }

    @Test fun choosingASuggestionCountsAndTheReverseChoiceUndoesIt() {
        memory.replaced("Haus", "Hans")
        assertTrue(memory.delta("Hans") > 1f)
        memory.replaced("Hans", "Haus")
        assertTrue(memory.delta("Haus") > memory.delta("Hans"))
    }

    @Test fun pairsOnlyApplyIfBothWordsAreCandidates() {
        memory.replaced("Haus", "Hans")
        assertEquals(emptyMap(), memory.adjustments(listOf("Hans", "Hand")))
    }

    @Test fun oldEntriesFade() {
        memory.replaced("Haus", "Hans")
        val fresh = memory.delta("Hans")
        time += 30L * 24 * 60 * 60 * 1000
        assertEquals(fresh / 2, memory.delta("Hans"), 0.01f)
    }

    @Test fun survivesRestartAndClearRemovesEverything() {
        memory.replaced("Haus", "Hans")
        assertEquals(memory.delta("Hans"), CorrectionMemory(file) { time }.delta("Hans"))
        memory.clear()
        assertEquals(0f, memory.delta("Hans"))
        assertEquals(0f, CorrectionMemory(file) { time }.delta("Hans"))
    }

    @Test fun capitalisationDoesNotMatter() {
        memory.replaced("Haus", "Hans")
        val adjustments = memory.adjustments(listOf("haus", "hans"))
        assertTrue(adjustments.getValue("hans") > 1f)
        assertTrue(adjustments.getValue("haus") < -1f)
    }

    @Test fun ignoresBrokenFiles() {
        file.writeText("garbage\nP\tonly-two\nR\tHaus\tx\ty\n")
        assertEquals(0f, CorrectionMemory(file) { time }.delta("Haus"))
    }
}
