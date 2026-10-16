package pl.vynox.app.data.youtube

import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * Zapytania o fragmenty strumieni z serwerów wideo YouTube (googlevideo.com), zgodne z odtwarzaczem
 * NewPipe: zakres w parametrze `range`, numer zapytania w `rn`, metoda POST i User-Agent pasujący
 * do klienta, dla którego wydano adres. Inne nagłówki potrafią skończyć się od razu błędem 403.
 */
internal object GoogleVideo {

    private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
    private val TvClient = Regex("[?&]c=TVHTML5(&|$)")
    val PostBody = byteArrayOf(0x78, 0)

    /** Strumienie wskazane w zapytaniu (`/videoplayback?…`); fragmenty transmisji HLS mają parametry w ścieżce. */
    fun isStreamUrl(url: String): Boolean = url.substringBefore('?').endsWith("/videoplayback")

    /** [length] null oznacza „do końca pliku”. */
    fun url(url: String, position: Long, length: Long?, requestNumber: Int): String = buildString {
        append(url)
        if ("&rn=" !in url) append("&rn=").append(requestNumber)
        if (position != 0L || length != null) {
            append("&range=").append(position).append('-')
            if (length != null) append(position + length - 1)
        }
    }

    fun headers(url: String): Map<String, String> = buildMap {
        put(
            "User-Agent",
            when {
                YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> YoutubeParsingHelper.getVisionOsUserAgent(null)
                // Odtwarzanie przez konto: adresy wydane klientowi TV
                TvClient.containsMatchIn(url) -> TV_USER_AGENT
                else -> DESKTOP_USER_AGENT
            },
        )
        // Bez kompresji: odtwarzacz liczy bajty według długości z odpowiedzi
        put("Accept-Encoding", "identity")
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            put("Origin", YOUTUBE_ORIGIN)
            put("Referer", "$YOUTUBE_ORIGIN/")
        }
    }

    fun request(url: String, range: LongRange, requestNumber: Int): Request = Request.Builder()
        .url(url(url, range.first, range.last - range.first + 1, requestNumber))
        .post(PostBody.toRequestBody())
        .apply { headers(url).forEach { (name, value) -> header(name, value) } }
        .build()
}
