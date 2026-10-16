package pl.vynox.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackOptionsTest {

    private fun candidate(group: Int, height: Int, fps: Int = 0, hdr: Boolean = false, bitrate: Int = height * 1000, selected: Boolean = false) =
        VideoCandidate(group, height, QualityOption(height, fps, hdr), bitrate, selected)

    // Grupa 0: AVC (do 1080p), grupa 1: VP9 (do 2160p, 1080p60 i HDR)
    private val tracks = listOf(
        candidate(0, 720),
        candidate(0, 1080),
        candidate(1, 720, selected = true),
        candidate(1, 1080, selected = true),
        candidate(1, 1080, fps = 60, selected = true),
        candidate(1, 2160, hdr = true, selected = true),
    )

    @Test
    fun optionsAreDistinctAndSortedFromBest() {
        assertEquals(
            listOf(QualityOption(2160, 0, true), QualityOption(1080, 60, false), QualityOption(1080, 0, false), QualityOption(720, 0, false)),
            tracks.qualityOptions(),
        )
    }

    @Test
    fun manualChoiceStaysInPlayingGroup() {
        assertEquals(1, tracks.candidateFor(QualityOption(1080, 0, false))?.groupIndex)
        assertNull(tracks.candidateFor(QualityOption(480, 0, false)))
    }

    @Test
    fun defaultQualityIsHighestNotAboveLimitWithoutHdr() {
        val picked = tracks.candidateAtMost(1440)!!
        assertEquals(QualityOption(1080, 60, false), picked.quality)

        assertEquals(720, tracks.candidateAtMost(720)?.quality?.height)
        // Nic nie mieści się w limicie: najniższa dostępna
        assertEquals(720, tracks.candidateAtMost(144)?.quality?.height)
        assertNull(emptyList<VideoCandidate>().candidateAtMost(720))
    }

    @Test
    fun recognizesHdrCodecStrings() {
        assertTrue(isHdrCodec("vp09.02.51.10.01.09.16.09.00"))
        assertTrue(isHdrCodec("av01.0.13M.10.0.110.09.18.09.0"))
        assertFalse(isHdrCodec("vp9"))
        assertFalse(isHdrCodec("vp09.00.40.08.01.01.01.01.00"))
        assertFalse(isHdrCodec("av01.0.08M.08"))
        assertFalse(isHdrCodec("avc1.640028"))
        assertFalse(isHdrCodec(null))
    }

    @Test
    fun `quality labels follow the YouTube ladder for any aspect ratio`() {
        assertEquals(1080, qualityHeight(1920, 1080))
        // Pionowe (Shorts), 4:3, kino i nietypowe kadry
        assertEquals(1080, qualityHeight(1080, 1920))
        assertEquals(1080, qualityHeight(1440, 1080))
        assertEquals(1080, qualityHeight(1920, 816))
        assertEquals(1440, qualityHeight(3008, 1280))
        assertEquals(480, qualityHeight(854, 480))
        assertEquals(480, qualityHeight(640, 480))
        // Kodowanie bywa o kilka pikseli mniejsze niż standard
        assertEquals(1080, qualityHeight(1916, 1076))
        assertEquals(144, qualityHeight(256, 144))
    }
}
