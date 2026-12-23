package pl.vynox.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.SegmentIndex
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoTrack
import java.util.Base64

class CastProxyTest {

    private fun encode(url: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())

    @Test
    fun byteRanges() {
        assertEquals(ByteRange(0, 999), parseByteRange("bytes=0-999"))
        assertEquals(ByteRange(1000, null), parseByteRange("bytes=1000-"))
        // Kilka zakresów naraz: wystarczy pierwszy
        assertEquals(ByteRange(0, 9), parseByteRange("bytes=0-9, 20-29"))
        assertNull(parseByteRange("bytes=-500"))
        assertNull(parseByteRange("bytes=10-5"))
        assertNull(parseByteRange("items=0-1"))
        assertNull(parseByteRange(null))
    }

    @Test
    fun fragmentTypeFromFirstBytes() {
        val ts = byteArrayOf(0x47, 0x40, 0x00, 0x30)
        val aac = "ID3".toByteArray(Charsets.ISO_8859_1)
        val mp4 = byteArrayOf(0, 0, 0, 0x1c) + "ftypdash".toByteArray()
        assertEquals("video/mp2t", sniffMimeType(ts, ts.size))
        assertEquals("audio/aac", sniffMimeType(aac, aac.size))
        assertEquals("video/mp4", sniffMimeType(mp4, mp4.size))
        val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte())
        assertEquals("video/webm", sniffMimeType(webm, webm.size))
        val vtt = "WEBVTT\n\n".toByteArray()
        val vttWithBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + vtt
        assertEquals("text/vtt", sniffMimeType(vtt, vtt.size))
        assertEquals("text/vtt", sniffMimeType(vttWithBom, vttWithBom.size))
        assertEquals("application/octet-stream", sniffMimeType(ByteArray(8), 0))
    }

    @Test
    fun hlsPlaylistGoesThroughProxy() {
        val playlist = """
            #EXTM3U
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/index.m3u8",TYPE=AUDIO,GROUP-ID="233"
            #EXT-X-STREAM-INF:BANDWIDTH=1000,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="233"
            https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/136/index.m3u8

            #EXTINF:5.0,
            segment/sq/7
        """.trimIndent()
        val rewritten = rewriteHlsPlaylist(playlist, "https://rr1.googlevideo.com/live/index.m3u8") { "proxy:$it" }
        assertEquals(
            """
            #EXTM3U
            #EXT-X-MEDIA:URI="proxy:https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/index.m3u8",TYPE=AUDIO,GROUP-ID="233"
            #EXT-X-STREAM-INF:BANDWIDTH=1000,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="233"
            proxy:https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/136/index.m3u8

            #EXTINF:5.0,
            proxy:https://rr1.googlevideo.com/live/segment/sq/7
            """.trimIndent(),
            rewritten,
        )
    }

    @Test
    fun proxyServesOnlyVideoServers() {
        val stream = "https://rr5---sn-f5f7lnl7.googlevideo.com/videoplayback?itag=137&clen=100"
        assertEquals(stream, originalUrl(encode(stream)))
        val twitch = "https://abc.j.cloudfront.hls.ttvnw.net/v1/segment/x.ts"
        assertEquals(twitch, originalUrl(encode(twitch)))
        assertEquals("twitch:///vynox/chunked.m3u8", originalUrl(encode("twitch:///vynox/chunked.m3u8")))
        assertNull(originalUrl(encode("https://example.com/videoplayback")))
        assertNull(originalUrl(encode("https://googlevideo.com.evil.example/x")))
        assertNull(originalUrl("not base64 !!!"))
        // Napisy telewizor dostaje z kwestii złożonych w telefonie, więc serwera napisów pośrednik już nie podaje
        assertNull(originalUrl(encode("https://www.youtube.com/api/timedtext?v=abc&lang=pl&fmt=vtt")))
        assertNull(originalUrl(encode("https://www.youtube.com/watch?v=abc")))
    }

    @Test
    fun dashManifestPointsAtProxy() {
        val index = SegmentIndex(0L..739L, 740L..1500L)
        val streams = StreamSet(
            videoOnly = listOf(VideoTrack("https://rr1.googlevideo.com/videoplayback?itag=137&a=1", 137, "video/mp4", "avc1.640028", 1920, 1080, 30, 4_000_000, "1080p", index)),
            audio = listOf(AudioTrack("https://rr1.googlevideo.com/videoplayback?itag=140&a=1", 140, "audio/mp4", "mp4a.40.2", 128_000, null, null, null, 44_100, 2, index)),
            muxed = emptyList(),
            hlsUrl = null,
            dashManifestUrl = null,
            subtitles = emptyList(),
            expiresAt = null,
            durationMs = 212_000,
        )
        val manifest = DashManifest.build(streams.proxied { "http://192.168.1.2:4000/t/u/${encode(it)}" })!!
        assertTrue(manifest.contains("<BaseURL>http://192.168.1.2:4000/t/u/${encode(streams.videoOnly[0].url)}</BaseURL>"))
        assertFalse(manifest.contains("googlevideo.com"))
    }
}
