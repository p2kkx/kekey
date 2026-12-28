// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.glide

import java.io.File
import java.nio.ByteBuffer
import java.util.Random
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlideDecoderTest {
    private val keyWidth = 100f
    private val keys = buildMap {
        listOf("qwertzuiopü" to 0f, "asdfghjklöä" to 25f, "yxcvbnm" to 175f).forEachIndexed { row, (chars, offset) ->
            chars.forEachIndexed { col, c -> put(c, floatArrayOf(offset + col * keyWidth + 50f, row * 150f + 75f)) }
        }
    }
    private val layout = GlideLayout(keys, keyWidth)

    @Test fun decodesExactSwipes() {
        val words = listOf("hallo", "haus", "Straße", "über", "don't", "café").map { GlideWord(it, 100) }
        val decoder = GlideDecoder(layout, words)
        words.forEach { word ->
            val (x, y) = swipe(word.word, Random(1), 0f)
            assertEquals(word.word, decoder.decode(x, y, IntArray(x.size), x.size, 3).first().word.word)
        }
    }

    @Test fun umlautsAndSharpSAreSwipedViaTheirBaseKeys() {
        val plain = GlideLayout(keys.filterKeys { it !in "äöü" }, keyWidth)
        val words = listOf("schön", "über", "Mädchen", "Straße", "groß").map { GlideWord(it, 100) }
        val decoder = GlideDecoder(plain, words)
        listOf("schon", "uber", "Madchen", "Strase", "gros").forEachIndexed { i, traced ->
            val (x, y) = swipe(traced, Random(1), 0f)
            assertEquals(words[i].word, decoder.decode(x, y, IntArray(x.size), x.size, 3).first().word.word)
        }
    }

    @Test fun ignoresTapsAndUnmappableWords() {
        val decoder = GlideDecoder(layout, listOf(GlideWord("привет", 100), GlideWord("aa", 100), GlideWord("123", 100)))
        assertTrue(decoder.decode(intArrayOf(50, 60), intArrayOf(225, 225), intArrayOf(0, 20), 2, 3).isEmpty())
        assertTrue(decoder.decode(intArrayOf(), intArrayOf(), intArrayOf(), 0, 3).isEmpty())
    }

    private fun best(words: List<GlideWord>, points: List<Triple<Int, Int, Int>>, context: (String) -> Int = { -1 }) =
        GlideDecoder(layout, words).decode(points.map { it.first }.toIntArray(), points.map { it.second }.toIntArray(),
            points.map { it.third }.toIntArray(), points.size, 3, context).first().word.word

    @Test fun previousWordsDecideBetweenSimilarWords() {
        val words = listOf(GlideWord("hat", 150), GlideWord("Hat", 140))
        val swipe = swipe("hat", Random(1), 0f).let { (x, y) -> x.indices.map { Triple(x[it], y[it], it * 10) } }
        assertEquals("hat", best(words, swipe))
        assertEquals("Hat", best(words, swipe) { if (it == "Hat") 200 else -1 })
    }

    @Test fun slowingDownOnAKeyMeansItsLetter() {
        val words = listOf(GlideWord("wz", 150), GlideWord("wuz", 140)) // u is one key beyond z
        // along the top row from w over z to u and back to z, compared with and without a stop on r
        val row = listOf(GlideWord("wz", 150), GlideWord("wrz", 145))
        fun swipe(stop: Int) = (150..550 step 20).runningFold(Triple(150, 75, 0)) { last, x ->
            Triple(x, 75, last.third + if (kotlin.math.abs(x - 350) < 30) stop else 10)
        }
        assertEquals("wz", best(row, swipe(10)))
        assertEquals("wrz", best(row, swipe(100)))
        assertEquals("wuz", best(words, listOf(150, 250, 350, 450, 550, 650, 600, 550).mapIndexed { i, x -> Triple(x, 75, i * 30) }))
    }

    @Test fun germanAccuracy() = accuracy("src/main/assets/dicts/main_de.dict")

    @Test fun englishAccuracy() = accuracy("src/main/assets/dicts/main_en-US.dict")

    private fun accuracy(path: String) {
        val words = readDictionary(File(path))
        assertTrue(words.size >= 10_000, "only ${words.size} words")
        val decoder = GlideDecoder(layout, words)
        val random = Random(42)
        // frequent words are typed more often, so sample proportionally to the (log scaled) frequency
        val typable = words.filter { w -> w.frequency > 0 && w.word.length > 1 && w.word.all { it.isLetter() } }
            .sortedByDescending { it.frequency }.take(10_000)
        val total = 600
        var top1 = 0
        var top3 = 0
        var nanos = 0L
        repeat(total) {
            val word = typable[random.nextInt(typable.size)].word
            val (x, y) = swipe(word, random, 0.22f)
            val start = System.nanoTime()
            val result = decoder.decode(x, y, IntArray(x.size), x.size, 3).map { it.word.word.lowercase() }
            nanos += System.nanoTime() - start
            if (result.firstOrNull() == word.lowercase()) top1++
            if (word.lowercase() in result) top3++
        }
        println("$path: top1=${100.0 * top1 / total}% top3=${100.0 * top3 / total}% ms=${nanos / 1e6 / total}")
        assertTrue(top1 >= total * 0.85, "top1 ${top1 * 100 / total}%")
        assertTrue(top3 >= total * 0.95, "top3 ${top3 * 100 / total}%")
        assertTrue(nanos / total < 50_000_000, "too slow: ${nanos / total / 1_000_000} ms")
    }

    /** Synthetic finger path: noisy key targets, rounded corners, a sample every 20 units. */
    private fun swipe(word: String, random: Random, noise: Float): Pair<IntArray, IntArray> {
        val targets = layout.keyPath(word)!!.map {
            floatArrayOf(it[0] + random.nextGaussian().toFloat() * noise * keyWidth,
                it[1] + random.nextGaussian().toFloat() * noise * keyWidth)
        }
        val points = ArrayList<FloatArray>()
        targets.zipWithNext { a, b ->
            val steps = (hypot(b[0] - a[0], b[1] - a[1]) / 20).toInt() + 1
            for (i in 0 until steps)
                points.add(floatArrayOf(a[0] + (b[0] - a[0]) * i / steps, a[1] + (b[1] - a[1]) * i / steps))
        }
        points.add(targets.last())
        val window = if (noise > 0) 2 else 0
        val smooth = points.indices.map { i ->
            val w = minOf(window, i, points.lastIndex - i)
            val part = points.subList(i - w, i + w + 1)
            floatArrayOf(part.map { it[0] }.average().toFloat(), part.map { it[1] }.average().toFloat())
        }
        return smooth.map { it[0].toInt() }.toIntArray() to smooth.map { it[1].toInt() }.toIntArray()
    }

    /** Minimal reader for the AOSP binary dictionary format version 2, words and frequencies only. */
    private fun readDictionary(file: File): List<GlideWord> {
        val buffer = ByteBuffer.wrap(file.readBytes())
        val words = ArrayList<GlideWord>()
        fun byte() = buffer.get().toInt() and 0xFF
        fun char(first: Int) = if (first >= 0x20) first else (first shl 16) or (byte() shl 8) or byte()
        fun readArray(position: Int, prefix: String) {
            buffer.position(position)
            var count = byte()
            if (count >= 0x80) count = ((count and 0x7F) shl 8) or byte()
            repeat(count) {
                val flags = byte()
                val word = StringBuilder(prefix)
                if (flags and 0x20 != 0) {
                    while (true) {
                        val b = byte()
                        if (b == 0x1F) break
                        word.appendCodePoint(char(b))
                    }
                } else word.appendCodePoint(char(byte()))
                val frequency = if (flags and 0x10 != 0) byte() else -1
                if (frequency >= 0 && flags and 0x02 == 0) words.add(GlideWord(word.toString(), frequency))
                val addressPosition = buffer.position()
                var address = 0
                repeat(flags ushr 6) { address = (address shl 8) or byte() }
                if (flags and 0x08 != 0) {
                    val size = buffer.short.toInt() and 0xFFFF
                    buffer.position(buffer.position() + size - 2)
                }
                if (flags and 0x04 != 0) {
                    do {
                        val bigram = byte()
                        buffer.position(buffer.position() + ((bigram and 0x30) shr 4))
                    } while (bigram and 0x80 != 0)
                }
                if (flags ushr 6 != 0) {
                    val next = buffer.position()
                    readArray(addressPosition + address, word.toString())
                    buffer.position(next)
                }
            }
        }
        readArray(buffer.getInt(8), "")
        return words
    }
}
