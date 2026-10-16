package pl.vynox.app.data.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.data.innertube.parseFeed

class AccountSessionTest {

    @Test
    fun `sapisid hash matches the browser format`() {
        assertEquals(
            "SAPISIDHASH 1700000000_9abbc3ca4a2ae7d8925d93595fd6490db07f919b",
            sidAuthorization(mapOf("SAPISID" to "sapi"), YOUTUBE_ORIGIN, userSessionId = null, nowSeconds = 1_700_000_000),
        )
        // Z identyfikatorem sesji: na początku hashowanego tekstu i dopisek _u, po jednym schemacie na ciasteczko
        assertEquals(
            "SAPISIDHASH 1700000000_d8b3aa06b8e75eccf58b8ee0554f451640db9954_u SAPISID1PHASH 1700000000_357e00f275a111b3a4cff78ead5548bc8b185bd8_u",
            sidAuthorization(mapOf("SAPISID" to "sapi", "__Secure-1PAPISID" to "p1"), YOUTUBE_ORIGIN, "user1", 1_700_000_000),
        )
        assertNull(sidAuthorization(mapOf("SID" to "x"), YOUTUBE_ORIGIN, null, 1))
    }

    @Test
    fun `session needs sapisid and login info`() {
        assertTrue(AccountSession(parseCookies("SID=a; SAPISID=b; LOGIN_INFO=c=d")).isComplete)
        assertFalse(AccountSession(parseCookies("SID=a; LOGIN_INFO=c")).isComplete)
        // Wartość może zawierać „=”
        assertEquals("c=d", parseCookies("LOGIN_INFO=c=d")["LOGIN_INFO"])
    }

    @Test
    fun `page config reads data sync id for brand channels`() {
        val html = """<script>ytcfg.set({"LOGGED_IN":true,"VISITOR_DATA":"Cgt4","DATASYNC_ID":"brand123||user456","SESSION_INDEX":"1"});</script>"""
        val config = parsePageConfig(html)
        assertTrue(config.loggedIn)
        assertEquals("Cgt4", config.visitorData)
        assertEquals("user456", config.userSessionId)
        assertEquals("brand123", config.delegatedSessionId)
        assertEquals(1, config.sessionIndex)
        val primary = parsePageConfig(""""LOGGED_IN":false,"DATASYNC_ID":"user456||"""")
        assertFalse(primary.loggedIn)
        assertEquals("user456", primary.userSessionId)
        assertNull(primary.delegatedSessionId)
    }

    @Test
    fun `login ends on youtube outside the channel switcher`() {
        assertFalse(isAfterLogin("https://accounts.google.com/ServiceLogin?continue=x"))
        assertFalse(isAfterLogin("https://www.youtube.com/channel_switcher?next=%2F"))
        assertFalse(isAfterLogin("https://www.youtube.com/signin?action_handle_signin=true"))
        assertTrue(isAfterLogin("https://m.youtube.com/"))
        assertFalse(isAfterLogin("https://evil-youtube.com/"))
    }

    @Test
    fun `feed parser reads old and new video formats and the continuation`() {
        val json = Json.parseToJsonElement(
            """
            {"contents":{"richGridRenderer":{"contents":[
              {"richItemRenderer":{"content":{"videoRenderer":{"videoId":"a1","title":{"runs":[{"text":"Old"}]},
                "ownerText":{"runs":[{"text":"Chan","navigationEndpoint":{"browseEndpoint":{"browseId":"UC1"}}}]},
                "lengthText":{"simpleText":"1:02"},"viewCountText":{"simpleText":"1,234 views"},"publishedTimeText":{"simpleText":"3 days ago"}}}}},
              {"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"b2","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
                "metadata":{"lockupMetadataViewModel":{"title":{"content":"New"},
                  "metadata":{"contentMetadataViewModel":{"metadataRows":[
                    {"metadataParts":[{"text":{"content":"Other"}}]},
                    {"metadataParts":[{"text":{"content":"2.5M views"}},{"text":{"content":"1 year ago"}}]}]}}}}}}}},
              {"richItemRenderer":{"content":{"adSlotRenderer":{"videoId":"ad"}}}},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}}
            ]}}}
            """,
        ).jsonObject
        val page = parseFeed(json)
        assertEquals(listOf("a1", "b2"), page.videos.map { it.id })
        assertEquals("NEXT", page.continuation)
        val old = page.videos[0]
        assertEquals("Chan", old.channelName)
        assertEquals("UC1", old.channelId)
        assertEquals(62L, old.durationSeconds)
        assertEquals(1234L, old.viewCount)
        val new = page.videos[1]
        assertEquals("New", new.title)
        assertEquals("Other", new.channelName)
        assertEquals(2_500_000L, new.viewCount)
        assertEquals("1 year ago", new.uploadedText)
    }
}
