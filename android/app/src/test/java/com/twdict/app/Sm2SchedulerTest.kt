package com.twdict.app

import com.twdict.app.feature.flashcards.Sm2Rating
import com.twdict.app.feature.flashcards.Sm2Scheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Sm2SchedulerTest {

    @Test
    fun schedulesProgressionOnGoodRatings() {
        val t0 = 1_700_000_000_000L
        val r1 = Sm2Scheduler.schedule(2.5, 0, 0, Sm2Rating.GOOD, nowMs = t0)
        assertEquals(1, r1.repetitions)
        assertEquals(1, r1.intervalDays)

        val r2 = Sm2Scheduler.schedule(r1.easeFactor, r1.intervalDays, r1.repetitions, Sm2Rating.GOOD, nowMs = t0)
        assertEquals(2, r2.repetitions)
        assertEquals(6, r2.intervalDays)

        val r3 = Sm2Scheduler.schedule(r2.easeFactor, r2.intervalDays, r2.repetitions, Sm2Rating.GOOD, nowMs = t0)
        assertEquals(3, r3.repetitions)
        assertTrue(r3.intervalDays >= 14)
    }

    @Test
    fun resetsStreakOnAgainAndFloorsEaseFactor() {
        val t0 = 1_700_000_000_000L
        val r = Sm2Scheduler.schedule(1.35, 10, 4, Sm2Rating.AGAIN, nowMs = t0)
        assertEquals(0, r.repetitions)
        assertEquals(0, r.intervalDays)
        assertTrue(r.easeFactor >= 1.3)
        assertTrue(r.nextReviewAt > t0)
    }
}
