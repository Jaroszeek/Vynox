package pl.vynox.app.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import pl.vynox.app.player.placeholderVideo
import java.time.Instant

class SubscriptionFeedTest {

    @Test
    fun `rss items linking to shorts are shorts`() {
        val short = StreamInfoItem(0, "https://www.youtube.com/shorts/aaaaaaaaaaa", "S", StreamType.VIDEO_STREAM)
        val video = StreamInfoItem(0, "https://www.youtube.com/watch?v=bbbbbbbbbbb", "V", StreamType.VIDEO_STREAM)

        assertTrue(short.toFeedVideo()!!.isShort)
        assertFalse(video.toFeedVideo()!!.isShort)
    }

    @Test
    fun `feed is newest first without duplicates`() {
        fun video(id: String, day: Long) = placeholderVideo(id).copy(uploadedAt = Instant.ofEpochSecond(day * 86_400))
        val merged = newestFirst(listOf(video("a", 1), video("b", 3), video("c", 2), video("b", 3), placeholderVideo("d")))

        assertEquals(listOf("b", "c", "a", "d"), merged.map { it.id })
    }
}
