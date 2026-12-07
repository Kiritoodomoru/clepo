package com.twdict.app.core.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "entries",
    indices = [
        Index(value = ["headword"], name = "idx_entries_headword"),
        Index(value = ["pinyin_compact"], name = "idx_entries_pinyin_compact"),
        Index(value = ["pinyin_numbered_compact"], name = "idx_entries_pinyin_num_compact"),
        Index(value = ["zhuyin"], name = "idx_entries_zhuyin"),
    ],
)
data class EntryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "headword")
    val headword: String,
    @ColumnInfo(name = "zhuyin")
    val zhuyin: String,
    @ColumnInfo(name = "pinyin_numbered")
    val pinyinNumbered: String,
    @ColumnInfo(name = "pinyin_toneless")
    val pinyinToneless: String,
    @ColumnInfo(name = "pinyin_compact")
    val pinyinCompact: String,
    @ColumnInfo(name = "pinyin_numbered_compact")
    val pinyinNumberedCompact: String,
    @ColumnInfo(name = "definitions_json")
    val definitionsJson: String,
    @ColumnInfo(name = "definitions_text")
    val definitionsText: String,
    @ColumnInfo(name = "is_moedict_override", defaultValue = "0")
    val isMoedictOverride: Int,
    @ColumnInfo(name = "char_len")
    val charLen: Int,
)

@Entity(tableName = "hanzi_chars")
data class HanziCharEntity(
    @PrimaryKey
    @ColumnInfo(name = "char")
    val char: String,
    @ColumnInfo(name = "radical")
    val radical: String?,
    @ColumnInfo(name = "stroke_count")
    val strokeCount: Int,
    @ColumnInfo(name = "strokes_json")
    val strokesJson: String,
    @ColumnInfo(name = "medians_json")
    val mediansJson: String,
)

@Entity(tableName = "sentences")
data class SentenceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "cmn_text")
    val cmnText: String,
    @ColumnInfo(name = "eng_text")
    val engText: String,
)

@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "value")
    val value: String,
)

// Domain models exposed to UI layer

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
    val strokes: List<String>,
    val medians: List<List<Pair<Float, Float>>>,
)

data class ExampleSentence(
    val id: Long,
    val cmnText: String,
    val engText: String,
)
