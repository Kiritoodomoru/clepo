package com.twdict.app.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.ReaderDocumentEntity
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.db.WordFolderEntity
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.ui.WordLookupBottomSheet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SampleDialogue(
    val title: String,
    val content: String,
)

private val TAIWAN_SAMPLES = listOf(
    SampleDialogue(
        title = "夜市點餐",
        content = "老闆你好，請問珍珠奶茶可以做半糖少冰嗎？\n可以喔！還要點一份鹽酥雞或是臭豆腐嗎？\n好，幫我加一份鹽酥雞，不要太辣，謝謝！",
    ),
    SampleDialogue(
        title = "搭台北捷運",
        content = "請問去台北車站要搭哪一條捷運？\n從這裡搭板南線坐三站就到了，非常方便。\n記得把悠遊卡準備好喔！",
    ),
    SampleDialogue(
        title = "便利商店",
        content = "臺灣的便利商店什麼都買得到。\n今天星期五，下班後我想去巷口買咖啡，順便把垃圾拿去丟掉。",
    ),
)

data class ReaderUiState(
    val rawText: String = TAIWAN_SAMPLES.first().content,
    val isEditing: Boolean = false,
    val tokens: List<SegmentedToken> = emptyList(),
    val selectedToken: SegmentedToken? = null,
    val selectedEntries: List<DictionaryEntry> = emptyList(),
    val savedDocs: List<ReaderDocumentEntity> = emptyList(),
    val folders: List<WordFolderEntity> = emptyList(),
    val savedHeadwords: Set<String> = emptySet(),
)

class ReaderViewModel(
    private val dictionaryRepository: DictionaryRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {

    private val _rawText = MutableStateFlow(TAIWAN_SAMPLES.first().content)
    private val _isEditing = MutableStateFlow(false)
    private val _tokens = MutableStateFlow<List<SegmentedToken>>(emptyList())
    private val _selectedToken = MutableStateFlow<SegmentedToken?>(null)
    private val _selectedEntries = MutableStateFlow<List<DictionaryEntry>>(emptyList())

    private val readerCore = combine(
        _rawText,
        _isEditing,
        _tokens,
        _selectedToken,
        _selectedEntries,
    ) { raw, editing, tokens, selTok, selEntries ->
        ReaderUiState(
            rawText = raw,
            isEditing = editing,
            tokens = tokens,
            selectedToken = selTok,
            selectedEntries = selEntries,
        )
    }

    val uiState: StateFlow<ReaderUiState> = combine(
        readerCore,
        userDataRepository.readerDocuments,
        userDataRepository.folders,
        userDataRepository.savedHeadwords,
    ) { core, docs, folders, savedSet ->
        core.copy(
            savedDocs = docs,
            folders = folders,
            savedHeadwords = savedSet,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReaderUiState(),
    )

    init {
        segmentCurrentText()
    }

    fun onRawTextChange(text: String) {
        _rawText.value = text
    }

    fun startEditing() {
        _isEditing.value = true
    }

    fun finishEditingAndSegment() {
        _isEditing.value = false
        segmentCurrentText()
    }

    fun loadText(text: String) {
        _rawText.value = text
        _isEditing.value = false
        segmentCurrentText()
    }

    fun saveCurrentDocument() {
        val text = _rawText.value.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            userDataRepository.saveReaderDocument(title = text.take(14), content = text)
        }
    }

    private fun segmentCurrentText() {
        val text = _rawText.value
        viewModelScope.launch {
            _tokens.value = TextSegmenter.segment(text, dictionaryRepository)
        }
    }

    fun onTokenTap(token: SegmentedToken) {
        if (!token.isCjk) return
        _selectedToken.value = token
        viewModelScope.launch {
            val entries = dictionaryRepository.getEntriesByHeadword(token.text)
            _selectedEntries.value = if (entries.isNotEmpty()) {
                entries
            } else {
                listOfNotNull(token.entry)
            }
        }
    }

    fun dismissLookup() {
        _selectedToken.value = null
        _selectedEntries.value = emptyList()
    }

    fun saveEntryToFolder(entry: DictionaryEntry, folderId: Long) {
        viewModelScope.launch {
            userDataRepository.saveEntry(entry, folderId = folderId)
        }
    }

    class Factory(
        private val dictionaryRepository: DictionaryRepository,
        private val userDataRepository: UserDataRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(dictionaryRepository, userDataRepository) as T
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    ttsEngine: TaiwanTtsEngine,
    onOpenFullDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ttsReady by ttsEngine.isReady.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier.fillMaxSize()) {
        // Header bar
        Surface(tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Taiwan Reader",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let {
                                viewModel.loadText(it)
                            }
                        },
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste from clipboard")
                    }
                    IconButton(
                        onClick = { ttsEngine.speak(state.rawText) },
                        enabled = ttsReady && state.rawText.isNotBlank(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Read aloud (zh-TW)")
                    }
                    IconButton(onClick = viewModel::saveCurrentDocument) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = "Save document")
                    }
                    IconButton(
                        onClick = {
                            if (state.isEditing) viewModel.finishEditingAndSegment() else viewModel.startEditing()
                        },
                    ) {
                        Icon(
                            imageVector = if (state.isEditing) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Edit,
                            contentDescription = if (state.isEditing) "Read" else "Edit text",
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Sample Taiwan dialogues + saved docs chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TAIWAN_SAMPLES.forEach { sample ->
                        AssistChip(
                            onClick = { viewModel.loadText(sample.content) },
                            label = { Text(sample.title) },
                        )
                    }
                    state.savedDocs.take(5).forEach { doc ->
                        AssistChip(
                            onClick = { viewModel.loadText(doc.content) },
                            label = { Text("Saved: ${doc.title}") },
                        )
                    }
                }
            }
        }

        if (state.isEditing) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = state.rawText,
                    onValueChange = viewModel::onRawTextChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    placeholder = { Text("Paste Traditional Chinese articles, menus, or LINE messages…") },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { viewModel.onRawTextChange("") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Clear")
                    }
                    Button(
                        onClick = viewModel::finishEditingAndSegment,
                        modifier = Modifier.weight(2f),
                    ) {
                        Text("Segment & Read")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Tap any highlighted Chinese word for instant Zhuyin, Pinyin, Taiwan audio, and flashcards:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Group tokens by paragraph (split on "\n")
                val paragraphs = mutableListOf<List<SegmentedToken>>()
                var currentPara = mutableListOf<SegmentedToken>()
                for (tok in state.tokens) {
                    if (tok.text == "\n") {
                        paragraphs.add(currentPara)
                        currentPara = mutableListOf()
                    } else {
                        currentPara.add(tok)
                    }
                }
                if (currentPara.isNotEmpty()) paragraphs.add(currentPara)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        paragraphs.forEach { para ->
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                para.forEach { token ->
                                    if (token.isCjk) {
                                        val isKnown = token.entry != null
                                        Surface(
                                            color = if (isKnown) {
                                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            },
                                            shape = MaterialTheme.shapes.extraSmall,
                                            modifier = Modifier.clickable { viewModel.onTokenTap(token) },
                                        ) {
                                            Text(
                                                text = token.text,
                                                style = MaterialTheme.typography.titleLarge,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = token.text,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    val activeTok = state.selectedToken
    if (activeTok != null) {
        WordLookupBottomSheet(
            tokenText = activeTok.text,
            entries = state.selectedEntries,
            folders = state.folders,
            savedHeadwords = state.savedHeadwords,
            ttsEngine = ttsEngine,
            onSaveToFolder = viewModel::saveEntryToFolder,
            onOpenFullDetail = onOpenFullDetail,
            onDismiss = viewModel::dismissLookup,
        )
    }
}
