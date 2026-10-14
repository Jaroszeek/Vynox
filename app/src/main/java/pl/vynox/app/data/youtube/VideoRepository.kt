package pl.vynox.app.data.youtube

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.repository.StreamResolver
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_ENTRIES = 16

// Adres wygasający za chwilę nie zdąży się przydać, więc taki wpis pobieramy od nowa
private const val EXPIRY_MARGIN_SECONDS = 30 * 60L

/**
 * Dane filmów z krótką pamięcią. Ekran filmu i odtwarzacz proszą o ten sam film jednocześnie,
 * a ekstrakcja trwa kilka sekund, więc oba czekają na jedno zapytanie. Zapytanie biegnie w zasięgu
 * aplikacji, dzięki czemu zamknięcie ekranu go nie przerywa.
 */
@Singleton
class VideoRepository @Inject constructor(
    private val resolver: StreamResolver,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val entries = object : LinkedHashMap<String, Deferred<Result<VideoDetails>>>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<Result<VideoDetails>>>) = size > MAX_ENTRIES
    }

    suspend fun details(videoId: String): Result<VideoDetails> = mutex.withLock {
        entries[videoId]?.takeIf { it.isUsable() } ?: scope.async { resolver.resolve(videoId) }.also { entries[videoId] = it }
    }.await()

    /** Wymusza ponowną ekstrakcję, np. gdy serwer odrzucił adres strumienia. */
    suspend fun invalidate(videoId: String) {
        mutex.withLock { entries.remove(videoId) }
    }

    // getCompleted() jest stabilne w praktyce, ale wciąż oznaczone jako eksperymentalne
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Deferred<Result<VideoDetails>>.isUsable(): Boolean {
        if (!isCompleted) return true
        val expiresAt = getCompleted().getOrNull()?.streams?.expiresAt ?: return false
        return expiresAt.isAfter(Instant.now().plusSeconds(EXPIRY_MARGIN_SECONDS))
    }
}
