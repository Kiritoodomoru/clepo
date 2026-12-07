package com.twdict.app.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryLoadState
import com.twdict.app.core.ui.EntryPhoneticsLine
import com.twdict.app.core.ui.PhoneticDisplayMode

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onEntryClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val radicalState by viewModel.radicalState.collectAsStateWithLifecycle()
    val handwritingState by viewModel.handwritingState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showRadicalSheet by remember { mutableStateOf(false) }
    var showDrawBoard by remember { mutableStateOf(false) }
    var showDisplayMenu by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky Search Bar
        Surface(tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                val modeLabel = when (state.phoneticMode) {
                    PhoneticDisplayMode.BOTH -> "注音 + Pinyin"
                    PhoneticDisplayMode.ZHUYIN_ONLY -> "注音 Only"
                    PhoneticDisplayMode.PINYIN_ONLY -> "Pinyin Only"
                }

                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Search Pinyin",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    if (showDrawBoard) {
                                        showDrawBoard = false
                                        viewModel.clearHandwritingSuggestions()
                                    } else {
                                        viewModel.ensureHandwritingReady()
                                        showDrawBoard = true
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Brush,
                                    contentDescription = "Draw Hanzi",
                                    tint = if (showDrawBoard) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = viewModel::clearQuery) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear")
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        viewModel.loadRadicals()
                                        showRadicalSheet = true
                                    },
                                ) {
                                    Icon(Icons.Default.GridView, contentDescription = "Radical Index (部首)")
                                }
                            }
                            Box {
                                IconButton(onClick = { showDisplayMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Display options")
                                }
                                DropdownMenu(
                                    expanded = showDisplayMenu,
                                    onDismissRequest = { showDisplayMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Phonetics: $modeLabel") },
                                        onClick = {
                                            viewModel.cyclePhoneticMode()
                                            showDisplayMenu = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (state.toneColorsEnabled) "Tone Colors: On" else "Tone Colors: Off",
                                            )
                                        },
                                        onClick = {
                                            viewModel.toggleToneColors()
                                            showDisplayMenu = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("部首 Radicals") },
                                        onClick = {
                                            showDisplayMenu = false
                                            viewModel.loadRadicals()
                                            showRadicalSheet = true
                                        },
                                    )
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.recordCurrentSearch() }),
                )
            }
        }

        // Database loading / error guard so startup is always smooth and crash-free
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (val db = state.dbState) {
            DictionaryLoadState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Preparing offline Taiwan dictionary…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is DictionaryLoadState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Dictionary could not be opened",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = db.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = viewModel::retryDatabaseInit) {
                            Text("Retry")
                        }
                    }
                }
            }

            DictionaryLoadState.Ready -> {
                if (state.results.isEmpty() && state.query.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "No Taiwan Traditional entries found for \"${state.query}\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        // Recent Search History on empty search bar
                        if (state.query.isEmpty() && state.recentSearches.isNotEmpty()) {
                            item(key = "history_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Recent Searches",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    TextButton(onClick = viewModel::clearHistory) {
                                        Text("Clear all")
                                    }
                                }
                            }
                            items(items = state.recentSearches.take(8), key = { "hist_${it.query}" }) { hist ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.onQueryChange(hist.query) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Default.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline,
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = hist.query,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { viewModel.deleteHistoryItem(hist.query) }) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "Remove",
                                            tint = MaterialTheme.colorScheme.outline,
                                        )
                                    }
                                }
                            }
                            item(key = "history_divider") {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                Text(
                                    text = "Taiwan Dictionary Entries",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }

                        items(items = state.results, key = { it.id }) { entry ->
                            val isSaved = entry.headword in state.savedHeadwords
                            SearchResultRow(
                                entry = entry,
                                isSaved = isSaved,
                                phoneticMode = state.phoneticMode,
                                toneColorsEnabled = state.toneColorsEnabled,
                                onToggleSave = { viewModel.toggleBookmark(entry) },
                                onClick = {
                                    viewModel.recordCurrentSearch(state.query.ifBlank { entry.headword })
                                    onEntryClick(entry.id)
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
        }

        if (showDrawBoard) {
            HandwritingDrawBoardPanel(
                state = handwritingState,
                currentQuery = state.query,
                onStrokesChanged = viewModel::recognizeHandwriting,
                onSelectHanzi = { hanzi ->
                    showDrawBoard = false
                    viewModel.clearHandwritingSuggestions()
                    viewModel.onQueryChange(hanzi)
                    viewModel.recordCurrentSearch(hanzi)
                },
                onBackspaceQuery = {
                    val q = state.query
                    if (q.isNotEmpty()) {
                        viewModel.onQueryChange(q.dropLast(1))
                    }
                },
                onDismiss = {
                    showDrawBoard = false
                    viewModel.clearHandwritingSuggestions()
                },
            )
        }
    }

    if (showRadicalSheet) {
        RadicalBrowserSheet(
            state = radicalState,
            onSelectRadical = viewModel::selectRadical,
            onClearRadical = viewModel::clearSelectedRadical,
            onSelectCharacter = { ch ->
                showRadicalSheet = false
                viewModel.onQueryChange(ch)
                viewModel.recordCurrentSearch(ch)
            },
            onDismiss = { showRadicalSheet = false },
        )
    }
}

@Composable
private fun SearchResultRow(
    entry: DictionaryEntry,
    isSaved: Boolean,
    phoneticMode: PhoneticDisplayMode,
    toneColorsEnabled: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.headword,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (entry.isMoedictOverride) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.extraSmall,
                    ) {
                        Text(
                            text = "TW",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            EntryPhoneticsLine(
                zhuyin = entry.zhuyin,
                pinyinNumbered = entry.pinyinNumbered,
                mode = phoneticMode,
                toneColorsEnabled = toneColorsEnabled,
                style = MaterialTheme.typography.bodyMedium,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = entry.definitions.joinToString("; "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(onClick = onToggleSave) {
            Icon(
                imageVector = if (isSaved) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = if (isSaved) "Remove bookmark" else "Bookmark word",
                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            )
        }
    }
}
