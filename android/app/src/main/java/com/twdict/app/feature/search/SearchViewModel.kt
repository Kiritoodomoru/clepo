package com.twdict.app.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryLoadState
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.HanziCharSummary
import com.twdict.app.core.db.RadicalGroup
import com.twdict.app.core.db.SearchHistoryEntity
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.ui.PhoneticDisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

data class SearchUiState(
    val dbState: DictionaryLoadState = DictionaryLoadState.Loading,
    val query: String = "",
    val results: List<DictionaryEntry> = emptyList(),
    val latencyMs: Long = 0,
    val phoneticMode: PhoneticDisplayMode = PhoneticDisplayMode.BOTH,
    val toneColorsEnabled: Boolean = true,
    val savedHeadwords: Set<String> = emptySet(),
    val recentSearches: List<SearchHistoryEntity> = emptyList(),
)

data class RadicalBrowserState(
    val radicals: List<RadicalGroup> = emptyList(),
    val selectedRadical: String? = null,
    val characters: List<HanziCharSummary> = emptyList(),
    val isLoading: Boolean = false,
)

data class HandwritingState(
    val isReady: Boolean = false,
    val suggestions: List<String> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val repository: DictionaryRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _phoneticMode = MutableStateFlow(PhoneticDisplayMode.BOTH)
    private val _toneColorsEnabled = MutableStateFlow(true)

    private val _radicalState = MutableStateFlow(RadicalBrowserState())
    val radicalState: StateFlow<RadicalBrowserState> = _radicalState.asStateFlow()

    private val _handwritingState = MutableStateFlow(HandwritingState())
    val handwritingState: StateFlow<HandwritingState> = _handwritingState.asStateFlow()

    @Volatile
    private var hanziRecognizer: HanziRecognizer? = null
    private var recognizeJob: Job? = null

    private val searchResultsFlow = combine(_query.debounce(30L), repository.loadState) { q, dbState ->
        q to dbState
    }.flatMapLatest { (q, dbState) ->
        flow {
            if (dbState !is DictionaryLoadState.Ready) {
                emit(emptyList<DictionaryEntry>() to 0L)
                return@flow
            }
            var rows: List<DictionaryEntry> = emptyList()
            val elapsed = measureTimeMillis {
                rows = repository.search(q, limit = 50)
            }
            emit(rows to elapsed)
        }
    }

    private val coreSearchFlow = combine(
        repository.loadState,
        _query,
        searchResultsFlow,
        _phoneticMode,
        _toneColorsEnabled,
    ) { dbState, q, (rows, elapsed), mode, tones ->
        SearchUiState(
            dbState = dbState,
            query = q,
            results = rows,
            latencyMs = elapsed,
            phoneticMode = mode,
            toneColorsEnabled = tones,
        )
    }

    val uiState: StateFlow<SearchUiState> = combine(
        coreSearchFlow,
        userDataRepository.savedHeadwords,
        userDataRepository.searchHistory,
    ) { base, savedSet, history ->
        base.copy(
            savedHeadwords = savedSet,
            recentSearches = history,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    fun clearQuery() {
        _query.value = ""
    }

    fun recordCurrentSearch(explicitQuery: String? = null) {
        val q = (explicitQuery ?: _query.value).trim()
        if (q.isNotEmpty()) {
            viewModelScope.launch { userDataRepository.recordSearch(q) }
        }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch { userDataRepository.deleteSearchHistoryItem(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { userDataRepository.clearSearchHistory() }
    }

    fun toggleBookmark(entry: DictionaryEntry) {
        val isSaved = entry.headword in uiState.value.savedHeadwords
        viewModelScope.launch {
            userDataRepository.toggleBookmark(entry, currentlySaved = isSaved)
        }
    }

    fun cyclePhoneticMode() {
        _phoneticMode.value = when (_phoneticMode.value) {
            PhoneticDisplayMode.BOTH -> PhoneticDisplayMode.ZHUYIN_ONLY
            PhoneticDisplayMode.ZHUYIN_ONLY -> PhoneticDisplayMode.PINYIN_ONLY
            PhoneticDisplayMode.PINYIN_ONLY -> PhoneticDisplayMode.BOTH
        }
    }

    fun toggleToneColors() {
        _toneColorsEnabled.value = !_toneColorsEnabled.value
    }

    fun retryDatabaseInit() {
        viewModelScope.launch { repository.retryInit() }
    }

    fun loadRadicals() {
        if (_radicalState.value.radicals.isNotEmpty()) return
        viewModelScope.launch {
            _radicalState.value = _radicalState.value.copy(isLoading = true)
            val radicals = repository.getAllRadicals()
            _radicalState.value = RadicalBrowserState(radicals = radicals, isLoading = false)
        }
    }

    fun selectRadical(radical: String) {
        viewModelScope.launch {
            _radicalState.value = _radicalState.value.copy(selectedRadical = radical, isLoading = true)
            val chars = repository.getCharactersByRadical(radical)
            _radicalState.value = _radicalState.value.copy(
                selectedRadical = radical,
                characters = chars,
                isLoading = false,
            )
        }
    }

    fun clearSelectedRadical() {
        _radicalState.value = _radicalState.value.copy(selectedRadical = null, characters = emptyList())
    }

    fun ensureHandwritingReady() {
        if (hanziRecognizer != null) {
            if (!_handwritingState.value.isReady) {
                _handwritingState.value = _handwritingState.value.copy(isReady = true)
            }
            return
        }
        viewModelScope.launch {
            val recognizer = withContext(Dispatchers.Default) {
                val raw = repository.getAllHanziMedians()
                HanziRecognizer.fromRawMedians(raw)
            }
            hanziRecognizer = recognizer
            _handwritingState.value = _handwritingState.value.copy(isReady = true)
        }
    }

    fun recognizeHandwriting(strokes: List<List<Pair<Float, Float>>>) {
        if (strokes.isEmpty()) {
            recognizeJob?.cancel()
            _handwritingState.value = _handwritingState.value.copy(suggestions = emptyList())
            return
        }
        recognizeJob?.cancel()
        recognizeJob = viewModelScope.launch {
            val recognizer = hanziRecognizer ?: withContext(Dispatchers.Default) {
                val raw = repository.getAllHanziMedians()
                HanziRecognizer.fromRawMedians(raw).also { hanziRecognizer = it }
            }
            val matches = withContext(Dispatchers.Default) {
                recognizer.recognize(strokes, limit = 10)
            }
            _handwritingState.value = HandwritingState(
                isReady = true,
                suggestions = matches,
            )
        }
    }

    fun clearHandwritingSuggestions() {
        recognizeJob?.cancel()
        _handwritingState.value = _handwritingState.value.copy(suggestions = emptyList())
    }

    class Factory(
        private val repository: DictionaryRepository,
        private val userDataRepository: UserDataRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SearchViewModel(repository, userDataRepository) as T
        }
    }
}
