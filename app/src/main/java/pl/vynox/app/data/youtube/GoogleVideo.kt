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
    private val PostBody = byteArrayOf(0x78, 0)

    fun request(url: String, range: LongRange, requestNumber: Int): Request {
        val fullUrl = buildString {
            append(url)
            if ("&rn=" !in url) append("&rn=").append(requestNumber)
            append("&range=").append(range.first).append('-').append(range.last)
        }
        val userAgent = if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            YoutubeParsingHelper.getVisionOsUserAgent(null)
        } else {
            DESKTOP_USER_AGENT
        }
        return Request.Builder()
            .url(fullUrl)
            .post(PostBody.toRequestBody())
            .header("User-Agent", userAgent)
            .header("Accept-Encoding", "identity")
            .apply {
                if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
                    header("Origin", YOUTUBE_ORIGIN)
                    header("Referer", "$YOUTUBE_ORIGIN/")
                }
            }
            .build()
    }
}
