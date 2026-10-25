package pl.vynox.app.data.youtube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.vynox.app.domain.model.UpcomingBroadcast
import java.time.Instant

// Odpowiedzi `player` skrócone do pól, które czytamy (zapowiedziana transmisja NASA, 25.10.2026)
class BroadcastParsingTest {

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun `upcoming stream gives start from waiting slate`() {
        val player = json(
            """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","reason":"This live event will begin in 3 days.",
            "liveStreamability":{"liveStreamabilityRenderer":{"offlineSlate":{"liveStreamOfflineSlateRenderer":{"scheduledStartTime":"1793270700"}}}}},
            "videoDetails":{"videoId":"hv867HnY4j4","isUpcoming":true,"isLiveContent":true},
            "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":false,"startTimestamp":"2026-10-29T10:45:00+00:00"}}}}""",
        )
        assertEquals(UpcomingBroadcast(Instant.parse("2026-10-29T10:45:00Z")), parseUpcoming(player))
    }

    @Test
    fun `upcoming without slate takes start from page details`() {
        val player = json(
            """{"videoDetails":{"isUpcoming":true},
            "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":false,"startTimestamp":"2026-10-29T12:45:00+02:00"}}}}""",
        )
        assertEquals(UpcomingBroadcast(Instant.parse("2026-10-29T10:45:00Z")), parseUpcoming(player))
        assertEquals(UpcomingBroadcast(null), parseUpcoming(json("""{"videoDetails":{"isUpcoming":true}}""")))
    }

    @Test
    fun `live and regular videos are not upcoming`() {
        val live = json(
            """{"videoDetails":{"isLive":true,"isLiveContent":true},
            "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":true,"startTimestamp":"2026-10-22T14:57:23+00:00"}}}}""",
        )
        assertNull(parseUpcoming(live))
        assertNull(parseUpcoming(json("""{"videoDetails":{"isLiveContent":false}}""")))
        // Blokada „nie jesteś botem” nie podaje szczegółów filmu
        assertNull(parseUpcoming(json("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}""")))
    }
}
