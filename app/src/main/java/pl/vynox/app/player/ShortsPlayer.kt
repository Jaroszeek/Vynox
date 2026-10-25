package pl.vynox.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager.PreloadStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.abs

// Następny Short ma gotowy początek, dalsi sąsiedzi tylko wybrane ścieżki
private const val NEXT_PRELOAD_MS = 3_000L

// Shorts dalej od bieżącego zwalniają pamięć; wracają po ponownym przewinięciu do nich
private const val KEEP_DISTANCE = 3

// Zapas na zaniki internetu krótszy niż w filmach: zapętlony Short buforuje się jako kolejne kopie,
// a każda kopia to ponowne pobranie, więc przy dłuższym zapasie przewinięty Short marnowałby dane
private const val FORWARD_BUFFER_MS = 60_000

/**
 * Odtwarzacz Shorts, osobny od [PlaybackService]: PreloadManager z Media3 wczytuje z wyprzedzeniem
 * sąsiednie Shorts, co działa tylko z ExoPlayerem w procesie UI, a nie przez MediaController.
 * Indeksy to pozycje w pionowej liście. Wołać z wątku głównego.
 */
@OptIn(UnstableApi::class)
class ShortsPlayer @Inject constructor(@ApplicationContext context: Context, dataSources: StreamDataSources) {

    @Volatile
    private var currentIndex = 0
    // Pobrane Shorts grają z dwóch plików (obraz i dźwięk), jak w zwykłym odtwarzaczu
    private val sources = OfflineMediaSourceFactory(DefaultMediaSourceFactory(dataSources.factory))
    private val builder = DefaultPreloadManager.Builder(context) { index -> preloadStatus(index - currentIndex) }
        // Jedna ósma limitu sterty, bo obok gra zwykły odtwarzacz z większym buforem
        .setLoadControl(forwardLoadControl(context, FORWARD_BUFFER_MS, heapDivisor = 8))
    val player: ExoPlayer = builder.buildExoPlayer(
        ExoPlayer.Builder(context).setAudioAttributes(MovieAudioAttributes, true).setHandleAudioBecomingNoisy(true),
    ).apply { repeatMode = Player.REPEAT_MODE_ONE }
    private val preload = builder.build()
    private val items = HashMap<Int, MediaItem>()
    private var playing: MediaItem? = null

    /**
     * Shorts grają tylko na widocznym ekranie. Niewidoczne zwalniają dekodery, bo zwykły film
     * i drugi pager Shorts potrzebują ich więcej, niż urządzenie ma; po powrocie ruszają z tego samego miejsca.
     */
    var active = false
        set(value) {
            field = value
            player.playWhenReady = value
            if (!value) {
                player.stop()
            } else if (player.playbackState == Player.STATE_IDLE && playing != null) {
                player.prepare()
            }
        }

    fun has(index: Int) = index in items

    /** Short po ekstrakcji: bieżący od razu gra, sąsiedzi wczytują się w tle. */
    fun add(index: Int, item: MediaItem) {
        if (index in items) return
        items[index] = item
        preload.add(sources.createMediaSource(item), index)
        if (index == currentIndex) start(item)
        preload.invalidate()
    }

    fun select(index: Int) {
        currentIndex = index
        preload.setCurrentPlayingIndex(index)
        items.keys.filter { abs(it - index) > KEEP_DISTANCE }.forEach { far -> items.remove(far)?.let(preload::remove) }
        items[index]?.let(::start)
        preload.invalidate()
    }

    fun release() {
        preload.release()
        player.release()
    }

    private fun start(item: MediaItem) {
        if (item == playing) return
        val source = preload.getMediaSource(item) ?: return
        playing = item
        player.setMediaSource(source)
        if (active) player.prepare()
    }

    private fun preloadStatus(offset: Int): PreloadStatus = when (offset) {
        1 -> PreloadStatus.specifiedRangeLoaded(NEXT_PRELOAD_MS)
        -1, 2 -> PreloadStatus.PRELOAD_STATUS_TRACKS_SELECTED
        else -> PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
    }
}
