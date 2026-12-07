package com.twdict.app.core.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery

@Dao
interface DictionaryDao {
    @RawQuery
    suspend fun searchEntriesRaw(query: SupportSQLiteQuery): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: Long): EntryEntity?

    @Query("SELECT * FROM entries ORDER BY is_moedict_override DESC, char_len ASC, id ASC LIMIT :limit")
    suspend fun getFeaturedEntries(limit: Int = 20): List<EntryEntity>

    @Query("SELECT * FROM hanzi_chars WHERE char = :ch LIMIT 1")
    suspend fun getCharacter(ch: String): HanziCharEntity?

    @RawQuery
    suspend fun searchSentencesRaw(query: SupportSQLiteQuery): List<SentenceEntity>

    @Query("SELECT * FROM sentences WHERE cmn_text LIKE '%' || :headword || '%' LIMIT :limit")
    suspend fun getSentencesLike(headword: String, limit: Int = 10): List<SentenceEntity>

    @Query("SELECT value FROM meta WHERE key = :key LIMIT 1")
    suspend fun getMetaValue(key: String): String?
}
