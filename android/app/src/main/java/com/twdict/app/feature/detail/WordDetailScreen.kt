package com.twdict.app.feature.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twdict.app.core.db.ExampleSentence
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.ui.EntryPhoneticsLine
import com.twdict.app.core.ui.PhoneticDisplayMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WordDetailScreen(
    viewModel: WordDetailViewModel,
    ttsEngine: TaiwanTtsEngine,
    onOpenEntry: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ttsReady by ttsEngine.isReady.collectAsStateWithLifecycle()
    var showFolderPicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.entry?.headword ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val headword = state.entry?.headword
                    if (headword != null) {
                        IconButton(onClick = { showFolderPicker = true }) {
                            Icon(
                                imageVector = if (state.isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Save word to folder",
                                tint = if (state.isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(
                            onClick = { ttsEngine.speak(headword) },
                            enabled = ttsReady,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Speak Taiwan Mandarin (zh-TW)",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val entry = state.entry
        if (entry == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Entry not found")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Interactive Headword (tap any character to inspect its breakdown & stroke order)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        entry.headword.forEach { ch ->
                            val isSelected = state.selectedChar == ch && entry.headword.length > 1
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.clickable { viewModel.selectChar(ch) },
                            ) {
                                Text(
                                    text = ch.toString(),
                                    style = MaterialTheme.typography.displaySmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 3.dp),
                                )
                            }
                        }
                    }
                    if (entry.isMoedictOverride) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "Moedict TW",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                EntryPhoneticsLine(
                    zhuyin = entry.zhuyin,
                    pinyinNumbered = entry.pinyinNumbered,
                    mode = PhoneticDisplayMode.BOTH,
                    toneColorsEnabled = true,
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            // Definitions Section
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Definitions",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    entry.definitions.forEachIndexed { idx, def ->
                        Text(
                            text = "${idx + 1}. $def",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }

            // Interactive Character Breakdown & Taiwan Traditional Stroke Order (animCJK)
            if (state.orderedChars.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Character Breakdown & Strokes (TW)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val activeData = state.selectedChar?.let { state.charDataMap[it] }
                            if (activeData != null) {
                                val meta = buildString {
                                    activeData.radical?.let { append("部首 $it · ") }
                                    append("${activeData.strokeCount} 畫")
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            state.orderedChars.forEach { ch ->
                                FilterChip(
                                    selected = state.selectedChar == ch,
                                    onClick = { viewModel.selectChar(ch) },
                                    label = { Text(ch.toString(), style = MaterialTheme.typography.titleMedium) },
                                )
                            }
                        }

                        // Single-character definition & reading
                        val selectedChar = state.selectedChar
                        val singleEntry = selectedChar?.let { state.charEntryMap[it] }
                        if (singleEntry != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                tonalElevation = 1.dp,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        EntryPhoneticsLine(
                                            zhuyin = singleEntry.zhuyin,
                                            pinyinNumbered = singleEntry.pinyinNumbered,
                                            mode = PhoneticDisplayMode.BOTH,
                                            toneColorsEnabled = true,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            text = singleEntry.definitions.take(3).joinToString("; "),
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                    if (singleEntry.id != entry.id) {
                                        IconButton(onClick = { onOpenEntry(singleEntry.id) }) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = "Open character entry",
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val selectedData = selectedChar?.let { state.charDataMap[it] }
                        if (selectedData != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            StrokeCanvas(charData = selectedData)
                        } else if (selectedChar != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Stroke order animation not available for「$selectedChar」",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Traditional Tatoeba Example Sentences
            if (state.examples.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Example Sentences",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    state.examples.forEachIndexed { idx, sentence ->
                        ExampleSentenceRow(
                            sentence = sentence,
                            highlight = entry.headword,
                            ttsReady = ttsReady,
                            onSpeak = { ttsEngine.speak(sentence.cmnText) },
                        )
                        if (idx < state.examples.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showFolderPicker) {
        AlertDialog(
            onDismissRequest = { showFolderPicker = false },
            title = { Text("Save to Folder / Deck") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.folders.forEach { folder ->
                        Surface(
                            tonalElevation = 2.dp,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.saveToFolder(folder.id)
                                    showFolderPicker = false
                                },
                        ) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderPicker = false }) {
                    Text("Close")
                }
            },
            dismissButton = if (state.isSaved) {
                {
                    TextButton(
                        onClick = {
                            viewModel.removeBookmark()
                            showFolderPicker = false
                        },
                    ) {
                        Text("Remove Bookmark", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else null,
        )
    }
}

@Composable
private fun ExampleSentenceRow(
    sentence: ExampleSentence,
    highlight: String,
    ttsReady: Boolean,
    onSpeak: () -> Unit,
) {
    val highlightColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val annotated = buildAnnotatedString {
                val text = sentence.cmnText
                var startIdx = 0
                while (startIdx < text.length) {
                    val matchIdx = text.indexOf(highlight, startIdx)
                    if (matchIdx < 0) {
                        append(text.substring(startIdx))
                        break
                    }
                    append(text.substring(startIdx, matchIdx))
                    withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
                        append(highlight)
                    }
                    startIdx = matchIdx + highlight.length
                }
            }
            Text(text = annotated, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = sentence.engText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onSpeak, enabled = ttsReady) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Speak sentence",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
