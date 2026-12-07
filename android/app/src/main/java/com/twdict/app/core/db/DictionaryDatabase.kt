package com.twdict.app.core.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface DictionaryLoadState {
    data object Loading : DictionaryLoadState
    data object Ready : DictionaryLoadState
    data class Error(val message: String) : DictionaryLoadState
}

/**
 * Crash-proof read-only SQLite opener for pre-packaged `assets/databases/dictionary.db`.
 *
 * Avoids Room's `createFromAsset` schema validation pitfalls and read-only WAL/master-table
 * write errors by:
 *   1. Atomically copying the uncompressed asset to `databases/dictionary.db` (via `.tmp`)
 *      whenever missing, truncated, or upgraded (verified via asset byte length + schema stamp).
 *   2. Cleaning any stale `-wal` / `-shm` / `-journal` files from previous installs.
 *   3. Opening with `SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS`.
 */
class DictionaryDatabase private constructor(
    private val appContext: Context,
) {
    private val mutex = Mutex()

    @Volatile
    private var sqliteDb: SQLiteDatabase? = null

    private val _loadState = MutableStateFlow<DictionaryLoadState>(DictionaryLoadState.Loading)
    val loadState: StateFlow<DictionaryLoadState> = _loadState.asStateFlow()

    suspend fun ensureOpen(): SQLiteDatabase {
        sqliteDb?.takeIf { it.isOpen }?.let { return it }

        return mutex.withLock {
            sqliteDb?.takeIf { it.isOpen }?.let { return@withLock it }

            _loadState.value = DictionaryLoadState.Loading
            try {
                val db = withContext(Dispatchers.IO) {
                    val dbFile = prepareDatabaseFile()
                    SQLiteDatabase.openDatabase(
                        dbFile.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    ).also { opened ->
                        // Sanity-check the opened database so corruption is caught cleanly here
                        opened.rawQuery("SELECT COUNT(*) FROM meta", null).use { cursor ->
                            cursor.moveToFirst()
                        }
                    }
                }
                sqliteDb = db
                _loadState.value = DictionaryLoadState.Ready
                db
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                _loadState.value = DictionaryLoadState.Error("Failed to open dictionary database: $msg")
                throw t
            }
        }
    }

    suspend fun retryOpen() {
        mutex.withLock {
            runCatching { sqliteDb?.close() }
            sqliteDb = null
            // Force fresh copy from assets on manual retry
            val dbFile = appContext.getDatabasePath(DB_NAME)
            File("${dbFile.absolutePath}.stamp").delete()
        }
        runCatching { ensureOpen() }
    }

    private fun prepareDatabaseFile(): File {
        val dbFile = appContext.getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()

        val expectedSize = runCatching {
            appContext.assets.openFd(ASSET_PATH).use { it.length }
        }.getOrDefault(-1L)

        val expectedStamp = "$EXPECTED_SCHEMA_VERSION:$expectedSize"
        val stampFile = File("${dbFile.absolutePath}.stamp")
        val currentStamp = if (stampFile.exists()) runCatching { stampFile.readText().trim() }.getOrNull() else null

        val needsCopy = !dbFile.exists() ||
            dbFile.length() == 0L ||
            (expectedSize > 0 && dbFile.length() != expectedSize) ||
            currentStamp != expectedStamp

        if (needsCopy) {
            // Remove any leftover Room journal/WAL files from earlier versions
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()

            val tmpFile = File("${dbFile.absolutePath}.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            appContext.assets.open(ASSET_PATH).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }

            if (dbFile.exists()) dbFile.delete()
            if (!tmpFile.renameTo(dbFile)) {
                tmpFile.copyTo(dbFile, overwrite = true)
                tmpFile.delete()
            }
            stampFile.writeText(expectedStamp)
        }

        return dbFile
    }

    fun close() {
        runCatching { sqliteDb?.close() }
        sqliteDb = null
    }

    companion object {
        private const val DB_NAME = "dictionary.db"
        private const val ASSET_PATH = "databases/dictionary.db"
        private const val EXPECTED_SCHEMA_VERSION = 2

        @Volatile
        private var instance: DictionaryDatabase? = null

        fun getInstance(context: Context): DictionaryDatabase {
            return instance ?: synchronized(this) {
                instance ?: DictionaryDatabase(context.applicationContext).also { instance = it }
            }
        }
    }
}
