package com.twdict.app

import com.twdict.app.feature.search.HanziRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRecognizerTest {

    /**
     * Real Y-up median coordinates from dictionary.db (Make-Me-a-Hanzi / graphicsZhHant.txt).
     */
    private fun buildRealYUpRecognizer(): HanziRecognizer {
        val raw = listOf(
            "二" to listOf(
                listOf(269f to 585f, 387f to 580f, 735f to 632f),
                listOf(108f to 193f, 185f to 169f, 812f to 237f, 918f to 212f),
            ),
            "大" to listOf(
                listOf(206f to 459f, 261f to 452f, 713f to 534f, 817f to 518f),
                listOf(409f to 815f, 485f to 756f, 431f to 328f, 321f to 153f, 137f to 42f),
                listOf(485f to 430f, 605f to 248f, 751f to 93f, 952f to 45f),
            ),
            "我" to listOf(
                listOf(370f to 663f, 412f to 620f, 203f to 523f),
                listOf(170f to 405f, 241f to 401f, 669f to 514f, 747f to 516f),
                listOf(323f to 561f, 366f to 521f, 361f to 113f, 326f to 51f, 249f to 114f),
                listOf(88f to 207f, 156f to 186f, 489f to 334f),
                listOf(483f to 816f, 537f to 757f, 571f to 429f, 683f to 158f, 786f to 41f, 867f to 1f, 892f to 169f),
                listOf(653f to 710f, 796f to 628f),
                listOf(719f to 424f, 742f to 372f, 653f to 248f, 455f to 132f),
            ),
            "肚" to listOf(
                listOf(161f to 723f, 210f to 668f, 201f to 380f, 154f to 197f, 69f to 39f),
                listOf(229f to 697f, 330f to 724f, 379f to 694f, 369f to 114f, 344f to 74f, 255f to 121f),
                listOf(236f to 528f, 331f to 503f),
                listOf(221f to 352f, 266f to 344f, 339f to 410f),
                listOf(492f to 426f, 596f to 420f, 858f to 466f),
                listOf(606f to 793f, 674f to 730f, 643f to 191f),
                listOf(408f to 163f, 465f to 153f, 850f to 199f, 958f to 190f),
            ),
            "技" to listOf(
                listOf(144f to 517f, 222f to 514f, 446f to 568f),
                listOf(280f to 824f, 338f to 771f, 328f to 92f, 297f to 5f, 189f to 88f),
                listOf(50f to 206f, 114f to 198f, 408f to 412f),
                listOf(493f to 563f, 591f to 567f, 837f to 630f),
                listOf(597f to 831f, 656f to 779f, 623f to 410f),
                listOf(465f to 380f, 704f to 424f, 760f to 395f, 625f to 160f, 521f to 93f, 413f to 67f),
                listOf(490f to 322f, 782f to 67f, 982f to 31f),
            ),
            "似" to listOf(
                listOf(329f to 792f, 366f to 723f, 204f to 495f, 44f to 339f),
                listOf(241f to 506f, 274f to 427f, 253f to 12f),
                listOf(388f to 509f, 443f to 458f, 442f to 267f, 417f to 228f),
                listOf(380f to 188f, 427f to 193f, 627f to 392f),
                listOf(523f to 658f, 613f to 615f, 652f to 562f),
                listOf(752f to 702f, 812f to 655f, 746f to 317f, 643f to 159f, 471f to 35f),
                listOf(741f to 248f, 872f to 153f, 946f to 44f),
            ),
        )
        return HanziRecognizer.fromRawMedians(raw, flipTemplateY = true)
    }

    @Test
    fun recognizesFreehandWoWithReversedStrokeAndOutOfOrder() {
        val recognizer = buildRealYUpRecognizer()

        // Y-down Android Canvas strokes for 我 (with swapped order & backwards 提)
        val drawnWo = listOf(
            listOf(195f to 115f, 140f to 128f),
            listOf(175f to 95f, 165f to 225f, 155f to 285f),
            listOf(130f to 185f, 270f to 178f),
            listOf(175f to 200f, 105f to 260f),
            listOf(225f to 100f, 235f to 185f, 255f to 255f),
            listOf(260f to 105f, 295f to 145f),
            listOf(278f to 200f, 185f to 255f),
        )

        val results = recognizer.recognize(drawnWo, limit = 5)
        assertTrue(results.isNotEmpty())
        assertEquals("我", results.first())
    }

    @Test
    fun recognizesDaInAndroidYDownCoordinates() {
        val recognizer = buildRealYUpRecognizer()

        val drawnDa = listOf(
            listOf(50f to 140f, 260f to 130f),
            listOf(145f to 30f, 130f to 165f, 45f to 260f),
            listOf(150f to 140f, 210f to 210f, 275f to 265f),
        )

        val results = recognizer.recognize(drawnDa, limit = 5)
        assertTrue(results.isNotEmpty())
        assertEquals("大", results.first())
    }

    @Test
    fun recognizesOutOfOrderEr() {
        val recognizer = buildRealYUpRecognizer()

        // Draw "二" bottom-to-top in Y-down coordinates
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
        val recognizer = buildRealYUpRecognizer()
        assertTrue(recognizer.recognize(emptyList()).isEmpty())
    }
}
