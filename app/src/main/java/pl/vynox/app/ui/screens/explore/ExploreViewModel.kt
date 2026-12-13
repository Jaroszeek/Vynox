package pl.vynox.app.ui.screens.explore

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.domain.model.ExploreShelf
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.ExploreSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import java.util.Locale
import javax.inject.Inject

@Immutable
data class ExploreShelfState(val shelf: ExploreShelf, val feed: PagedState<Video> = PagedState())

data class ExploreUiState(
    /** Półki do pokazania; te, które okazały się puste (np. propozycje z konta bez zalogowania), znikają. */
    val shelves: List<ExploreShelfState> = ExploreShelf.entries.map(::ExploreShelfState),
    val refreshing: Boolean = false,
)

/** Zakładka „Odkryj”: każda półka ładuje się osobno i dopiero wtedy, gdy pojawia się na ekranie. */
@HiltViewModel
class ExploreViewModel @Inject constructor(private val source: ExploreSource, accounts: AccountRepository) : ViewModel() {

    private val loaders = ExploreShelf.entries.associateWith { shelf ->
        // Tematy półek są dobrane do języka aplikacji; czytany przy każdym ładowaniu, bo można go zmienić w ustawieniach
        PagedLoader(viewModelScope, Video::id) { page -> source.shelf(shelf, Locale.getDefault().language, page) }
    }
    private val started = HashSet<ExploreShelf>()

    val uiState: StateFlow<ExploreUiState> = combine(loaders.map { (shelf, loader) -> loader.state.map { ExploreShelfState(shelf, it) } }) { states ->
        // Ten sam film tylko raz na ekranie: zostaje w półce, która jest wyżej
        val placed = HashSet<String>()
        val shelves = states.map { state -> state.copy(feed = state.feed.copy(items = state.feed.items.filter { placed.add(it.id) })) }
        ExploreUiState(
            shelves = shelves.filter { it.feed.loading || it.feed.error != null || it.feed.items.isNotEmpty() },
            refreshing = states.any { it.feed.refreshing },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExploreUiState())

    init {
        // Propozycje z konta pojawiają się po zalogowaniu i znikają po wylogowaniu
        viewModelScope.launch {
            accounts.signedIn.drop(1).collect { if (ExploreShelf.YOUTUBE in started) loaders.getValue(ExploreShelf.YOUTUBE).refresh() }
        }
    }

    fun show(shelf: ExploreShelf) {
        if (started.add(shelf)) loaders.getValue(shelf).refresh()
    }

    /** Kolejna porcja w półkach, które już się ładowały (także pustych: historia mogła się zmienić); pozostałe wczytają się po przewinięciu. */
    fun refresh() {
        started.forEach { loaders.getValue(it).refresh(keepItems = true) }
    }

    fun retry(shelf: ExploreShelf) = loaders.getValue(shelf).refresh()

    fun loadMore(shelf: ExploreShelf) = loaders.getValue(shelf).loadMore()
}
