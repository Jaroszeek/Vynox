package pl.vynox.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import pl.vynox.app.data.youtube.GoogleVideo
import java.util.concurrent.atomic.AtomicInteger

/**
 * Źródło danych odtwarzacza: fragmenty z serwerów wideo pobiera tak jak aplikacja YouTube
 * ([GoogleVideo]), a odrzucony adres (403) odświeża przez [StreamUrls] i ponawia zapytanie.
 * Pozostałe adresy (manifesty HLS, napisy, miniatury) przechodzą bez zmian.
 */
@OptIn(UnstableApi::class)
internal class YouTubeDataSource(
    private val upstream: DataSource,
    private val urls: StreamUrls,
    private val requestNumber: AtomicInteger,
) : DataSource by upstream {

    override fun open(dataSpec: DataSpec): Long {
        val original = dataSpec.uri.toString()
        if (!GoogleVideo.isStreamUrl(original)) return upstream.open(dataSpec)
        val url = urls.current(original)
        return try {
            upstream.open(dataSpec.forStream(url))
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            if (error.responseCode != 403) throw error
            val fresh = urls.refresh(original, failed = url) ?: throw error
            upstream.open(dataSpec.forStream(fresh))
        }
    }

    // Zakres trafia do parametru `range` zamiast nagłówka, więc serwer zwraca od razu właściwe bajty
    private fun DataSpec.forStream(url: String): DataSpec = buildUpon()
        .setUri(GoogleVideo.url(url, position, length.takeIf { it != C.LENGTH_UNSET.toLong() }, requestNumber.getAndIncrement()))
        .setPosition(0)
        .setLength(C.LENGTH_UNSET.toLong())
        .setHttpMethod(DataSpec.HTTP_METHOD_POST)
        .setHttpBody(GoogleVideo.PostBody)
        .setHttpRequestHeaders(httpRequestHeaders + GoogleVideo.headers(url))
        .build()
}
