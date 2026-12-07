package com.twdict.app.core.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders")
data class WordFolderEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "saved_words",
    foreignKeys = [
        ForeignKey(
            entity = WordFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folder_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["folder_id"]),
        Index(value = ["headword"]),
        Index(value = ["folder_id", "headword"], unique = true),
    ],
)
data class SavedWordEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "folder_id")
    val folderId: Long,
    @ColumnInfo(name = "entry_id")
    val entryId: Long,
    @ColumnInfo(name = "headword")
    val headword: String,
    @ColumnInfo(name = "zhuyin")
    val zhuyin: String,
    @ColumnInfo(name = "pinyin_numbered")
    val pinyinNumbered: String,
    @ColumnInfo(name = "definitions_json")
    val definitionsJson: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    // SM-2 Spaced Repetition state
    @ColumnInfo(name = "ease_factor")
    val easeFactor: Double = 2.5,
    @ColumnInfo(name = "interval_days")
    val intervalDays: Int = 0,
    @ColumnInfo(name = "repetitions")
    val repetitions: Int = 0,
    @ColumnInfo(name = "next_review_at")
    val nextReviewAt: Long = 0L,
    @ColumnInfo(name = "last_reviewed_at")
    val lastReviewedAt: Long? = null,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "query")
    val query: String,
    @ColumnInfo(name = "searched_at")
    val searchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reader_documents")
data class ReaderDocumentEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "content")
    val content: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface UserDataDao {
    // Folders
    @Query("SELECT * FROM folders ORDER BY id ASC")
    fun observeFolders(): Flow<List<WordFolderEntity>>

    @Query("SELECT * FROM folders ORDER BY id ASC")
    suspend fun getAllFolders(): List<WordFolderEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: WordFolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolder(folderId: Long)

    // Saved Words / Flashcards
    @Query("SELECT * FROM saved_words ORDER BY created_at DESC")
    fun observeAllSavedWords(): Flow<List<SavedWordEntity>>

    @Query("SELECT * FROM saved_words WHERE folder_id = :folderId ORDER BY created_at DESC")
    fun observeSavedWordsInFolder(folderId: Long): Flow<List<SavedWordEntity>>

    @Query("SELECT DISTINCT headword FROM saved_words")
    fun observeSavedHeadwords(): Flow<List<String>>

    @Query("SELECT * FROM saved_words WHERE folder_id = :folderId ORDER BY created_at DESC")
    suspend fun getSavedWordsInFolder(folderId: Long): List<SavedWordEntity>

    @Query("SELECT * FROM saved_words ORDER BY created_at DESC")
    suspend fun getAllSavedWords(): List<SavedWordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedWord(word: SavedWordEntity): Long

    @Update
    suspend fun updateSavedWord(word: SavedWordEntity)

    @Query("DELETE FROM saved_words WHERE id = :wordId")
    suspend fun deleteSavedWordById(wordId: Long)

    @Query("DELETE FROM saved_words WHERE headword = :headword")
    suspend fun deleteSavedWordByHeadword(headword: String)

    // Search History
    @Query("SELECT * FROM search_history ORDER BY searched_at DESC LIMIT :limit")
    fun observeSearchHistory(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(item: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchHistoryItem(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // Reader Documents
    @Query("SELECT * FROM reader_documents ORDER BY updated_at DESC")
    fun observeReaderDocuments(): Flow<List<ReaderDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReaderDocument(doc: ReaderDocumentEntity): Long

    @Query("DELETE FROM reader_documents WHERE id = :docId")
    suspend fun deleteReaderDocument(docId: Long)
}

/**
 * Writable Room database (`user_data.db`), completely separate from read-only `dictionary.db`
 * so dictionary updates never wipe user progress, folders, or flashcard schedules.
 */
@Database(
    entities = [
        WordFolderEntity::class,
        SavedWordEntity::class,
        SearchHistoryEntity::class,
        ReaderDocumentEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class UserDataDatabase : RoomDatabase() {
    abstract fun userDataDao(): UserDataDao

    companion object {
        const val USER_DB_NAME = "user_data.db"

        @Volatile
        private var instance: UserDataDatabase? = null

        fun getInstance(context: Context): UserDataDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    UserDataDatabase::class.java,
                    USER_DB_NAME,
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
