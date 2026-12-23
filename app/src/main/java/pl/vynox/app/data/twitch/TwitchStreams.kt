package pl.vynox.app.data.twitch

import android.os.SystemClock
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

internal const val TWITCH_SCHEME = "twitch"

/** Adres transmisji dla odtwarzacza: listy HLS spod tego schematu wydaje [TwitchStreams]. */
internal fun twitchStreamUrl(login: String) = "$TWITCH_SCHEME:///$login/$MASTER.m3u8"

private const val MASTER = "master"

// Twitch wkleja reklamy w sam strumień, ale nie każdemu typowi odtwarzacza (pomysł ze skryptu „vaft”,
// github.com/pixeltris/TwitchAdSolutions). Dwa pierwsze typy dają pełną jakość, pozostałe najwyżej 360p.
private val FullQuality = listOf("popout", "embed")
private val PlayerTypes = FullQuality + listOf("autoplay", "picture-by-picture")

// Gdy żaden typ nie jest czysty, następna próba dopiero po chwili
private const val SWAP_RETRY_MS = 10_000L

// Z gorszej jakości wracamy do pełnej, gdy blok reklam (zwykle 30 s i więcej) mógł się skończyć
private const val RESTORE_MS = 45_000L
private const val MAX_SESSIONS = 4

/** Jakość z głównej listy; [key] to nazwa grupy Twitcha („chunked” to jakość nadawcy, reszta np. „720p60”). */
internal data class TwitchVariant(val key: String, val url: String)

/** Lista HLS i jej prawdziwy adres (dla adresów względnych). */
class TwitchPlaylist(val url: String, val text: String)

/**
 * Listy HLS transmisji. Odtwarzacz odświeża listę co kilka sekund, a my przy każdym odświeżeniu patrzymy,
 * czy nie ma w niej reklamy; jeśli jest, bierzemy ten sam kanał przez inny typ odtwarzacza. Numery
 * fragmentów i czasy zgadzają się między sesjami, więc zamiana nie przerywa obrazu.
 */
@Singleton
class TwitchStreams @Inject constructor(private val client: OkHttpClient) {

    private class Session(val type: String, val master: String, val variants: List<TwitchVariant>) {
        /** Ostatnia próba zmiany typu; null przed pierwszą. */
        var checkedAt: Long? = null
    }

    private val sessions = object : LinkedHashMap<String, Session>(MAX_SESSIONS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Session>) = size > MAX_SESSIONS
    }

    /** Lista spod adresu `twitch:///<kanał>/<jakość>.m3u8`; wołane z wątku ładowania, więc może czekać na sieć. */
    @Synchronized
    fun playlist(login: String, key: String): TwitchPlaylist {
        if (key != MASTER) return variant(login, key)
        val session = connect(login, PlayerTypes.first()).also { sessions[login] = it }
        return TwitchPlaylist(twitchStreamUrl(login), localMaster(login, session.master, session.variants))
    }

    private fun variant(login: String, key: String): TwitchPlaylist {
        var session = sessions[login] ?: connect(login, PlayerTypes.first()).also { sessions[login] = it }
        val playlist = try {
            read(session, key)
        } catch (_: TwitchHttpException) {
            // Adresy sesji wygasły (np. po dłuższej pauzie)
            session = connect(login, session.type).also { sessions[login] = it }
            read(session, key)
        }
        val ads = hasAds(playlist.text)
        val limited = session.type !in FullQuality
        val now = SystemClock.elapsedRealtime()
        if (!ads && !limited || session.checkedAt?.let { now - it < if (ads) SWAP_RETRY_MS else RESTORE_MS } == true) return playlist
        session.checkedAt = now
        val others = if (ads) PlayerTypes - session.type else FullQuality
        val (clean, cleanPlaylist) = others.firstNotNullOfOrNull { findClean(login, key, it) }
            // Gdy czystego nie ma, zostaje strumień z reklamą: lepsze to niż zatrzymany obraz
            ?: return playlist
        if (clean.type !in FullQuality) clean.checkedAt = now
        sessions[login] = clean
        return cleanPlaylist
    }

    private fun findClean(login: String, key: String, type: String): Pair<Session, TwitchPlaylist>? = try {
        val session = connect(login, type)
        read(session, key).takeUnless { hasAds(it.text) }?.let { session to it }
    } catch (_: IOException) {
        // Ten typ akurat nie działa; próbujemy następnego
        null
    }

    private fun read(session: Session, key: String): TwitchPlaylist {
        val url = pickVariant(session.variants, key)?.url ?: throw IOException("Twitch: no variants")
        return TwitchPlaylist(url, client.playlist(url))
    }

    private fun connect(login: String, type: String): Session {
        val access = try {
            client.twitch(TOKEN_QUERY) {
                put("login", login)
                put("type", type)
            }.at("streamPlaybackAccessToken")
        } catch (error: IllegalStateException) {
            // Odtwarzacz rozumie tylko błędy wejścia-wyjścia
            throw IOException(error)
        }
        val token = access.at("value").string() ?: throw IOException("Twitch: no token")
        val url = "https://usher.ttvnw.net/api/channel/hls/$login.m3u8".toHttpUrl().newBuilder()
            .addQueryParameter("allow_source", "true")
            .addQueryParameter("player", "twitchweb")
            .addQueryParameter("playlist_include_framerate", "true")
            .addQueryParameter("supported_codecs", "h264")
            .addQueryParameter("p", Random.nextInt(10_000_000).toString())
            .addQueryParameter("sig", access.at("signature").string())
            .addQueryParameter("token", token)
            .build()
        val master = client.playlist(url.toString())
        return Session(type, master, parseVariants(master))
    }
}

internal fun hasAds(playlist: String) = "twitch-stitched-ad" in playlist

private val VideoGroup = Regex("""VIDEO="([\w-]+)"""")

internal fun parseVariants(master: String): List<TwitchVariant> = master.lines().zipWithNext().mapNotNull { (info, url) ->
    if (!info.startsWith("#EXT-X-STREAM-INF") || !url.startsWith("https://")) return@mapNotNull null
    VideoGroup.find(info)?.let { TwitchVariant(it.groupValues[1], url.trim()) }
}

private val TwitchVariant.height: Int get() = heightOf(key)
private fun heightOf(key: String) = if (key == "chunked") Int.MAX_VALUE else key.takeWhile(Char::isDigit).toIntOrNull() ?: 0

/** Ta sama jakość w innej sesji, a gdy jej nie ma, najbliższa niższa (albo najniższa). */
internal fun pickVariant(variants: List<TwitchVariant>, key: String): TwitchVariant? {
    val sorted = variants.sortedByDescending { it.height }
    return sorted.firstOrNull { it.key == key } ?: sorted.firstOrNull { it.height <= heightOf(key) } ?: sorted.lastOrNull()
}

/** Główna lista z naszymi adresami jakości; nazwy grup i wiersz z danymi sesji odtwarzaczowi niepotrzebne. */
internal fun localMaster(login: String, master: String, variants: List<TwitchVariant>): String {
    val keys = variants.associate { it.url to it.key }
    return master.lines()
        .filterNot { it.startsWith("#EXT-X-TWITCH-INFO") || it.startsWith("#EXT-X-MEDIA:") }
        .joinToString("\n") { line -> keys[line.trim()]?.let { "$TWITCH_SCHEME:///$login/$it.m3u8" } ?: line.replace(Regex(""",VIDEO="[^"]*""""), "") }
}
