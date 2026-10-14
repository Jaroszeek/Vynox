package pl.vynox.app.ui.screens.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.player.PlayerConnection
import javax.inject.Inject

sealed interface WatchContent {
    data object Loading : WatchContent

    data class Ready(val details: VideoDetails) : WatchContent

    data class Failed(val error: AppError) : WatchContent
}

/** [videoId] null: ekran filmu schowany. */
data class WatchUiState(val videoId: String? = null, val content: WatchContent = WatchContent.Loading)

/**
 * Stan ekranu filmu, który leży nad nawigacją przez cały czas życia aktywności. Odtwarzacz dostaje
 * sam identyfikator filmu, a strumienie dobiera usługa; oba korzystają z tej samej ekstrakcji.
 */
@HiltViewModel
class WatchViewModel @Inject constructor(
    private val videos: VideoRepository,
    private val connection: PlayerConnection,
) : ViewModel() {

    private val state = MutableStateFlow(WatchUiState())
    val uiState: StateFlow<WatchUiState> = state.asStateFlow()
    val player: StateFlow<Player?> = connection.player
    private var loadJob: Job? = null

    fun open(videoId: String, startSeconds: Long? = null) {
        state.value = WatchUiState(videoId)
        load(videoId, startSeconds?.times(1000) ?: C.TIME_UNSET)
    }

    /** Nowa ekstrakcja i start od miejsca, w którym film stanął. */
    fun retry() {
        val videoId = state.value.videoId ?: return
        val position = connection.player.value?.takeIf { it.currentMediaItem?.mediaId == videoId }?.currentPosition ?: C.TIME_UNSET
        state.update { it.copy(content = WatchContent.Loading) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            videos.invalidate(videoId)
            loadAndPlay(videoId, position, restart = true)
        }
    }

    fun close() {
        loadJob?.cancel()
        state.value = WatchUiState()
        connection.player.value?.run {
            stop()
            clearMediaItems()
        }
    }

    private fun load(videoId: String, startMs: Long) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loadAndPlay(videoId, startMs, restart = false) }
    }

    private suspend fun loadAndPlay(videoId: String, startMs: Long, restart: Boolean) = coroutineScope {
        launch { play(videoId, startMs, restart) }
        val content = videos.details(videoId).fold(
            onSuccess = { WatchContent.Ready(it) },
            onFailure = { WatchContent.Failed(it as? AppError ?: AppError.Unknown(it)) },
        )
        state.update { if (it.videoId == videoId) it.copy(content = content) else it }
    }

    private suspend fun play(videoId: String, startMs: Long, restart: Boolean) {
        val player = connection.player.filterNotNull().first()
        // Ten sam film otwarty ponownie gra dalej bez przeładowania
        if (!restart && startMs == C.TIME_UNSET && player.currentMediaItem?.mediaId == videoId && player.playerError == null) return
        player.setMediaItem(MediaItem.Builder().setMediaId(videoId).build(), startMs)
        player.prepare()
        player.play()
    }
}
