package com.twdict.app.feature.reader

/**
 * Phase 3 placeholder: Offline Taiwan Traditional Document Reader
 * (longest-match dictionary tokenizer + tap-to-lookup popup backed by DictionaryRepository
 * and persisted documents in userdata.db).
 */
interface DocumentTokenizer {
    suspend fun segment(text: String): List<String>
}
