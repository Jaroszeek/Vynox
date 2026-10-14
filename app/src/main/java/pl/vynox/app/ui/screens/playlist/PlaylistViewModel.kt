package pl.vynox.app.ui.screens.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState

data class PlaylistUiState(val summary: PlaylistSummary? = null, val videos: PagedState<Video> = PagedState())

@HiltViewModel(assistedFactory = PlaylistViewModel.Factory::class)
class PlaylistViewModel @AssistedInject constructor(
    @Assisted private val playlistId: String,
    private val playlists: PlaylistSource,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(playlistId: String): PlaylistViewModel
    }

    private val summary = MutableStateFlow<PlaylistSummary?>(null)

    // Pierwsza strona przychodzi razem z nagłówkiem playlisty, kolejne osobno
    private val loader = PagedLoader(viewModelScope, Video::id) { page ->
        if (page == null) {
            playlists.playlist(playlistId).map { details ->
                summary.value = details.summary
                details.videos
            }
        } else {
            playlists.more(playlistId, page)
        }
    }

    val uiState: StateFlow<PlaylistUiState> = combine(summary, loader.state, ::PlaylistUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistUiState())

    init {
        loader.refresh()
    }

    fun retry() = loader.refresh()

    fun loadMore() = loader.loadMore()
}
