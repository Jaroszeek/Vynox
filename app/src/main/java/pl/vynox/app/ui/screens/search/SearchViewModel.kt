package pl.vynox.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.data.db.SearchHistoryDao
import pl.vynox.app.data.db.SearchHistoryEntity
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.key
import pl.vynox.app.domain.repository.SearchSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import javax.inject.Inject

private const val HISTORY_LIMIT = 20
private const val SUGGESTIONS_DELAY_MS = 250L

data class SearchUiState(
    val query: String = "",
    /** Wyszukiwana fraza; null, dopóki nic nie wyszukano. */
    val submitted: String? = null,
    val filter: SearchFilter = SearchFilter.ALL,
    val suggestions: List<String> = emptyList(),
    val history: List<String> = emptyList(),
    val results: PagedState<YouTubeItem> = PagedState(),
) {
    /** Wyniki widać po wyszukaniu, dopóki pole nie zmieni się na inną frazę. */
    val showsResults: Boolean get() = submitted != null && query == submitted
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val search: SearchSource,
    private val history: SearchHistoryDao,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val submitted = MutableStateFlow<String?>(null)
    private val filter = MutableStateFlow(SearchFilter.ALL)
    private val loader = PagedLoader(viewModelScope, YouTubeItem::key) { page ->
        search.search(submitted.value.orEmpty(), filter.value, page)
    }

    // Podpowiedzi dopiero po chwili bez pisania, żeby nie pytać YouTube o każdą literę
    private val suggestions = query.debounce(SUGGESTIONS_DELAY_MS).distinctUntilChanged().mapLatest { text ->
        if (text.isBlank() || YouTubeLinkParser.find(text) != null) emptyList() else search.suggestions(text).getOrDefault(emptyList())
    }

    val uiState: StateFlow<SearchUiState> = combine(
        combine(query, submitted, filter, ::Triple),
        suggestions,
        history.recent(HISTORY_LIMIT),
        loader.state,
    ) { (text, searched, selectedFilter), hints, recent, results ->
        SearchUiState(text, searched, selectedFilter, hints, recent, results)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(text: String) {
        query.value = text
    }

    fun submit(text: String = query.value) {
        val phrase = text.trim()
        if (phrase.isEmpty()) return
        query.value = phrase
        submitted.value = phrase
        viewModelScope.launch { history.upsert(SearchHistoryEntity(phrase, System.currentTimeMillis())) }
        loader.refresh()
    }

    fun setFilter(value: SearchFilter) {
        if (value == filter.value) return
        filter.value = value
        if (submitted.value != null) loader.refresh()
    }

    fun deleteFromHistory(phrase: String) {
        viewModelScope.launch { history.delete(phrase) }
    }

    fun retry() = loader.refresh()

    fun loadMore() = loader.loadMore()
}
