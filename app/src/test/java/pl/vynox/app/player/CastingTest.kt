package pl.vynox.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.vynox.app.data.youtube.subtitleUrl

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
    fun subtitleUrlSwitchesFormat() {
        assertEquals(
            "https://www.youtube.com/api/timedtext?v=abc&lang=pl&fmt=vtt&name=x",
            subtitleUrl("https://www.youtube.com/api/timedtext?v=abc&lang=pl&fmt=ttml&name=x", "vtt"),
        )
        assertEquals("https://www.youtube.com/api/timedtext?fmt=json3", subtitleUrl("https://www.youtube.com/api/timedtext?fmt=srv3", "json3"))
        // Adres z odpowiedzi odtwarzacza dla konta może nie mieć formatu wcale
        assertEquals("https://www.youtube.com/api/timedtext?v=abc&fmt=json3", subtitleUrl("https://www.youtube.com/api/timedtext?v=abc", "json3"))
        assertEquals("https://www.youtube.com/api/timedtext?fmt=json3", subtitleUrl("https://www.youtube.com/api/timedtext", "json3"))
    }
}
