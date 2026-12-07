package com.twdict.app.core.db

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray

class DictionaryRepository(
    private val database: DictionaryDatabase,
) {
    val loadState: StateFlow<DictionaryLoadState> = database.loadState

    suspend fun warmup() {
        runCatching { database.ensureOpen() }
    }

    suspend fun retryInit() {
        database.retryOpen()
    }

    suspend fun search(rawQuery: String, limit: Int = 50): List<DictionaryEntry> = withContext(Dispatchers.IO) {
        val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return@withContext queryEntries(
                db,
                "SELECT * FROM entries ORDER BY is_moedict_override DESC, char_len ASC, id ASC LIMIT ?",
                arrayOf(limit.coerceAtMost(20).toString()),
            )
        }

        val built = SearchQueryClassifier.buildSearchQuery(trimmed, limit)
        val stringArgs = built.args.map { it.toString() }.toTypedArray()

        // Try FTS5 query first; fall back to plain indexed LIKE if a device SQLite hits an FTS syntax edge case
        runCatching {
            queryEntries(db, built.sql, stringArgs)
        }.getOrElse {
            val likePattern = "%$trimmed%"
            queryEntries(
                db,
                """
                    SELECT * FROM entries
                    WHERE headword LIKE ? OR zhuyin LIKE ? OR pinyin_compact LIKE ? OR definitions_text LIKE ?
                    ORDER BY CASE WHEN headword = ? THEN 0 ELSE 1 END, char_len ASC
                    LIMIT ?
                """.trimIndent(),
                arrayOf(likePattern, likePattern, likePattern, likePattern, trimmed, limit.toString()),
            )
        }
    }

    suspend fun getEntryById(id: Long): DictionaryEntry? = withContext(Dispatchers.IO) {
        val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext null
        queryEntries(db, "SELECT * FROM entries WHERE id = ? LIMIT 1", arrayOf(id.toString())).firstOrNull()
    }

    suspend fun getEntriesByHeadword(headword: String, limit: Int = 10): List<DictionaryEntry> =
        withContext(Dispatchers.IO) {
            val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
            queryEntries(
                db,
                "SELECT * FROM entries WHERE headword = ? ORDER BY is_moedict_override DESC, id ASC LIMIT ?",
                arrayOf(headword, limit.toString()),
            )
        }

    suspend fun getBestEntryForHeadword(headword: String): DictionaryEntry? {
        return getEntriesByHeadword(headword, limit = 1).firstOrNull()
    }

    /**
     * Batch lookup for greedy longest-match segmentation in Reader and OCR.
     */
    suspend fun findEntriesForCandidates(candidates: Collection<String>): Map<String, DictionaryEntry> =
        withContext(Dispatchers.IO) {
            if (candidates.isEmpty()) return@withContext emptyMap()
            val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyMap()
            val result = mutableMapOf<String, DictionaryEntry>()

            candidates.distinct().chunked(200).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val sql = """
                    SELECT * FROM entries
                    WHERE headword IN ($placeholders)
                    ORDER BY is_moedict_override DESC, id ASC
                """.trimIndent()
                val entries = queryEntries(db, sql, chunk.toTypedArray())
                for (entry in entries) {
                    if (entry.headword !in result) {
                        result[entry.headword] = entry
                    }
                }
            }
            result
        }

    suspend fun getCharacterStrokes(char: String): HanziCharData? = withContext(Dispatchers.IO) {
        val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext null
        runCatching {
            db.rawQuery(
                "SELECT char, radical, stroke_count, non_radical_stroke_count, strokes_json, medians_json FROM hanzi_chars WHERE char = ? LIMIT 1",
                arrayOf(char),
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                parseHanziCharData(cursor)
            }
        }.getOrNull()
    }

    /**
     * Loads searchable Traditional Hanzi stroke medians for offline handwriting recognition.
     */
    suspend fun getAllHanziMedians(): List<Pair<String, List<List<Pair<Float, Float>>>>> =
        withContext(Dispatchers.IO) {
            val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
            runCatching {
                val result = mutableListOf<Pair<String, List<List<Pair<Float, Float>>>>>()
                db.rawQuery(
                    """
                        SELECT h.char, h.medians_json
                        FROM hanzi_chars h
                        WHERE h.medians_json IS NOT NULL
                          AND EXISTS (SELECT 1 FROM entries e WHERE e.headword = h.char)
                    """.trimIndent(),
                    null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val ch = cursor.getString(0) ?: continue
                        val mediansJson = cursor.getString(1) ?: continue
                        val medians = parseMediansJson(mediansJson)
                        if (medians.isNotEmpty()) {
                            result.add(ch to medians)
                        }
                    }
                }
                result
            }.getOrDefault(emptyList())
        }

    suspend fun getAllRadicals(): List<RadicalGroup> = withContext(Dispatchers.IO) {
        val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
        runCatching {
            val list = mutableListOf<RadicalGroup>()
            db.rawQuery(
                """
                    SELECT radical, COUNT(*) AS cnt, MIN(stroke_count) AS min_strokes
                    FROM hanzi_chars
                    WHERE radical IS NOT NULL AND radical != ''
                    GROUP BY radical
                    ORDER BY min_strokes ASC, cnt DESC
                """.trimIndent(),
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(
                        RadicalGroup(
                            radical = cursor.getString(0),
                            charCount = cursor.getInt(1),
                            minStrokes = cursor.getInt(2),
                        ),
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    suspend fun getCharactersByRadical(radical: String): List<HanziCharSummary> = withContext(Dispatchers.IO) {
        val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
        runCatching {
            val list = mutableListOf<HanziCharSummary>()
            db.rawQuery(
                """
                    SELECT char, radical, stroke_count, non_radical_stroke_count
                    FROM hanzi_chars
                    WHERE radical = ?
                    ORDER BY non_radical_stroke_count ASC, stroke_count ASC, char ASC
                """.trimIndent(),
                arrayOf(radical),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(
                        HanziCharSummary(
                            char = cursor.getString(0),
                            radical = cursor.getString(1) ?: radical,
                            strokeCount = cursor.getInt(2),
                            nonRadicalStrokeCount = cursor.getInt(3),
                        ),
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    suspend fun getRandomDistractors(excludeHeadword: String, count: Int = 3): List<DictionaryEntry> =
        withContext(Dispatchers.IO) {
            val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()
            runCatching {
                queryEntries(
                    db,
                    """
                        SELECT * FROM entries
                        WHERE headword != ? AND is_moedict_override = 1 AND char_len BETWEEN 1 AND 4
                        ORDER BY RANDOM()
                        LIMIT ?
                    """.trimIndent(),
                    arrayOf(excludeHeadword, count.toString()),
                )
            }.getOrDefault(emptyList())
        }

    suspend fun getExampleSentences(headword: String, limit: Int = 10): List<ExampleSentence> =
        withContext(Dispatchers.IO) {
            val trimmed = headword.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val db = runCatching { database.ensureOpen() }.getOrNull() ?: return@withContext emptyList()

            runCatching {
                val list = mutableListOf<ExampleSentence>()
                db.rawQuery(
                    "SELECT id, cmn_text, eng_text FROM sentences WHERE cmn_text LIKE ? ORDER BY LENGTH(cmn_text) ASC LIMIT ?",
                    arrayOf("%$trimmed%", limit.toString()),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        list.add(
                            ExampleSentence(
                                id = cursor.getLong(0),
                                cmnText = cursor.getString(1),
                                engText = cursor.getString(2),
                            ),
                        )
                    }
                }
                list
            }.getOrDefault(emptyList())
        }

    private fun queryEntries(db: SQLiteDatabase, sql: String, args: Array<String>): List<DictionaryEntry> {
        val list = mutableListOf<DictionaryEntry>()
        db.rawQuery(sql, args).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val headIdx = cursor.getColumnIndexOrThrow("headword")
            val zhuyinIdx = cursor.getColumnIndexOrThrow("zhuyin")
            val pinyinIdx = cursor.getColumnIndexOrThrow("pinyin_numbered")
            val defsIdx = cursor.getColumnIndexOrThrow("definitions_json")
            val moedictIdx = cursor.getColumnIndexOrThrow("is_moedict_override")

            while (cursor.moveToNext()) {
                val defs = mutableListOf<String>()
                runCatching {
                    val arr = JSONArray(cursor.getString(defsIdx))
                    for (i in 0 until arr.length()) {
                        defs.add(arr.getString(i))
                    }
                }
                list.add(
                    DictionaryEntry(
                        id = cursor.getLong(idIdx),
                        headword = cursor.getString(headIdx),
                        zhuyin = cursor.getString(zhuyinIdx),
                        pinyinNumbered = cursor.getString(pinyinIdx),
                        definitions = defs,
                        isMoedictOverride = cursor.getInt(moedictIdx) == 1,
                    ),
                )
            }
        }
        return list
    }

    private fun parseHanziCharData(cursor: Cursor): HanziCharData {
        val ch = cursor.getString(0)
        val radical = if (cursor.isNull(1)) null else cursor.getString(1)
        val strokeCount = cursor.getInt(2)
        val nonRadicalStrokeCount = cursor.getInt(3)
        val strokesJson = cursor.getString(4)
        val mediansJson = cursor.getString(5)

        val strokes = mutableListOf<String>()
        val strokesArr = JSONArray(strokesJson)
        for (i in 0 until strokesArr.length()) {
            strokes.add(strokesArr.getString(i))
        }

        val medians = parseMediansJson(mediansJson)

        return HanziCharData(
            char = ch,
            radical = radical,
            strokeCount = strokeCount,
            nonRadicalStrokeCount = nonRadicalStrokeCount,
            strokes = strokes,
            medians = medians,
        )
    }

    private fun parseMediansJson(mediansJson: String): List<List<Pair<Float, Float>>> {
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
        return medians
    }
}
