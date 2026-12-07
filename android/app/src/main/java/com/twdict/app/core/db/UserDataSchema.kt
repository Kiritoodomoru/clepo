package com.twdict.app.core.db

/**
 * Architectural blueprint for the separate read-write Room database (`userdata.db`)
 * to be enabled in Phases 3–5 without modifying read-only `dictionary.db`:
 *
 * - Phase 3 (Reader):
 *     @Entity(tableName = "documents")
 *     (id: String, title: String, content: String, cursorOffset: Int, updatedAt: Long)
 *
 * - Phase 4 (FSRS Flashcards):
 *     @Entity(tableName = "decks")
 *     (id: String, name: String, createdAt: Long)
 *
 *     @Entity(tableName = "cards")
 *     (id: String, deckId: String, entryId: Long?, headword: String, zhuyin: String,
 *      pinyinNumbered: String, customDefinition: String?, due: Long, stability: Double,
 *      difficulty: Double, elapsedDays: Int, scheduledDays: Int, reps: Int, lapses: Int,
 *      state: Int, lastReview: Long?)
 *
 *     @Entity(tableName = "review_logs")
 *     (id: String, cardId: String, rating: Int, reviewedAt: Long,
 *      scheduledDays: Int, elapsedDays: Int, state: Int)
 *
 * - Bookmarks:
 *     @Entity(tableName = "bookmarks")
 *     (headword: String, entryId: Long, createdAt: Long)
 */
object UserDataSchemaBlueprint {
    const val USER_DB_NAME = "userdata.db"
}
