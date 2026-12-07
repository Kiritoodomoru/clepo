package com.twdict.app.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.ui.PhoneticDisplayMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlin.system.measureTimeMillis

data class SearchUiState(
    val query: String = "",
    val results: List<DictionaryEntry> = emptyList(),
    val latencyMs: Long = 0,
    val phoneticMode: PhoneticDisplayMode = PhoneticDisplayMode.BOTH,
    val toneColorsEnabled: Boolean = true,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val repository: DictionaryRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _phoneticMode = MutableStateFlow(PhoneticDisplayMode.BOTH)
    private val _toneColorsEnabled = MutableStateFlow(true)

    private val searchResultsFlow = _query
        .debounce(30L)
        .flatMapLatest { q ->
            flow {
                var rows: List<DictionaryEntry> = emptyList()
                val elapsed = measureTimeMillis {
                    rows = repository.search(q, limit = 50)
                }
                emit(rows to elapsed)
            }
        }

    val uiState: StateFlow<SearchUiState> = combine(
        _query,
        searchResultsFlow,
        _phoneticMode,
        _toneColorsEnabled,
    ) { q, (rows, elapsed), mode, tones ->
        SearchUiState(
            query = q,
            results = rows,
            latencyMs = elapsed,
            phoneticMode = mode,
            toneColorsEnabled = tones,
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

    class Factory(private val repository: DictionaryRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SearchViewModel(repository) as T
        }
    }
}
