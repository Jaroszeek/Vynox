package pl.vynox.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastingTest {

    private val subtitles = listOf("en", "pl-PL", "pt")

    private fun pick(vararg preferred: String) = subtitles.inLanguage(preferred.toList()) { it }

    @Test
    fun subtitlesInPreferredLanguage() {
        assertEquals("pl-PL", pick("pl"))
        assertEquals("pt", pick("pt-BR"))
        // Kolejność preferencji wygrywa z kolejnością ścieżek
        assertEquals("pl-PL", pick("de", "pl", "en"))
        assertNull(pick("de"))
        assertNull(pick())
    }

    @Test
    fun subtitlesForCastAreWebVtt() {
        assertEquals(
            "https://www.youtube.com/api/timedtext?v=abc&lang=pl&fmt=vtt&name=x",
            asWebVtt("https://www.youtube.com/api/timedtext?v=abc&lang=pl&fmt=ttml&name=x"),
        )
        assertEquals("https://www.youtube.com/api/timedtext?fmt=vtt", asWebVtt("https://www.youtube.com/api/timedtext?fmt=srv3"))
    }
}
