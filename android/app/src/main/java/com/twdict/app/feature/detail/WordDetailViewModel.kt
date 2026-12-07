package com.twdict.app.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.ExampleSentence
import com.twdict.app.core.db.HanziCharData
import com.twdict.app.core.db.SearchQueryClassifier
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WordDetailUiState(
    val isLoading: Boolean = true,
    val entry: DictionaryEntry? = null,
    val charDataMap: Map<Char, HanziCharData> = emptyMap(),
    val selectedChar: Char? = null,
    val examples: List<ExampleSentence> = emptyList(),
)

class WordDetailViewModel(
    private val entryId: Long,
    private val repository: DictionaryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WordDetailUiState())
    val uiState: StateFlow<WordDetailUiState> = _uiState.asStateFlow()

    init {
        loadDetail()
    }

    private fun loadDetail() {
        viewModelScope.launch {
            val entry = repository.getEntryById(entryId)
            if (entry == null) {
                _uiState.value = WordDetailUiState(isLoading = false, entry = null)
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

            val charMap = charsDeferred.await()
            val examples = examplesDeferred.await()

            _uiState.value = WordDetailUiState(
                isLoading = false,
                entry = entry,
                charDataMap = charMap,
                selectedChar = uniqueChars.firstOrNull(),
                examples = examples,
            )
        }
    }

    fun selectChar(ch: Char) {
        _uiState.value = _uiState.value.copy(selectedChar = ch)
    }

    class Factory(
        private val entryId: Long,
        private val repository: DictionaryRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WordDetailViewModel(entryId, repository) as T
        }
    }
}
