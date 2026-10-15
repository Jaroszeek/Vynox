package pl.vynox.app.data.sponsorblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.domain.model.activeAt

class SponsorBlockTest {

    @Test
    fun `asks only for the hash prefix`() {
        // Pierwsze 4 znaki SHA-256 z „dQw4w9WgXcQ” (sprawdzone sha256sum)
        assertEquals("5f6b", hashPrefix("dQw4w9WgXcQ"))
        val url = segmentsUrl("dQw4w9WgXcQ").toString()
        assertTrue(url.startsWith("https://sponsor.ajay.app/api/skipSegments/5f6b?"))
        assertTrue("dQw4w9WgXcQ" !in url)
    }

    @Test
    fun `parses segments of the requested video only`() {
        val json = """
            [
              {"videoID": "other", "segments": [{"category": "sponsor", "actionType": "skip", "segment": [1, 2], "UUID": "x", "videoDuration": 100}]},
              {"videoID": "5p7b-GCufX4", "segments": [
                {"category": "sponsor", "actionType": "skip", "segment": [9.5, 25.25], "UUID": "b", "videoDuration": 890.061},
                {"category": "interaction", "actionType": "skip", "segment": [3, 9], "UUID": "a", "videoDuration": 0},
                {"category": "unknown", "actionType": "skip", "segment": [40, 50], "UUID": "c"},
                {"category": "sponsor", "actionType": "mute", "segment": [60, 70], "UUID": "d"}
              ]}
            ]
        """.trimIndent()

        assertEquals(
            listOf(
                SponsorSegment(3_000, 9_000, SponsorCategory.INTERACTION, "a", null),
                SponsorSegment(9_500, 25_250, SponsorCategory.SPONSOR, "b", 890_061),
            ),
            parseSegments(json, "5p7b-GCufX4"),
        )
        assertEquals(emptyList<SponsorSegment>(), parseSegments("[]", "5p7b-GCufX4"))
    }

    @Test
    fun `active segment follows settings, undo and video length`() {
        val sponsor = SponsorSegment(9_000, 25_000, SponsorCategory.SPONSOR, "s", 890_000)
        val intro = SponsorSegment(0, 8_000, SponsorCategory.INTRO, "i", null)
        val segments = listOf(intro, sponsor)
        val actions = mapOf(SponsorCategory.SPONSOR to SegmentAction.SKIP, SponsorCategory.INTRO to SegmentAction.SHOW_BUTTON)

        assertEquals(sponsor, segments.activeAt(10_000, 890_000, actions, SegmentAction.SKIP))
        assertEquals(intro, segments.activeAt(1_000, 890_000, actions, SegmentAction.SHOW_BUTTON))
        // Tuż przed końcem (po skoku) segment już nie jest aktywny, żeby nie pomijać go w kółko
        assertNull(segments.activeAt(24_800, 890_000, actions, SegmentAction.SKIP))
        // Cofnięty przez użytkownika
        assertNull(segments.activeAt(10_000, 890_000, actions, SegmentAction.SKIP, undone = setOf("s")))
        // Zgłoszony dla innej wersji filmu
        assertNull(segments.activeAt(10_000, 600_000, actions, SegmentAction.SKIP))
        // Długość jeszcze nieznana
        assertEquals(sponsor, segments.activeAt(10_000, -1, actions, SegmentAction.SKIP))
        // Kategoria ignorowana w ustawieniach
        assertNull(segments.activeAt(10_000, 890_000, mapOf(SponsorCategory.SPONSOR to SegmentAction.IGNORE), SegmentAction.SKIP))
    }
}
