package pl.vynox.app.ui.screens.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.player.PlaybackQueue
import pl.vynox.app.player.PlayerConnection
import pl.vynox.app.player.QueueState
import pl.vynox.app.player.placeholderVideo
import javax.inject.Inject

sealed interface WatchContent {
    data object Loading : WatchContent

    data class Ready(val details: VideoDetails) : WatchContent

    data class Failed(val error: AppError) : WatchContent
}

/**
 * [videoId] null: ekran filmu schowany. [expanded] false: film gra w mini-playerze.
 */
data class WatchUiState(
    val videoId: String? = null,
    val content: WatchContent = WatchContent.Loading,
    val expanded: Boolean = true,
)

/**
 * Stan ekranu filmu, który leży nad nawigacją przez cały czas życia aktywności. Bieżący film
 * wyznacza [PlaybackQueue] (także po autoodtwarzaniu), a usługa ustawia według niej odtwarzacz.
 */
@HiltViewModel
class WatchViewModel @Inject constructor(
    private val videos: VideoRepository,
    private val playlists: PlaylistSource,
    private val playbackQueue: PlaybackQueue,
    history: WatchHistoryDao,
    connection: PlayerConnection,
) : ViewModel() {

    private val state = MutableStateFlow(WatchUiState())
    val uiState: StateFlow<WatchUiState> = state.asStateFlow()
    val player: StateFlow<Player?> = connection.player
    val queue: StateFlow<QueueState> = playbackQueue.queue

    /** Obejrzana część filmów dla pasków postępu na kartach. */
    val progress: StateFlow<Map<String, Float>> = history.progress()
        .map { rows -> rows.mapNotNull { row -> row.durationMs?.takeIf { it > 0 }?.let { row.videoId to row.positionMs.toFloat() / it } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    private var detailsJob: Job? = null
    private var openJob: Job? = null

    // Film otwarty przez użytkownika zaczyna na pełnym ekranie filmu, przywrócony w mini-playerze
    private var openRequested = false

    init {
        viewModelScope.launch {
            playbackQueue.queue.map { it.current?.id }.distinctUntilChanged().collect { id ->
                val expanded = openRequested || (state.value.videoId != null && state.value.expanded)
                state.value = WatchUiState(id, WatchContent.Loading, expanded)
                openRequested = false
                id?.let(::loadDetails)
            }
        }
    }

    /** Film z linku; z [playlistId] cała playlista trafia do kolejki. */
    fun open(videoId: String, startSeconds: Long? = null, playlistId: String? = null) {
        state.update { it.copy(expanded = true) }
        // Ten sam film otwarty ponownie gra dalej bez przeładowania
        if (playlistId == null && startSeconds == null && playbackQueue.queue.value.current?.id == videoId) return
        openRequested = true
        val start = startSeconds?.times(1000) ?: C.TIME_UNSET
        // Wcześniejsze otwieranie (np. wolniej wczytywana playlista) nie może nadpisać nowszego
        openJob?.cancel()
        if (playlistId == null) {
            playbackQueue.play(listOf(placeholderVideo(videoId)), startPositionMs = start)
            return
        }
        openJob = viewModelScope.launch {
            val videos = playlists.playlist(playlistId).getOrNull()?.videos?.items.orEmpty()
            val index = videos.indexOfFirst { it.id == videoId }
            if (index >= 0) playbackQueue.play(videos, index, start) else playbackQueue.play(listOf(placeholderVideo(videoId)), startPositionMs = start)
        }
    }

    /** Film z listy: dane karty od razu w mini-playerze i kolejce, reszta po ekstrakcji. */
    fun play(video: Video) = playList(listOf(video), 0)

    fun playList(videos: List<Video>, startIndex: Int) {
        if (videos.isEmpty()) return
        state.update { it.copy(expanded = true) }
        openJob?.cancel()
        if (playbackQueue.queue.value.current?.id == videos[startIndex].id && videos.size == 1) return
        openRequested = true
        playbackQueue.play(videos, startIndex)
    }

    fun playNext(video: Video) = playbackQueue.playNext(video)

    fun addToQueue(video: Video) = playbackQueue.add(video)

    fun setExpanded(expanded: Boolean) = state.update { it.copy(expanded = expanded) }

    /** Nowa ekstrakcja i start od miejsca, w którym film stanął. */
    fun retry() {
        val videoId = state.value.videoId ?: return
        val position = player.value?.takeIf { it.currentMediaItem?.mediaId == videoId }?.currentPosition ?: C.TIME_UNSET
        state.update { it.copy(content = WatchContent.Loading) }
        viewModelScope.launch {
            videos.invalidate(videoId)
            playbackQueue.reload(position)
            loadDetails(videoId)
        }
    }

    fun close() = playbackQueue.clear()

    fun previous() = playbackQueue.previous()

    fun next() = playbackQueue.next()

    fun skipTo(index: Int) = playbackQueue.skipTo(index)

    fun moveInQueue(from: Int, to: Int) = playbackQueue.move(from, to)

    fun removeFromQueue(index: Int) = playbackQueue.remove(index)

    private fun loadDetails(videoId: String) {
        detailsJob?.cancel()
        detailsJob = viewModelScope.launch {
            val content = videos.details(videoId).fold(
                onSuccess = {
                    playbackQueue.update(it.video)
                    WatchContent.Ready(it)
                },
                onFailure = { WatchContent.Failed(it as? AppError ?: AppError.Unknown(it)) },
            )
            state.update { if (it.videoId == videoId) it.copy(content = content) else it }
        }
    }
}
