package pl.vynox.app.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.vynox.app.data.sponsorblock.SponsorBlock
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.domain.model.activeAt
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

// Kilka sprawdzeń na sekundę wystarcza, żeby segment nie było słychać
private const val CHECK_PLAYING_MS = 200L
private const val CHECK_PAUSED_MS = 1_000L

/** Automatyczne pominięcie segmentu w filmie [videoId]. */
data class SponsorSkip(val videoId: String, val segment: SponsorSegment)

/**
 * Stan pomijania wspólny dla usługi i interfejsu (ten sam proces): zdarzenia automatycznego pominięcia
 * (komunikat z „Cofnij”) i segmenty cofnięte przez użytkownika, których już nie pomijamy.
 */
@Singleton
class SponsorSkips @Inject constructor() {
    private val events = MutableSharedFlow<SponsorSkip>(extraBufferCapacity = 1)
    val skips: SharedFlow<SponsorSkip> = events.asSharedFlow()
    private val undone: MutableSet<String> = ConcurrentHashMap.newKeySet()

    internal fun skipped(skip: SponsorSkip) {
        events.tryEmit(skip)
    }

    fun undo(segment: SponsorSegment) {
        undone += segment.uuid
    }

    internal fun undone(): Set<String> = undone
}

/**
 * Pomija segmenty SponsorBlock w usłudze odtwarzacza, więc działa także w tle i przy wygaszonym ekranie.
 * Segmenty pobiera dopiero przy włączonym SponsorBlock (wyłączony nie wysyła żadnych zapytań).
 */
internal class SponsorSkipper(
    private val player: Player,
    private val sponsorBlock: SponsorBlock,
    private val skips: SponsorSkips,
    private val settings: () -> AppSettings,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var videoId: String? = null
    private var requestedFor: String? = null
    private var segments = emptyList<SponsorSegment>()

    fun start() {
        player.addListener(this)
        videoId = player.currentMediaItem?.mediaId
        scope.launch {
            while (isActive) {
                delay(if (player.isPlaying) CHECK_PLAYING_MS else CHECK_PAUSED_MS)
                check()
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val id = mediaItem?.mediaId
        if (id == videoId) return
        videoId = id
        segments = emptyList()
        requestedFor = null
        check()
    }

    private fun check() {
        val current = settings()
        val id = videoId ?: return
        if (!current.sponsorBlockEnabled) return
        if (requestedFor != id) {
            requestedFor = id
            scope.launch { sponsorBlock.segments(id).onSuccess { if (videoId == id) segments = it } }
        }
        if (!player.isPlaying) return
        val duration = player.duration
        val segment = segments.activeAt(player.currentPosition, duration, current.sponsorBlockActions, SegmentAction.SKIP, skips.undone()) ?: return
        player.seekTo(if (duration > 0) minOf(segment.endMs, duration) else segment.endMs)
        skips.skipped(SponsorSkip(id, segment))
    }
}
