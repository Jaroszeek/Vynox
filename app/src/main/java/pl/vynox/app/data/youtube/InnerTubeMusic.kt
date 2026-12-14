package pl.vynox.app.data.youtube

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import pl.vynox.app.data.innertube.contentLocalization
import pl.vynox.app.data.innertube.parseMusicShelves
import pl.vynox.app.data.innertube.parseSongs
import pl.vynox.app.domain.model.MusicShelf
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.repository.MusicSource
import javax.inject.Inject

// Strony YouTube Music, z których składa się dział Muzyka: przeboje, nowości, polecane playlisty
private val MusicPages = listOf("FEmusic_charts", "FEmusic_explore", "FEmusic_home")

// Filtr „Utwory” wyszukiwarki YouTube Music
private const val SONGS_FILTER = "EgWKAQIIAWoMEA4QChADEAQQCRAF"

/** Dział Muzyka z YouTube Music, tak jak w wersji na komputer. */
class InnerTubeMusicSource @Inject constructor(private val newPipe: NewPipeService) : MusicSource {

    override suspend fun shelves(): Result<List<MusicShelf>> = newPipe.call {
        // Wersję klienta NewPipe ustala osobnym zapytaniem; raz, zanim pójdą trzy naraz
        YoutubeParsingHelper.getYoutubeMusicClientVersion()
        val pages = coroutineScope {
            MusicPages.map { page -> async { runCatching { postMusicInnerTube("browse") { put("browseId", page) } } } }.awaitAll()
        }
        // Strona, która zawiodła, nie zabiera półek z pozostałych
        if (pages.all { it.isFailure }) throw pages.first().exceptionOrNull()!!
        pages.flatMap { page -> page.getOrNull()?.let(::parseMusicShelves).orEmpty() }.distinctBy { it.title }
    }
}

/** Utwory z wyszukiwarki YouTube Music; [token] kolejnej strony idzie w adresie, a nie w treści zapytania. */
internal fun searchSongs(query: String, token: String?): Paged<YouTubeItem> {
    val json = if (token == null) {
        postMusicInnerTube("search") {
            put("query", query)
            put("params", SONGS_FILTER)
        }
    } else {
        postMusicInnerTube("search", "&ctoken=$token&continuation=$token") {}
    }
    val (songs, next) = parseSongs(json)
    return Paged(songs, next?.let(::PageToken))
}

/**
 * Anonimowe zapytanie do YouTube Music (klient WEB_REMIX) w języku aplikacji. Wersję klienta i nagłówki
 * daje NewPipe, tak jak własnej wyszukiwarce muzyki. [query]: dodatkowe parametry adresu.
 */
private fun postMusicInnerTube(endpoint: String, query: String = "", fields: JsonObjectBuilder.() -> Unit): JsonObject {
    val localization = contentLocalization(endpoint)
    // Przed nagłówkami: te biorą wersję ustaloną tym wywołaniem
    val version = YoutubeParsingHelper.getYoutubeMusicClientVersion()
    val body = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", version)
                put("hl", localization.localizationCode)
                put("gl", NewPipe.getPreferredContentCountry().countryCode)
            }
        }
        fields()
    }
    val response = NewPipe.getDownloader().postWithContentTypeJson(
        "https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false$query",
        YoutubeParsingHelper.getYoutubeMusicHeaders(),
        body.toString().toByteArray(),
        localization,
    )
    if (response.responseCode() != 200) throw ExtractionException("YouTube Music $endpoint: HTTP ${response.responseCode()}")
    return Json.parseToJsonElement(response.responseBody()).jsonObject
}
