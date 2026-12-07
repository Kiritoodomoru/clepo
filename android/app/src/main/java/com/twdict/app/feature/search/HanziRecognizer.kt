package com.twdict.app.feature.search

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Normalized template for a single Traditional Hanzi character, built from
 * animCJK `medians_json` stroke polylines.
 */
data class HanziTemplate(
    val char: String,
    val strokeCount: Int,
    val strokes: List<FloatArray>,
)

/**
 * 100% offline Traditional Hanzi handwriting recognizer.
 *
 * Compares user-drawn strokes against normalized & resampled `animCJK` stroke
 * medians from `hanzi_chars`, supporting both standard stroke order and minor
 * stroke-order / stroke-count variations.
 */
class HanziRecognizer(
    templates: List<HanziTemplate>,
) {
    private val templatesByStrokeCount: Map<Int, List<HanziTemplate>> =
        templates.groupBy { it.strokeCount }

    val templateCount: Int = templates.size

    fun recognize(
        drawnStrokes: List<List<Pair<Float, Float>>>,
        limit: Int = 10,
    ): List<String> {
        if (drawnStrokes.isEmpty() || templatesByStrokeCount.isEmpty()) return emptyList()

        val normalizedDrawn = normalizeAndResample(drawnStrokes)
        if (normalizedDrawn.isEmpty()) return emptyList()

        val n = normalizedDrawn.size
        val minStrokes = (n - 1).coerceAtLeast(1)
        val maxStrokes = n + 2

        val scored = ArrayList<Pair<String, Float>>(256)

        for (m in minStrokes..maxStrokes) {
            val bucket = templatesByStrokeCount[m] ?: continue
            for (template in bucket) {
                val score = computeCharacterScore(normalizedDrawn, template.strokes)
                scored.add(template.char to score)
            }
        }

        scored.sortBy { it.second }
        return scored.take(limit).map { it.first }
    }

    private fun computeCharacterScore(
        drawn: List<FloatArray>,
        template: List<FloatArray>,
    ): Float {
        val n = drawn.size
        val m = template.size
        val cost = Array(n) { FloatArray(m) }

        for (i in 0 until n) {
            val ds = drawn[i]
            for (j in 0 until m) {
                val ts = template[j]
                val dist = averagePointDistance(ds, ts)
                val orderPenalty = ORDER_PENALTY_WEIGHT * abs(i - j)
                cost[i][j] = dist + orderPenalty
            }
        }

        return when {
            m == n -> {
                var inOrderSum = 0f
                for (i in 0 until n) {
                    inOrderSum += cost[i][i]
                }
                val inOrderScore = inOrderSum / n
                val greedyScore = greedyBipartiteMatchCost(cost, n, m) / n
                min(inOrderScore, greedyScore * 1.04f)
            }
            m > n -> {
                val greedyScore = greedyBipartiteMatchCost(cost, n, m) / n
                greedyScore + EXTRA_TEMPLATE_STROKE_PENALTY * (m - n)
            }
            else -> {
                val greedyScore = greedyBipartiteMatchCost(cost, n, m) / m
                greedyScore + EXTRA_DRAWN_STROKE_PENALTY * (n - m)
            }
        }
    }

    private fun greedyBipartiteMatchCost(
        cost: Array<FloatArray>,
        n: Int,
        m: Int,
    ): Float {
        val usedRow = BooleanArray(n)
        val usedCol = BooleanArray(m)
        val pairsToPick = min(n, m)
        var total = 0f

        repeat(pairsToPick) {
            var bestI = -1
            var bestJ = -1
            var bestVal = Float.MAX_VALUE
            for (i in 0 until n) {
                if (usedRow[i]) continue
                val row = cost[i]
                for (j in 0 until m) {
                    if (usedCol[j]) continue
                    val v = row[j]
                    if (v < bestVal) {
                        bestVal = v
                        bestI = i
                        bestJ = j
                    }
                }
            }
            if (bestI >= 0 && bestJ >= 0) {
                usedRow[bestI] = true
                usedCol[bestJ] = true
                total += bestVal
            }
        }
        return total
    }

    private fun averagePointDistance(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        var idx = 0
        while (idx < SAMPLE_POINTS * 2) {
            val dx = a[idx] - b[idx]
            val dy = a[idx + 1] - b[idx + 1]
            sum += hypot(dx, dy)
            idx += 2
        }
        return sum / SAMPLE_POINTS
    }

    companion object {
        const val SAMPLE_POINTS = 6
        private const val ORDER_PENALTY_WEIGHT = 0.05f
        private const val EXTRA_TEMPLATE_STROKE_PENALTY = 0.10f
        private const val EXTRA_DRAWN_STROKE_PENALTY = 0.16f

        fun fromRawMedians(
            raw: List<Pair<String, List<List<Pair<Float, Float>>>>>,
        ): HanziRecognizer {
            val templates = raw.mapNotNull { (ch, strokes) ->
                val normalized = normalizeAndResample(strokes)
                if (normalized.isEmpty()) null
                else HanziTemplate(char = ch, strokeCount = normalized.size, strokes = normalized)
            }
            return HanziRecognizer(templates)
        }

        /**
         * Normalizes all strokes of a character into a centered [0, 1] x [0, 1]
         * bounding box (preserving aspect ratio) and resamples each stroke to
         * [SAMPLE_POINTS] equidistant points.
         */
        fun normalizeAndResample(
            strokes: List<List<Pair<Float, Float>>>,
        ): List<FloatArray> {
            val nonEmpty = strokes.filter { it.isNotEmpty() }
            if (nonEmpty.isEmpty()) return emptyList()

            var minX = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE

            for (stroke in nonEmpty) {
                for ((x, y) in stroke) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }

            val width = maxX - minX
            val height = maxY - minY
            val scale = max(max(width, height), 1e-3f)
            val offsetX = (1f - width / scale) * 0.5f
            val offsetY = (1f - height / scale) * 0.5f

            return nonEmpty.map { stroke ->
                val normStroke = stroke.map { (x, y) ->
                    ((x - minX) / scale + offsetX) to ((y - minY) / scale + offsetY)
                }
                resampleStroke(normStroke, SAMPLE_POINTS)
            }
        }

        private fun resampleStroke(
            points: List<Pair<Float, Float>>,
            targetCount: Int,
        ): FloatArray {
            val out = FloatArray(targetCount * 2)
            if (points.size == 1) {
                val (px, py) = points[0]
                for (k in 0 until targetCount) {
                    out[k * 2] = px
                    out[k * 2 + 1] = py
                }
                return out
            }

            val cumDist = FloatArray(points.size)
            for (i in 1 until points.size) {
                val dx = points[i].first - points[i - 1].first
                val dy = points[i].second - points[i - 1].second
                cumDist[i] = cumDist[i - 1] + hypot(dx, dy)
            }

            val totalLen = cumDist.last()
            if (totalLen < 1e-4f) {
                val (px, py) = points[0]
                for (k in 0 until targetCount) {
                    out[k * 2] = px
                    out[k * 2 + 1] = py
                }
                return out
            }

            var segIdx = 0
            for (k in 0 until targetCount) {
                val targetDist = (k.toFloat() / (targetCount - 1)) * totalLen
                while (segIdx < points.size - 2 && cumDist[segIdx + 1] < targetDist) {
                    segIdx++
                }
                val segStartDist = cumDist[segIdx]
                val segEndDist = cumDist[segIdx + 1]
                val segLen = (segEndDist - segStartDist).coerceAtLeast(1e-6f)
                val t = ((targetDist - segStartDist) / segLen).coerceIn(0f, 1f)

                val p0 = points[segIdx]
                val p1 = points[segIdx + 1]
                out[k * 2] = p0.first + (p1.first - p0.first) * t
                out[k * 2 + 1] = p0.second + (p1.second - p0.second) * t
            }
            return out
        }
    }
}
