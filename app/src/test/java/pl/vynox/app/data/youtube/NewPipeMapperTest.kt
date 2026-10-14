package pl.vynox.app.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.PlaylistSummary
import java.net.UnknownHostException
import java.time.Instant

class NewPipeMapperTest {

    private val videoId = "dQw4w9WgXcQ"
    private val channelId = "UCuAXFkgsw1L7xaCfnd5JJOw"
    private val expire = 1_760_000_000L

    private fun image(height: Int) = Image("https://i.ytimg.com/$height.jpg", height, height * 16 / 9, Image.ResolutionLevel.UNKNOWN)

    @Test
    fun streamItemBecomesVideoWithCleanedValues() {
        val item = StreamInfoItem(0, "https://www.youtube.com/watch?v=$videoId", "Tytuł", StreamType.VIDEO_STREAM).apply {
            uploaderName = "Kanał"
            uploaderUrl = "https://www.youtube.com/channel/$channelId"
            duration = -1
            viewCount = 1234
            setThumbnails(listOf(image(90), image(360), image(720), image(1080)))
        }

        val video = item.toVideo()!!
        assertEquals(videoId, video.id)
        assertEquals(channelId, video.channelId)
        assertNull(video.durationSeconds)
        assertEquals(1234L, video.viewCount)
        assertEquals("https://i.ytimg.com/720.jpg", video.thumbnailUrl)
        assertFalse(video.isLive)
    }

    @Test
    fun shortsAndLiveAreRecognised() {
        val short = StreamInfoItem(0, "https://www.youtube.com/shorts/$videoId", "S", StreamType.VIDEO_STREAM).apply {
            isShortFormContent = true
        }
        val live = StreamInfoItem(0, "https://www.youtube.com/watch?v=$videoId", "L", StreamType.LIVE_STREAM)

        assertTrue(short.toVideo()!!.isShort)
        assertTrue(live.toVideo()!!.isLive)
        assertNull(StreamInfoItem(0, "https://example.com/x", "?", StreamType.VIDEO_STREAM).toVideo())
    }

    @Test
    fun channelAndPlaylistItems() {
        val channel = ChannelInfoItem(0, "https://www.youtube.com/channel/$channelId", "Kanał").toYouTubeItem()
        val playlist = PlaylistInfoItem(0, "https://www.youtube.com/playlist?list=PL123456789", "Lista").toYouTubeItem()

        assertEquals(channelId, (channel as ChannelSummary).id)
        assertEquals("PL123456789", (playlist as PlaylistSummary).id)
    }

    @Test
    fun streamInfoKeepsOnlyDirectlyPlayableStreams() {
        val info = StreamInfo(0, "u", "u", StreamType.VIDEO_STREAM, videoId, "Tytuł", 0).apply {
            videoOnlyStreams = listOf(
                videoStream("https://rr1---sn.googlevideo.com/videoplayback?expire=$expire&itag=137", DeliveryMethod.PROGRESSIVE_HTTP),
                videoStream("https://manifest.googlevideo.com/hls", DeliveryMethod.HLS),
            )
            audioStreams = listOf(
                AudioStream.Builder()
                    .setId("140")
                    .setContent("https://rr1---sn.googlevideo.com/videoplayback?expire=$expire&itag=140", true)
                    .setMediaFormat(MediaFormat.M4A)
                    .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
                    .setAverageBitrate(128)
                    .setItagItem(ItagItem.getItag(140))
                    .build(),
            )
        }

        val streams = info.toDetails().streams
        assertEquals(1, streams.videoOnly.size)
        assertEquals(1080, streams.videoOnly.single().height)
        assertEquals(137, streams.videoOnly.single().itag)
        assertEquals(1, streams.audio.size)
        assertEquals(Instant.ofEpochSecond(expire), streams.expiresAt)
    }

    @Test
    fun errorsMapToUserFacingKinds() {
        assertTrue(AgeRestrictedContentException("wiek").toAppError() is AppError.AgeRestricted)
        assertTrue(SignInConfirmNotBotException("bot").toAppError() is AppError.BotCheck)
        assertTrue(ReCaptchaException("captcha", "u").toAppError() is AppError.BotCheck)
        assertTrue(GeographicRestrictionException("region").toAppError() is AppError.Unavailable)
        assertTrue(UnknownHostException("brak sieci").toAppError() is AppError.NoInternet)
        assertTrue(IllegalStateException().toAppError() is AppError.Unknown)
    }

    private fun videoStream(url: String, delivery: DeliveryMethod) = VideoStream.Builder()
        .setId("137")
        .setContent(url, true)
        .setMediaFormat(MediaFormat.MPEG_4)
        .setDeliveryMethod(delivery)
        .setIsVideoOnly(true)
        .setResolution("1080p")
        .setItagItem(ItagItem.getItag(137))
        .build()
}
