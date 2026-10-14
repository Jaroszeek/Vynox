package pl.vynox.app.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleVideoTest {

    private val base = "https://rr1---sn-abc.googlevideo.com/videoplayback?expire=1&itag=137"

    @Test
    fun rangeAndRequestNumberGoToQuery() {
        val request = GoogleVideo.request("$base&c=ANDROID", 0L..65_535L, requestNumber = 3)

        assertEquals("POST", request.method)
        assertEquals("0-65535", request.url.queryParameter("range"))
        assertEquals("3", request.url.queryParameter("rn"))
        assertEquals(DESKTOP_USER_AGENT, request.header("User-Agent"))
        assertNull(request.header("Origin"))
    }

    @Test
    fun userAgentAndHeadersFollowClient() {
        val visionOs = GoogleVideo.request("$base&c=VISIONOS", 0L..1L, 0)
        val web = GoogleVideo.request("$base&c=WEB", 0L..1L, 0)

        assertNotEquals(DESKTOP_USER_AGENT, visionOs.header("User-Agent"))
        assertEquals("https://www.youtube.com", web.header("Origin"))
    }
}
