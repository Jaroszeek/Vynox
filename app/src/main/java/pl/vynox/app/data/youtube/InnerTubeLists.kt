package pl.vynox.app.data.youtube

import kotlinx.serialization.json.put
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import pl.vynox.app.data.innertube.parseFeed
import pl.vynox.app.data.innertube.parseSearch
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.repository.SearchSource
import javax.inject.Inject

// Listy pobierane wprost z InnerTube zamiast przez ekstraktory NewPipe: przychodzą w języku aplikacji
// (z oryginalnymi tytułami), a liczby i daty czyta nasz parser, który zna polski i angielski.

/** Wyszukiwarka; podpowiedzi zostają z NewPipe. */
class InnerTubeSearchSource @Inject constructor(private val newPipe: NewPipeService) : SearchSource {

    override suspend fun search(query: String, filter: SearchFilter, page: PageToken?): Result<Paged<YouTubeItem>> = newPipe.call {
        val json = postWebInnerTube("search") {
            if (page == null) {
                put("query", query)
                put("params", YoutubeSearchQueryHandlerFactory.getSearchParameter(filter.toNewPipe()))
            } else {
                put("continuation", page.value as String)
            }
        }
        val (items, continuation) = parseSearch(json)
        Paged(items, continuation?.let(::PageToken))
    }

    override suspend fun suggestions(query: String): Result<List<String>> = newPipe.call {
        newPipe.youtube.suggestionExtractor.suggestionList(query)
    }

    // Filtry wyników mają te same parametry, których używa NewPipe
    private fun SearchFilter.toNewPipe() = when (this) {
        SearchFilter.ALL -> YoutubeSearchQueryHandlerFactory.ALL
        SearchFilter.VIDEOS -> YoutubeSearchQueryHandlerFactory.VIDEOS
        SearchFilter.CHANNELS -> YoutubeSearchQueryHandlerFactory.CHANNELS
        SearchFilter.PLAYLISTS -> YoutubeSearchQueryHandlerFactory.PLAYLISTS
    }
}

/** Filmy podobne do danego: samo zapytanie o „następne”, bez ekstrakcji strumieni. */
class RelatedVideos @Inject constructor(private val newPipe: NewPipeService) {
    suspend fun of(videoId: String): Result<List<Video>> = newPipe.call {
        parseFeed(postWebInnerTube("next") { put("videoId", videoId) }).videos.filter { !it.isShort && it.id != videoId }
    }
}
