package pl.vynox.app.data.youtube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Odpowiedzi InnerTube skrócone do pól, które czytamy (kształt z zapytań z 15.10.2026)
class ShortsParsingTest {

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `start gives first short with its frame`() {
        val start = json(
            """{"replacementEndpoint":{"reelWatchEndpoint":{"videoId":"j582KnsGbPM",
            "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/j582KnsGbPM/frame0.jpg","width":1080,"height":1920}]}}},
            "sequenceContinuation":"GmYK"}""",
        )
        assertEquals(ReelEntry("j582KnsGbPM", "https://i.ytimg.com/vi/j582KnsGbPM/frame0.jpg"), parseReelStart(start))
    }

    @Test
    fun `start without replacement has no first short`() {
        assertNull(parseReelStart(json("""{"sequenceContinuation":"GmYK"}""")))
    }

    @Test
    fun `sequence gives entries and next token, skipping entries without id`() {
        val sequence = json(
            """{"entries":[
              {"command":{"reelWatchEndpoint":{"videoId":"1MASKGGMwRo","thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/1MASKGGMwRo/frame0.jpg"}]}}}},
              {"command":{"reelWatchEndpoint":{"videoId":"sqUFh-Z4yKE"}}},
              {"command":{"browseEndpoint":{"browseId":"FEshorts"}}}
            ],
            "continuationEndpoint":{"continuationCommand":{"token":"next-token"}}}""",
        )
        val parsed = parseReelSequence(sequence)
        assertEquals(
            listOf(ReelEntry("1MASKGGMwRo", "https://i.ytimg.com/vi/1MASKGGMwRo/frame0.jpg"), ReelEntry("sqUFh-Z4yKE", null)),
            parsed.entries,
        )
        assertEquals("next-token", parsed.next)
    }

    @Test
    fun `sequence end has no token`() {
        val parsed = parseReelSequence(json("""{"entries":[]}"""))
        assertEquals(emptyList<ReelEntry>(), parsed.entries)
        assertNull(parsed.next)
    }
}
