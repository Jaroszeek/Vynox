package pl.vynox.app.data.twitch

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.toVideo
import pl.vynox.app.domain.model.twitchLogin

class TwitchTest {

    private val master = """
        #EXTM3U
        #EXT-X-TWITCH-INFO:USER-IP="192.0.2.1"
        #EXT-X-MEDIA:TYPE=VIDEO,GROUP-ID="chunked",NAME="1080p60"
        #EXT-X-STREAM-INF:BANDWIDTH=8000000,RESOLUTION=1920x1080,CODECS="avc1.64002A,mp4a.40.2",VIDEO="chunked",FRAME-RATE=60.000
        https://euc11.playlist.ttvnw.net/v1/a.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,VIDEO="720p60"
        https://euc11.playlist.ttvnw.net/v1/b.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=600000,RESOLUTION=640x360,VIDEO="360p30"
        https://euc11.playlist.ttvnw.net/v1/c.m3u8
    """.trimIndent()

    @Test
    fun `master playlist points to our addresses`() {
        val variants = parseVariants(master)
        assertEquals(listOf("chunked", "720p60", "360p30"), variants.map { it.key })
        val local = localMaster("vynox", master, variants)
        assertTrue("twitch:///vynox/chunked.m3u8" in local)
        assertFalse("https://" in local)
        assertFalse("USER-IP" in local)
        assertFalse("VIDEO=" in local)
        assertTrue("FRAME-RATE=60.000" in local)
    }

    @Test
    fun `other session gives the same or nearest lower quality`() {
        val variants = parseVariants(master)
        assertEquals("720p60", pickVariant(variants, "720p60")?.key)
        assertEquals("360p30", pickVariant(variants, "480p30")?.key)
        assertEquals("360p30", pickVariant(variants, "160p30")?.key)
        assertEquals("720p60", pickVariant(variants.drop(1), "chunked")?.key)
        assertNull(pickVariant(emptyList(), "chunked"))
    }

    @Test
    fun `parses live and offline channels`() {
        val live = parseStreams(
            Json.parseToJsonElement(
                """{"edges":[{"node":{"title":"Gramy","viewersCount":1200,"createdAt":"2026-12-23T16:00:00Z","previewImageURL":"https://x/p.jpg",
                "game":{"displayName":"Chess"},"broadcaster":{"login":"ab_c","displayName":"Ab_C","profileImageURL":"https://x/a.png"}}},{"node":null}]}""",
            ),
        ).single()
        assertTrue(live.isLive)
        assertEquals("Chess", live.category)
        assertEquals(1200L, live.viewerCount)
        assertEquals("ab_c", twitchLogin(live.toVideo().id))
        assertNull(twitchLogin("dQw4w9WgXcQ"))
        val offline = parseChannel(Json.parseToJsonElement("""{"login":"x1","displayName":"X1","stream":null}"""))
        assertEquals(false, offline?.isLive)
    }

    @Test
    fun `parses chat lines`() {
        val line = "@color=#FF0000;display-name=Ala;emotes=25:4-8;id=m1;user-id=7;x=a\\sb\\:c :ala!ala@ala.tmi.twitch.tv PRIVMSG #vynox :🙂 a Kappa: http://x y"
        assertEquals("a b;c", parseIrc(line)?.tags?.get("x"))
        val message = (parseIrc(line)?.toEvent() as ChatEvent.Message).message
        assertEquals("Ala", message.name)
        assertEquals(0xFF0000, message.color)
        // Emoji to jedna pozycja, choć zajmuje dwa znaki UTF-16
        assertEquals(listOf("🙂 a ", "Kappa", ": http://x y"), message.parts.map { it.text })
        assertEquals("PING", parseIrc("PING :tmi.twitch.tv")?.command)
        assertEquals("tmi.twitch.tv", parseIrc("PING :tmi.twitch.tv")?.text)
        assertEquals("ROOMSTATE", parseIrc("@room-id=1 :tmi.twitch.tv ROOMSTATE #vynox\r\n")?.command)
        assertEquals(ChatEvent.Removed("m1", null), parseIrc("@target-msg-id=m1 :tmi.twitch.tv CLEARMSG #vynox :x")?.toEvent())
        assertEquals(ChatEvent.Removed(null, null), parseIrc("@room-id=1 :tmi.twitch.tv CLEARCHAT #vynox")?.toEvent())
    }

    @Test
    fun `ignores broken emote positions`() {
        assertEquals(listOf(ChatPart("abc")), splitEmotes("abc", "25:2-9/x/7:b-c"))
        assertEquals(listOf(ChatPart("abc")), splitEmotes("abc", null))
    }
}
