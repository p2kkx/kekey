// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.glide

import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.utils.Log
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.ln

// exponential, so that Suggest's "within 7% of the best score" means "about one log likelihood unit"
internal fun glideScore(logLikelihood: Float): Int =
    (1_000_000 * exp(logLikelihood / SCORE_SCALE.toDouble())).toInt().coerceAtLeast(1)

private const val SCORE_SCALE = 14f

/** Connects [GlideDecoder] with the dictionaries. Words of the read-only main dictionary are loaded once. */
class GlideTyping {
    private class Loaded(val words: List<GlideWord>) {
        val decoders = ConcurrentHashMap<String, GlideDecoder>()
    }

    private val mainWords = Collections.synchronizedMap(WeakHashMap<Dictionary, Loaded>())
    private val loading = ConcurrentHashMap.newKeySet<Dictionary>()
    private val userWords = ConcurrentHashMap<Dictionary, Loaded>()
    private val loader = Executors.newSingleThreadExecutor()

    // shortcut: user words learned during an input session become swipeable in the next one
    fun invalidateUserWords() = userWords.clear()

    fun suggest(
        pointers: InputPointers, keyboard: Keyboard, dictionaries: List<Dictionary>, ngramContext: NgramContext,
        weight: Float, blockOffensive: Boolean
    ): List<SuggestedWordInfo> {
        val keys = keyboard.sortedKeys.filter { Character.isLetter(it.code) }
        if (keys.isEmpty()) return emptyList()
        val signature = keys.joinToString { "${Character.toLowerCase(it.code)}:${it.x},${it.y}" }
        val results = HashMap<String, SuggestedWordInfo>()
        val frequencyInContext = { word: String -> dictionaries.maxOf { it.getFrequencyInContext(ngramContext, word) } }
        for (dictionary in dictionaries) {
            val loaded = load(dictionary) ?: continue
            val decoder = loaded.decoders.getOrPut(signature) {
                val centers = keys.associate {
                    Character.toLowerCase(it.code).toChar() to floatArrayOf(it.x + it.width / 2f, it.y + it.height / 2f)
                }
                GlideDecoder(GlideLayout(centers, keyboard.mMostCommonKeyWidth.toFloat()), loaded.words)
            }
            val matches = decoder.decode(
                pointers.xCoordinates, pointers.yCoordinates, pointers.times, pointers.pointerSize, MAX_RESULTS, frequencyInContext
            )
            for (match in matches) {
                if (blockOffensive && match.word.offensive) continue
                // log likelihoods are shifted to positive integers, so they stay comparable between languages
                val score = glideScore(match.score + WEIGHT_FACTOR * ln(weight))
                val previous = results[match.word.word]
                if (previous != null && previous.mScore >= score) continue
                results[match.word.word] = SuggestedWordInfo(
                    match.word.word, "", score, SuggestedWordInfo.KIND_CORRECTION, dictionary,
                    SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
                )
            }
        }
        val adjustments = CorrectionMemory.instance.adjustments(results.keys)
        if (adjustments.isEmpty()) return results.values.toList()
        return results.values.map { info ->
            val adjustment = adjustments[info.mWord] ?: return@map info
            SuggestedWordInfo(
                info.mWord, "", (info.mScore * exp(adjustment / SCORE_SCALE.toDouble())).toInt().coerceAtLeast(1), info.mKindAndFlags,
                info.mSourceDict, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
            )
        }
    }

    private fun load(dictionary: Dictionary): Loaded? {
        if (dictionary.mDictType != Dictionary.TYPE_MAIN)
            return userWords.getOrPut(dictionary) { read(dictionary) }
        mainWords[dictionary]?.let { return it }
        // reading a main dictionary takes a while, gestures give no result for that language until then
        if (loading.add(dictionary)) loader.execute {
            try {
                mainWords[dictionary] = read(dictionary)
            } catch (e: Exception) {
                Log.e(TAG, "could not read words of ${dictionary.mLocale}", e)
            } finally {
                loading.remove(dictionary)
            }
        }
        return null
    }

    /** Loads main dictionaries ahead of the first gesture. */
    fun preload(dictionary: Dictionary) {
        load(dictionary)
    }

    private fun read(dictionary: Dictionary): Loaded {
        val words = ArrayList<GlideWord>()
        dictionary.forEachWord { word, probability, offensive -> words.add(GlideWord(word, probability, offensive)) }
        return Loaded(words)
    }

    private companion object {
        const val TAG = "GlideTyping"
        const val MAX_RESULTS = 18
        const val WEIGHT_FACTOR = 10f
    }
}
