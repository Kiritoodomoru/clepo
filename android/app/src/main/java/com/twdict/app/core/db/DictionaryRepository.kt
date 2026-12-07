package com.twdict.app.core.db

import androidx.sqlite.db.SimpleSQLiteQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

class DictionaryRepository(
    private val dao: DictionaryDao,
) {
    suspend fun search(rawQuery: String, limit: Int = 50): List<DictionaryEntry> = withContext(Dispatchers.IO) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return@withContext dao.getFeaturedEntries(limit = 20).map { it.toDomain() }
        }
        val built = SearchQueryClassifier.buildSearchQuery(trimmed, limit)
        dao.searchEntriesRaw(SimpleSQLiteQuery(built.sql, built.args)).map { it.toDomain() }
    }

    suspend fun getEntryById(id: Long): DictionaryEntry? = withContext(Dispatchers.IO) {
        dao.getEntryById(id)?.toDomain()
    }

    suspend fun getCharacterStrokes(char: String): HanziCharData? = withContext(Dispatchers.IO) {
        dao.getCharacter(char)?.toDomain()
    }

    suspend fun getExampleSentences(headword: String, limit: Int = 10): List<ExampleSentence> =
        withContext(Dispatchers.IO) {
            val trimmed = headword.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()

            val rows = if (trimmed.length >= 3) {
                // Use FTS5 trigram index for 3+ character Traditional headwords
                val ftsMatch = "\"${SearchQueryClassifier.escapeFtsToken(trimmed)}\""
                val sql = """
                    SELECT s.* FROM sentences_fts f
                    JOIN sentences s ON s.id = f.rowid
                    WHERE sentences_fts MATCH ?
                    LIMIT ?
                """.trimIndent()
                dao.searchSentencesRaw(SimpleSQLiteQuery(sql, arrayOf<Any>(ftsMatch, limit)))
            } else {
                dao.getSentencesLike(trimmed, limit)
            }

            rows.map { ExampleSentence(id = it.id, cmnText = it.cmnText, engText = it.engText) }
        }

    private fun EntryEntity.toDomain(): DictionaryEntry {
        val defs = mutableListOf<String>()
        val arr = JSONArray(definitionsJson)
        for (i in 0 until arr.length()) {
            defs.add(arr.getString(i))
        }
        return DictionaryEntry(
            id = id,
            headword = headword,
            zhuyin = zhuyin,
            pinyinNumbered = pinyinNumbered,
            definitions = defs,
            isMoedictOverride = isMoedictOverride == 1,
        )
    }

    private fun HanziCharEntity.toDomain(): HanziCharData {
        val strokes = mutableListOf<String>()
        val strokesArr = JSONArray(strokesJson)
        for (i in 0 until strokesArr.length()) {
            strokes.add(strokesArr.getString(i))
        }

        val medians = mutableListOf<List<Pair<Float, Float>>>()
        val mediansArr = JSONArray(mediansJson)
        for (i in 0 until mediansArr.length()) {
            val strokePts = mediansArr.getJSONArray(i)
            val pts = mutableListOf<Pair<Float, Float>>()
            for (j in 0 until strokePts.length()) {
                val pt = strokePts.getJSONArray(j)
                pts.add(pt.getDouble(0).toFloat() to pt.getDouble(1).toFloat())
            }
            medians.add(pts)
        }

        return HanziCharData(
            char = char,
            radical = radical,
            strokeCount = strokeCount,
            strokes = strokes,
            medians = medians,
        )
    }
}
