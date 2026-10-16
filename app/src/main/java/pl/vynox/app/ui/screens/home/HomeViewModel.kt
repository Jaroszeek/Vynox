package pl.vynox.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.HomeFeedSource
import pl.vynox.app.domain.repository.ShortsSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import javax.inject.Inject

// Półki Shorts: pierwsza po 3 kartach, potem co 12, po 8 Shorts
private const val SHELF_FIRST = 3
private const val SHELF_EVERY = 12
private const val SHELF_SIZE = 8

data class HomeUiState(
    val categories: List<HomeCategory> = HomeCategory.entries,
    val selected: HomeCategory = HomeCategory.FOR_YOU,
    val feed: PagedState<Video> = PagedState(),
    /** Półki Shorts po tylu kartach, ile wynosi klucz. */
    val shelves: Map<Int, List<Video>> = emptyMap(),
)

/** Pozycje półek Shorts w liście [cards] kart (pierwsza po [SHELF_FIRST], potem co [SHELF_EVERY]). */
internal fun shelfPositions(cards: Int): List<Int> =
    if (cards < SHELF_FIRST) emptyList() else (SHELF_FIRST..cards step SHELF_EVERY).toList()

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val source: HomeFeedSource,
    shorts: ShortsSource,
    accounts: AccountRepository,
) : ViewModel() {

    private val selected = MutableStateFlow(HomeCategory.FOR_YOU)

    // Strony tematyczne z YouTube Charts nie działają w każdym kraju; takie chipsy chowamy
    private val unavailable = MutableStateFlow(emptySet<HomeCategory>())
    private val loader = PagedLoader(viewModelScope, Video::id) { page -> source.feed(selected.value, page) }
    private val shortsLoader = PagedLoader(viewModelScope, Video::id) { page -> shorts.shorts(page) }

    val uiState: StateFlow<HomeUiState> = combine(selected, unavailable, loader.state, shortsLoader.state) { category, hidden, feed, shortsFeed ->
        // Półki tylko w „Dla Ciebie”; strony tematyczne pokazują same filmy
        val shelves = if (category != HomeCategory.FOR_YOU) {
            emptyMap()
        } else {
            shelfPositions(feed.items.size).withIndex()
                .associate { (shelf, position) -> position to shortsFeed.items.drop(shelf * SHELF_SIZE).take(SHELF_SIZE) }
                .filterValues { it.size == SHELF_SIZE }
        }
        HomeUiState(source.categories - hidden, category, feed, shelves)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        loader.refresh()
        shortsLoader.refresh()
        // Po zalogowaniu albo wylogowaniu „Dla Ciebie” i Shorts pochodzą z innego źródła
        viewModelScope.launch {
            accounts.signedIn.drop(1).collect {
                loader.refresh()
                shortsLoader.refresh()
            }
        }
        // Kolejne porcje Shorts dopiero wtedy, gdy przewinięta lista potrzebuje następnej półki
        viewModelScope.launch {
            combine(loader.state, shortsLoader.state) { feed, shortsFeed ->
                val missing = shortsFeed.items.size < shelfPositions(feed.items.size).size * SHELF_SIZE
                missing && !shortsFeed.loading && !shortsFeed.loadingMore && !shortsFeed.moreFailed && !shortsFeed.endReached
            }.collect { needMore -> if (needMore) shortsLoader.loadMore() }
        }
        viewModelScope.launch {
            loader.state.collect { feed ->
                val category = selected.value
                if (feed.error is AppError.Unavailable && category != HomeCategory.FOR_YOU) {
                    unavailable.update { it + category }
                    select(HomeCategory.FOR_YOU)
                }
            }
        }
    }

    fun select(category: HomeCategory) {
        if (category == selected.value) return
        selected.value = category
        loader.refresh()
    }

    fun refresh() {
        loader.refresh(keepItems = true)
        shortsLoader.refresh(keepItems = true)
    }

    fun loadMore() = loader.loadMore()
}
