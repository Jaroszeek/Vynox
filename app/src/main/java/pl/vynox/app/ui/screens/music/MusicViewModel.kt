package pl.vynox.app.ui.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import pl.vynox.app.domain.model.MusicShelf
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.repository.MusicSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import javax.inject.Inject

/** Dział Muzyka: półki przychodzą wszystkie naraz, więc to lista o jednej stronie. */
@HiltViewModel
class MusicViewModel @Inject constructor(source: MusicSource) : ViewModel() {

    private val loader = PagedLoader(viewModelScope, MusicShelf::title) { source.shelves().map { Paged(it, next = null) } }

    val uiState: StateFlow<PagedState<MusicShelf>> = loader.state

    init {
        loader.refresh()
    }

    fun refresh() = loader.refresh(keepItems = true)

    fun retry() = loader.refresh()
}
