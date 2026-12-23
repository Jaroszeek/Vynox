package pl.vynox.app.player

import android.content.Context
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import pl.vynox.app.data.download.DownloadFiles
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.twitch.TWITCH_SCHEME
import pl.vynox.app.data.youtube.SubtitleLoader
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.subtitles.CueOptions
import pl.vynox.app.domain.subtitles.webVtt
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

private const val SOCKET_TIMEOUT_MS = 30_000
private const val BACKLOG = 16
private const val COPY_BUFFER_BYTES = 64 * 1024
private const val TOKEN_BYTES = 16

// Zabezpieczenie na wypadek, gdyby sesja Cast nie zakończyła się zgłoszeniem
private const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L

private const val DASH_TYPE = "application/dash+xml"
private const val HLS_TYPE = "application/vnd.apple.mpegurl"
private const val VTT_TYPE = "text/vtt; charset=utf-8"

// Odbiornik Cast to strona WWW z innej domeny: bez tych nagłówków przeglądarka odrzuci odpowiedzi
private val CorsHeaders = mapOf(
    "Access-Control-Allow-Origin" to "*",
    "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
    "Access-Control-Allow-Headers" to "*",
    "Access-Control-Expose-Headers" to "Content-Length, Content-Range",
)

/**
 * Pośrednik dla odbiornika Cast. Chromecast nie pobierze strumieni YouTube sam: googlevideo nie
 * wysyła nagłówków CORS i wymaga zapytań jak z aplikacji YouTube ([pl.vynox.app.data.youtube.GoogleVideo]).
 * Dlatego telewizor pyta telefon w sieci lokalnej, a telefon pobiera fragmenty tak jak przy
 * odtwarzaniu u siebie, razem z odświeżaniem adresów po 403. Serwer działa tylko w trakcie sesji
 * Cast, a każdy adres zawiera losowy token, więc inne urządzenia w sieci nic przez niego nie pobiorą.
 * Pobrany film idzie z plików w telefonie, z manifestem zapisanym przy pobieraniu, bez zapytań do YouTube.
 */
@OptIn(UnstableApi::class)
@Singleton
class CastProxy @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val videos: VideoRepository,
    private val urls: StreamUrls,
    private val dataSources: StreamDataSources,
    private val files: DownloadFiles,
    private val mediaItems: StreamMediaItems,
    private val subtitles: SubtitleLoader,
    private val settings: SettingsRepository,
) {
    private val executor = Executors.newCachedThreadPool()
    private var server: ServerSocket? = null
    @Volatile private var base = ""
    private var wakeLock: PowerManager.WakeLock? = null

    /** Adres filmu dla odbiornika (manifest DASH albo HLS transmisji); pierwszy film uruchamia serwer. */
    @Synchronized
    fun mediaUrl(videoId: String, live: Boolean): String {
        if (server == null) start()
        return "$base/v/$videoId.${if (live) "m3u8" else "mpd"}"
    }

    /** Miniatura pobranego filmu z pliku w telefonie; serwer działa już dla filmu. */
    fun thumbnailUrl(videoId: String): String = "$base/v/${files.thumbnail(videoId).name}"

    /** Napisy ścieżki o kluczu [key] jako WebVTT z kwestii oczyszczonych tak jak w telefonie; serwer działa już dla filmu. */
    fun subtitlesUrl(videoId: String, key: String): String = "$base/s/$videoId/$key.vtt"

    @Synchronized
    fun stop() {
        server?.close()
        server = null
        wakeLock?.release()
        wakeLock = null
    }

    private fun start() {
        val address = localAddress()
        val socket = ServerSocket(0, BACKLOG, address)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes))
        val prefix = "/$token/"
        base = "http://${address?.hostAddress ?: "0.0.0.0"}:${socket.localPort}/$token"
        server = socket
        wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vynox:CastProxy")
            .apply { acquire(WAKE_LOCK_TIMEOUT_MS) }
        thread(name = "CastProxy") {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                }
                executor.execute { serve(client, prefix) }
            }
        }
    }

    private fun serve(socket: Socket, prefix: String) {
        try {
            socket.use { handle(it, prefix) }
        } catch (_: Exception) {
            // Odbiornik zrywa połączenia przy przewijaniu i zmianie jakości; to nie może zatrzymać aplikacji
        }
    }

    private fun handle(socket: Socket, prefix: String) {
        socket.soTimeout = SOCKET_TIMEOUT_MS
        val request = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val (method, target) = request.readLine()?.split(' ')?.takeIf { it.size >= 2 } ?: return
        val headers = generateSequence { request.readLine()?.takeIf(String::isNotEmpty) }
            .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val out = socket.getOutputStream().buffered()
        try {
            respond(out, method, target, headers["range"], prefix)
        } catch (_: Exception) {
            // Np. nieudana ekstrakcja: odbiornik ponowi zapytanie (przy zerwanym połączeniu ten zapis też się nie uda)
            writeHead(out, 502)
        }
        out.flush()
    }

    private fun respond(out: OutputStream, method: String, target: String, range: String?, prefix: String) {
        if (method == "OPTIONS") return writeHead(out, 204)
        if ((method != "GET" && method != "HEAD") || !target.startsWith(prefix)) return writeHead(out, 404)
        val route = target.removePrefix(prefix)
        val head = method == "HEAD"
        when {
            route.startsWith("v/") -> {
                val name = route.removePrefix("v/")
                val videoId = name.substringBefore('.')
                // Adresy w manifeście pobranego filmu są względne, więc pliki trafiają pod tę samą ścieżkę
                val file = listOf(files.video(videoId), files.audio(videoId), files.thumbnail(videoId)).firstOrNull { it.name == name }
                if (file != null) return streamFile(out, file, parseByteRange(range), head)
                val downloaded = files.castManifest(videoId)
                if (name.endsWith(".mpd") && downloaded.exists()) return writeText(out, DASH_TYPE, downloaded.readText(), head)
                val streams = runBlocking { videos.details(videoId) }.getOrThrow().streams
                if (name.endsWith(".m3u8")) {
                    val hls = streams.hlsUrl ?: return writeHead(out, 404)
                    writeText(out, HLS_TYPE, rewriteHlsPlaylist(readText(hls), hls, ::proxied), head)
                } else {
                    // Odświeżanie adresów po 403 rozpoznaje ścieżkę po adresie oryginalnym
                    urls.register(videoId, streams)
                    val manifest = DashManifest.build(streams.proxied(::proxied)) ?: return writeHead(out, 404)
                    writeText(out, DASH_TYPE, manifest, head)
                }
            }
            route.startsWith("s/") -> {
                val videoId = route.removePrefix("s/").substringBefore('/')
                val key = route.substringAfterLast('/').removeSuffix(".vtt")
                val track = mediaItems.subtitles(videoId)?.firstOrNull { it.key == key } ?: return writeHead(out, 404)
                // Telewizor dostaje całe kwestie: odsłanianie słowo po słowie robi tylko rysownik w telefonie
                val cues = runBlocking {
                    val preferences = settings.settings.first()
                    subtitles.load(videoId, track, CueOptions(hideSounds = preferences.subtitleHideSounds, ownStyle = preferences.subtitleOwnStyle))
                } ?: return writeHead(out, 502)
                writeText(out, VTT_TYPE, webVtt(cues), head)
            }
            route.startsWith("u/") -> {
                val original = originalUrl(route.removePrefix("u/")) ?: return writeHead(out, 404)
                if (isHlsPlaylist(original)) {
                    writeText(out, HLS_TYPE, rewriteHlsPlaylist(readText(original), original, ::proxied), head)
                } else {
                    stream(out, original, parseByteRange(range), head)
                }
            }
            else -> writeHead(out, 404)
        }
    }

    private fun proxied(url: String): String = "$base/u/" + Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())

    private fun readText(url: String): String {
        val source = dataSources.factory.createDataSource()
        return try {
            source.open(DataSpec(url.toUri()))
            String(DataSourceUtil.readToEnd(source))
        } finally {
            source.close()
        }
    }

    private fun streamFile(out: OutputStream, file: File, range: ByteRange?, head: Boolean) {
        if (!file.exists()) return writeHead(out, 404)
        stream(out, file.toUri().toString(), range, head, file.length())
    }

    /** Fragment strumienia przez to samo źródło danych, co odtwarzacz w telefonie (zapytania jak YouTube, odświeżanie po 403). */
    private fun stream(out: OutputStream, url: String, range: ByteRange?, head: Boolean, total: Long? = contentLength(url)) {
        val first = range?.first ?: 0
        val last = range?.last ?: total?.minus(1)
        val requested = last?.let { it - first + 1 } ?: C.LENGTH_UNSET.toLong()
        val source = dataSources.factory.createDataSource()
        try {
            val opened = source.open(DataSpec.Builder().setUri(url).setPosition(first).setLength(requested).build())
            val length = if (requested != C.LENGTH_UNSET.toLong()) requested else opened
            // Fragmenty transmisji nie mają typu w adresie, a odbiornik bez niego nie wie, jak je odtworzyć
            // (pyta o niego także samym HEAD, więc pierwsze bajty czytamy zawsze)
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            val start = source.read(buffer, 0, buffer.size).coerceAtLeast(0)
            val headers = buildMap {
                put("Content-Type", mimeParam(url) ?: sniffMimeType(buffer, start))
                put("Accept-Ranges", "bytes")
                if (length != C.LENGTH_UNSET.toLong()) put("Content-Length", length.toString())
                if (range != null && length != C.LENGTH_UNSET.toLong()) {
                    put("Content-Range", "bytes $first-${first + length - 1}/${total ?: "*"}")
                }
            }
            writeHead(out, if (range != null && headers.containsKey("Content-Range")) 206 else 200, headers)
            if (!head) {
                out.write(buffer, 0, start)
                copy(source, out, buffer)
            }
        } finally {
            source.close()
        }
    }

    private fun copy(source: DataSource, out: OutputStream, buffer: ByteArray) {
        while (true) {
            val read = source.read(buffer, 0, buffer.size)
            if (read == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, read)
        }
    }

    private fun writeText(out: OutputStream, type: String, text: String, head: Boolean) {
        val body = text.toByteArray()
        writeHead(out, 200, mapOf("Content-Type" to type, "Content-Length" to body.size.toString()))
        if (!head) out.write(body)
    }
}

/** Zakres z nagłówka `Range`; [last] null oznacza „do końca pliku”. */
internal data class ByteRange(val first: Long, val last: Long?)

/** Pierwszy zakres z `bytes=a-b` albo `bytes=a-`; zakresów „ostatnie n bajtów” odbiornik nie wysyła. */
internal fun parseByteRange(header: String?): ByteRange? {
    val spec = header?.trim()?.takeIf { it.startsWith("bytes=") }?.removePrefix("bytes=")?.substringBefore(',') ?: return null
    val first = spec.substringBefore('-').trim().toLongOrNull() ?: return null
    val last = spec.substringAfter('-').trim().takeIf(String::isNotEmpty)?.let { it.toLongOrNull() ?: return null }
    return if (last != null && last < first) null else ByteRange(first, last)
}

/**
 * Przepisuje adresy listy HLS (wiersze z adresami i atrybuty `URI="…"`), żeby odbiornik pobierał
 * kolejne listy i fragmenty przez pośrednika. Adresy względne rozwiązuje względem [baseUrl].
 */
internal fun rewriteHlsPlaylist(playlist: String, baseUrl: String, proxied: (String) -> String): String =
    playlist.lines().joinToString("\n") { line ->
        when {
            line.isBlank() -> line
            line.startsWith("#") -> UriAttribute.replace(line) { "URI=\"${proxied(absolute(baseUrl, it.groupValues[1]))}\"" }
            else -> proxied(absolute(baseUrl, line.trim()))
        }
    }

private val UriAttribute = Regex("""URI="([^"]*)"""")

private fun absolute(baseUrl: String, reference: String): String =
    if (reference.startsWith("http://") || reference.startsWith("https://") || reference.startsWith("$TWITCH_SCHEME:")) reference else URI(baseUrl).resolve(reference).toString()

/** Adres z ścieżki pośrednika; tylko serwery wideo YouTube i Twitcha, żeby pośrednik nie służył do niczego innego. */
internal fun originalUrl(encoded: String): String? {
    val url = runCatching { String(Base64.getUrlDecoder().decode(encoded)) }.getOrNull() ?: return null
    if (url.startsWith("$TWITCH_SCHEME:")) return url
    val host = url.toHttpUrlOrNull()?.host ?: return null
    return url.takeIf { host == "googlevideo.com" || host.endsWith(".googlevideo.com") || host.endsWith(".ttvnw.net") }
}

private fun isHlsPlaylist(url: String) = "/api/manifest/hls_" in url || url.startsWith("$TWITCH_SCHEME:")

private val ContentLengthParam = Regex("[?&]clen=(\\d+)")
private val MimeParam = Regex("[?&]mime=([^&]+)")

private fun contentLength(url: String): Long? = ContentLengthParam.find(url)?.groupValues?.get(1)?.toLongOrNull()

private fun mimeParam(url: String): String? = MimeParam.find(url)?.groupValues?.get(1)?.let { URLDecoder.decode(it, Charsets.UTF_8) }

/**
 * Typ po pierwszych bajtach: MPEG-TS (obraz transmisji), AAC z nagłówkiem ID3 (dźwięk), MP4,
 * WebM (pobrane pliki) albo napisy WebVTT.
 */
internal fun sniffMimeType(bytes: ByteArray, length: Int): String {
    fun ascii(from: Int, count: Int) = if (length >= from + count) String(bytes, from, count, Charsets.ISO_8859_1) else ""
    return when {
        length > 0 && bytes[0] == TS_SYNC_BYTE -> "video/mp2t"
        ascii(0, 3) == "ID3" -> "audio/aac"
        ascii(4, 4) in Mp4Boxes -> "video/mp4"
        length >= EbmlMagic.size && EbmlMagic.indices.all { bytes[it] == EbmlMagic[it] } -> "video/webm"
        ascii(0, 6) == "WEBVTT" || ascii(3, 6) == "WEBVTT" -> "text/vtt"
        else -> "application/octet-stream"
    }
}

private const val TS_SYNC_BYTE: Byte = 0x47
private val EbmlMagic = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
private val Mp4Boxes = setOf("ftyp", "styp", "sidx", "moof")

/** Te same ścieżki z adresami podmienionymi na adresy pośrednika. */
internal fun StreamSet.proxied(proxied: (String) -> String): StreamSet = copy(
    videoOnly = videoOnly.map { it.copy(url = proxied(it.url)) },
    audio = audio.map { it.copy(url = proxied(it.url)) },
)

private fun writeHead(out: OutputStream, status: Int, headers: Map<String, String> = emptyMap()) {
    val all = CorsHeaders + headers + mapOf("Connection" to "close") +
        (if ("Content-Length" in headers || status == 200 || status == 206) emptyMap() else mapOf("Content-Length" to "0"))
    val text = buildString {
        append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append("\r\n")
        all.forEach { (name, value) -> append(name).append(": ").append(value).append("\r\n") }
        append("\r\n")
    }
    out.write(text.toByteArray(Charsets.ISO_8859_1))
}

private fun reasonPhrase(status: Int) = when (status) {
    200 -> "OK"
    204 -> "No Content"
    206 -> "Partial Content"
    404 -> "Not Found"
    else -> "Bad Gateway"
}

/** Adres telefonu w sieci lokalnej (Wi-Fi albo Ethernet), pod którym widzi go telewizor. */
private fun localAddress(): InetAddress? {
    val candidates = NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { network -> network.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { network.name to it } }
    // VPN i sieć komórkowa też mają adresy prywatne, ale telewizor ich nie widzi
    return (candidates.firstOrNull { (name, _) -> name.startsWith("wlan") || name.startsWith("eth") } ?: candidates.firstOrNull())?.second
}
