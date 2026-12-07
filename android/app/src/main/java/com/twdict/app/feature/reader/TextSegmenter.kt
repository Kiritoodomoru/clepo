package com.twdict.app.feature.reader

import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.SearchQueryClassifier

data class SegmentedToken(
    val text: String,
    val isCjk: Boolean,
    val entry: DictionaryEntry? = null,
)

/**
 * Greedy longest-match Traditional Chinese dictionary segmenter.
 */
object TextSegmenter {

    private const val MAX_WORD_LEN = 6

    /**
     * Pure JVM-testable greedy longest-match segmentation given a set of known dictionary headwords.
     */
    fun segmentWithKnownWords(
        text: String,
        knownWords: Set<String>,
        maxLen: Int = MAX_WORD_LEN,
    ): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        val n = text.length

        while (i < n) {
            val ch = text[i]
            if (!SearchQueryClassifier.isCjkChar(ch)) {
                // Keep newlines standalone for paragraph rendering; group other non-CJK punctuation/spaces
                if (ch == '\n') {
                    result.add("\n")
                    i++
                } else {
                    val start = i
                    while (i < n && !SearchQueryClassifier.isCjkChar(text[i]) && text[i] != '\n') {
                        i++
                    }
                    result.add(text.substring(start, i))
                }
                continue
            }

            var matchedLen = 1
            val upper = minOf(maxLen, n - i)
            for (len in upper downTo 2) {
                val candidate = text.substring(i, i + len)
                if (candidate in knownWords) {
                    matchedLen = len
                    break
                }
            }
            result.add(text.substring(i, i + matchedLen))
            i += matchedLen
        }
        return result
    }

    suspend fun segment(text: String, repository: DictionaryRepository): List<SegmentedToken> {
        if (text.isEmpty()) return emptyList()

        // Collect all CJK candidate substrings (length 1..MAX_WORD_LEN) for a single fast batch DB lookup
        val candidates = HashSet<String>()
        val n = text.length
        for (i in 0 until n) {
            if (!SearchQueryClassifier.isCjkChar(text[i])) continue
            val upper = minOf(MAX_WORD_LEN, n - i)
            for (len in 1..upper) {
                val sub = text.substring(i, i + len)
                if (!SearchQueryClassifier.isCjkChar(sub.last())) break
                candidates.add(sub)
            }
        }

        val lookupMap = repository.findEntriesForCandidates(candidates)
        val rawTokens = segmentWithKnownWords(text, lookupMap.keys, MAX_WORD_LEN)

        return rawTokens.map { tok ->
            val isCjk = tok.isNotEmpty() && SearchQueryClassifier.isCjkChar(tok[0])
            SegmentedToken(
                text = tok,
                isCjk = isCjk,
                entry = if (isCjk) lookupMap[tok] else null,
            )
        }
    }
}
