package pl.vynox.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.w3c.dom.Element
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.SegmentIndex
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoTrack
import javax.xml.parsers.DocumentBuilderFactory

class DashManifestTest {

    private val index = SegmentIndex(init = 0L..739L, index = 740L..1233L)

    private fun video(itag: Int, mime: String, codec: String, height: Int, segmentIndex: SegmentIndex? = index) = VideoTrack(
        url = "https://rr1.googlevideo.com/videoplayback?itag=$itag&sig=a&b",
        itag = itag,
        mimeType = mime,
        codec = codec,
        width = height * 16 / 9,
        height = height,
        fps = 30,
        bitrate = height * 1000,
        quality = "${height}p",
        segmentIndex = segmentIndex,
    )

    private fun audio(itag: Int, language: String?, kind: AudioTrackKind?) = AudioTrack(
        url = "https://rr1.googlevideo.com/videoplayback?itag=$itag&lang=$language",
        itag = itag,
        mimeType = "audio/webm",
        codec = "opus",
        bitrate = 160_000,
        languageTag = language,
        trackName = language?.let { "Name <$it>" },
        kind = kind,
        sampleRate = 48_000,
        channels = 2,
        segmentIndex = index,
    )

    private fun streams(videoOnly: List<VideoTrack>, audio: List<AudioTrack>, durationMs: Long? = 212_345) =
        StreamSet(videoOnly, audio, emptyList(), null, null, emptyList(), null, durationMs)

    private fun parse(xml: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream()).documentElement

    private fun Element.children(tag: String): List<Element> =
        (0 until getElementsByTagName(tag).length).map { getElementsByTagName(tag).item(it) as Element }

    @Test
    fun groupsTracksIntoAdaptationSets() {
        val manifest = DashManifest.build(
            streams(
                videoOnly = listOf(
                    video(137, "video/mp4", "avc1.640028", 1080),
                    video(136, "video/mp4", "avc1.4d401f", 720),
                    video(248, "video/webm", "vp9", 1080),
                ),
                audio = listOf(audio(251, "en", AudioTrackKind.ORIGINAL), audio(250, "en", AudioTrackKind.ORIGINAL), audio(251, "pl", AudioTrackKind.DUBBED)),
            ),
        )!!
        val root = parse(manifest)

        assertEquals("PT212.345S", root.getAttribute("mediaPresentationDuration"))
        val sets = root.children("AdaptationSet")
        assertEquals(listOf("video/mp4", "video/webm", "audio/webm", "audio/webm"), sets.map { it.getAttribute("mimeType") })
        assertEquals(2, sets[0].children("Representation").size)
        assertEquals(2, sets[2].children("Representation").size)
        assertEquals(listOf("main", "dub"), sets.drop(2).map { it.children("Role").single().getAttribute("value") })
        assertEquals("pl", sets[3].getAttribute("lang"))
        assertEquals("Name <pl>", sets[3].children("Label").single().textContent)
    }

    @Test
    fun keepsUrlsAndByteRangesIntact() {
        val root = parse(DashManifest.build(streams(listOf(video(137, "video/mp4", "avc1.640028", 1080)), listOf(audio(140, null, null))))!!)
        val representation = root.children("Representation").first()

        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=137&sig=a&b", representation.children("BaseURL").single().textContent)
        assertEquals("740-1233", representation.children("SegmentBase").single().getAttribute("indexRange"))
        assertEquals("0-739", representation.children("Initialization").single().getAttribute("range"))
    }

    @Test
    fun skipsTracksWithoutIndex() {
        val root = parse(
            DashManifest.build(
                streams(listOf(video(137, "video/mp4", "avc1.640028", 1080, segmentIndex = null)), listOf(audio(251, null, null))),
            )!!,
        )

        assertEquals(listOf("audio"), root.children("AdaptationSet").map { it.getAttribute("contentType") })
    }

    @Test
    fun needsAudioAndDuration() {
        assertNull(DashManifest.build(streams(listOf(video(137, "video/mp4", "avc1.640028", 1080)), emptyList())))
        assertNull(DashManifest.build(streams(emptyList(), listOf(audio(251, null, null)), durationMs = null)))
    }
}
