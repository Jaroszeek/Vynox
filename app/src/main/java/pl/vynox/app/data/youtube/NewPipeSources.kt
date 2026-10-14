package pl.vynox.app.data.youtube

import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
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
import javax.inject.Inject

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

