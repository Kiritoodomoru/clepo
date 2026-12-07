package com.twdict.app.core.phonetics

data class ToneSyllable(
    val text: String,
    val tone: Int, // 1..5 (5 = neutral)
)

/**
 * Pure Kotlin utility converting normalized numbered Pinyin (e.g. "le4 se4", "lv4")
 * into tone-marked Pinyin ("lè sè", "lǜ") with per-syllable tone metadata for coloring.
 */
object PinyinFormatter {

    private val TONE_VOWELS: Map<Char, String> = mapOf(
        'a' to "āáǎàa",
        'e' to "ēéěèe",
        'i' to "īíǐìi",
        'o' to "ōóǒòo",
        'u' to "ūúǔùu",
        'ü' to "ǖǘǚǜü",
    )

    private val SYLLABLE_REGEX = Regex("^([a-zA-ZüÜvV:]+)([1-5])?$")

    fun parseNumbered(pinyinNumbered: String): List<ToneSyllable> {
        return pinyinNumbered.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .map { formatSyllable(it) }
    }

    fun formatToneMarked(pinyinNumbered: String): String {
        return parseNumbered(pinyinNumbered).joinToString(" ") { it.text }
    }

    fun formatSyllable(rawSyllable: String): ToneSyllable {
        val match = SYLLABLE_REGEX.matchEntire(rawSyllable.trim())
            ?: return ToneSyllable(rawSyllable, 5)

        val base = match.groupValues[1]
            .lowercase()
            .replace("u:", "ü")
            .replace("v", "ü")
        val tone = match.groupValues[2].toIntOrNull() ?: 5

        if (tone !in 1..4) {
            return ToneSyllable(base, 5)
        }

        val targetIndex = findToneVowelIndex(base)
        if (targetIndex < 0) {
            return ToneSyllable(base, tone)
        }

        val ch = base[targetIndex]
        val replacement = TONE_VOWELS[ch]?.getOrNull(tone - 1) ?: ch
        val marked = base.substring(0, targetIndex) + replacement + base.substring(targetIndex + 1)
        return ToneSyllable(marked, tone)
    }

    /**
     * Standard Pinyin tone placement rules:
     * 1. 'a' or 'e' always takes the tone mark.
     * 2. In 'ou', 'o' takes the tone mark.
     * 3. Otherwise, the last vowel takes the tone mark (handles 'iu' -> 'u', 'ui' -> 'i').
     */
    private fun findToneVowelIndex(syllable: String): Int {
        val aIdx = syllable.indexOf('a')
        if (aIdx >= 0) return aIdx
        val eIdx = syllable.indexOf('e')
        if (eIdx >= 0) return eIdx
        val ouIdx = syllable.indexOf("ou")
        if (ouIdx >= 0) return ouIdx
        for (i in syllable.lastIndex downTo 0) {
            if (syllable[i] in TONE_VOWELS) return i
        }
        return -1
    }
}
