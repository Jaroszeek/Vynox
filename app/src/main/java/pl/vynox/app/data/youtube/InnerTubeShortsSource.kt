package pl.vynox.app.data.youtube

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.innertube.contentLocalization
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.ShortsSource
import javax.inject.Inject

/** Short z sekwencji: YouTube podaje tylko identyfikator i pierwszą klatkę w proporcjach filmu. */
internal data class ReelEntry(val id: String, val thumbnailUrl: String?)

internal data class ReelSequence(val entries: List<ReelEntry>, val next: String?)

/**
 * Shorts z InnerTube, tak jak w przeglądarce: `reel_item_watch` bez wskazanego filmu daje
 * pierwszy Short i token sekwencji, a `reel_watch_sequence` kolejne porcje. Wersję klienta WEB
 * i nagłówki bierzemy z NewPipe, żeby zapytania wyglądały jak pozostałe. Tytuł i kanał dociągamy
 * z lekkiego oEmbed YouTube, bo sekwencja ich nie podaje.
 */
class InnerTubeShortsSource @Inject constructor(
    private val newPipe: NewPipeService,
    private val accounts: AccountRepository,
) : ShortsSource {

    override suspend fun shorts(page: PageToken?): Result<Paged<Video>> = newPipe.call {
        var first: ReelEntry? = null
        val token = if (page == null) {
            val start = post("reel/reel_item_watch") {
                put("disablePlayerResponse", true)
                put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS")
                put("params", "CA8%3D")
            }
            first = parseReelStart(start)
            start["sequenceContinuation"].string() ?: throw ContentNotAvailableException("No Shorts sequence")
        } else {
            page.value as String
        }
        val sequence = parseReelSequence(post("reel/reel_watch_sequence") { put("sequenceParams", token) })
        val entries = (listOfNotNull(first) + sequence.entries).distinctBy { it.id }
        val videos = coroutineScope { entries.map { async { it.toVideo() } }.awaitAll() }
        Paged(videos, sequence.next?.let(::PageToken))
    }

    // Po zalogowaniu sekwencja pochodzi z konta (dopasowana do niego), poza tym jest anonimowa
    private suspend fun post(endpoint: String, fields: JsonObjectBuilder.() -> Unit): JsonObject {
        if (accounts.session() != null) return accounts.post(endpoint, fields = fields).getOrThrow()
        return postWebInnerTube(endpoint, fields)
    }

    private fun ReelEntry.toVideo(): Video {
        val info = oEmbed(id)
        return Video(
            id = id,
            title = info?.get("title").string().orEmpty(),
            channelName = info?.get("author_name").string(),
            channelId = channelId(info?.get("author_url").string()),
            channelAvatarUrl = null,
            thumbnailUrl = thumbnailUrl ?: shortThumbnail(id),
            durationSeconds = null,
            viewCount = null,
            uploadedAt = null,
            uploadedText = null,
            isLive = false,
            isShort = true,
        )
    }

    // Brak tytułu nie blokuje Shorts: oEmbed bywa wyłączony dla filmów bez osadzania
    private fun oEmbed(id: String): JsonObject? = runCatching {
        val response = NewPipe.getDownloader().get("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/shorts/$id")
        if (response.responseCode() == 200) Json.parseToJsonElement(response.responseBody()).jsonObject else null
    }.getOrNull()
}

/** Pierwsza klatka Shorts w jego proporcjach (pionowa), także dla Shorts spoza sekwencji. */
fun shortThumbnail(videoId: String) = "https://i.ytimg.com/vi/$videoId/frame0.jpg"

/** Pierwszy Short z odpowiedzi `reel_item_watch`. */
internal fun parseReelStart(json: JsonObject): ReelEntry? = json["replacementEndpoint"].reelEntry()

/** Porcja Shorts z `reel_watch_sequence` i token kolejnej. */
internal fun parseReelSequence(json: JsonObject) = ReelSequence(
    entries = (json["entries"] as? JsonArray).orEmpty().mapNotNull { it.at("command").reelEntry() },
    next = json.at("continuationEndpoint", "continuationCommand", "token").string(),
)

private fun JsonElement?.reelEntry(): ReelEntry? {
    val endpoint = at("reelWatchEndpoint") as? JsonObject ?: return null
    val id = endpoint["videoId"].string() ?: return null
    val thumbnail = (endpoint.at("thumbnail", "thumbnails") as? JsonArray)?.firstOrNull()
    return ReelEntry(id, thumbnail.at("url").string())
}

/**
 * Anonimowe zapytanie InnerTube jako klient WEB, przez downloader NewPipe: wersja klienta i nagłówki
 * jak w jego własnych zapytaniach, więc wyglądają tak samo. Odpowiedź jest w języku aplikacji
 * ([contentLocalization]), więc jej liczby i daty czyta się przez `countOf` i `timeAgo`.
 */
internal fun postWebInnerTube(endpoint: String, fields: JsonObjectBuilder.() -> Unit): JsonObject {
    val localization = contentLocalization(endpoint)
    val body = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", "WEB")
                put("clientVersion", YoutubeParsingHelper.getClientVersion())
                put("hl", localization.localizationCode)
                put("gl", NewPipe.getPreferredContentCountry().countryCode)
            }
        }
        fields()
    }
    val response = NewPipe.getDownloader().postWithContentTypeJson(
        "https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false",
        YoutubeParsingHelper.getYouTubeHeaders(),
        body.toString().toByteArray(),
        localization,
    )
    if (response.responseCode() != 200) throw ExtractionException("InnerTube $endpoint: HTTP ${response.responseCode()}")
    return Json.parseToJsonElement(response.responseBody()).jsonObject
}
