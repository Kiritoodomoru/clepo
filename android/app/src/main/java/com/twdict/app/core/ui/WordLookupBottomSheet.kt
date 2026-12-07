package com.twdict.app.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.WordFolderEntity
import com.twdict.app.core.tts.TaiwanTtsEngine

/**
 * Shared instant dictionary lookup sheet used by Reader, OCR, and Character Breakdown.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WordLookupBottomSheet(
    tokenText: String,
    entries: List<DictionaryEntry>,
    folders: List<WordFolderEntity>,
    savedHeadwords: Set<String>,
    ttsEngine: TaiwanTtsEngine,
    onSaveToFolder: (DictionaryEntry, Long) -> Unit,
    onOpenFullDetail: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val ttsReady by ttsEngine.isReady.collectAsStateWithLifecycle()
    var selectedFolderId by remember(folders) { mutableStateOf(folders.firstOrNull()?.id) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val primary = entries.firstOrNull()
            if (primary == null) {
                Text(
                    text = tokenText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "No dictionary entry found for \"$tokenText\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ttsReady) {
                    OutlinedButton(onClick = { ttsEngine.speak(tokenText) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Speak (zh-TW)")
                    }
                }
            } else {
                val isSaved = primary.headword in savedHeadwords

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = primary.headword,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        EntryPhoneticsLine(
                            zhuyin = primary.zhuyin,
                            pinyinNumbered = primary.pinyinNumbered,
                            mode = PhoneticDisplayMode.BOTH,
                            toneColorsEnabled = true,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    IconButton(
                        onClick = { ttsEngine.speak(primary.headword) },
                        enabled = ttsReady,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speak zh-TW",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                // Definitions
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    primary.definitions.take(5).forEachIndexed { idx, def ->
                        Text(
                            text = "${idx + 1}. $def",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }

                // Folder picker for saving to Flashcards
                if (folders.isNotEmpty()) {
                    Text(
                        text = "Save to Folder / Deck",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        folders.forEach { folder ->
                            FilterChip(
                                selected = selectedFolderId == folder.id,
                                onClick = { selectedFolderId = folder.id },
                                label = { Text(folder.name) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            val fid = selectedFolderId ?: folders.firstOrNull()?.id ?: return@Button
                            onSaveToFolder(primary, fid)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isSaved) "Saved" else "Save to Flashcards")
                    }

                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenFullDetail(primary.id)
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Details")
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
