package com.twdict.app.core.db

enum class QueryKind {
    HANZI,
    ZHUYIN,
    NUMBERED_PINYIN,
    LATIN,
}

data class BuiltSqlQuery(
    val sql: String,
    val args: Array<Any>,
)

/**
 * Classifies search input and builds fast, injection-safe SQLite FTS5 queries
 * targeting sub-10ms latency across Hanzi, Zhuyin, Pinyin, and English.
 */
object SearchQueryClassifier {

    private val NUMBERED_PINYIN_REGEX = Regex("^[a-zA-ZüÜvV:\\s]*[1-5][a-zA-ZüÜvV1-5:\\s]*$")

    fun classify(rawQuery: String): QueryKind {
        val q = rawQuery.trim()
        if (q.any { isCjkChar(it) }) return QueryKind.HANZI
        if (q.any { isZhuyinChar(it) }) return QueryKind.ZHUYIN
        if (NUMBERED_PINYIN_REGEX.matches(q)) return QueryKind.NUMBERED_PINYIN
        return QueryKind.LATIN
    }

    fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF
    }

    fun isZhuyinChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x3105..0x312F || ch == 'ˊ' || ch == 'ˇ' || ch == 'ˋ' || ch == '˙'
    }

    /** Escapes a raw string for safe use inside an FTS5 double-quoted literal. */
    fun escapeFtsToken(input: String): String {
        return input.replace("\"", "\"\"").trim()
    }

    fun buildSearchQuery(rawQuery: String, limit: Int = 50): BuiltSqlQuery {
        val q = rawQuery.trim()
        val kind = classify(q)

        return when (kind) {
            QueryKind.HANZI -> {
                val ftsMatch = "headword:\"${escapeFtsToken(q)}\"*"
                BuiltSqlQuery(
                    sql = """
                        SELECT e.* FROM entries e
                        WHERE e.headword = ?
                           OR e.headword LIKE ? || '%'
                           OR e.id IN (SELECT rowid FROM entries_fts WHERE entries_fts MATCH ?)
                        ORDER BY
                          CASE WHEN e.headword = ? THEN 0
                               WHEN e.headword LIKE ? || '%' THEN 1
                               ELSE 2 END,
                          e.char_len ASC,
                          e.is_moedict_override DESC
                        LIMIT ?
                    """.trimIndent(),
                    args = arrayOf(q, q, ftsMatch, q, q, limit),
                )
            }

            QueryKind.ZHUYIN -> {
                val ftsMatch = "zhuyin:\"${escapeFtsToken(q)}\"*"
                BuiltSqlQuery(
                    sql = """
                        SELECT e.* FROM entries e
                        WHERE e.zhuyin = ?
                           OR e.zhuyin LIKE ? || '%'
                           OR e.id IN (SELECT rowid FROM entries_fts WHERE entries_fts MATCH ?)
                        ORDER BY
                          CASE WHEN e.zhuyin = ? THEN 0
                               WHEN e.zhuyin LIKE ? || '%' THEN 1
                               ELSE 2 END,
                          e.char_len ASC,
                          e.is_moedict_override DESC
                        LIMIT ?
                    """.trimIndent(),
                    args = arrayOf(q, q, ftsMatch, q, q, limit),
                )
            }

            QueryKind.NUMBERED_PINYIN -> {
                val normalized = q.lowercase().replace("u:", "v").replace("ü", "v")
                val compact = normalized.replace(Regex("\\s+"), "")
                val ftsMatch = "pinyin_numbered_compact:\"${escapeFtsToken(compact)}\"* OR pinyin_numbered:\"${escapeFtsToken(normalized)}\"*"
                BuiltSqlQuery(
                    sql = """
                        SELECT e.* FROM entries e
                        WHERE e.pinyin_numbered_compact = ?
                           OR e.pinyin_numbered_compact LIKE ? || '%'
                           OR e.id IN (SELECT rowid FROM entries_fts WHERE entries_fts MATCH ?)
                        ORDER BY
                          CASE WHEN e.pinyin_numbered_compact = ? THEN 0
                               WHEN e.pinyin_numbered_compact LIKE ? || '%' THEN 1
                               ELSE 2 END,
                          e.char_len ASC,
                          e.is_moedict_override DESC
                        LIMIT ?
                    """.trimIndent(),
                    args = arrayOf(compact, compact, ftsMatch, compact, compact, limit),
                )
            }

            QueryKind.LATIN -> {
                val lower = q.lowercase().replace("u:", "v").replace("ü", "v")
                val compact = lower.replace(Regex("\\s+"), "")
                val tokens = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
                val engFts = tokens.joinToString(" ") { "\"${escapeFtsToken(it)}\"*" }
                val ftsMatch = "pinyin_compact:\"${escapeFtsToken(compact)}\"* OR pinyin_toneless:\"${escapeFtsToken(lower)}\"* OR definitions_text:($engFts)"
                BuiltSqlQuery(
                    sql = """
                        SELECT e.* FROM entries_fts f
                        JOIN entries e ON e.id = f.rowid
                        WHERE entries_fts MATCH ?
                        ORDER BY
                          CASE WHEN e.pinyin_compact = ? THEN 0
                               WHEN e.pinyin_compact LIKE ? || '%' THEN 1
                               ELSE 2 END,
                          bm25(entries_fts, 10.0, 5.0, 4.0, 6.0, 4.0, 6.0, 1.0),
                          e.char_len ASC
                        LIMIT ?
                    """.trimIndent(),
                    args = arrayOf(ftsMatch, compact, compact, limit),
                )
            }
        }
    }
}
