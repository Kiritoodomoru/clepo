package com.twdict.app

import com.twdict.app.core.phonetics.PinyinFormatter
import com.twdict.app.core.phonetics.ZhuyinFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class PinyinFormatterTest {

    @Test
    fun formatsTaiwanToneMarkedPinyin() {
        assertEquals("lè sè", PinyinFormatter.formatToneMarked("le4 se4"))
        assertEquals("xīng qí", PinyinFormatter.formatToneMarked("xing1 qi2"))
        assertEquals("lǜ sè", PinyinFormatter.formatToneMarked("lv4 se4"))
        assertEquals("nǚ ér", PinyinFormatter.formatToneMarked("nu:3 er2"))
        assertEquals("xiè xie", PinyinFormatter.formatToneMarked("xie4 xie5"))
    }

    @Test
    fun appliesStandardVowelPriorityRules() {
        assertEquals("guā niú", PinyinFormatter.formatToneMarked("gua1 niu2"))
        assertEquals("shuǐ", PinyinFormatter.formatToneMarked("shui3"))
        assertEquals("zhōu", PinyinFormatter.formatToneMarked("zhou1"))
    }

    @Test
    fun extractsTonesForPinyinAndZhuyin() {
        val pinyin = PinyinFormatter.parseNumbered("le4 se4")
        assertEquals(listOf(4, 4), pinyin.map { it.tone })

        val zhuyin = ZhuyinFormatter.parse("ㄌㄜˋ ㄙㄜˋ")
        assertEquals(listOf(4, 4), zhuyin.map { it.tone })

        val neutralZhuyin = ZhuyinFormatter.parse("ㄒㄧㄝˋ ˙ㄒㄧㄝ")
        assertEquals(listOf(4, 5), neutralZhuyin.map { it.tone })
    }
}
