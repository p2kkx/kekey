// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.glide

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** [frequency] is the log scaled dictionary probability, 0..255. */
class GlideWord(val word: String, val frequency: Int, val offensive: Boolean = false)

/** [score] is a log likelihood, higher is better. */
class GlideMatch(val word: GlideWord, val score: Float)

/** Key centers of the current layout by lowercase letter. */
class GlideLayout(private val keys: Map<Char, FloatArray>, val keyWidth: Float) {
    /** Key centers a finger passes for [word], or null if the word can't be typed on this layout. */
    fun keyPath(word: String): List<FloatArray>? {
        val path = ArrayList<FloatArray>(word.length)
        for (c in word) {
            if (c.isDigit()) return null
            if (!c.isLetter()) continue // apostrophes and hyphens are not swiped
            val key = keyFor(c.lowercaseChar()) ?: return null
            if (path.lastOrNull() !== key) path.add(key)
        }
        return path
    }

    private fun keyFor(c: Char): FloatArray? = keys[c]
        ?: keys[if (c == 'ß') 's' else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]]
}

/** Open source glide typing: compares the finger trace with the ideal trace of each word (position and shape). */
class GlideDecoder(private val layout: GlideLayout, words: List<GlideWord>) {
    private class Entry(val word: GlideWord, val first: FloatArray, val last: FloatArray, val length: Float)

    private val entriesByFirstKey: Map<FloatArray, List<Entry>> = words.mapNotNull { word ->
        val path = layout.keyPath(word.word)
        if (path == null || path.size < 2) null
        else Entry(word, path.first(), path.last(), length(path))
    }.groupBy { it.first }

    fun decode(x: IntArray, y: IntArray, size: Int, maxResults: Int): List<GlideMatch> {
        if (size < 2) return emptyList()
        val trace = List(size) { floatArrayOf(x[it].toFloat(), y[it].toFloat()) }
        val traceLength = length(trace)
        val kw = layout.keyWidth
        if (traceLength < kw / 2) return emptyList()
        val gesture = resample(trace, traceLength)
        val gestureShape = normalize(gesture)
        val start = trace.first()
        val end = trace.last()
        val matches = ArrayList<GlideMatch>()
        for ((firstKey, entries) in entriesByFirstKey) {
            val startDistance = distance(start, firstKey) / kw
            if (startDistance > 1.3f) continue
            for (entry in entries) {
                val endDistance = distance(end, entry.last) / kw
                if (endDistance > 1.5f || abs(entry.length - traceLength) > 0.35f * traceLength + 1.5f * kw) continue
                val ideal = resample(layout.keyPath(entry.word.word)!!, entry.length)
                val location = meanDistance(gesture, ideal) / kw
                val shape = meanDistance(gestureShape, normalize(ideal))
                val cost = sq(location / LOCATION_SIGMA) + sq(shape / SHAPE_SIGMA) +
                        sq(startDistance / END_SIGMA) + sq(endDistance / END_SIGMA)
                matches.add(GlideMatch(entry.word, -cost / 2 + FREQUENCY_WEIGHT * entry.word.frequency / 255f))
            }
        }
        matches.sortByDescending { it.score }
        return matches.take(maxResults)
    }

    private fun sq(value: Float) = value * value

    private fun distance(a: FloatArray, b: FloatArray) = hypot(a[0] - b[0], a[1] - b[1])

    private fun length(path: List<FloatArray>): Float {
        var sum = 0f
        for (i in 1 until path.size) sum += distance(path[i - 1], path[i])
        return sum
    }

    /** [POINTS] equidistant points along [path], as x0, y0, x1, y1, ... */
    private fun resample(path: List<FloatArray>, length: Float): FloatArray {
        val result = FloatArray(POINTS * 2)
        var segment = 1
        var walked = 0f
        for (i in 0 until POINTS) {
            val target = length * i / (POINTS - 1)
            while (segment < path.lastIndex && walked + distance(path[segment - 1], path[segment]) < target) {
                walked += distance(path[segment - 1], path[segment])
                segment++
            }
            val a = path[segment - 1]
            val b = path[segment]
            val segmentLength = distance(a, b)
            val t = if (segmentLength == 0f) 0f else ((target - walked) / segmentLength).coerceIn(0f, 1f)
            result[2 * i] = a[0] + (b[0] - a[0]) * t
            result[2 * i + 1] = a[1] + (b[1] - a[1]) * t
        }
        return result
    }

    /** Centered and scaled to unit size, so only the shape remains. */
    private fun normalize(points: FloatArray): FloatArray {
        var sumX = 0f
        var sumY = 0f
        var minX = points[0]
        var maxX = points[0]
        var minY = points[1]
        var maxY = points[1]
        for (i in points.indices step 2) {
            sumX += points[i]
            sumY += points[i + 1]
            minX = minOf(minX, points[i])
            maxX = maxOf(maxX, points[i])
            minY = minOf(minY, points[i + 1])
            maxY = maxOf(maxY, points[i + 1])
        }
        val scale = max(max(maxX - minX, maxY - minY), layout.keyWidth)
        val centerX = sumX / POINTS
        val centerY = sumY / POINTS
        return FloatArray(points.size) { (points[it] - if (it % 2 == 0) centerX else centerY) / scale }
    }

    private fun meanDistance(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (i in a.indices step 2) sum += hypot(a[i] - b[i], a[i + 1] - b[i + 1])
        return sum / POINTS
    }

    private companion object {
        const val POINTS = 32
        const val LOCATION_SIGMA = 0.25f // key widths
        const val SHAPE_SIGMA = 0.06f
        const val END_SIGMA = 0.5f // key widths
        const val FREQUENCY_WEIGHT = 12f
    }
}
