package com.twdict.app.core.phonetics

/**
 * Parses space-separated Zhuyin (Bopomofo) into ToneSyllable entries for tone coloring.
 */
object ZhuyinFormatter {

    fun parse(zhuyin: String): List<ToneSyllable> {
        return zhuyin.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .map { syl ->
                val tone = when {
                    syl.contains('˙') -> 5
                    syl.contains('ˊ') -> 2
                    syl.contains('ˇ') -> 3
                    syl.contains('ˋ') -> 4
                    else -> 1
                }
                ToneSyllable(text = syl, tone = tone)
            }
    }
}
