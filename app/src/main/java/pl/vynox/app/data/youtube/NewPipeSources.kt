package pl.vynox.app.data.youtube

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.PlaylistDetails
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.repository.ChannelSource
import pl.vynox.app.domain.repository.KioskSource
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.domain.repository.SearchSource
import pl.vynox.app.domain.repository.StreamResolver
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val YOUTUBE = "https://www.youtube.com/"

class NewPipeStreamResolver @Inject constructor(private val newPipe: NewPipeService) : StreamResolver {
    override suspend fun resolve(videoId: String): Result<VideoDetails> = newPipe.call {
        StreamInfo.getInfo(newPipe.youtube, "${YOUTUBE}watch?v=$videoId").toDetails()
    }
}

class NewPipeSearchSource @Inject constructor(private val newPipe: NewPipeService) : SearchSource {

    override suspend fun search(query: String, filter: SearchFilter, page: PageToken?): Result<Paged<YouTubeItem>> = newPipe.call {
        val handler = newPipe.youtube.searchQHFactory.fromQuery(query, listOf(filter.toNewPipe()), "")
        if (page == null) {
            val info = SearchInfo.getInfo(newPipe.youtube, handler)
            Paged(info.relatedItems.mapNotNull { it.toYouTubeItem() }, info.nextPage?.toToken())
        } else {
            SearchInfo.getMoreItems(newPipe.youtube, handler, page.value as Page).toPaged { it.toYouTubeItem() }
        }
    }

    override suspend fun suggestions(query: String): Result<List<String>> = newPipe.call {
        newPipe.youtube.suggestionExtractor.suggestionList(query)
    }

    private fun SearchFilter.toNewPipe() = when (this) {
        SearchFilter.ALL -> YoutubeSearchQueryHandlerFactory.ALL
        SearchFilter.VIDEOS -> YoutubeSearchQueryHandlerFactory.VIDEOS
        SearchFilter.CHANNELS -> YoutubeSearchQueryHandlerFactory.CHANNELS
        SearchFilter.PLAYLISTS -> YoutubeSearchQueryHandlerFactory.PLAYLISTS
    }
}

class NewPipeChannelSource @Inject constructor(private val newPipe: NewPipeService) : ChannelSource {

    override suspend fun channel(channelId: String): Result<Channel> = newPipe.call {
        ChannelInfo.getInfo(newPipe.youtube, YOUTUBE + channelPath(channelId)).toChannel()
    }

    override suspend fun tab(channelId: String, tab: ChannelTab, page: PageToken?): Result<Paged<YouTubeItem>> = newPipe.call {
        val handler = newPipe.youtube.channelTabLHFactory.fromQuery(channelPath(channelId), listOf(tab.toNewPipe()), "")
        if (page == null) {
            val info = ChannelTabInfo.getInfo(newPipe.youtube, handler)
            Paged(info.relatedItems.mapNotNull { it.toYouTubeItem() }, info.nextPage?.toToken())
        } else {
            ChannelTabInfo.getMoreItems(newPipe.youtube, handler, page.value as Page).toPaged { it.toYouTubeItem() }
        }
    }

    // NewPipe rozpoznaje kanał po ścieżce: „channel/UC…” albo „@nazwa”
    private fun channelPath(channelId: String) = if (channelId.startsWith("@")) channelId else "channel/$channelId"
}

class NewPipePlaylistSource @Inject constructor(private val newPipe: NewPipeService) : PlaylistSource {

    override suspend fun playlist(playlistId: String): Result<PlaylistDetails> = newPipe.call {
        PlaylistInfo.getInfo(newPipe.youtube, playlistUrl(playlistId)).toDetails()
    }

    override suspend fun more(playlistId: String, page: PageToken): Result<Paged<Video>> = newPipe.call {
        PlaylistInfo.getMoreItems(newPipe.youtube, playlistUrl(playlistId), page.value as Page).toPaged { it.toVideo() }
    }

    private fun playlistUrl(playlistId: String) = "${YOUTUBE}playlist?list=$playlistId"
}

class NewPipeKioskSource @Inject constructor(private val newPipe: NewPipeService) : KioskSource {

    override suspend fun kiosk(kiosk: HomeCategory, page: PageToken?): Result<Paged<Video>> = newPipe.call {
        val id = kiosk.kioskId() ?: throw AppError.Unavailable()
        val url = newPipe.youtube.kioskList.getListLinkHandlerFactoryByType(id).fromId(id).url
        if (page == null) {
            val info = KioskInfo.getInfo(newPipe.youtube, url)
            Paged(info.relatedItems.mapNotNull { it.toVideo() }, info.nextPage?.toToken())
        } else {
            KioskInfo.getMoreItems(newPipe.youtube, url, page.value as Page).toPaged { it.toVideo() }
        }
    }

    private fun HomeCategory.kioskId() = when (this) {
        HomeCategory.FOR_YOU -> null
        HomeCategory.LIVE -> "live"
        HomeCategory.MUSIC -> "trending_music"
        HomeCategory.GAMING -> "trending_gaming"
        HomeCategory.PODCASTS -> "trending_podcasts_episodes"
        HomeCategory.MOVIES -> "trending_movies_and_shows"
    }
}

// RSS kanału ma 15 najnowszych filmów; kilka kanałów naraz, żeby nie zasypać YouTube zapytaniami
private const val PARALLEL_FEEDS = 6
private const val FEED_CACHE_MS = 10 * 60_000L

/**
 * Subskrypcje bez konta: RSS każdego kanału przez NewPipe. Wynik kanału zostaje w pamięci na kilka
 * minut, więc powrót na zakładkę nie pyta YouTube od nowa.
 */
@Singleton
class NewPipeSubscriptionFeed @Inject constructor(private val newPipe: NewPipeService) : SubscriptionFeedSource {
    private val cache = ConcurrentHashMap<String, Pair<Long, List<Video>>>()
    private val parallel = Semaphore(PARALLEL_FEEDS)

    override suspend fun latest(channelIds: List<String>, refresh: Boolean): Result<List<Video>> {
        val results = coroutineScope { channelIds.map { id -> async { channel(id, refresh) } }.awaitAll() }
        val videos = results.mapNotNull { it.getOrNull() }.flatten()
        // Pojedynczy kanał może nie odpowiedzieć; błąd tylko wtedy, gdy nie wczytał się żaden
        if (videos.isEmpty()) results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { return Result.failure(it) }
        return Result.success(newestFirst(videos))
    }

    private suspend fun channel(channelId: String, refresh: Boolean): Result<List<Video>> {
        val now = System.currentTimeMillis()
        cache[channelId]?.takeIf { !refresh && now - it.first < FEED_CACHE_MS }?.let { return Result.success(it.second) }
        return parallel.withPermit {
            newPipe.call { FeedInfo.getInfo(newPipe.youtube, "${YOUTUBE}channel/$channelId").relatedItems.mapNotNull { it.toFeedVideo() } }
        }.onSuccess { cache[channelId] = now to it }
    }
}

/** Od najnowszego, bez powtórzeń. */
internal fun newestFirst(videos: List<Video>): List<Video> = videos.distinctBy { it.id }.sortedByDescending { it.uploadedAt }

// RSS nie oznacza Shorts, ale prowadzi do nich linkiem /shorts/
internal fun StreamInfoItem.toFeedVideo(): Video? = toVideo()?.copy(isShort = "/shorts/" in url)
