package pl.vynox.app.domain.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.vynox.app.domain.link.YouTubeLink.Channel
import pl.vynox.app.domain.link.YouTubeLink.Playlist
import pl.vynox.app.domain.link.YouTubeLink.Short
import pl.vynox.app.domain.link.YouTubeLink.Video

class YouTubeLinkParserTest {

    private val id = "dQw4w9WgXcQ"
    private val list = "PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"

    private fun assertParsed(expected: YouTubeLink?, url: String) = assertEquals(url, expected, YouTubeLinkParser.parse(url))

    @Test
    fun videoLinks() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "youtube.com/watch?v=$id",
            "http://m.youtube.com/watch?feature=share&v=$id",
            "https://music.youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=AbCdEf123",
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube-nocookie.com/embed/$id",
            "HTTPS://WWW.YOUTUBE.COM/watch?v=$id",
        ).forEach { assertParsed(Video(id), it) }
    }

    @Test
    fun startTime() {
        assertParsed(Video(id, startSeconds = 90), "https://youtu.be/$id?t=90")
        assertParsed(Video(id, startSeconds = 90), "https://www.youtube.com/watch?v=$id&t=90s")
        assertParsed(Video(id, startSeconds = 3723), "https://www.youtube.com/watch?v=$id&t=1h2m3s")
        assertParsed(Video(id, startSeconds = 75), "https://www.youtube.com/watch?v=$id#t=1m15s")
        assertParsed(Video(id, startSeconds = 42), "https://www.youtube.com/embed/$id?start=42")
        assertParsed(Video(id), "https://www.youtube.com/watch?v=$id&t=abc")
    }

    @Test
    fun playlists() {
        assertParsed(Playlist(list), "https://www.youtube.com/playlist?list=$list")
        assertParsed(Playlist(list), "https://music.youtube.com/playlist?list=$list")
        assertParsed(Video(id, playlistId = list), "https://www.youtube.com/watch?v=$id&list=$list&index=3")
        assertParsed(Playlist(list), "https://www.youtube.com/watch?list=$list")
    }

    @Test
    fun shortsAndChannels() {
        assertParsed(Short(id), "https://www.youtube.com/shorts/$id")
        assertParsed(Short(id), "https://youtube.com/shorts/$id?feature=share")
        assertParsed(Channel("UCuAXFkgsw1L7xaCfnd5JJOw"), "https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw")
        assertParsed(Channel("@vynox"), "https://www.youtube.com/@vynox")
        assertParsed(Channel("@vynox"), "https://www.youtube.com/@vynox/videos")
    }

    @Test
    fun twitchChannels() {
        assertParsed(YouTubeLink.Live("ab_c"), "https://www.twitch.tv/Ab_C")
        assertParsed(YouTubeLink.Live("ab_c"), "m.twitch.tv/ab_c?sr=a")
        assertParsed(null, "https://www.twitch.tv/directory/category/chess")
        assertParsed(null, "https://www.twitch.tv/videos/123")
        assertParsed(null, "https://clips.twitch.tv/Abc")
        assertParsed(null, "https://nottwitch.tv/abc")
    }

    @Test
    fun rejectsOtherLinks() {
        listOf(
            "https://www.youtube.com/",
            "https://www.youtube.com/watch?v=tooShort",
            "https://www.youtube.com/shorts/",
            "https://www.youtube.com/channel/notAChannel",
            "https://example.com/watch?v=$id",
            "https://notyoutube.com/watch?v=$id",
            "lofi hip hop",
        ).forEach { assertParsed(null, it) }
    }

    @Test
    fun findsLinkInsideText() {
        val match = YouTubeLinkParser.find("Zobacz to (https://youtu.be/$id?t=10).")
        assertEquals("https://youtu.be/$id?t=10", match?.url)
        assertEquals(Video(id, startSeconds = 10), match?.link)
        assertNull(YouTubeLinkParser.find("brak linku"))
        assertNull(YouTubeLinkParser.find("https://notyoutube.com/watch?v=$id"))
    }
}
