package pl.vynox.app.player

import android.os.SystemClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.StreamSet
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_VIDEOS = 16

// Świeży adres odrzucony od razu znaczy, że kolejna ekstrakcja też nic nie da
private const val MIN_REFRESH_INTERVAL_MS = 10_000L

/**
 * Odświeża adresy strumieni odrzucone przez YouTube (403 po wygaśnięciu albo po ok. minucie bez
 * PoTokena). Pobieramy film od nowa i podmieniamy adres tej samej ścieżki, a odtwarzacz widzi tylko
 * dłuższe ładowanie fragmentu, bez błędu i bez utraty bufora.
 */
@Singleton
class StreamUrls @Inject constructor(private val videos: VideoRepository) {

    private data class TrackRef(val videoId: String, val itag: Int, val isAudio: Boolean, val languageTag: String?, val trackName: String?)

    private val owners = object : LinkedHashMap<String, Map<String, TrackRef>>(MAX_VIDEOS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, TrackRef>>) = size > MAX_VIDEOS
    }
    private val replaced = ConcurrentHashMap<String, String>()
    private val refreshedAt = HashMap<String, Long>()
    private val refreshLock = Mutex()

    /** Zapamiętuje, do którego filmu i ścieżki należy każdy adres z manifestu. */
    fun register(videoId: String, streams: StreamSet) {
        val refs = buildMap {
            (streams.videoOnly + streams.muxed).forEach { put(it.url, TrackRef(videoId, it.itag, false, null, null)) }
            streams.audio.forEach { put(it.url, TrackRef(videoId, it.itag, true, it.languageTag, it.trackName)) }
        }
        synchronized(owners) { owners[videoId] = refs }
    }

    /** Aktualny adres dla adresu z manifestu (po ewentualnych odświeżeniach). */
    fun current(original: String): String = replaced[original] ?: original

    /**
     * Wołane z wątku ładowania odtwarzacza, więc może na nim czekać na ekstrakcję.
     * @return nowy adres albo null, gdy odświeżenie nie pomoże
     */
    fun refresh(original: String, failed: String): String? {
        val ref = synchronized(owners) { owners.values.firstNotNullOfOrNull { it[original] } } ?: return null
        return runBlocking {
            refreshLock.withLock {
                // Inna ścieżka tego filmu mogła już pobrać świeże dane
                var url = videos.details(ref.videoId).getOrNull()?.streams?.urlOf(ref)
                if (url == null || url == failed) {
                    val now = SystemClock.elapsedRealtime()
                    if (refreshedAt[ref.videoId]?.let { now - it < MIN_REFRESH_INTERVAL_MS } == true) return@withLock null
                    refreshedAt[ref.videoId] = now
                    videos.invalidate(ref.videoId)
                    url = videos.details(ref.videoId).getOrNull()?.streams?.urlOf(ref)
                }
                url?.also { replaced[original] = it }
            }
        }
    }

    private fun StreamSet.urlOf(ref: TrackRef): String? = if (ref.isAudio) {
        audio.firstOrNull { it.itag == ref.itag && it.languageTag == ref.languageTag && it.trackName == ref.trackName }?.url
    } else {
        (videoOnly + muxed).firstOrNull { it.itag == ref.itag }?.url
    }
}
