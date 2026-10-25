package pl.vynox.app.ui.screens.downloads

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.vynox.app.core.AppError
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.data.download.DownloadOption
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.data.download.deviceDecodes
import pl.vynox.app.data.download.downloadOptions
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.Video
import javax.inject.Inject

/**
 * Arkusz „Pobierz”: [options] null w trakcie ekstrakcji, pusta lista, gdy filmu nie da się pobrać
 * (np. transmisja). [defaultIndex] wskazuje jakość z ustawień, a [existing] film już dodany do Pobranych.
 */
@Immutable
data class DownloadTarget(
    val video: Video,
    val options: List<DownloadOption>? = null,
    val error: AppError? = null,
    val defaultIndex: Int = -1,
    val existing: DownloadEntity? = null,
)

/** Pobieranie z kart, menu ⋮ i ekranu filmu; arkusz jest jeden, w korzeniu interfejsu. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DownloadViewModel @Inject constructor(
    private val queue: DownloadQueue,
    private val videos: VideoRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val requested = MutableStateFlow<Video?>(null)

    /** Pobrania według filmu, dla przycisku „Pobierz” na ekranie filmu. */
    val downloads: StateFlow<Map<String, DownloadEntity>> = queue.downloads
        .map { rows -> rows.associateBy { it.video.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val target: StateFlow<DownloadTarget?> = requested.flatMapLatest { video ->
        if (video == null) flowOf(null) else combine(options(video), queue.observe(video.id)) { target, existing -> target.copy(existing = existing) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(video: Video) {
        requested.value = video
    }

    fun close() {
        requested.value = null
    }

    fun choose(option: DownloadOption) {
        val video = target.value?.video ?: return
        queue.enqueue(video, option)
        close()
    }

    fun remove(videoId: String) {
        queue.delete(videoId)
        close()
    }

    private fun options(video: Video): Flow<DownloadTarget> = flow {
        emit(DownloadTarget(video))
        val details = videos.details(video.id).getOrElse { error ->
            emit(DownloadTarget(video, error = error as? AppError ?: AppError.Unknown(error)))
            return@flow
        }
        val options = if (details.video.isLive) emptyList() else downloadOptions(details.streams, ::deviceDecodes)
        val wanted = settings.settings.first().downloadQuality.height ?: Int.MAX_VALUE
        // Opcje idą od najwyższej jakości, więc pierwsza nie wyższa od ustawionej; bez takiej najniższa
        val default = options.indexOfFirst { it.height != null && it.height <= wanted }.takeIf { it >= 0 } ?: options.indexOfLast { it.height != null }
        // Pełna ekstrakcja nie zawsze rozpoznaje Shorts, a od tego zależy, czy pobrany gra w pagerze Shorts
        emit(DownloadTarget(details.video.copy(isShort = details.video.isShort || video.isShort), options, defaultIndex = default))
    }
}
