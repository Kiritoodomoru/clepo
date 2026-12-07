package com.twdict.app.core.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Read-only pre-packaged SQLite database (dictionary.db) containing:
 *   - entries + entries_fts (FTS5)
 *   - hanzi_chars (animCJK graphicsZhHant.txt stroke paths & medians)
 *   - sentences + sentences_fts (FTS5 trigram)
 *   - meta
 *
 * User-generated data (Reader documents, FSRS flashcards, bookmarks) belongs
 * in a separate read-write userdata.db (see UserDataSchema.kt) so dictionary.db
 * can be rebuilt and replaced cleanly on app updates.
 */
@Database(
    entities = [
        EntryEntity::class,
        HanziCharEntity::class,
        SentenceEntity::class,
        MetaEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DictionaryDatabase : RoomDatabase() {
    abstract fun dictionaryDao(): DictionaryDao

    companion object {
        private const val DB_NAME = "dictionary.db"
        private const val ASSET_PATH = "databases/dictionary.db"

        @Volatile
        private var instance: DictionaryDatabase? = null

        fun getInstance(context: Context): DictionaryDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DictionaryDatabase::class.java,
                    DB_NAME,
                )
                    .createFromAsset(ASSET_PATH)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
