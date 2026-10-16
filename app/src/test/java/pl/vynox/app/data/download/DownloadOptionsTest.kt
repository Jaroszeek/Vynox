package pl.vynox.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoTrack

class DownloadOptionsTest {

    private fun video(itag: Int, codec: String, height: Int, fps: Int = 30, clen: Long? = null) = VideoTrack(
        url = "https://rr1.googlevideo.com/videoplayback?itag=$itag" + (clen?.let { "&clen=$it" } ?: "") + "&dur=212.3",
        itag = itag,
        mimeType = null,
        codec = codec,
        width = height * 16 / 9,
        height = height,
        fps = fps,
        bitrate = height * 1000,
        quality = "${height}p",
        segmentIndex = null,
    )

    private fun audio(itag: Int, bitrate: Int, kind: AudioTrackKind? = null) = AudioTrack(
        url = "https://rr1.googlevideo.com/videoplayback?itag=$itag&clen=3000000",
        itag = itag,
        mimeType = null,
        codec = "opus",
        bitrate = bitrate,
        languageTag = null,
        trackName = null,
        kind = kind,
        sampleRate = null,
        channels = null,
        segmentIndex = null,
    )

    private fun streams(videoOnly: List<VideoTrack>, audio: List<AudioTrack>) =
        StreamSet(videoOnly, audio, emptyList(), null, null, emptyList(), null, durationMs = 200_000)

    @Test
    fun `one option per height, easiest codec first, audio only last`() {
        val tracks = listOf(
            video(137, "avc1.640028", 1080),
            video(248, "vp9", 1080),
            video(399, "av01.0.08M.08", 1080),
            video(313, "vp9", 2160),
            video(136, "avc1.4d401f", 720),
            video(298, "avc1.4d4020", 720, fps = 60),
            video(9999, "hev1.1.6.L93", 720),
        )
        val options = downloadOptions(streams(tracks, listOf(audio(140, 128_000), audio(251, 160_000))), decodable = { true })
        assertEquals(listOf(2160, 1080, 720, null), options.map { it.height })
        assertEquals(listOf(313, 137, 298, null), options.map { it.video?.itag })
        // Ten sam dźwięk (najlepszy) dla każdej opcji
        assertEquals(setOf(251), options.map { it.audio.itag }.toSet())
    }

    @Test
    fun `skips tracks the device cannot decode`() {
        val tracks = listOf(video(313, "vp9", 2160), video(401, "av01.0.12M.08", 2160), video(137, "avc1.640028", 1080))
        val options = downloadOptions(streams(tracks, listOf(audio(251, 160_000))), decodable = { it.height < 2160 })
        assertEquals(listOf(1080, null), options.map { it.height })
    }

    @Test
    fun `quality follows the YouTube label for unusual aspect ratios`() {
        val wide = video(271, "vp9", 1280).copy(width = 3008, quality = "1440p")
        val options = downloadOptions(streams(listOf(wide), listOf(audio(251, 160_000))), decodable = { true })
        assertEquals(listOf(1440, null), options.map { it.height })
    }

    @Test
    fun `skips HDR tracks`() {
        val options = downloadOptions(streams(listOf(video(337, "vp09.02.51.10.01.09.16.09.00", 2160)), listOf(audio(251, 160_000))), decodable = { true })
        assertEquals(listOf<Int?>(null), options.map { it.height })
    }

    @Test
    fun `no audio means nothing to download`() {
        assertEquals(emptyList<DownloadOption>(), downloadOptions(streams(listOf(video(137, "avc1.640028", 1080)), emptyList()), decodable = { true }))
    }

    @Test
    fun `best audio prefers the original track over a louder dub`() {
        val dub = audio(251, 192_000, AudioTrackKind.DUBBED)
        val original = audio(250, 128_000, AudioTrackKind.ORIGINAL)
        assertEquals(250, bestAudio(listOf(dub, original))?.itag)
        assertEquals(251, bestAudio(listOf(dub))?.itag)
        assertNull(bestAudio(emptyList()))
    }

    @Test
    fun `size comes from clen, otherwise from bitrate and duration`() {
        assertEquals(42_000_000L, estimatedBytes("https://x/videoplayback?itag=1&clen=42000000&dur=1", 1_000_000, 200_000))
        // 1 Mb/s przez 200 s = 25 MB
        assertEquals(25_000_000L, estimatedBytes("https://x/videoplayback?itag=1&dur=1", 1_000_000, 200_000))
        assertEquals(0L, estimatedBytes("https://x/videoplayback?itag=1", 1_000_000, null))
        assertNull(contentLength("https://x/videoplayback?itag=1&xclen=5"))
    }
}
