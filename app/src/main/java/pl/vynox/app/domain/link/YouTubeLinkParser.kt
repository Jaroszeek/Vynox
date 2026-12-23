package pl.vynox.app.domain.link

import java.net.URLDecoder
import kotlin.text.Charsets.UTF_8

/** Rozpoznany link YouTube albo Twitcha. */
sealed interface YouTubeLink {
    /** Film, także transmisja (`/live/…`) i film z playlisty (`watch?v=…&list=…`). */
    data class Video(val id: String, val startSeconds: Long? = null, val playlistId: String? = null) : YouTubeLink

    data class Short(val id: String) : YouTubeLink

    data class Playlist(val id: String) : YouTubeLink

    /** [id] to „UC…” albo „@nazwa”. */
    data class Channel(val id: String) : YouTubeLink

    /** Kanał Twitcha, otwierany w LiveTV. */
    data class Live(val login: String) : YouTubeLink
}

/** Link znaleziony w tekście razem z jego dokładnym brzmieniem. */
data class LinkMatch(val url: String, val link: YouTubeLink)

/** Parser linków z 5.1 specyfikacji; działa bez sieci i bez NewPipe. */
object YouTubeLinkParser {

    // Lookbehind: „notyoutube.com” nie może dać trafienia „youtube.com”
    private val UrlInText = Regex("""(?i)(?<![\w-])(?:https?://)?(?:[a-z0-9-]+\.)*(?:youtube\.com|youtu\.be|youtube-nocookie\.com|twitch\.tv)/\S*""")
    private val UrlParts = Regex("""(?i)^(?:https?://)?([^/?#\s]+)(/[^?#]*)?(?:\?([^#]*))?(?:#(.*))?$""")
    private val VideoId = Regex("""[A-Za-z0-9_-]{11}""")
    private val PlaylistId = Regex("""[A-Za-z0-9_-]{2,}""")
    private val ChannelId = Regex("""UC[A-Za-z0-9_-]{22}""")
    private val Duration = Regex("""^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s?)?$""")
    private val TwitchLogin = Regex("""[a-z0-9_]{2,25}""")

    // Strony Twitcha, które nie są kanałami
    private val TwitchPages = setOf("directory", "videos", "search", "settings", "subscriptions", "drops", "wallet", "downloads", "turbo", "jobs", "store")
    private const val TRAILING_PUNCTUATION = ".,;:!?)]}>\"'"

    /** Pierwszy link YouTube albo Twitcha w dowolnym tekście, np. w schowku z dopiskiem. */
    fun find(text: String): LinkMatch? = UrlInText.findAll(text)
        .map { it.value.trimEnd { char -> char in TRAILING_PUNCTUATION } }
        .firstNotNullOfOrNull { url -> parse(url)?.let { LinkMatch(url, it) } }

    fun parse(url: String): YouTubeLink? {
        val parts = UrlParts.matchEntire(url.trim()) ?: return null
        val host = parts.groupValues[1].lowercase().removePrefix("www.").removePrefix("m.").removePrefix("music.")
        val segments = parts.groupValues[2].split('/').filter { it.isNotEmpty() }
        val query = parseQuery(parts.groupValues[3])
        val start = startSeconds(query["t"] ?: query["start"] ?: parseQuery(parts.groupValues[4])["t"])
        val playlist = query["list"]?.takeIf { PlaylistId.matches(it) }

        return when (host) {
            "youtu.be" -> video(segments.firstOrNull(), start, playlist)
            "youtube.com", "youtube-nocookie.com" -> when (segments.firstOrNull()?.lowercase()) {
                "watch" -> video(query["v"], start, playlist) ?: playlist?.let(YouTubeLink::Playlist)
                "playlist" -> playlist?.let(YouTubeLink::Playlist)
                "shorts" -> segments.getOrNull(1)?.takeIf { VideoId.matches(it) }?.let(YouTubeLink::Short)
                "live", "embed" -> video(segments.getOrNull(1), start, playlist)
                "channel" -> segments.getOrNull(1)?.takeIf { ChannelId.matches(it) }?.let(YouTubeLink::Channel)
                else -> segments.firstOrNull()?.takeIf { it.startsWith("@") && it.length > 1 }?.let(YouTubeLink::Channel)
            }
            "twitch.tv" -> segments.firstOrNull()?.lowercase()?.takeIf { TwitchLogin.matches(it) && it !in TwitchPages }?.let(YouTubeLink::Live)
            else -> null
        }
    }

    private fun video(id: String?, start: Long?, playlist: String?): YouTubeLink.Video? =
        id?.takeIf { VideoId.matches(it) }?.let { YouTubeLink.Video(it, start, playlist) }

    private fun parseQuery(query: String): Map<String, String> = query.split('&')
        .mapNotNull { pair ->
            val key = pair.substringBefore('=')
            if (key.isEmpty() || '=' !in pair) null else key to URLDecoder.decode(pair.substringAfter('='), UTF_8)
        }
        .toMap()

    /** „90”, „90s”, „1m30s”, „1h2m3s” → sekundy. */
    private fun startSeconds(value: String?): Long? {
        val match = value?.let { Duration.matchEntire(it.lowercase()) } ?: return null
        val (hours, minutes, seconds) = match.destructured
        if (hours.isEmpty() && minutes.isEmpty() && seconds.isEmpty()) return null
        return (hours.toLongOrNull() ?: 0) * 3600 + (minutes.toLongOrNull() ?: 0) * 60 + (seconds.toLongOrNull() ?: 0)
    }
}
