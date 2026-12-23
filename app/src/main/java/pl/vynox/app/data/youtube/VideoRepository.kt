package pl.vynox.app.data.youtube

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.twitchLogin
import pl.vynox.app.domain.repository.LiveSource
import pl.vynox.app.domain.repository.StreamResolver
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_ENTRIES = 16

// Adres wygasający za chwilę nie zdąży się przydać, więc taki wpis pobieramy od nowa
private const val EXPIRY_MARGIN_SECONDS = 30 * 60L

// Ile gotowy film czeka jeszcze na własną listę podobnych
private const val RELATED_WAIT_MS = 2_000L

// Ostatnio używane wpisy, najstarszy wypada po przekroczeniu limitu
private fun <T> recent() = object : LinkedHashMap<String, T>(MAX_ENTRIES, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>) = size > MAX_ENTRIES
}

/**
 * Dane filmów z krótką pamięcią. Ekran filmu i odtwarzacz proszą o ten sam film jednocześnie,
 * a ekstrakcja trwa kilka sekund, więc oba czekają na jedno zapytanie. Zapytanie biegnie w zasięgu
 * aplikacji, dzięki czemu zamknięcie ekranu go nie przerywa.
 */
@Singleton
class VideoRepository @Inject constructor(
    private val resolver: StreamResolver,
    private val related: RelatedVideos,
    private val live: LiveSource,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val entries = recent<Deferred<Result<VideoDetails>>>()
    private val similar = recent<Deferred<List<Video>>>()

    suspend fun details(videoId: String): Result<VideoDetails> = mutex.withLock {
        entries[videoId]?.takeIf { it.isUsable() } ?: scope.async { twitchLogin(videoId)?.let { live.details(it) } ?: resolver.resolve(videoId) }.also { entries[videoId] = it }
    }.await()

    /**
     * Film z listą podobnych w języku aplikacji, dla ekranu filmu i autoodtwarzania. Lista idzie osobnym,
     * lekkim zapytaniem tylko tutaj: Shorts, pobieranie i odświeżanie adresów jej nie potrzebują.
     */
    suspend fun detailsWithRelated(videoId: String): Result<VideoDetails> {
        if (twitchLogin(videoId) != null) return details(videoId)
        val own = mutex.withLock {
            similar[videoId] ?: scope.async { related.of(videoId).getOrNull().orEmpty() }.also { similar[videoId] = it }
        }
        return details(videoId).map { details ->
            // Gdy własna lista się nie uda albo spóźni, zostaje ta z ekstrakcji: ekran nie czeka na listę pod filmem
            val list = withTimeoutOrNull(RELATED_WAIT_MS) { own.await() }
            if (!list.isNullOrEmpty()) return@map details.copy(related = list)
            // Nieudana próba nie zostaje w pamięci, żeby następne otwarcie filmu spróbowało jeszcze raz
            if (list != null) mutex.withLock { if (similar[videoId] === own) similar.remove(videoId) }
            details
        }
    }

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
