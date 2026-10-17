package pl.vynox.app.player

import androidx.media3.common.C
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.db.QueueDao
import pl.vynox.app.data.db.QueueItemEntity
import pl.vynox.app.domain.model.Video
import javax.inject.Inject
import javax.inject.Singleton

private const val SAVE_DELAY_MS = 500L

/**
 * Polecenie dla odtwarzacza dotyczące bieżącego filmu. [generation] rośnie przy każdym poleceniu,
 * więc usługa wykonuje je dokładnie raz, nawet gdy dotyczy filmu, który już gra.
 */
data class PlayCommand(val generation: Long, val startPositionMs: Long, val play: Boolean, val reload: Boolean)

data class QueueState(
    val entries: List<Video> = emptyList(),
    val index: Int = -1,
    val command: PlayCommand? = null,
) {
    val current: Video? get() = entries.getOrNull(index)
    val hasPrevious: Boolean get() = index > 0
    val hasNext: Boolean get() = index in 0 until entries.lastIndex
}

/**
 * Kolejka odtwarzania: źródło prawdy dla ekranu filmu i usługi, która układa według niej
 * odtwarzacz. Zapisywana w Room, więc przetrwa zamknięcie aplikacji.
 */
@OptIn(FlowPreview::class)
@Singleton
class PlaybackQueue @Inject constructor(
    private val dao: QueueDao,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow(QueueState())
    val queue: StateFlow<QueueState> = state.asStateFlow()
    private var generation = 0L

    /** Ostatnie polecenie wykonane przez usługę; tutaj, bo usługa bywa tworzona od nowa (np. po wyjściu bez tła). */
    internal var handledCommand = 0L

    init {
        scope.launch {
            val saved = dao.all()
            // Przywrócona kolejka czeka wstrzymana, aż użytkownik sam wznowi
            if (saved.isNotEmpty() && state.value.entries.isEmpty()) {
                state.value = QueueState(saved.map { it.toVideo() }, saved.indexOfFirst { it.isCurrent }.coerceAtLeast(0), command(play = false))
            }
            state.drop(1).debounce(SAVE_DELAY_MS).collect { save(it) }
        }
    }

    /** Zastępuje kolejkę i zaczyna od [startIndex]; [startPositionMs] np. z parametru `t=` linku. */
    fun play(videos: List<Video>, startIndex: Int = 0, startPositionMs: Long = C.TIME_UNSET) {
        if (videos.isEmpty()) return
        state.value = QueueState(videos, startIndex.coerceIn(videos.indices), command(startPositionMs))
    }

    fun playNext(video: Video) = state.update { it.withInserted(it.index + 1, video) }

    fun add(video: Video) = state.update { it.withInserted(it.entries.size, video) }

    fun skipTo(index: Int) = state.update { if (index in it.entries.indices) it.copy(index = index, command = command(0)) else it }

    fun previous() = skipTo(state.value.index - 1)

    fun next() = skipTo(state.value.index + 1)

    /** Ten sam film od nowa od [positionMs], np. po błędzie odtwarzania albo po powrocie z telewizora. */
    fun reload(positionMs: Long, play: Boolean = true) = state.update { it.copy(command = command(positionMs, play, reload = true)) }

    /** Odtwarzacz sam przeszedł do kolejnego filmu (z kolejki albo z autoodtwarzania). */
    fun advanceTo(video: Video) = state.update {
        if (it.entries.getOrNull(it.index + 1)?.id == video.id) it.copy(index = it.index + 1) else it.withInserted(it.index + 1, video).copy(index = it.index + 1)
    }

    fun move(from: Int, to: Int) = state.update {
        if (from !in it.entries.indices || to !in it.entries.indices) return@update it
        val entries = it.entries.toMutableList().apply { add(to, removeAt(from)) }
        val index = when (it.index) {
            from -> to
            in (from + 1)..to -> it.index - 1
            in to until from -> it.index + 1
            else -> it.index
        }
        it.copy(entries = entries, index = index)
    }

    fun remove(index: Int) = state.update {
        if (index !in it.entries.indices || index == it.index) return@update it
        it.copy(entries = it.entries.filterIndexed { i, _ -> i != index }, index = if (index < it.index) it.index - 1 else it.index)
    }

    /** Uzupełnia dane filmu dodanego samym identyfikatorem (np. z linku). */
    fun update(video: Video) = state.update { current ->
        current.copy(entries = current.entries.map { if (it.id == video.id) video else it })
    }

    fun clear() {
        state.value = QueueState(command = command(play = false))
    }

    private fun command(startPositionMs: Long = C.TIME_UNSET, play: Boolean = true, reload: Boolean = false) =
        PlayCommand(++generation, startPositionMs, play, reload)

    private fun QueueState.withInserted(position: Int, video: Video): QueueState {
        if (entries.isEmpty()) return QueueState(listOf(video), 0, command())
        val at = position.coerceIn(0, entries.size)
        return copy(entries = entries.toMutableList().apply { add(at, video) }, index = if (at <= index) index + 1 else index)
    }

    private suspend fun save(queue: QueueState) {
        dao.replace(queue.entries.mapIndexed { position, video -> video.toEntity(position, position == queue.index) })
    }
}

/** Film znany na razie tylko z identyfikatora; reszta danych dojdzie po ekstrakcji. */
fun placeholderVideo(id: String) = Video(id, "", null, null, null, null, null, null, null, null, isLive = false, isShort = false)

private fun Video.toEntity(position: Int, current: Boolean) =
    QueueItemEntity(position, id, title, channelName, channelId, thumbnailUrl, durationSeconds, isLive, current)

private fun QueueItemEntity.toVideo() =
    Video(videoId, title, channelName, channelId, null, thumbnailUrl, durationSeconds, null, null, null, isLive, isShort = false)
