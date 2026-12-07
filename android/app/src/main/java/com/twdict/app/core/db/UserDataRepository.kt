package com.twdict.app.core.db

import com.twdict.app.core.phonetics.PinyinFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class SavedWord(
    val id: Long,
    val folderId: Long,
    val entryId: Long,
    val headword: String,
    val zhuyin: String,
    val pinyinNumbered: String,
    val definitions: List<String>,
    val createdAt: Long,
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: Long,
    val lastReviewedAt: Long?,
) {
    fun isDue(nowMs: Long = System.currentTimeMillis()): Boolean = nextReviewAt <= nowMs
}

class UserDataRepository(
    private val dao: UserDataDao,
) {
    val folders: Flow<List<WordFolderEntity>> = dao.observeFolders()
    val allSavedWords: Flow<List<SavedWord>> = dao.observeAllSavedWords().map { list -> list.map { it.toDomain() } }
    val savedHeadwords: Flow<Set<String>> = dao.observeSavedHeadwords().map { it.toSet() }
    val searchHistory: Flow<List<SearchHistoryEntity>> = dao.observeSearchHistory(20)
    val readerDocuments: Flow<List<ReaderDocumentEntity>> = dao.observeReaderDocuments()

    suspend fun ensureDefaultFolders() = withContext(Dispatchers.IO) {
        val existing = dao.getAllFolders()
        if (existing.isEmpty()) {
            val now = System.currentTimeMillis()
            dao.insertFolder(WordFolderEntity(name = "Favorites", createdAt = now))
            dao.insertFolder(WordFolderEntity(name = "Daily Taiwan", createdAt = now + 1))
            dao.insertFolder(WordFolderEntity(name = "Class Vocab", createdAt = now + 2))
        }
    }

    suspend fun createFolder(name: String): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext -1L
        dao.insertFolder(WordFolderEntity(name = trimmed))
    }

    suspend fun deleteFolder(folderId: Long) = withContext(Dispatchers.IO) {
        dao.deleteFolder(folderId)
    }

    suspend fun getDefaultFolderId(): Long = withContext(Dispatchers.IO) {
        ensureDefaultFolders()
        dao.getAllFolders().first().id
    }

    suspend fun saveEntry(entry: DictionaryEntry, folderId: Long? = null) = withContext(Dispatchers.IO) {
        val targetFolderId = folderId ?: getDefaultFolderId()
        val defsJson = JSONArray(entry.definitions).toString()
        dao.upsertSavedWord(
            SavedWordEntity(
                folderId = targetFolderId,
                entryId = entry.id,
                headword = entry.headword,
                zhuyin = entry.zhuyin,
                pinyinNumbered = entry.pinyinNumbered,
                definitionsJson = defsJson,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun toggleBookmark(entry: DictionaryEntry, currentlySaved: Boolean) = withContext(Dispatchers.IO) {
        if (currentlySaved) {
            dao.deleteSavedWordByHeadword(entry.headword)
        } else {
            saveEntry(entry)
        }
    }

    suspend fun deleteSavedWord(wordId: Long) = withContext(Dispatchers.IO) {
        dao.deleteSavedWordById(wordId)
    }

    suspend fun updateReviewSchedule(
        word: SavedWord,
        easeFactor: Double,
        intervalDays: Int,
        repetitions: Int,
        nextReviewAt: Long,
        reviewedAt: Long,
    ) = withContext(Dispatchers.IO) {
        dao.updateSavedWord(
            SavedWordEntity(
                id = word.id,
                folderId = word.folderId,
                entryId = word.entryId,
                headword = word.headword,
                zhuyin = word.zhuyin,
                pinyinNumbered = word.pinyinNumbered,
                definitionsJson = JSONArray(word.definitions).toString(),
                createdAt = word.createdAt,
                easeFactor = easeFactor,
                intervalDays = intervalDays,
                repetitions = repetitions,
                nextReviewAt = nextReviewAt,
                lastReviewedAt = reviewedAt,
            ),
        )
    }

    suspend fun recordSearch(query: String) = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            dao.upsertSearchHistory(SearchHistoryEntity(query = trimmed, searchedAt = System.currentTimeMillis()))
        }
    }

    suspend fun deleteSearchHistoryItem(query: String) = withContext(Dispatchers.IO) {
        dao.deleteSearchHistoryItem(query)
    }

    suspend fun clearSearchHistory() = withContext(Dispatchers.IO) {
        dao.clearSearchHistory()
    }

    suspend fun saveReaderDocument(title: String, content: String) = withContext(Dispatchers.IO) {
        if (content.isBlank()) return@withContext
        val cleanTitle = title.trim().ifEmpty { content.trim().take(18) }
        dao.insertReaderDocument(ReaderDocumentEntity(title = cleanTitle, content = content.trim()))
    }

    suspend fun deleteReaderDocument(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteReaderDocument(id)
    }

    /**
     * Generates an Anki-compatible TSV string (Headword\tZhuyin\tPinyin\tDefinitions).
     */
    fun formatAnkiTsv(words: List<SavedWord>): String {
        val sb = StringBuilder()
        sb.append("#separator:tab\n")
        sb.append("#html:false\n")
        for (w in words) {
            val cleanHead = w.headword.replace('\t', ' ').replace('\n', ' ')
            val cleanZhuyin = w.zhuyin.replace('\t', ' ').replace('\n', ' ')
            val cleanPinyin = PinyinFormatter.formatToneMarked(w.pinyinNumbered).replace('\t', ' ')
            val cleanDefs = w.definitions.joinToString("; ").replace('\t', ' ').replace('\n', ' ')
            sb.append(cleanHead).append('\t')
                .append(cleanZhuyin).append('\t')
                .append(cleanPinyin).append('\t')
                .append(cleanDefs).append('\n')
        }
        return sb.toString()
    }

    private fun SavedWordEntity.toDomain(): SavedWord {
        val defs = mutableListOf<String>()
        runCatching {
            val arr = JSONArray(definitionsJson)
            for (i in 0 until arr.length()) {
                defs.add(arr.getString(i))
            }
        }
        return SavedWord(
            id = id,
            folderId = folderId,
            entryId = entryId,
            headword = headword,
            zhuyin = zhuyin,
            pinyinNumbered = pinyinNumbered,
            definitions = defs,
            createdAt = createdAt,
            easeFactor = easeFactor,
            intervalDays = intervalDays,
            repetitions = repetitions,
            nextReviewAt = nextReviewAt,
            lastReviewedAt = lastReviewedAt,
        )
    }
}
