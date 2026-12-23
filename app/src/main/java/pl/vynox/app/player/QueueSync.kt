package pl.vynox.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.vynox.app.data.account.AccountHistory
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.twitchLogin

private const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
private const val RECENT_LIMIT = 30

// Tyle start filmu czeka na pozycję z konta; wolne konto nie może go wstrzymać na dłużej
private const val ACCOUNT_SYNC_WAIT_MS = 3_000L

// Wznawiamy tylko film rzeczywiście zaczęty i jeszcze nie skończony
private const val RESUME_MIN_MS = 10_000L
private const val RESUME_MAX_FRACTION = 0.95

/** Pozycja wznowienia albo [C.TIME_UNSET], gdy film trzeba zacząć od początku. */
internal fun resumePosition(positionMs: Long, durationMs: Long?): Long =
    if (durationMs != null && positionMs > RESUME_MIN_MS && positionMs < durationMs * RESUME_MAX_FRACTION) positionMs else C.TIME_UNSET

/**
 * Układa odtwarzacz według [PlaybackQueue]. Odtwarzacz trzyma tylko bieżący i następny film,
 * bo przygotowanie każdego oznacza ekstrakcję; następny (z kolejki albo z autoodtwarzania) jest
 * gotowy wcześniej, więc przejście nie czeka na sieć. Zapisuje też pozycję do wznawiania i historię.
 */
internal class QueueSync(
    private val player: Player,
    private val queue: PlaybackQueue,
    private val videos: VideoRepository,
    private val downloads: DownloadQueue,
    private val mediaItems: StreamMediaItems,
    private val history: WatchHistoryDao,
    private val accountHistory: AccountHistory,
    private val settings: () -> AppSettings,
    private val scope: CoroutineScope,
) : Player.Listener {

    private val recent = ArrayDeque<String>()

    fun start(settingsFlow: Flow<AppSettings>) {
        player.addListener(this)
        val autoplay = settingsFlow.map { it.autoplayNext }.distinctUntilChanged()
        scope.launch { combine(queue.queue, autoplay) { state, _ -> state }.collectLatest(::sync) }
        scope.launch {
            while (isActive) {
                delay(PROGRESS_SAVE_INTERVAL_MS)
                if (player.isPlaying) player.currentMediaItem?.let { saveProgress(it, player.currentPosition, periodic = true) }
            }
        }
    }

    private suspend fun sync(state: QueueState) {
        val current = state.current
        if (current == null) {
            if (player.mediaItemCount > 0) {
                player.currentMediaItem?.let { saveProgress(it, player.currentPosition) }
                player.stop()
                player.clearMediaItems()
            }
            return
        }
        val command = state.command
        if (command != null && command.generation != queue.handledCommand) {
            // Obsłużone dopiero po starcie: zmiana kolejki w trakcie (np. dane filmu po ekstrakcji) przerywa
            // tę funkcję, a kolejne wywołanie musi wtedy zacząć start od nowa, a nie uznać go za zrobiony
            val started = startCurrent(current.id, command)
            queue.handledCommand = command.generation
            if (!started) return
        } else if (player.mediaItemCount == 0) {
            // Nowa usługa przy niepustej kolejce: film czeka wstrzymany w miejscu, w którym stanął
            if (!startCurrent(current.id, PlayCommand(command?.generation ?: 0, C.TIME_UNSET, play = false, reload = false))) return
        }
        prepareNext(state)
    }

    private suspend fun startCurrent(videoId: String, command: PlayCommand): Boolean {
        player.currentMediaItem?.let { if (it.mediaId != videoId) saveProgress(it, player.currentPosition) }
        // Film przerwany gdzie indziej na koncie ma ruszyć od tamtego miejsca. Ekran filmu zaczyna w tym
        // samym czasie ekstrakcję tego filmu, więc czekanie na konto zwykle nie opóźnia startu
        if (command.startPositionMs == C.TIME_UNSET && twitchLogin(videoId) == null) withTimeoutOrNull(ACCOUNT_SYNC_WAIT_MS) { accountHistory.sync() }
        val start = command.startPositionMs.takeIf { it != C.TIME_UNSET } ?: savedPosition(videoId)
        val prepared = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == videoId }
        if (prepared != null && !command.reload) {
            player.seekTo(prepared, start)
        } else {
            val item = mediaItem(videoId)
            if (item == null) {
                // Błąd pokazuje ekran filmu (ta sama ekstrakcja); nie gramy dalej poprzedniego filmu
                player.stop()
                player.clearMediaItems()
                return false
            }
            player.setMediaItem(item, start)
        }
        player.prepare()
        player.playWhenReady = command.play
        markPlayed(videoId)
        return true
    }

    private suspend fun prepareNext(state: QueueState) {
        val currentId = player.currentMediaItem?.mediaId ?: return
        if (currentId != state.current?.id) return
        if (player.currentMediaItemIndex > 0) player.removeMediaItems(0, player.currentMediaItemIndex)
        val nextId = state.entries.getOrNull(state.index + 1)?.id ?: autoplayCandidate(currentId)
        if (player.mediaItemCount > 1 && player.getMediaItemAt(1).mediaId == nextId) {
            if (player.mediaItemCount > 2) player.removeMediaItems(2, player.mediaItemCount)
            return
        }
        if (player.mediaItemCount > 1) player.removeMediaItems(1, player.mediaItemCount)
        val item = nextId?.let { mediaItem(it) } ?: return
        if (player.currentMediaItem?.mediaId == currentId && player.mediaItemCount == 1) player.addMediaItem(item)
    }

    // Pobrany film gra z plików, także przy dostępnej sieci
    private suspend fun mediaItem(videoId: String): MediaItem? =
        downloads.completed(videoId)?.let { mediaItems.offline(it) } ?: videos.details(videoId).getOrNull()?.let(mediaItems::build)

    /** Pierwszy podobny film, który nie grał niedawno (inaczej dwa filmy odbijałyby się w kółko). */
    private suspend fun autoplayCandidate(currentId: String): String? {
        if (!settings().autoplayNext || twitchLogin(currentId) != null) return null
        val related = videos.detailsWithRelated(currentId).getOrNull()?.related.orEmpty()
        return related.firstOrNull { !it.isLive && !it.isShort && it.id !in recent }?.id
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val id = mediaItem?.mediaId ?: return
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return
        if (queue.queue.value.current?.id == id) return
        markPlayed(id)
        scope.launch {
            savedPosition(id).takeIf { it != C.TIME_UNSET }?.let { if (player.currentMediaItem?.mediaId == id) player.seekTo(it) }
            val video = downloads.completed(id)?.video?.toVideo() ?: videos.details(id).getOrNull()?.video
            queue.advanceTo(video ?: placeholderVideo(id))
        }
    }

    // PositionInfo.mediaItem jest oznaczone jako niestabilne, choć to zwykły getter
    @OptIn(UnstableApi::class)
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        // Pozycja filmu, który właśnie się skończył albo został przeskoczony
        val old = oldPosition.mediaItem ?: return
        if (old.mediaId != newPosition.mediaItem?.mediaId) scope.launch { saveProgress(old, oldPosition.positionMs) }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) player.currentMediaItem?.let { item -> scope.launch { saveProgress(item, player.currentPosition) } }
    }

    private fun markPlayed(videoId: String) {
        recent.remove(videoId)
        recent.addLast(videoId)
        if (recent.size > RECENT_LIMIT) recent.removeFirst()
    }

    private suspend fun savedPosition(videoId: String): Long {
        if (!settings().resumePlayback) return C.TIME_UNSET
        val entry = history.get(videoId) ?: return C.TIME_UNSET
        return resumePosition(entry.positionMs, entry.durationMs)
    }

    /** [periodic] to zapis w trakcie odtwarzania, a nie na pauzie, końcu czy przy zmianie filmu. */
    private suspend fun saveProgress(item: MediaItem, positionMs: Long, periodic: Boolean = false) {
        // Historia to filmy z YouTube; transmisja z LiveTV i tak nie ma miejsca do wznowienia
        if (settings().watchHistoryPaused || positionMs <= 0 || twitchLogin(item.mediaId) != null) return
        val metadata = item.mediaMetadata
        // Transmisja nie ma długości ani miejsca, od którego dałoby się ją wznowić na koncie
        if (metadata.durationMs != null) accountHistory.report(item.mediaId, positionMs, now = !periodic)
        history.upsert(
            WatchHistoryEntity(
                videoId = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                channelName = metadata.artist?.toString(),
                channelId = metadata.extras?.getString(METADATA_CHANNEL_ID),
                thumbnailUrl = metadata.artworkUri?.toString(),
                durationMs = metadata.durationMs,
                positionMs = positionMs,
                watchedAt = System.currentTimeMillis(),
            ),
        )
    }
}
