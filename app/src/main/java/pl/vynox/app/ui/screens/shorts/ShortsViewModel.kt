package pl.vynox.app.ui.screens.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.data.db.ShortHistoryEntity
import pl.vynox.app.data.db.ShortsHistoryDao
import pl.vynox.app.data.db.toColumns
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.SubtitleLoader
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.data.youtube.shortThumbnail
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.ShortsSource
import pl.vynox.app.domain.subtitles.CueOptions
import pl.vynox.app.domain.subtitles.chooseShortSubtitles
import pl.vynox.app.player.ShortsPlayer
import pl.vynox.app.player.StreamMediaItems
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import java.util.Locale

// Ekstrakcja trwa chwilę, więc dane Shorts pobieramy z wyprzedzeniem (poprzedni i dwa kolejne)
private const val RESOLVE_BEHIND = 1
private const val RESOLVE_AHEAD = 2
private const val LOAD_MORE_REMAINING = 4

data class ShortsUiState(
    val feed: PagedState<Video> = PagedState(),
    /** Dane po ekstrakcji (pełny tytuł, kanał z avatarem). */
    val resolved: Map<String, Video> = emptyMap(),
    /** Shorts, których nie da się odtworzyć. */
    val errors: Map<String, AppError> = emptyMap(),
    /** Kwestie napisów bieżącego Shorta (gdy napisy w Shorts są włączone). */
    val cues: Map<String, List<SubtitleCue>> = emptyMap(),
)

/**
 * Pionowy feed Shorts z własnym odtwarzaczem ([ShortsPlayer]). [startId]: Short otwarty z karty
 * albo linku gra pierwszy, a po nim sekwencja z YouTube; null to zakładka Shorts. [downloaded]:
 * zamiast sekwencji same pobrane Shorts z plików (od [startId], potem od ostatnio pobranych), bez sieci.
 */
@HiltViewModel(assistedFactory = ShortsViewModel.Factory::class)
class ShortsViewModel @AssistedInject constructor(
    @Assisted startId: String?,
    @Assisted downloaded: Boolean,
    source: ShortsSource,
    private val videos: VideoRepository,
    private val mediaItems: StreamMediaItems,
    private val shorts: ShortsPlayer,
    accounts: AccountRepository,
    private val settings: SettingsRepository,
    private val downloads: DownloadQueue,
    private val history: ShortsHistoryDao,
    private val subtitleLoader: SubtitleLoader,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(startId: String?, downloaded: Boolean): ShortsViewModel
    }

    val player: Player get() = shorts.player

    /** Pobrane Shorts z feedu; poza trybem pobranych pusta. */
    private var offline = emptyMap<String, DownloadEntity>()

    private val loader = PagedLoader(viewModelScope, Video::id) { page ->
        if (downloaded) {
            val entries = downloads.completedShorts().sortedByDescending { it.video.videoId == startId }
            offline = entries.associateBy { it.video.videoId }
            Result.success(Paged(entries.map(downloads::offlineVideo), next = null))
        } else {
            source.shorts(page).map { result ->
                if (page == null && startId != null) result.copy(items = listOf(startShort(startId)) + result.items) else result
            }
        }
    }
    private val resolved = MutableStateFlow(emptyMap<String, Video>())
    private val errors = MutableStateFlow(emptyMap<String, AppError>())
    private val resolving = HashSet<String>()
    private var current = 0
    private val cues = MutableStateFlow(emptyMap<String, List<SubtitleCue>>())
    private var subtitleJob: Job? = null

    val uiState: StateFlow<ShortsUiState> = combine(loader.state, resolved, errors, cues, ::ShortsUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShortsUiState())

    init {
        // Short z karty czeka na ekstrakcję, więc zaczyna ją od razu, równolegle z sekwencją
        if (!downloaded) startId?.let { viewModelScope.launch { videos.details(it) } }
        loader.refresh()
        // Po zalogowaniu albo wylogowaniu sekwencja pochodzi z innego źródła
        if (!downloaded) viewModelScope.launch { accounts.signedIn.drop(1).collect { loader.refresh() } }
        // Strona bywa wybrana, zanim przyjdzie lista, więc po każdej porcji przygotowanie się powtarza
        viewModelScope.launch { loader.state.map { it.items.size }.distinctUntilChanged().collect { resolveAround() } }
        viewModelScope.launch { settings.settings.map { it.shortsSubtitles }.distinctUntilChanged().collect { loadSubtitles() } }
    }

    fun onPageSelected(index: Int) {
        current = index
        shorts.select(index)
        // Nowy Short gra od razu, nawet jeśli poprzedni był wstrzymany
        player.playWhenReady = shorts.active
        loader.state.value.items.getOrNull(index)?.let { record(it.id) }
        loadSubtitles()
        resolveAround()
        if (index >= loader.state.value.items.size - LOAD_MORE_REMAINING) loader.loadMore()
    }

    /** Shorts grają tylko na widocznym ekranie. */
    fun setActive(value: Boolean) {
        shorts.active = value
    }

    fun retry() = loader.refresh()

    fun toggleMinimal() = settings.update { it.copy(shortsMinimal = !it.shortsMinimal) }

    fun toggleSubtitles() = settings.update { it.copy(shortsSubtitles = !it.shortsSubtitles) }

    /**
     * Napisy bieżącego Shorta ([chooseShortSubtitles]), bez tłumaczenia i bez komunikatów: gdy ich nie ma
     * albo się nie wczytają, Short po prostu gra bez nich.
     */
    private fun loadSubtitles() {
        subtitleJob?.cancel()
        val id = loader.state.value.items.getOrNull(current)?.id ?: return
        subtitleJob = viewModelScope.launch {
            val preferences = settings.settings.first()
            if (!preferences.shortsSubtitles || id in cues.value) return@launch
            // Ścieżki są znane dopiero po przygotowaniu Shorta; wtedy ta funkcja jest wołana jeszcze raz
            val tracks = mediaItems.subtitles(id) ?: return@launch
            val language = preferences.subtitleLanguage.ifEmpty { Locale.getDefault().language }
            val track = chooseShortSubtitles(tracks, language) ?: return@launch
            val options = CueOptions(preferences.subtitleWordByWord, preferences.subtitleHideSounds, preferences.subtitleOwnStyle)
            subtitleLoader.load(id, track, options)?.let { cues.value = mapOf(id to it) }
        }
    }

    fun retryShort(videoId: String) {
        errors.update { it - videoId }
        viewModelScope.launch {
            videos.invalidate(videoId)
            if (player.playerError != null) player.prepare()
            resolveAround()
        }
    }

    private fun resolveAround() {
        val items = loader.state.value.items
        for (index in current - RESOLVE_BEHIND..current + RESOLVE_AHEAD) {
            val id = items.getOrNull(index)?.id ?: continue
            if (shorts.has(index) || id in resolving || id in errors.value) continue
            resolving += id
            viewModelScope.launch {
                resolve(id).fold(
                    onSuccess = { (video, item) ->
                        resolved.update { it + (id to video) }
                        if (item != null) shorts.add(index, item) else errors.update { it + (id to AppError.Unavailable()) }
                        if (index == current) {
                            record(id)
                            loadSubtitles()
                        }
                    },
                    onFailure = { error -> errors.update { it + (id to (error as? AppError ?: AppError.Unknown(error))) } },
                )
                resolving -= id
            }
        }
    }

    /** Dane i film do odtworzenia: pobrany z plików, inne po ekstrakcji. */
    private suspend fun resolve(id: String): Result<Pair<Video, MediaItem?>> {
        val entry = offline[id] ?: return videos.details(id).map { details ->
            // Pełna ekstrakcja nie zawsze rozpoznaje Shorts, a od tego zależy np. kopiowany link
            details.video.copy(isShort = true) to mediaItems.build(details)
        }
        return Result.success(downloads.offlineVideo(entry) to mediaItems.offline(entry))
    }

    /** Wyświetlony Short trafia do historii Shorts, gdy znamy już jego tytuł i kanał. */
    private fun record(id: String) {
        // Pobrany zapisujemy z miniaturą z sieci, bo plik zniknie razem z pobraniem
        val video = offline[id]?.video ?: resolved.value[id]?.toColumns() ?: return
        viewModelScope.launch {
            if (settings.settings.first().watchHistoryPaused) return@launch
            history.upsert(ShortHistoryEntity(video.copy(isShort = true), watchedAt = System.currentTimeMillis()))
        }
    }

    override fun onCleared() = shorts.release()
}

/** Short znany na razie tylko z identyfikatora; pierwsza klatka zasłania czas ekstrakcji. */
private fun startShort(id: String) = placeholderVideo(id).copy(thumbnailUrl = shortThumbnail(id), isShort = true)
