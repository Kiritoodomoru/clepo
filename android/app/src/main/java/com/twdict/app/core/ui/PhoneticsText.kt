package com.twdict.app.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.twdict.app.core.phonetics.PinyinFormatter
import com.twdict.app.core.phonetics.ToneSyllable
import com.twdict.app.core.phonetics.ZhuyinFormatter
import com.twdict.app.core.ui.theme.ToneColors

enum class PhoneticDisplayMode {
    BOTH,
    ZHUYIN_ONLY,
    PINYIN_ONLY,
}

@Composable
fun ToneColoredSyllablesText(
    syllables: List<ToneSyllable>,
    toneColorsEnabled: Boolean,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val defaultColor = MaterialTheme.colorScheme.onSurfaceVariant

    val annotated = buildAnnotatedString {
        syllables.forEachIndexed { idx, syl ->
            if (idx > 0) append(" ")
            val color = if (toneColorsEnabled) {
                ToneColors.colorForTone(syl.tone, isDark)
            } else {
                defaultColor
            }
            withStyle(SpanStyle(color = color)) {
                append(syl.text)
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        modifier = modifier,
    )
}

@Composable
fun EntryPhoneticsLine(
    zhuyin: String,
    pinyinNumbered: String,
    mode: PhoneticDisplayMode,
    toneColorsEnabled: Boolean,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    modifier: Modifier = Modifier,
) {
    val zhuyinSyllables = ZhuyinFormatter.parse(zhuyin)
    val pinyinSyllables = PinyinFormatter.parseNumbered(pinyinNumbered)

    when (mode) {
        PhoneticDisplayMode.ZHUYIN_ONLY -> ToneColoredSyllablesText(
            syllables = zhuyinSyllables,
            toneColorsEnabled = toneColorsEnabled,
            style = style,
            modifier = modifier,
        )
        PhoneticDisplayMode.PINYIN_ONLY -> ToneColoredSyllablesText(
            syllables = pinyinSyllables,
            toneColorsEnabled = toneColorsEnabled,
            style = style,
            modifier = modifier,
        )
        PhoneticDisplayMode.BOTH -> {
            val isDark = isSystemInDarkTheme()
            val sepColor = MaterialTheme.colorScheme.outline
            val defaultColor = MaterialTheme.colorScheme.onSurfaceVariant
            val annotated = buildAnnotatedString {
                zhuyinSyllables.forEachIndexed { idx, syl ->
                    if (idx > 0) append(" ")
                    val color = if (toneColorsEnabled) ToneColors.colorForTone(syl.tone, isDark) else defaultColor
                    withStyle(SpanStyle(color = color)) { append(syl.text) }
                }
                withStyle(SpanStyle(color = sepColor)) { append("  ·  ") }
                pinyinSyllables.forEachIndexed { idx, syl ->
                    if (idx > 0) append(" ")
                    val color = if (toneColorsEnabled) ToneColors.colorForTone(syl.tone, isDark) else defaultColor
                    withStyle(SpanStyle(color = color)) { append(syl.text) }
                }
            }
            Text(text = annotated, style = style, modifier = modifier)
        }
    }
}
