package com.twdict.app.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.ExampleSentence
import com.twdict.app.core.db.HanziCharData
import com.twdict.app.core.db.SearchQueryClassifier
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.db.WordFolderEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WordDetailUiState(
    val isLoading: Boolean = true,
    val entry: DictionaryEntry? = null,
    val orderedChars: List<Char> = emptyList(),
    val charDataMap: Map<Char, HanziCharData> = emptyMap(),
    val charEntryMap: Map<Char, DictionaryEntry> = emptyMap(),
    val selectedChar: Char? = null,
    val examples: List<ExampleSentence> = emptyList(),
    val isSaved: Boolean = false,
    val folders: List<WordFolderEntity> = emptyList(),
)

class WordDetailViewModel(
    private val entryId: Long,
    private val repository: DictionaryRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {

    private val _baseState = MutableStateFlow(WordDetailUiState())

    val uiState: StateFlow<WordDetailUiState> = combine(
        _baseState,
        userDataRepository.savedHeadwords,
        userDataRepository.folders,
    ) { base, savedSet, folders ->
        base.copy(
            isSaved = base.entry?.headword?.let { it in savedSet } == true,
            folders = folders,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WordDetailUiState(),
    )

    init {
        loadDetail()
    }

    private fun loadDetail() {
        viewModelScope.launch {
            val entry = repository.getEntryById(entryId)
            if (entry == null) {
                _baseState.value = WordDetailUiState(isLoading = false, entry = null)
                return@launch
            }

            val examplesDeferred = async { repository.getExampleSentences(entry.headword, limit = 10) }
            val uniqueChars = entry.headword.filter { SearchQueryClassifier.isCjkChar(it) }.toList().distinct()

            val charsDeferred = async {
                buildMap {
                    for (ch in uniqueChars) {
                        repository.getCharacterStrokes(ch.toString())?.let { put(ch, it) }
                    }
                }
            }

            val singleCharEntriesDeferred = async {
                val map = repository.findEntriesForCandidates(uniqueChars.map { it.toString() })
                buildMap {
                    for (ch in uniqueChars) {
                        map[ch.toString()]?.let { put(ch, it) }
                    }
                }
            }

            val charMap = charsDeferred.await()
            val singleCharEntries = singleCharEntriesDeferred.await()
            val examples = examplesDeferred.await()

            _baseState.value = WordDetailUiState(
                isLoading = false,
                entry = entry,
                orderedChars = uniqueChars,
                charDataMap = charMap,
                charEntryMap = singleCharEntries,
                selectedChar = uniqueChars.firstOrNull(),
                examples = examples,
            )
        }
    }

    fun selectChar(ch: Char) {
        _baseState.value = _baseState.value.copy(selectedChar = ch)
    }

    fun saveToFolder(folderId: Long) {
        val entry = _baseState.value.entry ?: return
        viewModelScope.launch {
            userDataRepository.saveEntry(entry, folderId = folderId)
        }
    }

    fun removeBookmark() {
        val entry = _baseState.value.entry ?: return
        viewModelScope.launch {
            userDataRepository.toggleBookmark(entry, currentlySaved = true)
        }
    }

    class Factory(
        private val entryId: Long,
        private val repository: DictionaryRepository,
        private val userDataRepository: UserDataRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WordDetailViewModel(entryId, repository, userDataRepository) as T
        }
    }
}
