package pl.vynox.app.ui.screens.watch

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.sponsorblock.SponsorBlock
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.player.PlaybackQueue
import pl.vynox.app.player.PlayerConnection
import pl.vynox.app.player.QueueState
import pl.vynox.app.player.SponsorSkips
import pl.vynox.app.player.SubtitleController
import pl.vynox.app.player.SubtitleState
import pl.vynox.app.player.placeholderVideo
import javax.inject.Inject

// Komunikat o automatycznym pominięciu znika po chwili
private const val SKIP_NOTICE_MS = 5_000L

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

/** SponsorBlock w odtwarzaczu bieżącego filmu. */
@Immutable
data class SponsorUiState(
    /** Segmenty na pasku postępu (bez kategorii ignorowanych w ustawieniach). */
    val marked: List<SponsorSegment> = emptyList(),
    /** Segmenty, w których pokazujemy przycisk „Pomiń”. */
    val withButton: List<SponsorSegment> = emptyList(),
    /** Ostatnie automatyczne pominięcie (komunikat z „Cofnij”). */
    val lastSkip: SponsorSegment? = null,
)

/**
 * Stan ekranu filmu, który leży nad nawigacją przez cały czas życia aktywności. Bieżący film
 * wyznacza [PlaybackQueue] (także po autoodtwarzaniu), a usługa ustawia według niej odtwarzacz.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WatchViewModel @Inject constructor(
    private val videos: VideoRepository,
    private val downloads: DownloadQueue,
    private val playlists: PlaylistSource,
    private val playbackQueue: PlaybackQueue,
    private val sponsorSkips: SponsorSkips,
    sponsorBlock: SponsorBlock,
    private val settingsRepository: SettingsRepository,
    private val subtitleController: SubtitleController,
    history: WatchHistoryDao,
    connection: PlayerConnection,
) : ViewModel() {

    private val state = MutableStateFlow(WatchUiState())
    val uiState: StateFlow<WatchUiState> = state.asStateFlow()
    val player: StateFlow<Player?> = connection.player
    val queue: StateFlow<QueueState> = playbackQueue.queue
    val subtitles: StateFlow<SubtitleState> = subtitleController.state

    private val _transcript = MutableStateFlow<TranscriptState?>(null)

    /** Otwarta transkrypcja bieżącego filmu; null, gdy arkusz jest zamknięty. */
    val transcript: StateFlow<TranscriptState?> = _transcript.asStateFlow()

    /** Obejrzana część filmów dla pasków postępu na kartach. */
    val progress: StateFlow<Map<String, Float>> = history.progress()
        .map { rows -> rows.mapNotNull { row -> row.durationMs?.takeIf { it > 0 }?.let { row.videoId to row.positionMs.toFloat() / it } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    private var detailsJob: Job? = null
    private var openJob: Job? = null
    private var skipNoticeJob: Job? = null
    private val lastSkip = MutableStateFlow<SponsorSegment?>(null)
    private val currentId = playbackQueue.queue.map { it.current?.id }.distinctUntilChanged()

    // Wyłączony SponsorBlock nie pyta serwera nawet o segmenty do paska postępu
    val sponsor: StateFlow<SponsorUiState> = combine(currentId, settingsRepository.settings) { id, settings -> id to settings }
        .flatMapLatest { (id, settings) ->
            if (id == null || !settings.sponsorBlockEnabled) {
                flowOf(emptyList())
            } else {
                flow { emit(sponsorBlock.segments(id).getOrDefault(emptyList())) }
            }.map { segments ->
                val action = { segment: SponsorSegment -> settings.sponsorBlockActions[segment.category] ?: segment.category.defaultAction }
                segments.filter { action(it) != SegmentAction.IGNORE } to segments.filter { action(it) == SegmentAction.SHOW_BUTTON }
            }
        }
        .combine(lastSkip) { (marked, withButton), skip -> SponsorUiState(marked, withButton, skip) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SponsorUiState())

    // Film otwarty przez użytkownika zaczyna na pełnym ekranie filmu, przywrócony w mini-playerze
    private var openRequested = false

    init {
        // Transkrypcja należy do filmu, przy którym ją otwarto
        viewModelScope.launch { subtitleController.state.map { it.videoId }.distinctUntilChanged().collect { closeTranscript() } }
        viewModelScope.launch {
            sponsorSkips.skips.collect { skip ->
                if (skip.videoId != playbackQueue.queue.value.current?.id) return@collect
                lastSkip.value = skip.segment
                skipNoticeJob?.cancel()
                skipNoticeJob = launch {
                    delay(SKIP_NOTICE_MS)
                    lastSkip.value = null
                }
            }
        }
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

    /** „Cofnij” po automatycznym pominięciu: powrót na początek segmentu, który już się nie pominie. */
    fun undoSkip() {
        val segment = lastSkip.value ?: return
        sponsorSkips.undo(segment)
        player.value?.seekTo(segment.startMs)
        lastSkip.value = null
    }

    /** Przycisk „Pomiń” w segmencie bez automatycznego pomijania. */
    fun skipSegment(segment: SponsorSegment) {
        player.value?.seekTo(segment.endMs)
    }

    /** @return false, gdy film nie ma napisów do włączenia */
    fun toggleSubtitles(): Boolean = subtitleController.toggle()

    fun selectSubtitles(track: SubtitleTrack?) = subtitleController.select(track)

    fun retrySubtitles() = subtitleController.retry()

    fun openTranscript() {
        _transcript.value = TranscriptState(loading = true)
        viewModelScope.launch {
            val loaded = subtitleController.transcript()
            // Arkusz mógł zostać zamknięty w trakcie wczytywania
            _transcript.update { open -> open?.let { TranscriptState(track = loaded?.first, cues = loaded?.second) } }
        }
    }

    fun closeTranscript() {
        _transcript.value = null
    }

    /** „Napisy domyślnie” przy napisach ze strumienia i na telewizorze, które wybiera sam odtwarzacz. */
    fun setSubtitlesEnabled(enabled: Boolean) = settingsRepository.update { it.copy(subtitlesByDefault = enabled) }

    fun previous() = playbackQueue.previous()

    fun next() = playbackQueue.next()

    fun skipTo(index: Int) = playbackQueue.skipTo(index)

    fun moveInQueue(from: Int, to: Int) = playbackQueue.move(from, to)

    fun removeFromQueue(index: Int) = playbackQueue.remove(index)

    private fun loadDetails(videoId: String) {
        detailsJob?.cancel()
        detailsJob = viewModelScope.launch {
            // Bez sieci pobrany film i tak gra z plików, więc ekran pokazuje to, co o nim zapisaliśmy
            val details = videos.detailsWithRelated(videoId).recoverCatching { downloads.offlineDetails(videoId) ?: throw it }
            val content = details.fold(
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
