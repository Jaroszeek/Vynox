package pl.vynox.app.player

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import pl.vynox.app.data.twitch.TWITCH_SCHEME
import pl.vynox.app.data.twitch.TwitchStreams

/** Listy HLS spod adresów `twitch:` wydaje [TwitchStreams]; wszystko inne (także fragmenty) idzie do [network]. */
@OptIn(UnstableApi::class)
internal class TwitchDataSource(private val network: DataSource, private val streams: TwitchStreams) : DataSource by network {
    private var current: DataSource = network

    override fun open(dataSpec: DataSpec): Long {
        current = network
        if (dataSpec.uri.scheme != TWITCH_SCHEME) return network.open(dataSpec)
        val (login, file) = dataSpec.uri.pathSegments
        val playlist = streams.playlist(login, file.removeSuffix(".m3u8"))
        // Prawdziwy adres listy jest podstawą dla adresów względnych
        return ByteArrayDataSource(playlist.text.toByteArray()).also { current = it }.open(DataSpec(playlist.url.toUri()))
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int) = current.read(buffer, offset, length)

    override fun getUri() = current.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current.responseHeaders

    override fun close() = current.close()
}
