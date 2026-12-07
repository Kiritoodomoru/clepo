package com.twdict.app

import com.twdict.app.feature.search.HanziRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRecognizerTest {

    private fun buildTestRecognizer(): HanziRecognizer {
        val raw = listOf(
            "一" to listOf(
                listOf(140f to 530f, 880f to 530f),
            ),
            "二" to listOf(
                listOf(260f to 348f, 760f to 348f),
                listOf(140f to 730f, 880f to 730f),
            ),
            "人" to listOf(
                listOf(535f to 160f, 380f to 520f, 215f to 845f),
                listOf(490f to 430f, 650f to 650f, 810f to 855f),
            ),
            "大" to listOf(
                listOf(160f to 410f, 860f to 410f),
                listOf(520f to 140f, 450f to 520f, 230f to 865f),
                listOf(535f to 410f, 680f to 640f, 830f to 865f),
            ),
            "中" to listOf(
                listOf(240f to 310f, 240f to 620f),
                listOf(240f to 340f, 770f to 340f, 770f to 620f),
                listOf(240f to 590f, 770f to 590f),
                listOf(510f to 120f, 510f to 900f),
            ),
        )
        return HanziRecognizer.fromRawMedians(raw)
    }

    @Test
    fun recognizesStandardOrderInDifferentCanvasScale() {
        val recognizer = buildTestRecognizer()

        // Draw "大" in a 300x300 canvas with slight hand-drawn offset
        val drawnDa = listOf(
            listOf(40f to 125f, 260f to 120f),
            listOf(155f to 35f, 130f to 150f, 60f to 260f),
            listOf(160f to 125f, 205f to 195f, 250f to 265f),
        )

        val results = recognizer.recognize(drawnDa, limit = 5)
        assertTrue(results.isNotEmpty())
        assertEquals("大", results.first())
    }

    @Test
    fun recognizesOutOfOrderStrokes() {
        val recognizer = buildTestRecognizer()

        // Draw "二" bottom-to-top instead of top-to-bottom
        val drawnErReversed = listOf(
            listOf(40f to 220f, 260f to 220f),
            listOf(75f to 105f, 225f to 105f),
        )

        val results = recognizer.recognize(drawnErReversed, limit = 5)
        assertTrue(results.isNotEmpty())
        assertEquals("二", results.first())
    }

    @Test
    fun emptyStrokesReturnsEmptySuggestions() {
        val recognizer = buildTestRecognizer()
        assertTrue(recognizer.recognize(emptyList()).isEmpty())
    }
}
