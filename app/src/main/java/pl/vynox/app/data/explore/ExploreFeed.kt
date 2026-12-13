package pl.vynox.app.data.explore

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.put
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.db.SubscriptionDao
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.home.FreshPages
import pl.vynox.app.data.home.interleave
import pl.vynox.app.data.innertube.AccountFeeds
import pl.vynox.app.data.innertube.parseFeed
import pl.vynox.app.data.youtube.NewPipeService
import pl.vynox.app.data.youtube.postWebInnerTube
import pl.vynox.app.domain.model.ExploreShelf
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.ExploreSource
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

// „Polecane dla Ciebie”: podobne do tylu ostatnio obejrzanych filmów na stronę
private const val SEEDS_PER_PAGE = 3

// „Nowe”: tyle ostatnio oglądanych kanałów (razem z subskrybowanymi) i tak stare filmy najwyżej
private const val HISTORY_FOR_CHANNELS = 60
private const val NEW_CHANNELS = 16
private val NewMaxAge = Duration.ofDays(14)

// Propozycje starsze niż tyle nie są już „świeże”; zostają tylko wtedy, gdy świeżych jest za mało na półkę
private val FreshMaxAge = Duration.ofDays(60)
private const val MIN_FRESH_ITEMS = 6

// Półka tematyczna pokazuje najwyżej tyle filmów jednego kanału na stronę wyników
private const val MAX_PER_CHANNEL = 2

/**
 * Półki „Odkryj”. Propozycje biorą się z filmów podobnych do oglądanych i z konta, „Nowe” z kanałów,
 * które oglądamy, a półki tematyczne z wyszukiwarki YouTube z filtrem daty ([exploreQuery]). Z każdej
 * półki znikają filmy z historii oglądania, Shorts i transmisje.
 */
@Singleton
class ExploreFeed @Inject constructor(
    private val newPipe: NewPipeService,
    private val account: AccountFeeds,
    private val accounts: AccountRepository,
    private val channels: SubscriptionFeedSource,
    private val history: WatchHistoryDao,
    private val subscriptions: SubscriptionDao,
) : ExploreSource {
    private val fresh = ConcurrentHashMap<ExploreShelf, FreshPages>()

    override suspend fun shelf(shelf: ExploreShelf, language: String, page: PageToken?): Result<Paged<Video>> {
        val watched = history.ids().toSet()
        val load: suspend (PageToken?) -> Result<Paged<Video>> = { token ->
            source(shelf, language, token).map { it.copy(items = arrangeShelf(shelf, it.items, watched, Instant.now())) }
        }
        return fresh.getOrPut(shelf, ::FreshPages).page(page, load)
    }

    private suspend fun source(shelf: ExploreShelf, language: String, page: PageToken?): Result<Paged<Video>> = when (shelf) {
        ExploreShelf.FOR_YOU -> forYou(page)
        ExploreShelf.YOUTUBE -> if (accounts.session() == null) NoShelf else account.home(page)
        ExploreShelf.NEW -> newest()
        else -> exploreQuery(shelf, language)?.let { search(it, page) } ?: NoShelf
    }

    /** Podobne do ostatnio oglądanych, po jednym z każdego na zmianę; kolejna strona sięga dalej w historię. */
    private suspend fun forYou(page: PageToken?): Result<Paged<Video>> {
        val offset = page?.value as? Int ?: 0
        val seeds = history.recent(SEEDS_PER_PAGE, offset)
        if (seeds.isEmpty()) return NoShelf
        val results = coroutineScope { seeds.map { async { related(it.videoId) } }.awaitAll() }
        if (results.all { it.isFailure }) return Result.failure(results.first().exceptionOrNull()!!)
        val next = PageToken(offset + SEEDS_PER_PAGE).takeIf { seeds.size == SEEDS_PER_PAGE }
        return Result.success(Paged(interleave(results.map { it.getOrNull().orEmpty() }), next))
    }

    // Samo zapytanie o „następne” filmy: lżejsze niż pełna ekstrakcja ze strumieniami
    private suspend fun related(videoId: String): Result<List<Video>> =
        newPipe.call { parseFeed(postWebInnerTube("next") { put("videoId", videoId) }).videos }

    private suspend fun newest(): Result<Paged<Video>> {
        val watchedChannels = history.recent(HISTORY_FOR_CHANNELS).mapNotNull { it.channelId }
        val ids = (watchedChannels + subscriptions.allOnce().map { it.channelId })
            // Kanał RSS jest tylko pod identyfikatorem „UC…”
            .filter { it.startsWith("UC") }.distinct().take(NEW_CHANNELS)
        if (ids.isEmpty()) return NoShelf
        val oldest = Instant.now() - NewMaxAge
        return channels.latest(ids, refresh = false).map { videos -> Paged(videos.filter { it.uploadedAt?.isAfter(oldest) == true }, next = null) }
    }

    private suspend fun search(query: ExploreQuery, page: PageToken?): Result<Paged<Video>> = newPipe.call {
        val json = postWebInnerTube("search") {
            if (page == null) {
                put("query", query.query)
                put("params", query.params)
            } else {
                put("continuation", page.value as String)
            }
        }
        val feed = parseFeed(json)
        Paged(feed.videos, feed.continuation?.let(::PageToken))
    }
}

private val NoShelf: Result<Paged<Video>> = Result.success(Paged(emptyList(), null))

/**
 * Filmy półki do pokazania: bez obejrzanych ([watched]), Shorts i transmisji. Propozycje zostawiają
 * tylko świeże filmy (jeśli jest ich dość), a półki tematyczne mieszają kanały, żeby jeden twórca
 * nie zajął całej półki.
 */
internal fun arrangeShelf(shelf: ExploreShelf, videos: List<Video>, watched: Set<String>, now: Instant): List<Video> {
    val unseen = videos.filter { !it.isShort && !it.isLive && it.id !in watched }.distinctBy { it.id }
    return when (shelf) {
        ExploreShelf.FOR_YOU, ExploreShelf.YOUTUBE -> {
            val fresh = unseen.filter { it.uploadedAt?.isAfter(now - FreshMaxAge) == true }
            if (fresh.size >= MIN_FRESH_ITEMS) fresh else unseen
        }
        // „Nowe” są już od najnowszych, a „Wybiły się” od najczęściej oglądanych
        ExploreShelf.NEW, ExploreShelf.BREAKOUT -> unseen
        else -> interleave(unseen.groupBy { it.channelId ?: it.channelName }.values.map { it.take(MAX_PER_CHANNEL) })
    }
}
