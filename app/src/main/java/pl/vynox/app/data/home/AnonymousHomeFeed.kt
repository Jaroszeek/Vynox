package pl.vynox.app.data.home

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.HomeFeedSource
import pl.vynox.app.domain.repository.KioskSource
import javax.inject.Inject

// Na jedną stronę „Dla Ciebie” bierzemy podobne do tylu ostatnio obejrzanych filmów
private const val SEEDS_PER_PAGE = 4

/**
 * Ekran główny bez konta: anonimowa „Główna” YouTube jest pusta, więc „Dla Ciebie” składamy
 * z filmów podobnych do ostatnio oglądanych (przeplatanych), a pozostałe kategorie to strony
 * tematyczne. Bez historii „Dla Ciebie” pokazuje transmisje na żywo.
 */
class AnonymousHomeFeed @Inject constructor(
    private val kiosks: KioskSource,
    private val videos: VideoRepository,
    private val history: WatchHistoryDao,
) : HomeFeedSource {

    override val categories: List<HomeCategory> = HomeCategory.entries

    override suspend fun feed(category: HomeCategory, page: PageToken?): Result<Paged<Video>> =
        if (category == HomeCategory.FOR_YOU) forYou(page) else kiosks.kiosk(category, page)

    private suspend fun forYou(page: PageToken?): Result<Paged<Video>> {
        val offset = page?.value as? Int ?: 0
        val seeds = history.recent(SEEDS_PER_PAGE, offset)
        if (seeds.isEmpty()) return if (offset == 0) kiosks.kiosk(HomeCategory.LIVE) else Result.success(Paged(emptyList(), null))
        val results = coroutineScope { seeds.map { async { videos.details(it.videoId) } }.awaitAll() }
        if (results.all { it.isFailure }) return Result.failure(results.first().exceptionOrNull()!!)
        val seedIds = seeds.map { it.videoId }.toSet()
        val items = interleave(results.map { it.getOrNull()?.related.orEmpty() })
            .filter { !it.isShort && it.id !in seedIds }
            .distinctBy { it.id }
        val next = PageToken(offset + SEEDS_PER_PAGE).takeIf { seeds.size == SEEDS_PER_PAGE }
        return Result.success(Paged(items, next))
    }
}

/** Po jednym z każdej listy na zmianę, żeby żaden obejrzany film nie zdominował początku. */
internal fun <T> interleave(lists: List<List<T>>): List<T> = buildList {
    val longest = lists.maxOfOrNull { it.size } ?: 0
    for (index in 0 until longest) lists.forEach { list -> list.getOrNull(index)?.let(::add) }
}
