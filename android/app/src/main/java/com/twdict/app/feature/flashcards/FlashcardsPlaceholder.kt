package com.twdict.app.feature.flashcards

/**
 * Phase 4 placeholder: Offline FSRS v5 Spaced-Repetition Flashcards
 * backed by read-write userdata.db (decks, cards, review_logs).
 */
enum class FsrsRating(val value: Int) {
    AGAIN(1),
    HARD(2),
    GOOD(3),
    EASY(4),
}
