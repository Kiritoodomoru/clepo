package com.twdict.app.feature.search

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Normalized stroke descriptor combining equidistant sample points, unit
 * segment tangents, and overall chord length.
 */
data class StrokeFeature(
    val points: FloatArray,
    val tangents: FloatArray,
    val chordLength: Float,
)

/**
 * Normalized template for a single Traditional Hanzi character, built from
 * `hanzi_chars.medians_json` (Y-up SVG space converted to Y-down screen space).
 */
data class HanziTemplate(
    val char: String,
    val strokeCount: Int,
    val strokes: List<StrokeFeature>,
)

/**
 * 100% offline Traditional Hanzi handwriting recognizer.
 *
 * Uses normalized stroke points + segment direction tangents + bidirectional
 * stroke tolerance + exact Hungarian optimal bipartite stroke matching so both
 * standard stroke order and out-of-order / reversed freehand strokes recognize
 * accurately in milliseconds.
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

        val normalizedDrawn = normalizeAndExtract(drawnStrokes, flipY = false)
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
        drawn: List<StrokeFeature>,
        template: List<StrokeFeature>,
    ): Float {
        val n = drawn.size
        val m = template.size
        val cost = Array(n) { FloatArray(m) }

        for (i in 0 until n) {
            val df = drawn[i]
            val row = cost[i]
            for (j in 0 until m) {
                val tf = template[j]
                row[j] = strokeDistance(df, tf) + ORDER_PENALTY_WEIGHT * abs(i - j)
            }
        }

        return when {
            n == m -> {
                var inOrderSum = 0f
                for (i in 0 until n) {
                    inOrderSum += cost[i][i]
                }
                val inOrderScore = inOrderSum / n
                val optimalScore = hungarianMinCost(cost, n, m) / n
                min(inOrderScore, optimalScore * 1.03f)
            }
            n < m -> {
                val optimalScore = hungarianMinCost(cost, n, m) / n
                optimalScore + EXTRA_TEMPLATE_STROKE_PENALTY * (m - n)
            }
            else -> {
                // Transpose cost (m x n) so rows <= cols for Hungarian solver
                val transposed = Array(m) { j ->
                    FloatArray(n) { i -> cost[i][j] }
                }
                val optimalScore = hungarianMinCost(transposed, m, n) / m
                optimalScore + EXTRA_DRAWN_STROKE_PENALTY * (n - m)
            }
        }
    }

    private fun strokeDistance(a: StrokeFeature, b: StrokeFeature): Float {
        val ap = a.points
        val bp = b.points
        val at = a.tangents
        val bt = b.tangents

        // Forward point + tangent distance
        var fwdPtSum = 0f
        var revPtSum = 0f
        for (k in 0 until SAMPLE_POINTS) {
            val ax = ap[k * 2]
            val ay = ap[k * 2 + 1]

            val bx = bp[k * 2]
            val by = bp[k * 2 + 1]
            fwdPtSum += hypot(ax - bx, ay - by)

            val rk = SAMPLE_POINTS - 1 - k
            val rbx = bp[rk * 2]
            val rby = bp[rk * 2 + 1]
            revPtSum += hypot(ax - rbx, ay - rby)
        }
        val fwdPt = fwdPtSum / SAMPLE_POINTS
        val revPt = revPtSum / SAMPLE_POINTS

        var fwdTanSum = 0f
        var revTanSum = 0f
        for (k in 0 until TANGENT_COUNT) {
            val atx = at[k * 2]
            val aty = at[k * 2 + 1]

            val btx = bt[k * 2]
            val bty = bt[k * 2 + 1]
            fwdTanSum += hypot(atx - btx, aty - bty)

            val rk = TANGENT_COUNT - 1 - k
            val rbtx = -bt[rk * 2]
            val rbty = -bt[rk * 2 + 1]
            revTanSum += hypot(atx - rbtx, aty - rbty)
        }
        val fwdTan = fwdTanSum / TANGENT_COUNT
        val revTan = revTanSum / TANGENT_COUNT

        val lenDiff = abs(a.chordLength - b.chordLength)

        val fwd = fwdPt + TANGENT_WEIGHT * fwdTan + LENGTH_WEIGHT * lenDiff
        val rev = (revPt + TANGENT_WEIGHT * revTan + LENGTH_WEIGHT * lenDiff) * REVERSE_MULTIPLIER + REVERSE_BIAS
        return min(fwd, rev)
    }

    /**
     * Exact Kuhn-Munkres (Hungarian) algorithm for rectangular cost matrix [n] x [m]
     * where [n] <= [m]. Returns the minimum total assignment cost.
     */
    private fun hungarianMinCost(cost: Array<FloatArray>, n: Int, m: Int): Float {
        val u = FloatArray(n + 1)
        val v = FloatArray(m + 1)
        val p = IntArray(m + 1)
        val way = IntArray(m + 1)

        for (i in 1..n) {
            p[0] = i
            var j0 = 0
            val minv = FloatArray(m + 1) { Float.POSITIVE_INFINITY }
            val used = BooleanArray(m + 1)

            do {
                used[j0] = true
                val i0 = p[j0]
                var delta = Float.POSITIVE_INFINITY
                var j1 = 0
                val costRow = cost[i0 - 1]

                for (j in 1..m) {
                    if (!used[j]) {
                        val cur = costRow[j - 1] - u[i0] - v[j]
                        if (cur < minv[j]) {
                            minv[j] = cur
                            way[j] = j0
                        }
                        if (minv[j] < delta) {
                            delta = minv[j]
                            j1 = j
                        }
                    }
                }

                for (j in 0..m) {
                    if (used[j]) {
                        u[p[j]] += delta
                        v[j] -= delta
                    } else {
                        minv[j] -= delta
                    }
                }
                j0 = j1
            } while (p[j0] != 0)

            do {
                val j1 = way[j0]
                p[j0] = p[j1]
                j0 = j1
            } while (j0 != 0)
        }

        return -v[0]
    }

    companion object {
        const val SAMPLE_POINTS = 8
        private const val TANGENT_COUNT = SAMPLE_POINTS - 1
        private const val TEMPLATE_Y_MAX = 900f

        private const val TANGENT_WEIGHT = 0.22f
        private const val LENGTH_WEIGHT = 0.15f
        private const val REVERSE_MULTIPLIER = 1.28f
        private const val REVERSE_BIAS = 0.04f

        private const val ORDER_PENALTY_WEIGHT = 0.025f
        private const val EXTRA_TEMPLATE_STROKE_PENALTY = 0.08f
        private const val EXTRA_DRAWN_STROKE_PENALTY = 0.16f

        /**
         * Builds a recognizer from `hanzi_chars.medians_json` raw polylines.
         *
         * By default [flipTemplateY] is `true` because `dictionary.db` stores
         * Make-Me-a-Hanzi / animCJK median coordinates in Y-up space (`y ≈ 900`
         * at top, `y ≈ 0` at bottom), whereas Android Canvas is Y-down.
         */
        fun fromRawMedians(
            raw: List<Pair<String, List<List<Pair<Float, Float>>>>>,
            flipTemplateY: Boolean = true,
        ): HanziRecognizer {
            val templates = raw.mapNotNull { (ch, strokes) ->
                val features = normalizeAndExtract(strokes, flipY = flipTemplateY)
                if (features.isEmpty()) null
                else HanziTemplate(char = ch, strokeCount = features.size, strokes = features)
            }
            return HanziRecognizer(templates)
        }

        /**
         * Normalizes all strokes into a centered [0, 1] x [0, 1] bounding box
         * (preserving aspect ratio) and extracts [StrokeFeature] descriptors.
         */
        fun normalizeAndExtract(
            strokes: List<List<Pair<Float, Float>>>,
            flipY: Boolean,
        ): List<StrokeFeature> {
            val converted = strokes.mapNotNull { stroke ->
                if (stroke.isEmpty()) null
                else if (flipY) stroke.map { (x, y) -> x to (TEMPLATE_Y_MAX - y) }
                else stroke
            }
            if (converted.isEmpty()) return emptyList()

            var minX = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE

            for (stroke in converted) {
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

            return converted.map { stroke ->
                val normStroke = stroke.map { (x, y) ->
                    ((x - minX) / scale + offsetX) to ((y - minY) / scale + offsetY)
                }
                val pts = resampleStroke(normStroke, SAMPLE_POINTS)
                extractFeature(pts)
            }
        }

        private fun extractFeature(pts: FloatArray): StrokeFeature {
            val firstX = pts[0]
            val firstY = pts[1]
            val lastX = pts[(SAMPLE_POINTS - 1) * 2]
            val lastY = pts[(SAMPLE_POINTS - 1) * 2 + 1]
            val chordDx = lastX - firstX
            val chordDy = lastY - firstY
            val chordLen = hypot(chordDx, chordDy)
            val fallbackUx = if (chordLen > 1e-4f) chordDx / chordLen else 0f
            val fallbackUy = if (chordLen > 1e-4f) chordDy / chordLen else 0f

            val tangents = FloatArray(TANGENT_COUNT * 2)
            for (k in 0 until TANGENT_COUNT) {
                val dx = pts[(k + 1) * 2] - pts[k * 2]
                val dy = pts[(k + 1) * 2 + 1] - pts[k * 2 + 1]
                val len = hypot(dx, dy)
                if (len > 1e-4f) {
                    tangents[k * 2] = dx / len
                    tangents[k * 2 + 1] = dy / len
                } else {
                    tangents[k * 2] = fallbackUx
                    tangents[k * 2 + 1] = fallbackUy
                }
            }

            return StrokeFeature(
                points = pts,
                tangents = tangents,
                chordLength = chordLen,
            )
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
