package pl.vynox.app.data.innertube

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.home.AnonymousHomeFeed
import pl.vynox.app.data.home.FreshPages
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.AccountFeedSource
import pl.vynox.app.domain.repository.HomeFeedSource
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

// Lista subskrypcji przychodzi stronami; tyle stron wystarcza na kilkaset kanałów
private const val CHANNEL_PAGES = 10

/** Feedy konta z InnerTube `browse`: proponowane (Główna), subskrypcje i lista kanałów. */
@Singleton
class AccountFeeds @Inject constructor(private val accounts: AccountRepository) : AccountFeedSource {

    // Shorts mają na Głównej własne półki (z sekwencji Shorts), więc z feedu bierzemy zwykłe filmy
    suspend fun home(page: PageToken?): Result<Paged<Video>> =
        browse("FEwhat_to_watch", page).map { it.copy(items = it.items.filterNot(Video::isShort)) }

    override suspend fun subscriptionFeed(page: PageToken?): Result<Paged<Video>> = browse("FEsubscriptions", page)

    override suspend fun subscribedChannels(): Result<List<ChannelSummary>> = runCatching {
        val channels = mutableListOf<ChannelSummary>()
        var token: String? = null
        for (index in 0 until CHANNEL_PAGES) {
            val json = accounts.post("browse") { if (token == null) put("browseId", "FEchannels") else put("continuation", token) }.getOrThrow()
            val (page, next) = parseChannels(json)
            channels += page
            token = next ?: break
        }
        channels.distinctBy { it.id }
    }

    override suspend fun setSubscribed(channelId: String, subscribed: Boolean): Result<Unit> =
        accounts.post(if (subscribed) "subscription/subscribe" else "subscription/unsubscribe") {
            putJsonArray("channelIds") { add(JsonPrimitive(channelId)) }
        }.map { }

    private suspend fun browse(browseId: String, page: PageToken?): Result<Paged<Video>> =
        accounts.post("browse") { if (page == null) put("browseId", browseId) else put("continuation", page.value as String) }
            .map { json -> parseFeed(json).let { Paged(it.videos, it.continuation?.let(::PageToken)) } }
}

/**
 * Główna: „Dla Ciebie” z konta po zalogowaniu, a poza tym (i bez konta) jak bez logowania. Odświeżenie
 * pomija to, co kategoria już pokazała ([FreshPages]); jedna instancja, żeby pamiętać to do zamknięcia aplikacji.
 */
@Singleton
class HomeFeed @Inject constructor(
    private val anonymous: AnonymousHomeFeed,
    private val account: AccountFeeds,
    private val accounts: AccountRepository,
) : HomeFeedSource {
    override val categories: List<HomeCategory> get() = anonymous.categories

    private val fresh = ConcurrentHashMap<HomeCategory, FreshPages>()

    override suspend fun feed(category: HomeCategory, page: PageToken?): Result<Paged<Video>> =
        fresh.getOrPut(category, ::FreshPages).page(page) { source(category, it) }

    private suspend fun source(category: HomeCategory, page: PageToken?): Result<Paged<Video>> =
        if (category == HomeCategory.FOR_YOU && accounts.session() != null) account.home(page) else anonymous.feed(category, page)
}
