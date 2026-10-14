package pl.vynox.app.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun rangeIsOpenEndedWhenLengthUnknown() {
        assertEquals("$base&rn=1&range=500-", GoogleVideo.url(base, position = 500, length = null, requestNumber = 1))
        assertEquals("$base&rn=1", GoogleVideo.url(base, position = 0, length = null, requestNumber = 1))
        assertEquals("$base&rn=7&range=0-99", GoogleVideo.url("$base&rn=7", position = 0, length = 100, requestNumber = 1))
    }

    @Test
    fun onlyQueryStyleStreamUrlsAreRewritten() {
        assertTrue(GoogleVideo.isStreamUrl(base))
        assertFalse(GoogleVideo.isStreamUrl("https://rr1---sn-abc.googlevideo.com/videoplayback/id/abc/itag/96/sq/12/file/seg.ts"))
        assertFalse(GoogleVideo.isStreamUrl("https://www.youtube.com/api/timedtext?v=abc&fmt=vtt"))
    }
}
