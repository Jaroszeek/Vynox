package pl.vynox.app.ui.screens.channel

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
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.key
import pl.vynox.app.domain.repository.ChannelSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState

data class ChannelUiState(
    val channel: Channel? = null,
    val error: AppError? = null,
    val tab: ChannelTab = ChannelTab.VIDEOS,
    val items: PagedState<YouTubeItem> = PagedState(),
)

@HiltViewModel(assistedFactory = ChannelViewModel.Factory::class)
class ChannelViewModel @AssistedInject constructor(
    @Assisted private val channelId: String,
    private val channels: ChannelSource,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(channelId: String): ChannelViewModel
    }

    private val channel = MutableStateFlow<Result<Channel>?>(null)
    private val tab = MutableStateFlow(ChannelTab.VIDEOS)
    private val loader = PagedLoader(viewModelScope, YouTubeItem::key) { page -> channels.tab(channelId, tab.value, page) }

    val uiState: StateFlow<ChannelUiState> = combine(channel, tab, loader.state) { header, selected, items ->
        val info = header?.getOrNull()
        // Zakładki kanału nie podają avatara autora, a to zawsze ten sam kanał
        val withAvatars = items.items.map { if (it is Video && it.channelAvatarUrl == null) it.copy(channelAvatarUrl = info?.avatarUrl) else it }
        ChannelUiState(info, header?.exceptionOrNull() as? AppError, selected, items.copy(items = withAvatars))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChannelUiState())

    init {
        load()
    }

    fun selectTab(value: ChannelTab) {
        if (value == tab.value) return
        tab.value = value
        loader.refresh()
    }

    fun retry() = load()

    fun loadMore() = loader.loadMore()

    private fun load() {
        channel.value = null
        loader.refresh()
        viewModelScope.launch { channel.value = channels.channel(channelId) }
    }
}
