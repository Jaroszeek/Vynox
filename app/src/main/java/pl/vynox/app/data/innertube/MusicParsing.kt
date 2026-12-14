package pl.vynox.app.data.innertube

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.findAll
import pl.vynox.app.core.string
import pl.vynox.app.domain.model.MusicShelf
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.key

// Odpowiedzi YouTube Music (klient WEB_REMIX): wiersze list i kafle zamiast elementów zwykłego YouTube

// Czas trwania wśród fragmentów opisu utworu („3:50”); sam numer to tytuł albumu, a nie czas
private val Clock = Regex("""\d{1,2}(:\d{2}){1,2}""")

// Fragment z liczbą wyświetleń albo odtworzeń: „951 tys. wyświetleń”, „2,5 mld odtworzeń”, „1.2M views”
private val Plays = Regex("""^\d.*(wyświetle|odtworze|view|play)""", RegexOption.IGNORE_CASE)

/** Półki YouTube Music z tytułami; puste (z samymi wykonawcami albo gatunkami) odpadają. */
internal fun parseMusicShelves(json: JsonObject): List<MusicShelf> = json.findAll("musicCarouselShelfRenderer").mapNotNull { shelf ->
    val title = shelf.at("header", "musicCarouselShelfBasicHeaderRenderer", "title").text() ?: return@mapNotNull null
    val items = shelf.at("contents").array().mapNotNull { it.at("musicResponsiveListItemRenderer")?.musicRow() ?: it.at("musicTwoRowItemRenderer")?.musicTile() }
    if (items.isEmpty()) null else MusicShelf(title, items.distinctBy { it.key })
}.toList()

/** Strona wyników wyszukiwarki z filtrem „Utwory” (pierwsza albo kolejna) i token następnej. */
internal fun parseSongs(json: JsonObject): Pair<List<Video>, String?> {
    val shelf = json.at("continuationContents", "musicShelfContinuation") ?: json.findAll("musicShelfRenderer").firstOrNull()
    val songs = shelf.at("contents").array().mapNotNull { it.at("musicResponsiveListItemRenderer")?.musicRow() }
    return songs.distinctBy { it.id } to shelf.at("continuations").array().firstOrNull().at("nextContinuationData", "continuation").string()
}

// Wiersz listy; wiersze bez utworu (np. wykonawcy na liście przebojów) odpadają
private fun JsonElement.musicRow(): Video? {
    val id = at("playlistItemData", "videoId").string() ?: return null
    val columns = at("flexColumns").array().map { it.at("musicResponsiveListItemFlexColumnRenderer", "text") }
    return musicVideo(id, columns.firstOrNull().text().orEmpty(), columns.drop(1).flatMap { it.at("runs").array() }, at("thumbnail"))
}

// Kafel teledysku, playlisty albo albumu; wykonawcy i gatunki odpadają
private fun JsonElement.musicTile(): YouTubeItem? {
    val title = at("title").text().orEmpty()
    at("navigationEndpoint", "watchEndpoint", "videoId").string()?.let { return musicVideo(it, title, at("subtitle", "runs").array(), at("thumbnailRenderer")) }
    val browseId = at("navigationEndpoint", "browseEndpoint", "browseId").string().orEmpty()
    val id = when {
        browseId.startsWith("VL") -> browseId.removePrefix("VL")
        // Album ma w YouTube Music własną stronę, ale jego utwory to zwykła playlista z przycisku odtwarzania
        browseId.startsWith("MPREb_") -> findAll("watchPlaylistEndpoint").firstNotNullOfOrNull { it.at("playlistId").string() }
        else -> null
    } ?: return null
    return PlaylistSummary(id, title, uploaderName = at("subtitle").text(), thumbnailUrl = at("thumbnailRenderer").cover(), videoCount = null)
}

// Opis utworu to fragmenty „Wykonawca • Album • 3:50” albo „Wykonawca • 951 tys. wyświetleń”;
// wykonawca to pierwszy fragment z linkiem do kanału
private fun musicVideo(id: String, title: String, details: List<JsonElement>, thumbnail: JsonElement?): Video {
    val artist = details.firstOrNull { it.at("navigationEndpoint", "browseEndpoint", "browseId").string()?.startsWith("UC") == true }
    val texts = details.mapNotNull { it.at("text").string() }
    return Video(
        id = id,
        title = title,
        channelName = (artist ?: details.firstOrNull()).at("text").string(),
        channelId = artist.at("navigationEndpoint", "browseEndpoint", "browseId").string(),
        channelAvatarUrl = null,
        // Okładki utworów są kwadratowe i malutkie; miniatura filmu ma proporcje jak reszta aplikacji
        thumbnailUrl = thumbnail.cover()?.takeIf { "i.ytimg.com" in it } ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg",
        durationSeconds = texts.firstOrNull(Clock::matches)?.let(::durationSeconds),
        viewCount = texts.firstOrNull(Plays::containsMatchIn)?.let(::countOf),
        uploadedAt = null,
        uploadedText = null,
        isLive = false,
        isShort = false,
    )
}

// Największa z miniatur elementu
private fun JsonElement?.cover(): String? = findAll("thumbnails").firstOrNull().lastUrl()
