package pl.vynox.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import pl.vynox.app.data.twitch.TwitchStreams
import pl.vynox.app.data.youtube.DESKTOP_USER_AGENT
import pl.vynox.app.data.youtube.GoogleVideo
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Dźwięk filmów; odtwarzacze same oddają sobie fokus audio (np. Shorts wstrzymują zwykły film). */
val MovieAudioAttributes: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

/** Źródło danych wspólne dla odtwarzaczy: YouTube przez [YouTubeDataSource], LiveTV przez [TwitchDataSource], a do tego adresy `data:` z manifestem DASH. */
@OptIn(UnstableApi::class)
@Singleton
class StreamDataSources @Inject constructor(
    @ApplicationContext context: Context,
    client: OkHttpClient,
    urls: StreamUrls,
    twitch: TwitchStreams,
) {
    val factory: DataSource.Factory

    init {
        val http = OkHttpDataSource.Factory(client).setDefaultRequestProperties(mapOf("User-Agent" to DESKTOP_USER_AGENT))
        val requestNumber = AtomicInteger()
        factory = DefaultDataSource.Factory(context) { TwitchDataSource(YouTubeDataSource(http.createDataSource(), urls, requestNumber), twitch) }
    }
}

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
