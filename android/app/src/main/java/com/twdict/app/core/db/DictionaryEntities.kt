package com.twdict.app.core.db

data class DictionaryEntry(
    val id: Long,
    val headword: String,
    val zhuyin: String,
    val pinyinNumbered: String,
    val definitions: List<String>,
    val isMoedictOverride: Boolean,
)

data class HanziCharData(
    val char: String,
    val radical: String?,
    val strokeCount: Int,
    val nonRadicalStrokeCount: Int,
    val strokes: List<String>,
    val medians: List<List<Pair<Float, Float>>>,
)

data class RadicalGroup(
    val radical: String,
    val charCount: Int,
    val minStrokes: Int,
)

data class HanziCharSummary(
    val char: String,
    val radical: String,
    val strokeCount: Int,
    val nonRadicalStrokeCount: Int,
)

data class ExampleSentence(
    val id: Long,
    val cmnText: String,
    val engText: String,
)
