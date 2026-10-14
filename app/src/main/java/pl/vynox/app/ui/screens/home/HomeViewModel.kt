package pl.vynox.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.HomeFeedSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import javax.inject.Inject

data class HomeUiState(
    val categories: List<HomeCategory> = HomeCategory.entries,
    val selected: HomeCategory = HomeCategory.FOR_YOU,
    val feed: PagedState<Video> = PagedState(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(private val source: HomeFeedSource) : ViewModel() {

    private val selected = MutableStateFlow(HomeCategory.FOR_YOU)

    // Strony tematyczne z YouTube Charts nie działają w każdym kraju; takie chipsy chowamy
    private val unavailable = MutableStateFlow(emptySet<HomeCategory>())
    private val loader = PagedLoader(viewModelScope, Video::id) { page -> source.feed(selected.value, page) }

    val uiState: StateFlow<HomeUiState> = combine(selected, unavailable, loader.state) { category, hidden, feed ->
        HomeUiState(source.categories - hidden, category, feed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        loader.refresh()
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

    fun refresh() = loader.refresh(keepItems = true)

    fun loadMore() = loader.loadMore()
}
