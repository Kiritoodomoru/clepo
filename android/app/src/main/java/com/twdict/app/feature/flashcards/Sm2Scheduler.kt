package com.twdict.app.feature.flashcards

import kotlin.math.max
import kotlin.math.roundToInt

enum class Sm2Rating(val quality: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(3, "Hard"),
    GOOD(4, "Good"),
    EASY(5, "Easy"),
}

data class Sm2Result(
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: Long,
)

/**
 * Pure Kotlin SM-2 spaced-repetition scheduler.
 */
object Sm2Scheduler {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val MIN_EASE_FACTOR = 1.3

    fun schedule(
        easeFactor: Double,
        intervalDays: Int,
        repetitions: Int,
        rating: Sm2Rating,
        nowMs: Long = System.currentTimeMillis(),
    ): Sm2Result {
        val q = rating.quality
        val newEf = max(
            MIN_EASE_FACTOR,
            easeFactor + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)),
        )

        if (q < 3) {
            // Again: reset repetition streak, schedule short re-review (10 minutes)
            return Sm2Result(
                easeFactor = newEf,
                intervalDays = 0,
                repetitions = 0,
                nextReviewAt = nowMs + 10L * 60L * 1000L,
            )
        }

        val newReps = repetitions + 1
        val baseInterval = when (newReps) {
            1 -> 1
            2 -> 6
            else -> max(1, (intervalDays * newEf).roundToInt())
        }

        val adjustedInterval = when (rating) {
            Sm2Rating.HARD -> max(1, (baseInterval * 0.8).roundToInt())
            Sm2Rating.GOOD -> baseInterval
            Sm2Rating.EASY -> max(baseInterval + 1, (baseInterval * 1.3).roundToInt())
            Sm2Rating.AGAIN -> 0
        }

        return Sm2Result(
            easeFactor = newEf,
            intervalDays = adjustedInterval,
            repetitions = newReps,
            nextReviewAt = nowMs + adjustedInterval * DAY_MS,
        )
    }

    fun formatIntervalPreview(result: Sm2Result): String {
        return if (result.intervalDays <= 0) "10m" else "${result.intervalDays}d"
    }
}
