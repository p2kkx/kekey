// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.glide

import java.io.File
import kotlin.math.min
import kotlin.math.pow

/**
 * Remembers which glide typed words the user deleted and what replaced them. Stays on the device.
 * The caller decides whether learning is allowed (never in password or incognito fields).
 */
class CorrectionMemory(private val file: File?, private val now: () -> Long = System::currentTimeMillis) {
    private class Entry(var count: Float, var time: Long)

    private val rejections = HashMap<String, Entry>()
    private val pairs = HashMap<Pair<String, String>, Entry>() // wrong to right
    private var pending: String? = null

    init {
        if (file?.isFile == true) file.forEachLine { line ->
            val parts = line.split('\t')
            val count = parts.getOrNull(parts.size - 2)?.toFloatOrNull() ?: return@forEachLine
            val time = parts.last().toLongOrNull() ?: return@forEachLine
            if (parts[0] == "R" && parts.size == 4) rejections[parts[1]] = Entry(count, time)
            if (parts[0] == "P" && parts.size == 5) pairs[parts[1] to parts[2]] = Entry(count, time)
        }
    }

    /** The gestured [word] was deleted. */
    @Synchronized fun rejected(typed: String) {
        val word = typed.lowercase() // suggestions are capitalised later than we see the candidates
        add(rejections, word, 1f)
        pending = word
        save()
    }

    /** A word was committed, possibly the replacement for a deleted one. */
    @Synchronized fun committed(typed: String) {
        val word = typed.lowercase()
        val wrong = pending
        pending = null
        if (wrong != null && wrong != word) replaced(wrong, word)
        else if (rejections.remove(word) != null) save() // accepted after all
    }

    @Synchronized fun replaced(typedWrong: String, typedRight: String) {
        val wrong = typedWrong.lowercase()
        val right = typedRight.lowercase()
        pending = null
        if (wrong == right) return
        pairs.remove(right to wrong)
        add(pairs, wrong to right, 1f)
        save()
    }

    /** Log likelihood changes for [candidates] of one gesture. */
    @Synchronized fun adjustments(candidates: Collection<String>): Map<String, Float> {
        if (rejections.isEmpty() && pairs.isEmpty()) return emptyMap()
        val words = candidates.groupBy { it.lowercase() }
        val result = HashMap<String, Float>()
        fun shift(word: String, amount: Float) = words[word]?.forEach { result[it] = (result[it] ?: 0f) + amount }
        for (word in words.keys) rejections[word]?.let { shift(word, -REJECTION_WEIGHT * faded(it)) }
        for ((pair, entry) in pairs) {
            val (wrong, right) = pair
            if (wrong !in words || right !in words) continue
            shift(right, PAIR_WEIGHT * faded(entry))
            shift(wrong, -PAIR_WEIGHT * faded(entry))
        }
        return result
    }

    @Synchronized fun clear() {
        rejections.clear()
        pairs.clear()
        pending = null
        file?.delete()
    }

    private fun faded(entry: Entry) = min(entry.count, MAX_COUNT) * 0.5f.pow((now() - entry.time).toFloat() / HALF_LIFE)

    private fun <K> add(map: HashMap<K, Entry>, key: K, amount: Float) {
        val entry = map[key]
        map[key] = Entry((entry?.let { faded(it) } ?: 0f) + amount, now())
        if (map.size > MAX_ENTRIES) map.entries.minByOrNull { it.value.time }?.let { map.remove(it.key) }
    }

    private fun save() {
        val target = file ?: return
        val text = buildString {
            rejections.forEach { (word, e) -> append("R\t$word\t${e.count}\t${e.time}\n") }
            pairs.forEach { (pair, e) -> append("P\t${pair.first}\t${pair.second}\t${e.count}\t${e.time}\n") }
        }
        // write and rename, so a crash never leaves a half written file
        val temp = File(target.path + ".tmp")
        runCatching {
            temp.writeText(text)
            temp.renameTo(target)
        }
    }

    companion object {
        private const val REJECTION_WEIGHT = 0.5f
        private const val PAIR_WEIGHT = 1.5f
        private const val MAX_COUNT = 4f
        private const val MAX_ENTRIES = 1000
        private const val HALF_LIFE = 30f * 24 * 60 * 60 * 1000

        /** Replaced by a persistent instance when the app starts. */
        var instance = CorrectionMemory(null)
    }
}
