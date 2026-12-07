package com.twdict.app

import com.twdict.app.feature.reader.TextSegmenter
import org.junit.Assert.assertEquals
import org.junit.Test

class TextSegmenterTest {

    @Test
    fun greedyLongestMatchPrefersMultiCharTaiwanWords() {
        val dict = setOf("臺灣", "的", "珍珠", "奶茶", "珍珠奶茶", "非常", "好喝", "便利", "商店", "便利商店")
        val tokens = TextSegmenter.segmentWithKnownWords("臺灣的珍珠奶茶非常好喝！\n便利商店", dict)
        assertEquals(
            listOf("臺灣", "的", "珍珠奶茶", "非常", "好喝", "！", "\n", "便利商店"),
            tokens,
        )
    }

    @Test
    fun fallsBackToSingleCharWhenUnknown() {
        val dict = setOf("捷運")
        val tokens = TextSegmenter.segmentWithKnownWords("搭捷運", dict)
        assertEquals(listOf("搭", "捷運"), tokens)
    }
}
